package dev.biosplice.morph;

import dev.biosplice.util.WorldAudio;
import org.jspecify.annotations.Nullable;
import dev.biosplice.config.BioSpliceParticles;

import dev.biosplice.block.AirlockDoorBlock;
import dev.biosplice.block.BioConveyorControllerBlockEntity;
import dev.biosplice.block.BioFusionControllerBlockEntity;
import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.chimera.ChimeraAttachments;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.PurityMath;
import dev.biosplice.domain.avatar.ScaleRatio;
import dev.biosplice.domain.rig.AvatarRigTopology;
import dev.biosplice.domain.rig.RigExecutionPolicy;
import dev.biosplice.domain.target.MorphTarget;
import dev.biosplice.domain.tx.MorphTransactionCoordinator;
import dev.biosplice.identity.MorphDisplayNameResolver;
import dev.biosplice.identity.PlayerDisguiseManager;
import dev.biosplice.network.AvatarRigProbeRequestPayload;
import dev.biosplice.network.AvatarRigReportPayload;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.type.Purity;
import dev.biosplice.type.SubjectName;
import dev.biosplice.type.UnitInterval;
import dev.tocraft.walkers.api.PlayerShape;
import dev.tocraft.walkers.api.events.ShapeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import virtuoel.pehkui.api.ScaleTypes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class MorphManager {
    private static final int BABY_GROWTH_TICKS = 24000;
    private static final int AVATAR_PROBE_TIMEOUT_TICKS = 100;
    public static final int COPPER_WEATHERING_TICK_FROM = 504000;
    public static final int COPPER_WEATHERING_TICK_TO = 552000;
    public static final float COPPER_TURN_TO_STATUE_CHANCE = 0.0058f;
    private static final Map<UUID, MorphSession> SESSIONS = new HashMap<>();
    private static final Map<UUID, MorphTransactionCoordinator> COORDINATORS = new HashMap<>();
    private static final Map<BlockPos, MobMorphSession> MOB_SESSIONS = new HashMap<>();
    private static final Map<UUID, DnaVialComponent> LAST_COBBLEMON_DNA = new HashMap<>();
    private static boolean internalShapeUpdate = false;

    private MorphManager() {}

    public sealed interface ShapeUpdate permits ShapeUpdate.ClearToHuman, ShapeUpdate.ApplyCreature {
        enum ClearToHuman implements ShapeUpdate { INSTANCE }

        record ApplyCreature(LivingEntity creature) implements ShapeUpdate {}
    }

    public static boolean updateShapeInternal(ServerPlayer player, ShapeUpdate update) {
        boolean prev = internalShapeUpdate;
        internalShapeUpdate = true;
        try {
            return switch (update) {
                case ShapeUpdate.ClearToHuman _ -> PlayerShape.updateShapes(player, null);
                case ShapeUpdate.ApplyCreature(LivingEntity creature) -> PlayerShape.updateShapes(player, creature);
            };
        } finally {
            internalShapeUpdate = prev;
        }
    }

    private static void recordCobblemonDna(UUID playerId, DnaVialComponent dna) {
        if (CreativePodCatalog.COBBLEMON_POKEMON_ID.equals(dna.mobId()) && !dna.variant().isBlank()) {
            LAST_COBBLEMON_DNA.put(playerId, dna);
        }
    }

    private static void resetPlayerMorphState(ServerPlayer player) {
        if (SESSIONS.remove(player.getUUID()) instanceof MorphSession prev && prev.phase == MorphPhase.MORPHED) {
            recordCobblemonDna(player.getUUID(), prev.targetDna);
        }
        player.setNoGravity(false);
        MorphShapeApplier.resetPehkui(player);
        PlayerDisguiseManager.clearFromTransformation(player);
        MorphInteractionManager.onPlayerUnmorphed(player);
        MorphReproductionHandler.onPlayerUnmorphed(player);
        MorphBehaviorGapsHandler.onPlayerUnmorphed(player);
        clearSavedState(player.level().getServer(), player.getUUID());
        MorphNetworkSync.syncIdle(player);
        MorphDisplayNameResolver.refreshTabListName(player);
    }

    public static Optional<UUID> activeMorphSessionId(UUID playerUuid) {
        if (SESSIONS.get(playerUuid) instanceof MorphSession session
                && session.phase != MorphPhase.IDLE
                && session.phase != MorphPhase.FAILED) {
            return Optional.of(session.sessionId);
        }
        return Optional.empty();
    }

    public static Optional<String> activeDisplayName(UUID playerUuid) {
        if (!(SESSIONS.get(playerUuid) instanceof MorphSession session)
                || session.phase == MorphPhase.IDLE
                || session.phase == MorphPhase.FAILED) {
            return Optional.empty();
        }
        boolean atomicHold = switch (session.avatarState) {
            case MorphSession.AvatarSessionState.None ignored -> false;
            case MorphSession.AvatarSessionState.AwaitingProbe ignored -> true;
            case MorphSession.AvatarSessionState.Active active ->
                    active.policy().handoffMode() == RigExecutionPolicy.RenderHandoffMode.ATOMIC_WHOLE_BODY_DISSOLVE;
        };
        boolean ready = session.phase == MorphPhase.MORPHED
                || session.phase == MorphPhase.STABILIZING
                || session.phase == MorphPhase.NEURAL_LOCK
                || (!atomicHold && session.progress.headProgress() >= 0.5f);
        if (!ready) {
            return Optional.empty();
        }
        String baseLabel = switch (session.target) {
            case MorphTarget.CustomAvatar custom -> custom.avatarRef().displayLabel();
            case MorphTarget.MobSpecies ignored -> session.targetDna.displayLabel();
        };
        String resolved = session.subjectName.resolveDisplayName(baseLabel);
        if (resolved.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(resolved);
    }

    public static boolean hasActiveCustomAvatarHash(UUID playerUuid, String expectedHash) {
        return SESSIONS.get(playerUuid) instanceof MorphSession session
                && session.phase != MorphPhase.IDLE
                && session.phase != MorphPhase.FAILED
                && session.target instanceof MorphTarget.CustomAvatar custom
                && custom.avatarRef().contentHash().toHex().equals(expectedHash);
    }

    public static boolean hasCustomSubjectName(UUID playerUuid) {
        return SESSIONS.get(playerUuid) instanceof MorphSession session
                && session.phase != MorphPhase.IDLE
                && session.phase != MorphPhase.FAILED
                && session.subjectName.isCustom();
    }

    public static boolean applySubjectName(ServerPlayer player, SubjectName name) {
        if (!(SESSIONS.get(player.getUUID()) instanceof MorphSession session)
                || session.phase == MorphPhase.IDLE
                || session.phase == MorphPhase.FAILED) {
            return false;
        }
        session.subjectName = name;
        if (PlayerShape.getCurrentShape(player) instanceof LivingEntity shape) {
            if (name instanceof SubjectName.Custom(String customName)) {
                shape.setCustomName(Component.literal(customName));
            } else {
                shape.setCustomName(null);
            }
        }
        if (session.phase == MorphPhase.MORPHED) {
            saveMorphedState(player.level().getServer(), player.getUUID(), session);
        }
        MorphNetworkSync.sync(player, session);
        MorphDisplayNameResolver.refreshTabListName(player);
        return true;
    }

    public static void init() {
        ShapeEvents.SWAP_SHAPE.register((player, newShape) -> {
            if (internalShapeUpdate) {
                return InteractionResult.PASS;
            }
            if (isSubjectActive(player.getUUID())) {
                return InteractionResult.FAIL;
            }
            boolean hasHumanSkinMorph = PlayerDisguiseManager.getDisguise(player.getUUID()) instanceof PlayerDisguiseManager.DisguiseLookup.Active
                    || (SESSIONS.get(player.getUUID()) instanceof MorphSession existing && existing.phase == MorphPhase.MORPHED && existing.targetDna.isHuman());
            if (hasHumanSkinMorph) {
                resetPlayerMorphState(player);
                return newShape instanceof LivingEntity ? InteractionResult.FAIL : InteractionResult.PASS;
            }
            if (!(newShape instanceof LivingEntity incoming)) {
                resetPlayerMorphState(player);
                return InteractionResult.PASS;
            }
            if (CreativePodCatalog.COBBLEMON_POKEMON_ID.equals(BuiltInRegistries.ENTITY_TYPE.getKey(incoming.getType()))) {
                String incomingVariant = MobCompatRegistry.extractVariant(incoming);
                if (incomingVariant.isBlank()) {
                    if (LAST_COBBLEMON_DNA.get(player.getUUID()) instanceof DnaVialComponent savedDna
                            && !savedDna.variant().isBlank()) {
                        MobCompatRegistry.applyToEntity(player.level(), incoming, savedDna.variant(), savedDna.extraData());
                        MorphSession restored = MorphSession.restored(new MorphPersistenceData.SavedMorph(
                                savedDna,
                                savedDna.purity(),
                                savedDna.isBaby(),
                                0,
                                "unaffected",
                                false,
                                -1L,
                                SubjectName.DEFAULT
                        ));
                        SESSIONS.put(player.getUUID(), restored);
                        saveMorphedState(player.level().getServer(), player.getUUID(), restored);
                        MorphNetworkSync.sync(player, restored);
                        MorphDisplayNameResolver.refreshTabListName(player);
                        return InteractionResult.PASS;
                    }
                    return InteractionResult.FAIL;
                }
            }
            return InteractionResult.PASS;
        });
        ServerTickEvents.END_SERVER_TICK.register(MorphManager::tickAll);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (var entry : List.copyOf(SESSIONS.entrySet())) {
                UUID playerId = entry.getKey();
                MorphSession session = entry.getValue();
                if (session.phase.isMorphed()) {
                    saveMorphedState(server, playerId, session);
                } else if (session.phase.isTransforming()) {
                    if (server.getPlayerList().getPlayer(playerId) instanceof ServerPlayer activePlayer) {
                        rollbackPlayerSession(activePlayer, session);
                    } else if (session.podBinding instanceof MorphSession.PodBinding.Bound(var podPos, var chamber)) {
                        rollbackOrphanedPod(server, podPos, chamber, session.totalTicks);
                    }
                }
            }
            for (MobMorphSession mobSession : List.copyOf(MOB_SESSIONS.values())) {
                rollbackMobSession(server, mobSession);
            }
            SESSIONS.clear();
            COORDINATORS.clear();
            MOB_SESSIONS.clear();
            LAST_COBBLEMON_DNA.clear();
            BioFusionControllerBlockEntity.clearActiveRegistry();
            BioConveyorControllerBlockEntity.clearActiveRegistry();
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.player;
            if (MorphPersistenceData.get(server).getMorph(player.getUUID()) instanceof MorphPersistenceData.SavedMorphLookup.Present(MorphPersistenceData.SavedMorph saved)
                    && saved.targetDna().isValid()) {
                MorphSession restored = MorphSession.restored(saved);
                restored.pendingShapeRestore = true;
                SESSIONS.put(player.getUUID(), restored);
                recordCobblemonDna(player.getUUID(), saved.targetDna());
            }
            for (var entry : SESSIONS.entrySet()) {
                MorphPhase entryPhase = entry.getValue().phase;
                if (!entry.getKey().equals(player.getUUID()) && (entryPhase.isMorphed() || entryPhase.isTransforming())) {
                    if (server.getPlayerList().getPlayer(entry.getKey()) instanceof ServerPlayer other) {
                        MorphNetworkSync.syncToWatcher(player, other, entry.getValue());
                    }
                }
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayer disconnecting = handler.player;
            BioFusionControllerBlockEntity.onPlayerDisconnect(disconnecting);
            BioConveyorControllerBlockEntity.onPlayerDisconnect(disconnecting);
            if (SESSIONS.remove(disconnecting.getUUID()) instanceof MorphSession removed) {
                if (removed.phase.isMorphed()) {
                    disconnecting.setNoGravity(false);
                    saveMorphedState(server, disconnecting.getUUID(), removed);
                } else {
                    rollbackPlayerSession(disconnecting, removed, MorphTransactionCoordinator.RollbackTrigger.CLIENT_DISCONNECT);
                }
            }
            COORDINATORS.remove(disconnecting.getUUID());
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer player) {
                if (SESSIONS.get(player.getUUID()) instanceof MorphSession existing) {
                    if (existing.phase.isMorphed()) {
                        existing.copperOxidation = existing.copperOxidation.unlockStatue();
                        player.setNoGravity(false);
                        return;
                    }
                    SESSIONS.remove(player.getUUID(), existing);
                    if (existing.phase.isTransforming()) {
                        rollbackPlayerSession(player, existing, MorphTransactionCoordinator.RollbackTrigger.POD_ABORT);
                    }
                }
            }
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            if (SESSIONS.get(newPlayer.getUUID()) instanceof MorphSession session && session.phase.isMorphed()) {
                session.pendingShapeRestore = true;
            }
        });
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (!(world instanceof ServerLevel serverLevel)) {
                return true;
            }
            if (SESSIONS.get(player.getUUID()) instanceof MorphSession breakerSession && breakerSession.phase.isTransforming()) {
                return false;
            }
            if (isPlayerLockedInsideSealedChamber(serverLevel, player)) {
                return false;
            }
            for (var entry : List.copyOf(SESSIONS.entrySet())) {
                MorphSession active = entry.getValue();
                if (!active.phase.isTransforming() || !active.podBinding.containsStructureOrPod(pos)) {
                    continue;
                }
                if (serverLevel.getServer().getPlayerList().getPlayer(entry.getKey()) instanceof ServerPlayer victim
                        && !victim.getUUID().equals(player.getUUID())) {
                    triggerContainmentBreach(serverLevel, victim, active);
                }
                break;
            }
            for (var entry : new HashMap<>(MOB_SESSIONS).entrySet()) {
                MobMorphSession active = entry.getValue();
                if (active.chamber.structureBlocks().contains(pos) || active.podPos.equals(pos)) {
                    if (serverLevel.getServer().getLevel(active.dimension) instanceof ServerLevel mobLevel) {
                        triggerMobContainmentBreach(mobLevel, active);
                    }
                    break;
                }
            }
            return true;
        });
    }

    public static boolean isDoorLockedBySequence(BlockPos doorPos) {
        for (MorphSession session : SESSIONS.values()) {
            if (session.phase.isTransforming() && session.podBinding.locksDoor(doorPos)) {
                return true;
            }
        }
        for (MobMorphSession session : MOB_SESSIONS.values()) {
            if (session.chamber.doorBlocks().contains(doorPos)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPlayerLockedInsideSealedChamber(ServerLevel level, net.minecraft.world.entity.player.Player player) {
        BlockPos origin = player.blockPosition();
        for (int dx = -6; dx <= 6; dx++) {
            for (int dy = -3; dy <= 3; dy++) {
                for (int dz = -6; dz <= 6; dz++) {
                    BlockPos p = origin.offset(dx, dy, dz);
                    BlockState st = level.getBlockState(p);
                    if (st.getBlock() instanceof AirlockDoorBlock && st.getValue(AirlockDoorBlock.SEALED)) {
                        net.minecraft.core.Direction facing = st.getValue(AirlockDoorBlock.FACING);
                        Vec3 rel = player.position().subtract(Vec3.atCenterOf(p));
                        double dot = rel.x * facing.getStepX() + rel.z * facing.getStepZ();
                        if (dot < -0.2) {
                            return true;
                        }
                    }
                    if (level.getBlockEntity(p) instanceof BioFusionControllerBlockEntity fusion && fusion.isActive()) {
                        if (p.distToCenterSqr(player.getX(), player.getY(), player.getZ()) <= 36.0) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    public static boolean isPodActive(BlockPos podPos) {
        if (MOB_SESSIONS.containsKey(podPos)) {
            return true;
        }
        for (MorphSession session : SESSIONS.values()) {
            if (session.phase.isTransforming() && session.podBinding.isBoundToPod(podPos)) {
                return true;
            }
        }
        return false;
    }

    public static void onPodRemoved(ServerLevel level, BlockPos podPos) {
        for (var entry : List.copyOf(SESSIONS.entrySet())) {
            MorphSession session = entry.getValue();
            if (session.phase.isTransforming() && session.podBinding.isBoundToPod(podPos)) {
                SESSIONS.remove(entry.getKey(), session);
                if (level.getServer().getPlayerList().getPlayer(entry.getKey()) instanceof ServerPlayer player) {
                    rollbackPlayerSession(player, session, MorphTransactionCoordinator.RollbackTrigger.POD_ABORT);
                } else {
                    activeTransactionId(session).ifPresent(activeTxId -> {
                        if (COORDINATORS.get(entry.getKey()) instanceof MorphTransactionCoordinator coordinator) {
                            coordinator.rollback(activeTxId, MorphTransactionCoordinator.RollbackTrigger.POD_ABORT);
                        }
                    });
                    if (session.podBinding instanceof MorphSession.PodBinding.Bound(_, var chamber)) {
                        openChamberDoors(level, chamber, true);
                    }
                }
            }
        }
        if (MOB_SESSIONS.remove(podPos.immutable()) instanceof MobMorphSession mobSession) {
            rollbackMobSession(level.getServer(), mobSession);
        }
    }

    private static Optional<UUID> activeTransactionId(MorphSession session) {
        return switch (session.avatarState) {
            case MorphSession.AvatarSessionState.None ignored -> Optional.empty();
            case MorphSession.AvatarSessionState.AwaitingProbe probe -> Optional.of(probe.transactionId());
            case MorphSession.AvatarSessionState.Active active -> Optional.of(active.transactionId());
        };
    }

    private static void rollbackPlayerSession(ServerPlayer player, MorphSession session) {
        rollbackPlayerSession(player, session, MorphTransactionCoordinator.RollbackTrigger.POD_ABORT);
    }

    private static void rollbackPlayerSession(
            ServerPlayer player,
            MorphSession session,
            MorphTransactionCoordinator.RollbackTrigger trigger
    ) {
        Optional<MorphTransactionCoordinator.RollbackResult> txRollback = Optional.empty();
        Optional<UUID> activeTxId = activeTransactionId(session);
        if (activeTxId.isPresent() && COORDINATORS.get(player.getUUID()) instanceof MorphTransactionCoordinator coordinator) {
            txRollback = coordinator.rollback(activeTxId.get(), trigger);
        }
        applyRollbackSideEffects(player, session, txRollback);
    }

    private static void applyRollbackSideEffects(
            ServerPlayer player,
            MorphSession session,
            Optional<MorphTransactionCoordinator.RollbackResult> txRollback
    ) {
        player.setNoGravity(false);
        if (session.phase.isTransforming()
                && player.level() instanceof ServerLevel sl
                && session.podBinding instanceof MorphSession.PodBinding.Bound(var podPos, var chamber)) {
            openChamberDoors(sl, chamber, true);
            updatePod(sl, podPos, MorphPhase.IDLE, 0, session.totalTicks, false);
        }
        clearTransformationEffects(player);
        if (txRollback.isPresent()
                && txRollback.get().restoredTarget().isPresent()
                && session.previousSession instanceof MorphSession.PriorSession.Recorded(MorphSession restoredSession)) {
            MorphTransactionCoordinator.RollbackResult res = txRollback.get();
            if (Math.abs(res.restoredScale().value() - ScaleRatio.IDENTITY.value()) <= 0.001f) {
                MorphShapeApplier.resetPehkui(player);
            } else {
                MorphShapeApplier.applyPehkuiScale(player, res.restoredScale().value(), 1);
            }
            if (!res.walkersRestored()) {
                clearShapeInternal(player);
            }
            SESSIONS.put(player.getUUID(), restoredSession);
            MorphNetworkSync.sync(player, restoredSession);
            MorphDisplayNameResolver.refreshTabListName(player);
            return;
        }
        MorphShapeApplier.resetPehkui(player);
        clearShapeInternal(player);
        PlayerDisguiseManager.clearFromTransformation(player);
        MorphInteractionManager.onPlayerUnmorphed(player);
        MorphNetworkSync.syncIdle(player);
        MorphDisplayNameResolver.refreshTabListName(player);
    }

    private static void clearTransformationEffects(ServerPlayer player) {
        player.removeEffect(MobEffects.SLOWNESS);
        player.removeEffect(MobEffects.MINING_FATIGUE);
        player.removeEffect(MobEffects.NAUSEA);
        player.removeEffect(MobEffects.DARKNESS);
        player.removeEffect(MobEffects.BLINDNESS);
    }

    private static void rollbackMobSession(MinecraftServer server, MobMorphSession session) {
        if (!(server.getLevel(session.dimension) instanceof ServerLevel level)) {
            return;
        }
        Entity raw = level.getEntity(session.entityId);
        if (raw instanceof LivingEntity subject) {
            restoreMobControls(subject, session);
            MorphShapeApplier.resetPehkui(subject);
        }
        openChamberDoors(level, session.chamber, true);
        updatePod(level, session.podPos, MorphPhase.IDLE, 0, session.totalTicks, false);
        MorphNetworkSync.syncMobIdle(level, session);
    }

    private static void rollbackOrphanedPod(
            MinecraftServer server,
            BlockPos podPos,
            TransformationPodBlockEntity.ChamberLayout chamber,
            int totalTicks
    ) {
        for (ServerLevel sl : server.getAllLevels()) {
            if (sl.getBlockEntity(podPos) instanceof TransformationPodBlockEntity) {
                openChamberDoors(sl, chamber, true);
                updatePod(sl, podPos, MorphPhase.IDLE, 0, totalTicks, false);
                return;
            }
        }
    }

    public static boolean isSubjectActive(UUID playerId) {
        return SESSIONS.get(playerId) instanceof MorphSession session && session.phase.isTransforming();
    }

    public static boolean isMobSubjectActive(UUID entityId) {
        for (MobMorphSession session : MOB_SESSIONS.values()) {
            if (session.entityId.equals(entityId)) {
                return true;
            }
        }
        return false;
    }

    @org.jspecify.annotations.NullMarked
    public sealed interface ActiveMorph permits ActiveMorph.Unmorphed, ActiveMorph.Morphed {
        enum Unmorphed implements ActiveMorph {
            INSTANCE
        }

        record Morphed(Identifier mobId, boolean baby) implements ActiveMorph {
            public String mobPath() {
                return mobId.getPath();
            }
        }

        default boolean isMorphed() {
            return this instanceof Morphed;
        }

        default boolean isSpecies(String path) {
            return this instanceof Morphed morphed && morphed.mobPath().equals(path);
        }

        default String mobPathOrEmpty() {
            return switch (this) {
                case Unmorphed ignored -> "";
                case Morphed morphed -> morphed.mobPath();
            };
        }
    }

    public static ActiveMorph activeMorph(UUID playerId) {
        if (!(SESSIONS.get(playerId) instanceof MorphSession session)
                || session.phase != MorphPhase.MORPHED
                || session.targetDna.isHuman()) {
            return ActiveMorph.Unmorphed.INSTANCE;
        }
        return new ActiveMorph.Morphed(session.targetDna.mobId(), session.isCurrentlyBaby);
    }

    public static boolean isActiveMorphBaby(UUID playerId) {
        return activeMorph(playerId) instanceof ActiveMorph.Morphed morphed && morphed.baby();
    }

    public static Optional<DnaVialComponent> activeMorphDna(UUID playerId) {
        if (!(SESSIONS.get(playerId) instanceof MorphSession session)
                || session.phase != MorphPhase.MORPHED
                || session.targetDna.isHuman()) {
            return Optional.empty();
        }
        return Optional.of(session.targetDna);
    }

    public static Optional<DnaVialComponent> activeHumanMorphDna(UUID playerId) {
        if (!(SESSIONS.get(playerId) instanceof MorphSession session)
                || session.phase != MorphPhase.MORPHED
                || !session.targetDna.isHuman()) {
            return Optional.empty();
        }
        return Optional.of(session.targetDna);
    }

    public static boolean evolveCobblemonMorph(ServerLevel level, ServerPlayer player, String evolvedSpeciesPath) {
        if (evolvedSpeciesPath.isBlank()) {
            return false;
        }
        if (!(SESSIONS.get(player.getUUID()) instanceof MorphSession existing)
                || existing.phase != MorphPhase.MORPHED
                || existing.targetDna.isHuman()) {
            return false;
        }
        if (!"cobblemon".equals(existing.targetDna.mobId().getNamespace())) {
            return false;
        }
        String nextVariant = dev.biosplice.compat.cobblemon.PokeBallCaptureState.replaceSpeciesToken(
                existing.targetDna.variant(), evolvedSpeciesPath
        );
        DnaVialComponent evolvedDna = new DnaVialComponent(
                existing.targetDna.mobId(),
                100.0,
                existing.purity.value(),
                nextVariant,
                existing.targetDna.stage(),
                level.getGameTime()
        );
        MorphShapeApplier.resetPehkui(player);
        MorphSession next = MorphSession.morphed(evolvedDna, existing.purity);
        SESSIONS.put(player.getUUID(), next);
        if (player.isAlive()) {
            MorphShapeApplier.applyWoodwalkersShape(level, player, next, evolvedDna.isBaby());
        } else {
            next.pendingShapeRestore = true;
        }
        saveMorphedState(level.getServer(), player.getUUID(), next);
        MorphNetworkSync.sync(player, next);
        return true;
    }

    public static boolean startPodSequence(
            ServerPlayer player,
            BlockPos podPos,
            TransformationPodBlockEntity.ChamberLayout chamber,
            DnaVialComponent sourceDna,
            DnaVialComponent targetDna,
            int purity
    ) {
        return startPodSequence(player, podPos, chamber, sourceDna, targetDna, purity, SubjectName.DEFAULT);
    }

    public static boolean startPodSequence(
            ServerPlayer player,
            BlockPos podPos,
            TransformationPodBlockEntity.ChamberLayout chamber,
            DnaVialComponent sourceDna,
            DnaVialComponent targetDna,
            int purity,
            SubjectName subjectName
    ) {
        return startPodSequence(player, podPos, chamber, sourceDna, targetDna, purity, subjectName, false);
    }

    public static boolean startPodSequence(
            ServerPlayer player,
            BlockPos podPos,
            TransformationPodBlockEntity.ChamberLayout chamber,
            DnaVialComponent sourceDna,
            DnaVialComponent targetDna,
            int purity,
            SubjectName subjectName,
            boolean eggStageHandoff
    ) {
        UUID playerId = player.getUUID();
        if (isSubjectActive(playerId)
                || BioFusionControllerBlockEntity.isSubjectActive(playerId)
                || BioConveyorControllerBlockEntity.isSubjectActive(playerId)) {
            return false;
        }
        MorphPhase previousPhase = SESSIONS.get(playerId) instanceof MorphSession p ? p.phase : MorphPhase.IDLE;
        Optional<MorphTarget> previousTarget = SESSIONS.get(playerId) instanceof MorphSession p ? Optional.of(p.target) : Optional.empty();
        boolean previousWalkersActive = PlayerShape.getCurrentShape(player) instanceof LivingEntity;
        float rawScale = ScaleTypes.HEIGHT.getScaleData(player).getTargetScale();
        ScaleRatio previousScale = ScaleRatio.clamp(Float.isFinite(rawScale) ? rawScale : 1.0f);

        MorphInteractionManager.onPlayerUnmorphed(player);
        MorphSession session = new MorphSession(podPos, chamber, sourceDna, targetDna, Purity.clamped(purity), subjectName);
        session.eggStageHandoff = eggStageHandoff;
        if (SESSIONS.get(playerId) instanceof MorphSession previous && previous.phase == MorphPhase.MORPHED) {
            session.previousSession = new MorphSession.PriorSession.Recorded(previous);
        }
        if (session.target instanceof MorphTarget.CustomAvatar custom) {
            UUID txId = UUID.randomUUID();
            MorphTransactionCoordinator coordinator = COORDINATORS.computeIfAbsent(
                    playerId,
                    ignored -> new MorphTransactionCoordinator(new MorphTransactionCoordinator.NoOpAvatarRuntimePort())
            );
            MorphTransactionCoordinator.MorphTransactionSnapshot snapshot =
                    new MorphTransactionCoordinator.MorphTransactionSnapshot(
                            txId,
                            previousPhase,
                            previousTarget,
                            previousScale,
                            previousWalkersActive
                    );
            coordinator.begin(snapshot, custom);
            session.avatarState = new MorphSession.AvatarSessionState.AwaitingProbe(txId, AVATAR_PROBE_TIMEOUT_TICKS);
        }
        SESSIONS.put(player.getUUID(), session);

        ServerLevel level = (ServerLevel) player.level();
        openChamberDoors(level, chamber, false);
        Vec3 c = chamber.center();
        player.teleportTo(c.x, c.y + 0.05, c.z);
        player.setDeltaMovement(Vec3.ZERO);
        player.setNoGravity(true);
        playWorldSound(level, podPos, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0f, 0.72f);
        playWorldSound(level, podPos, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.9f, 0.65f);
        MorphNetworkSync.sync(player, session);
        if (session.target instanceof MorphTarget.CustomAvatar custom
                && session.avatarState instanceof MorphSession.AvatarSessionState.AwaitingProbe probe) {
            ServerPlayNetworking.send(player, new AvatarRigProbeRequestPayload(probe.transactionId(), custom.avatarRef()));
        }
        return true;
    }

    public static void handleAvatarRigReport(ServerPlayer player, AvatarRigReportPayload payload) {
        UUID playerId = player.getUUID();
        if (!(SESSIONS.get(playerId) instanceof MorphSession session)
                || !(COORDINATORS.get(playerId) instanceof MorphTransactionCoordinator coordinator)) {
            return;
        }
        boolean matchesActiveTx = switch (session.avatarState) {
            case MorphSession.AvatarSessionState.None ignored -> false;
            case MorphSession.AvatarSessionState.AwaitingProbe probe ->
                    Objects.equals(probe.transactionId(), payload.transactionId());
            case MorphSession.AvatarSessionState.Active active ->
                    Objects.equals(active.transactionId(), payload.transactionId())
                            && payload.topology() instanceof AvatarRigTopology.UnavailableAvatar;
        };
        if (!matchesActiveTx) {
            return;
        }
        boolean accepted = coordinator.acceptClientRigReport(payload.toClientRigReport());
        if (!accepted) {
            SESSIONS.remove(playerId, session);
            Optional<MorphTransactionCoordinator.RollbackResult> result = coordinator.lastRollback();
            applyRollbackSideEffects(player, session, result);
            String msg = result.map(r -> avatarRollbackMessage(r.trigger())).orElse("Avatar unavailable");
            player.sendOverlayMessage(Component.literal(msg).withStyle(ChatFormatting.RED));
            return;
        }
        Optional<RigExecutionPolicy> policy = coordinator.activePolicy();
        if (policy.isPresent()) {
            session.avatarState = new MorphSession.AvatarSessionState.Active(payload.transactionId(), policy.get());
        }
        MorphNetworkSync.sync(player, session);
    }

    private static String avatarRollbackMessage(MorphTransactionCoordinator.RollbackTrigger trigger) {
        return switch (trigger) {
            case MISSING_MOD_REPORTED -> "Figura not installed";
            case AVATAR_DELETED_OR_MISSING -> "Avatar not found";
            case DIGEST_MISMATCH -> "Avatar hash mismatch";
            case LUA_OR_RENDER_FAULT -> "Avatar failed to load";
            case TIMEOUT -> "Avatar probe timed out";
            case POD_ABORT -> "Transformation aborted";
            case CLIENT_DISCONNECT -> "Disconnected";
        };
    }

    public static boolean tryAbort(ServerPlayer player) {
        if (!(SESSIONS.get(player.getUUID()) instanceof MorphSession session) || session.abortTicksRemaining > 0) {
            return false;
        }
        if (session.avatarState instanceof MorphSession.AvatarSessionState.AwaitingProbe) {
            SESSIONS.remove(player.getUUID());
            rollbackPlayerSession(player, session, MorphTransactionCoordinator.RollbackTrigger.POD_ABORT);
            return true;
        }
        if (!session.phase.isTransforming() || session.phase == MorphPhase.STABILIZING) {
            return false;
        }
        session.abortTicksRemaining = PodTransformationFxPlan.ABORT_DURATION_TICKS;
        session.phase = MorphPhase.FAILED;
        ServerLevel level = (ServerLevel) player.level();
        if (session.podBinding instanceof MorphSession.PodBinding.Bound(_, var chamber)) {
            MorphVisualEffects.emitEmergencyAbortFx(level, chamber.center(), session.abortTicksRemaining);
        }
        MorphNetworkSync.sync(player, session);
        return true;
    }

    public static boolean startMobPodSequence(
            ServerLevel level,
            LivingEntity subject,
            BlockPos podPos,
            TransformationPodBlockEntity.ChamberLayout chamber,
            DnaVialComponent sourceDna,
            DnaVialComponent targetDna,
            int purity
    ) {
        return startMobPodSequence(level, subject, podPos, chamber, sourceDna, targetDna, purity, SubjectName.DEFAULT);
    }

    public static boolean startMobPodSequence(
            ServerLevel level,
            LivingEntity subject,
            BlockPos podPos,
            TransformationPodBlockEntity.ChamberLayout chamber,
            DnaVialComponent sourceDna,
            DnaVialComponent targetDna,
            int purity,
            SubjectName subjectName
    ) {
        BlockPos key = podPos.immutable();
        UUID subjectId = subject.getUUID();
        if (MOB_SESSIONS.containsKey(key)
                || isMobSubjectActive(subjectId)
                || BioFusionControllerBlockEntity.isSubjectActive(subjectId)
                || BioConveyorControllerBlockEntity.isSubjectActive(subjectId)) {
            return false;
        }
        boolean wasNoAi = subject instanceof Mob mob && mob.isNoAi();
        boolean wasNoGravity = subject.isNoGravity();
        MobMorphSession session = new MobMorphSession(
                level.dimension(),
                subject.getUUID(),
                key,
                chamber,
                sourceDna,
                targetDna,
                Purity.clamped(purity),
                wasNoAi,
                wasNoGravity,
                subjectName
        );
        MOB_SESSIONS.put(key, session);
        openChamberDoors(level, chamber, false);
        Vec3 c = chamber.center();
        subject.teleportTo(c.x, c.y + 0.05, c.z);
        subject.setDeltaMovement(Vec3.ZERO);
        subject.setNoGravity(true);
        if (subject instanceof Mob mob) {
            mob.setNoAi(true);
            mob.getNavigation().stop();
        }
        playWorldSound(level, key, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0f, 0.72f);
        playWorldSound(level, key, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.9f, 0.65f);
        MorphNetworkSync.syncMob(level, subject, session);
        return true;
    }

    public static boolean tryAbortAtPod(ServerLevel level, BlockPos podPos) {
        BlockPos key = podPos.immutable();
        if (!(MOB_SESSIONS.get(key) instanceof MobMorphSession session) || session.phase != MorphPhase.LOCKING) {
            return false;
        }
        MOB_SESSIONS.remove(key);
        Entity raw = level.getEntity(session.entityId);
        if (raw instanceof LivingEntity subject) {
            restoreMobControls(subject, session);
            MorphShapeApplier.resetPehkui(subject);
        }
        openChamberDoors(level, session.chamber, true);
        updatePod(level, session.podPos, MorphPhase.IDLE, 0, session.totalTicks, false);
        MorphNetworkSync.syncMobIdle(level, session);
        return true;
    }

    public static boolean tryWaxCopperGolem(ServerLevel level, ServerPlayer actor, ServerPlayer target, ItemStack held) {
        if (!(SESSIONS.get(target.getUUID()) instanceof MorphSession session)) {
            return false;
        }
        return CopperGolemMorphHandler.tryWax(level, actor, target, held, session);
    }

    public static boolean tryScrapeCopperGolem(ServerLevel level, ServerPlayer actor, ServerPlayer target, ItemStack held) {
        if (!(SESSIONS.get(target.getUUID()) instanceof MorphSession session)) {
            return false;
        }
        return CopperGolemMorphHandler.tryScrape(level, actor, target, held, session);
    }

    public static boolean tryCycleCopperStatuePose(ServerLevel level, ServerPlayer actor, ServerPlayer target) {
        if (!(SESSIONS.get(target.getUUID()) instanceof MorphSession session)) {
            return false;
        }
        return CopperGolemMorphHandler.tryCycleStatuePose(level, actor, target, session);
    }

    public static void applyFusionTransformation(ServerLevel level, ServerPlayer player, DnaVialComponent targetDna) {
        if (!targetDna.isValid()) {
            return;
        }
        MorphInteractionManager.onPlayerUnmorphed(player);
        MorphShapeApplier.resetPehkui(player);
        MorphSession session = MorphSession.morphed(targetDna, Purity.FULL);
        SESSIONS.put(player.getUUID(), session);
        MorphShapeApplier.applyWoodwalkersShape(level, player, session, targetDna.isBaby());
        saveMorphedState(level.getServer(), player.getUUID(), session);
        MorphNetworkSync.sync(player, session);
    }

    static void convertMorphedSpecies(ServerLevel level, ServerPlayer player, Identifier targetMobId, String overlayMessage) {
        if (!(SESSIONS.get(player.getUUID()) instanceof MorphSession existing) || existing.phase != MorphPhase.MORPHED) {
            return;
        }
        DnaVialComponent convertedDna = new DnaVialComponent(
                targetMobId,
                100.0,
                existing.purity.value(),
                "",
                existing.targetDna.stage(),
                level.getGameTime()
        );
        MorphInteractionManager.onPlayerUnmorphed(player);
        MorphShapeApplier.resetPehkui(player);
        MorphSession next = MorphSession.morphed(convertedDna, existing.purity);
        SESSIONS.put(player.getUUID(), next);
        if (player.isAlive()) {
            MorphShapeApplier.applyWoodwalkersShape(level, player, next, convertedDna.isBaby());
        } else {
            next.pendingShapeRestore = true;
        }
        saveMorphedState(level.getServer(), player.getUUID(), next);
        MorphNetworkSync.sync(player, next);
        if (!overlayMessage.isEmpty()) {
            player.sendOverlayMessage(Component.literal(overlayMessage).withStyle(ChatFormatting.AQUA));
        }
    }

    static void deoxidizeCopperGolemByLightning(ServerLevel level, ServerPlayer player) {
        if (!(SESSIONS.get(player.getUUID()) instanceof MorphSession session) || session.phase != MorphPhase.MORPHED) {
            return;
        }
        CopperGolemMorphHandler.cleanByLightning(level, player, session);
    }

    private static void ejectIntruders(ServerLevel level, TransformationPodBlockEntity.ChamberLayout chamber, UUID activeSubjectId) {
        Vec3 center = chamber.center();
        for (LivingEntity other : level.getEntitiesOfClass(
                LivingEntity.class,
                chamber.interiorBounds(),
                e -> e.isAlive() && !e.isSpectator() && !e.getUUID().equals(activeSubjectId)
        )) {
            Vec3 away = other.position().subtract(center);
            double horiz = Math.hypot(away.x, away.z);
            double dx = horiz > 0.05 ? away.x / horiz : 1.0;
            double dz = horiz > 0.05 ? away.z / horiz : 0.0;
            if (!chamber.doorBlocks().isEmpty()) {
                BlockPos door = chamber.doorBlocks().iterator().next();
                Vec3 doorOut = Vec3.atBottomCenterOf(door).subtract(center);
                double dh = Math.hypot(doorOut.x, doorOut.z);
                if (dh > 0.05) {
                    dx = doorOut.x / dh;
                    dz = doorOut.z / dh;
                }
                other.teleportTo(door.getX() + 0.5 + dx * 1.4, door.getY() + 0.1, door.getZ() + 0.5 + dz * 1.4);
            } else {
                other.teleportTo(center.x + dx * 2.6, center.y + 0.2, center.z + dz * 2.6);
            }
            other.setDeltaMovement(dx * 0.45, 0.2, dz * 0.45);
            if (other instanceof ServerPlayer intruder) {
                intruder.sendOverlayMessage(Component.literal("Containment interlock active — chamber sealed to 1 subject").withStyle(ChatFormatting.RED));
            }
        }
    }

    private static void restoreMobControls(LivingEntity subject, MobMorphSession session) {
        subject.setNoGravity(session.wasNoGravity);
        if (subject instanceof Mob mob) {
            mob.setNoAi(session.wasNoAi);
        }
    }

    private static void triggerMobContainmentBreach(ServerLevel level, MobMorphSession session) {
        MOB_SESSIONS.remove(session.podPos);
        Entity raw = level.getEntity(session.entityId);
        openChamberDoors(level, session.chamber, true);
        updatePod(level, session.podPos, MorphPhase.IDLE, 0, session.totalTicks, true);
        MorphNetworkSync.syncMobIdle(level, session);

        Vec3 c = session.chamber.center();
        triggerPodExplosion(level, c);
        BioSpliceParticles.send(level, ParticleTypes.EXPLOSION_EMITTER, c.x, c.y + 1.0, c.z, 2, 0.4, 0.4, 0.4, 0.05);

        if (raw instanceof LivingEntity victim) {
            restoreMobControls(victim, session);
            MorphShapeApplier.resetPehkui(victim);
            Optional<Holder.Reference<DamageType>> holder = level.registryAccess()
                    .lookupOrThrow(Registries.DAMAGE_TYPE)
                    .get(BioSpliceRegistries.CONTAINMENT_BREACH_DAMAGE);
            DamageSource src = holder.map(DamageSource::new).orElseGet(() -> genericExplosionDamage(level));
            victim.hurtServer(level, src, Float.MAX_VALUE);
        }
    }

    private static void triggerContainmentBreach(ServerLevel level, ServerPlayer victim, MorphSession session) {
        SESSIONS.remove(victim.getUUID());
        victim.setNoGravity(false);
        MorphShapeApplier.resetPehkui(victim);
        clearShapeInternal(victim);
        MorphInteractionManager.onPlayerUnmorphed(victim);
        if (session.podBinding instanceof MorphSession.PodBinding.Bound(var podPos, _)) {
            updatePod(level, podPos, MorphPhase.IDLE, 0, session.totalTicks, true);
        }
        MorphNetworkSync.syncIdle(victim);

        Vec3 c = session.podBinding.centerOr(victim.position());
        triggerPodExplosion(level, c);
        BioSpliceParticles.send(level, ParticleTypes.EXPLOSION_EMITTER, c.x, c.y + 1.0, c.z, 2, 0.4, 0.4, 0.4, 0.05);

        Optional<Holder.Reference<DamageType>> holder = level.registryAccess()
                .lookupOrThrow(Registries.DAMAGE_TYPE)
                .get(BioSpliceRegistries.CONTAINMENT_BREACH_DAMAGE);
        DamageSource src = holder.map(DamageSource::new).orElseGet(() -> genericExplosionDamage(level));
        victim.hurtServer(level, src, Float.MAX_VALUE);
    }

    private static void openChamberDoors(ServerLevel level, TransformationPodBlockEntity.ChamberLayout chamber, boolean unlock) {
        for (BlockPos doorPos : chamber.doorBlocks()) {
            BlockState st = level.getBlockState(doorPos);
            if (st.getBlock() instanceof AirlockDoorBlock) {
                BlockState next = unlock
                        ? st.setValue(AirlockDoorBlock.SEALED, false)
                        : st.setValue(AirlockDoorBlock.OPEN, false).setValue(AirlockDoorBlock.SEALED, true);
                level.setBlock(doorPos, next, 3);
            }
        }
    }

    private static void tickAll(MinecraftServer server) {
        for (ServerLevel world : server.getAllLevels()) {
            MorphVisualEffects.tickAmbientShedding(world);
        }
        for (Map.Entry<UUID, MorphSession> entry : List.copyOf(SESSIONS.entrySet())) {
            UUID playerId = entry.getKey();
            MorphSession session = entry.getValue();
            if (!(server.getPlayerList().getPlayer(playerId) instanceof ServerPlayer player)) {
                SESSIONS.remove(playerId, session);
                continue;
            }
            if (!tickSession(player, session)) {
                SESSIONS.remove(playerId, session);
            }
        }
        for (Map.Entry<BlockPos, MobMorphSession> entry : List.copyOf(MOB_SESSIONS.entrySet())) {
            BlockPos podPos = entry.getKey();
            MobMorphSession session = entry.getValue();
            if (!tickMobSession(server, session)) {
                MOB_SESSIONS.remove(podPos, session);
            }
        }
    }

    private static boolean tickMobSession(MinecraftServer server, MobMorphSession session) {
        if (!(server.getLevel(session.dimension) instanceof ServerLevel level)) {
            return false;
        }
        Entity raw = level.getEntity(session.entityId);
        if (!(raw instanceof LivingEntity subject) || !subject.isAlive()) {
            openChamberDoors(level, session.chamber, true);
            boolean mobDied = raw instanceof Entity;
            updatePod(level, session.podPos, MorphPhase.IDLE, 0, session.totalTicks, mobDied);
            MorphNetworkSync.syncMobIdle(level, session);
            return false;
        }

        dev.biosplice.config.BioSpliceConfig cfg = dev.biosplice.config.BioSpliceConfig.get();
        TransformStage prevStage = session.progress.stage();
        MorphPhase prevPhase = session.phase;
        session.progress.tick(cfg);
        session.elapsedTicks = session.progress.elapsedTicks();
        session.phase = session.progress.toMorphPhase();
        TransformStage stage = session.progress.stage();
        int t = session.elapsedTicks;
        Vec3 c = session.chamber.center();
        boolean preRelease = session.phase != MorphPhase.STABILIZING;
        double lift = preRelease
                ? Math.min(0.42, (t / 35.0) * 0.42)
                : Math.max(0.0, 0.42 * (1.0 - Math.max(0.0, (session.progress.finalizeProgress() - 0.45) / 0.35)));

        if (!session.progress.isCompleted()) {
            subject.setNoGravity(preRelease || lift > 0.01);
            subject.teleportTo(c.x, c.y + lift, c.z);
            subject.setDeltaMovement(Vec3.ZERO);
            subject.fallDistance = 0.0f;
            if (t % 4 == 0) {
                ejectIntruders(level, session.chamber, subject.getUUID());
            }
        } else {
            subject.setNoGravity(session.wasNoGravity);
        }

        boolean scaleJustApplied = false;
        boolean voiceTriggerReady = false;
        boolean shapeJustSwapped = false;
        boolean stabilizeJustEntered = false;
        boolean completedNow = false;

        if (stage == TransformStage.LOCKING) {
            if (t % 5 == 0) {
                BioSpliceParticles.send(level, ParticleTypes.BUBBLE_POP, c.x, c.y + 0.5, c.z, 6, 0.45, 0.6, 0.45, 0.02);
            }
            MorphVisualEffects.emitChamberPressureEffects(level, session.chamber, c, lift, t, MorphVisualEffects.PressurePhase.PRESSURIZING, false);
            if (t >= 26 && t % 4 == 0) {
                MorphVisualEffects.emitConduitFluidParticles(level, session.chamber, c, lift, t, false);
            }
        } else if (stage == TransformStage.SCALE) {
            if (session.milestones.triggerOnce(SequenceMilestones.Milestone.SCALE_APPLIED)) {
                applyMobTargetPehkuiScale(level, subject, session, session.progress.estimatedScaleDurationTicks(cfg));
                scaleJustApplied = true;
            }
            MorphVisualEffects.emitChamberPressureEffects(level, session.chamber, c, lift, t, MorphVisualEffects.PressurePhase.HOLDING, false);
            if (t % 2 == 0) {
                MorphVisualEffects.emitConduitFluidParticles(level, session.chamber, c, lift, t, true);
                MorphVisualEffects.emitChamberMist(level, session.targetDna, c, lift);
            }
            if (t % 4 == 0) {
                BioSpliceParticles.send(level, ParticleTypes.ELECTRIC_SPARK, c.x, c.y + lift + 1.0, c.z, 8, 0.5, 0.8, 0.5, 0.03);
            }
        } else if (stage == TransformStage.LIMBS
                || stage == TransformStage.TORSO
                || stage == TransformStage.BODY_FEATURES
                || stage == TransformStage.HEAD
                || stage == TransformStage.HEAD_FEATURES) {
            if (prevStage == TransformStage.SCALE || prevStage == TransformStage.LOCKING) {
                if (session.milestones.triggerOnce(SequenceMilestones.Milestone.SCALE_APPLIED)) {
                    applyMobTargetPehkuiScale(level, subject, session, 20);
                }
            }
            if (stage == TransformStage.HEAD && session.milestones.triggerOnce(SequenceMilestones.Milestone.VOICE_PLAYED)) {
                voiceTriggerReady = true;
            }
            MorphVisualEffects.emitChamberPressureEffects(level, session.chamber, c, lift, t, MorphVisualEffects.PressurePhase.HOLDING, false);
            if (t % 2 == 0) {
                MorphVisualEffects.emitConduitFluidParticles(level, session.chamber, c, lift, t, true);
                MorphVisualEffects.emitChamberMist(level, session.targetDna, c, lift);
            }
            if (t % 3 == 0) {
                MorphVisualEffects.emitSpeciesSwirlParticles(level, session.targetDna, c, lift, t, 0);
            }
        } else if (stage == TransformStage.FINALIZE) {
            if (session.milestones.triggerOnce(SequenceMilestones.Milestone.SHAPE_SWAPPED)) {
                if (!session.progress.isTimedOut() && level.getRandom().nextDouble() < PurityMath.failChance(session.purity)) {
                    failMobRejection(level, subject, session);
                    return false;
                }
                if (MorphShapeApplier.createTransformedMob(level, subject, session, c, lift) instanceof MorphShapeApplier.CreatedEntity.Created(LivingEntity transformed)) {
                    if (session.subjectName instanceof SubjectName.Custom(String customName)) {
                        transformed.setCustomName(Component.literal(customName));
                    }
                    subject.discard();
                    level.addFreshEntity(transformed);
                    session.entityId = transformed.getUUID();
                    subject = transformed;
                } else {
                    MorphShapeApplier.resetPehkui(subject);
                }
                shapeJustSwapped = true;
                BioSpliceParticles.send(level, ParticleTypes.END_ROD, c.x, c.y + lift + 1.0, c.z, 24, 0.45, 0.55, 0.45, 0.08);
            }
            if (session.phase == MorphPhase.NEURAL_LOCK && t % 4 == 0) {
                MorphVisualEffects.emitConduitFluidParticles(level, session.chamber, c, lift, t, false);
            } else if (session.phase == MorphPhase.STABILIZING) {
                if (session.milestones.triggerOnce(SequenceMilestones.Milestone.STABILIZE_ENTERED)) {
                    subject.setNoGravity(false);
                    stabilizeJustEntered = true;
                    MorphVisualEffects.emitChamberPressureEffects(level, session.chamber, c, lift, t, MorphVisualEffects.PressurePhase.PURGING, true);
                } else {
                    MorphVisualEffects.emitChamberPressureEffects(level, session.chamber, c, lift, t, MorphVisualEffects.PressurePhase.PURGING, false);
                }
            }
            if (session.progress.isCompleted()) {
                completedNow = true;
            }
        }

        MorphVisualEffects.SpeciesVoice mobSpeciesVoice = MorphVisualEffects.speciesAmbientSound(session.targetDna.mobId().getPath());
        for (AcousticPlan.WorldCue cue : AcousticPlan.evaluateWorldTick(
                stage, prevStage, session.phase, t,
                scaleJustApplied, voiceTriggerReady, shapeJustSwapped, stabilizeJustEntered, completedNow
        )) {
            MorphVisualEffects.playWorldAcousticCue(level, session.podPos, cue, mobSpeciesVoice, SoundSource.NEUTRAL);
        }

        if (completedNow) {
            restoreMobControls(subject, session);
            openChamberDoors(level, session.chamber, true);
            updatePod(level, session.podPos, MorphPhase.IDLE, 0, 1000, true);
            MorphNetworkSync.syncMobIdle(level, session);
            return false;
        }

        if (t % 4 == 0 || t == 1 || stage != prevStage || session.phase != prevPhase) {
            String subjectLabel = session.subjectName instanceof SubjectName.Custom(String customName)
                    ? customName
                    : subject.getDisplayName().getString();
            float scaleRatio = computeMobTargetScaleRatio(level, subject, session);
            updatePodProgress(level, session.podPos, session.phase, session.progress, subjectLabel, scaleRatio);
            MorphNetworkSync.syncMob(level, subject, session);
        }
        return true;
    }

    private static float computeMobTargetScaleRatio(ServerLevel level, LivingEntity subject, MobMorphSession session) {
        if (MorphShapeApplier.createSampleEntity(level, session.targetDna) instanceof MorphShapeApplier.CreatedEntity.Created(LivingEntity sample)) {
            float targetH = Math.max(0.25f, sample.getBbHeight());
            float curH = Math.max(0.25f, subject.getBbHeight());
            return Math.max(0.28f, Math.min(6.0f, targetH / curH));
        }
        Identifier targetId = (session.targetDna.isBaby() && "frog".equals(session.targetDna.mobId().getPath()))
                ? Identifier.withDefaultNamespace("tadpole")
                : session.targetDna.mobId();
        Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(targetId);
        if (typeOpt.isPresent()) {
            float targetH = typeOpt.get().getDimensions().height() * (session.targetDna.isBaby() ? 0.5f : 1.0f);
            float curH = Math.max(0.25f, subject.getBbHeight());
            return Math.max(0.28f, Math.min(6.0f, targetH / curH));
        }
        return 1.0f;
    }

    private static void applyMobTargetPehkuiScale(ServerLevel level, LivingEntity subject, MobMorphSession session, int durationTicks) {
        float targetScale = computeMobTargetScaleRatio(level, subject, session);
        MorphShapeApplier.applyPehkuiScale(subject, targetScale, Math.max(10, durationTicks));
    }

    private static void failMobRejection(ServerLevel level, LivingEntity subject, MobMorphSession session) {
        restoreMobControls(subject, session);
        MorphShapeApplier.resetPehkui(subject);
        openChamberDoors(level, session.chamber, true);
        updatePod(level, session.podPos, MorphPhase.IDLE, 0, session.totalTicks, true);
        MorphNetworkSync.syncMobIdle(level, session);

        BioSpliceParticles.send(level, ParticleTypes.EXPLOSION, subject.getX(), subject.getY() + 1.0, subject.getZ(), 4, 0.3, 0.4, 0.3, 0.05);
        playWorldSound(level, session.podPos, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.0f, 0.8f);

        Optional<Holder.Reference<DamageType>> holder = level.registryAccess()
                .lookupOrThrow(Registries.DAMAGE_TYPE)
                .get(BioSpliceRegistries.DNA_REJECTION_DAMAGE);
        DamageSource src = holder.map(DamageSource::new).orElse(level.damageSources().magic());
        subject.hurtServer(level, src, Float.MAX_VALUE);
    }

    private static boolean tickSession(ServerPlayer player, MorphSession session) {
        ServerLevel level = (ServerLevel) player.level();
        if (session.phase == MorphPhase.MORPHED) {
            return tickMorphedState(level, player, session);
        }
        if (!(session.podBinding instanceof MorphSession.PodBinding.Bound(var podPos, var chamber))) {
            return false;
        }
        if (session.abortTicksRemaining > 0) {
            MorphVisualEffects.emitEmergencyAbortFx(level, chamber.center(), session.abortTicksRemaining);
            session.abortTicksRemaining--;
            if (session.abortTicksRemaining <= 0) {
                rollbackPlayerSession(player, session, MorphTransactionCoordinator.RollbackTrigger.POD_ABORT);
                Vec3 look = player.getLookAngle();
                Vec3 back = new Vec3(-look.x, 0.22, -look.z);
                if (back.horizontalDistanceSqr() > 1e-4) {
                    player.setDeltaMovement(back.normalize().scale(PodTransformationFxPlan.ABORT_EJECT_SPEED));
                }
                player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, PodTransformationFxPlan.ABORT_NAUSEA_TICKS, 0, false, false, true));
                return false;
            }
            return true;
        }
        if (session.avatarState instanceof MorphSession.AvatarSessionState.AwaitingProbe probe) {
            Vec3 c = session.podBinding.centerOr(player.position());
            player.setNoGravity(true);
            player.teleportTo(c.x, c.y + 0.05, c.z);
            player.setDeltaMovement(Vec3.ZERO);
            MorphSession.AvatarSessionState.AwaitingProbe next = probe.decremented();
            session.avatarState = next;
            if (next.remainingTicks() <= 0) {
                rollbackPlayerSession(player, session, MorphTransactionCoordinator.RollbackTrigger.TIMEOUT);
                player.sendOverlayMessage(Component.literal("Avatar probe timed out").withStyle(ChatFormatting.RED));
                return false;
            }
            return true;
        }
        if (!(level.getBlockEntity(podPos) instanceof TransformationPodBlockEntity)) {
            session.abortTicksRemaining = PodTransformationFxPlan.ABORT_DURATION_TICKS;
            session.phase = MorphPhase.FAILED;
            MorphNetworkSync.sync(player, session);
            return true;
        }

        dev.biosplice.config.BioSpliceConfig cfg = dev.biosplice.config.BioSpliceConfig.get();
        TransformStage prevStage = session.progress.stage();
        MorphPhase prevPhase = session.phase;
        session.progress.tick(cfg);
        session.elapsedTicks = session.progress.elapsedTicks();
        session.phase = session.progress.toMorphPhase();
        TransformStage stage = session.progress.stage();
        int t = session.elapsedTicks;
        Vec3 c = chamber.center();
        boolean preRelease = session.phase != MorphPhase.STABILIZING;
        PodTransformationFxPlan.ZeroGSuspensionSample zeroG = PodTransformationFxPlan.evaluateZeroGSuspension(
                session.phase,
                stage,
                session.progress.scaleProgress(),
                session.progress.limbsProgress(),
                session.progress.torsoProgress(),
                session.progress.headProgress(),
                session.targetDna.mobId().getPath(),
                t
        );
        double lift = zeroG.totalOffsetBlocks();
        MorphVisualEffects.emitPodAtmosphereFx(
                level,
                chamber,
                session.targetDna,
                session.phase,
                session.progress.limbsProgress(),
                session.progress.torsoProgress(),
                session.progress.headProgress(),
                session.prevHeadProgress,
                session.progress.overallProgress(),
                c,
                lift,
                t
        );
        session.prevHeadProgress = session.progress.headProgress();

        if (!session.progress.isCompleted()) {
            player.setNoGravity(preRelease || lift > 0.01);
            player.teleportTo(c.x, c.y + lift, c.z);
            player.setDeltaMovement(Vec3.ZERO);
            if (t % 4 == 0) {
                ejectIntruders(level, chamber, player.getUUID());
            }
        } else {
            player.setNoGravity(false);
        }

        boolean scaleJustApplied = false;
        boolean voiceTriggerReady = false;
        boolean shapeJustSwapped = false;
        boolean stabilizeJustEntered = false;
        boolean completedNow = false;

        if (stage == TransformStage.LOCKING) {
            if (t % 10 == 1) {
                player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 25, 6, false, false, false));
                player.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, 25, 4, false, false, false));
            }
            if (t % 5 == 0) {
                BioSpliceParticles.send(level, ParticleTypes.BUBBLE_POP, c.x, c.y + 0.5, c.z, 6, 0.45, 0.6, 0.45, 0.02);
            }
            MorphVisualEffects.emitChamberPressureEffects(level, chamber, c, lift, t, MorphVisualEffects.PressurePhase.PRESSURIZING, false);
            if (t >= 26 && t % 4 == 0) {
                MorphVisualEffects.emitConduitFluidParticles(level, chamber, c, lift, t, false);
            }
        } else if (stage == TransformStage.SCALE) {
            if (session.milestones.triggerOnce(SequenceMilestones.Milestone.SCALE_APPLIED)) {
                applyTargetPehkuiScale(level, player, session, session.progress.estimatedScaleDurationTicks(cfg));
                scaleJustApplied = true;
            }
            MorphVisualEffects.emitChamberPressureEffects(level, chamber, c, lift, t, MorphVisualEffects.PressurePhase.HOLDING, false);
            if (t % 2 == 0) {
                MorphVisualEffects.emitConduitFluidParticles(level, chamber, c, lift, t, true);
                MorphVisualEffects.emitChamberMist(level, session.targetDna, c, lift);
            }
            if (t % 4 == 0) {
                BioSpliceParticles.send(level, ParticleTypes.ELECTRIC_SPARK, c.x, c.y + lift + 1.0, c.z, 8, 0.5, 0.8, 0.5, 0.03);
            }
        } else if (stage == TransformStage.LIMBS
                || stage == TransformStage.TORSO
                || stage == TransformStage.BODY_FEATURES
                || stage == TransformStage.HEAD
                || stage == TransformStage.HEAD_FEATURES) {
            if (prevStage == TransformStage.SCALE || prevStage == TransformStage.LOCKING) {
                if (session.milestones.triggerOnce(SequenceMilestones.Milestone.SCALE_APPLIED)) {
                    applyTargetPehkuiScale(level, player, session, 20);
                }
                player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 120, 0, false, false, false));
            }
            if (stage == TransformStage.HEAD && session.milestones.triggerOnce(SequenceMilestones.Milestone.VOICE_PLAYED)) {
                voiceTriggerReady = true;
            }
            MorphVisualEffects.emitChamberPressureEffects(level, chamber, c, lift, t, MorphVisualEffects.PressurePhase.HOLDING, false);
            if (t % 2 == 0) {
                MorphVisualEffects.emitConduitFluidParticles(level, chamber, c, lift, t, true);
                MorphVisualEffects.emitChamberMist(level, session.targetDna, c, lift);
            }
            if (t % 3 == 0) {
                MorphVisualEffects.emitSpeciesSwirlParticles(level, session.targetDna, c, lift, t, 0);
            }
            if (t % 45 == 0) {
                player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 30, 0, false, false, false));
            }
        } else if (stage == TransformStage.FINALIZE) {
            if (session.milestones.triggerOnce(SequenceMilestones.Milestone.SHAPE_SWAPPED)) {
                if (!session.progress.isTimedOut() && level.getRandom().nextDouble() < PurityMath.failChance(session.purity)) {
                    failRejection(level, player, session);
                    return false;
                }
                MorphShapeApplier.resetPehkui(player);
                MorphShapeApplier.applyWoodwalkersShape(level, player, session, session.targetDna.isBaby());
                if (!session.targetDna.isCustomAvatar() && session.sourceDna.isCustomAvatar()) {
                    MorphNetworkSync.syncAvatarIdle(player);
                }
                if (session.targetDna.isHuman() && session.targetDna.hasCustomSkinUrl()) {
                    PlayerDisguiseManager.applyFromTransformation(player, session.targetDna);
                } else {
                    PlayerDisguiseManager.clearFromTransformation(player);
                }
                player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 0, false, false, false));
                shapeJustSwapped = true;
                BioSpliceParticles.send(level, ParticleTypes.END_ROD, c.x, c.y + lift + 1.0, c.z, 24, 0.45, 0.55, 0.45, 0.08);
            }
            if (session.phase == MorphPhase.NEURAL_LOCK && t % 4 == 0) {
                MorphVisualEffects.emitConduitFluidParticles(level, chamber, c, lift, t, false);
            } else if (session.phase == MorphPhase.STABILIZING) {
                if (session.eggStageHandoff) {
                    java.util.Optional<dev.biosplice.domain.containment.IncubationSpecies> eggSpeciesOpt =
                            dev.biosplice.domain.containment.IncubationSpecies.forMobId(session.targetDna.mobId().toString());
                    if (eggSpeciesOpt.isPresent()) {
                        session.eggStageHandoff = false;
                        session.phase = MorphPhase.MORPHED;
                        session.morphedTicks = 0;
                        session.stability = UnitInterval.ONE;
                        session.progress.completeImmediately();
                        MorphVisualEffects.emitChamberPressureEffects(level, chamber, c, lift, t, MorphVisualEffects.PressurePhase.PURGING, true);
                        updatePod(level, podPos, MorphPhase.IDLE, 0, 1000, true);
                        net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(session.targetDna.mobId())
                                .ifPresent(entityType -> player.awardStat(
                                        dev.biosplice.registry.BioSpliceRegistries.ENTITY_TRANSFORMED.get(entityType)
                                ));
                        recordCobblemonDna(player.getUUID(), session.targetDna);
                        saveMorphedState(level.getServer(), player.getUUID(), session);
                        MorphNetworkSync.sync(player, session);
                        MorphDisplayNameResolver.refreshTabListName(player);
                        handoffChamberToEggIncubation(level, player, podPos, chamber, eggSpeciesOpt.get());
                        return true;
                    }
                }
                if (session.milestones.triggerOnce(SequenceMilestones.Milestone.STABILIZE_ENTERED)) {
                    player.setNoGravity(false);
                    stabilizeJustEntered = true;
                    MorphVisualEffects.emitChamberPressureEffects(level, chamber, c, lift, t, MorphVisualEffects.PressurePhase.PURGING, true);
                } else {
                    MorphVisualEffects.emitChamberPressureEffects(level, chamber, c, lift, t, MorphVisualEffects.PressurePhase.PURGING, false);
                }
            }
            if (session.progress.isCompleted()) {
                completedNow = true;
            }
        }

        MorphVisualEffects.SpeciesVoice playerSpeciesVoice = MorphVisualEffects.speciesAmbientSound(session.targetDna.mobId().getPath());
        for (AcousticPlan.WorldCue cue : AcousticPlan.evaluateWorldTick(
                stage, prevStage, session.phase, t,
                scaleJustApplied, voiceTriggerReady, shapeJustSwapped, stabilizeJustEntered, completedNow
        )) {
            MorphVisualEffects.playWorldAcousticCue(level, podPos, cue, playerSpeciesVoice, SoundSource.PLAYERS);
        }

        if (completedNow) {
            openChamberDoors(level, chamber, true);
            updatePod(level, podPos, MorphPhase.IDLE, 0, 1000, true);
            if (session.targetDna.isCustomAvatar()) {
                ChimeraAttachments.clear(player);
                if (session.avatarState instanceof MorphSession.AvatarSessionState.Active active) {
                    if (COORDINATORS.get(player.getUUID()) instanceof MorphTransactionCoordinator coordinator) {
                        coordinator.commit(active.transactionId());
                    }
                }
                session.phase = MorphPhase.MORPHED;
                session.morphedTicks = 0;
                session.stability = UnitInterval.ONE;
                saveMorphedState(level.getServer(), player.getUUID(), session);
                MorphNetworkSync.sync(player, session);
                MorphDisplayNameResolver.refreshTabListName(player);
                return true;
            }
            if (session.targetDna.isHuman()) {
                ChimeraAttachments.clear(player);
                String targetUuid = session.targetDna.variant();
                if (!session.targetDna.hasCustomSkinUrl() && !session.targetDna.isBaby() && (targetUuid.isEmpty() || targetUuid.equals(player.getStringUUID()))) {
                    PlayerDisguiseManager.clearFromTransformation(player);
                    clearSavedState(level.getServer(), player.getUUID());
                    MorphNetworkSync.syncIdle(player);
                    return false;
                }
                if (session.targetDna.hasCustomSkinUrl()) {
                    PlayerDisguiseManager.applyFromTransformation(player, session.targetDna);
                }
                session.phase = MorphPhase.MORPHED;
                session.morphedTicks = 0;
                session.stability = UnitInterval.ONE;
                saveMorphedState(level.getServer(), player.getUUID(), session);
                MorphNetworkSync.sync(player, session);
                MorphDisplayNameResolver.refreshTabListName(player);
                return true;
            }
            session.phase = MorphPhase.MORPHED;
            session.morphedTicks = 0;
            session.stability = UnitInterval.ONE;
            net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(session.targetDna.mobId())
                    .ifPresent(entityType -> player.awardStat(
                            dev.biosplice.registry.BioSpliceRegistries.ENTITY_TRANSFORMED.get(entityType)
                    ));
            recordCobblemonDna(player.getUUID(), session.targetDna);
            saveMorphedState(level.getServer(), player.getUUID(), session);
            MorphNetworkSync.sync(player, session);
            MorphDisplayNameResolver.refreshTabListName(player);
            return true;
        }

        if (t % 4 == 0 || t == 1 || stage != prevStage || session.phase != prevPhase) {
            String subjectLabel = session.subjectName instanceof SubjectName.Custom(String customName)
                    ? customName
                    : player.getName().getString();
            float scaleRatio = computePlayerTargetScaleRatio(level, player, session);
            updatePodProgress(level, podPos, session.phase, session.progress, subjectLabel, scaleRatio);
            MorphNetworkSync.sync(player, session);
        }
        return true;
    }

    private static float computePlayerTargetScaleRatio(ServerLevel level, ServerPlayer player, MorphSession session) {
        MorphShapeApplier.CreatedEntity sampleResult = MorphShapeApplier.createSampleEntity(level, session.targetDna);
        float curH = PlayerShape.getCurrentShape(player) instanceof LivingEntity currentShape
                ? Math.max(0.25f, currentShape.getBbHeight())
                : Math.max(0.25f, player.getBbHeight());
        float targetH;
        if (session.targetDna.isCustomAvatar()) {
            float requested = session.targetDna.avatarTarget()
                    .map(t -> t.requestedScale().value())
                    .orElse(1.0f);
            targetH = 1.8f * requested * (session.targetDna.isBaby() ? 0.52f : 1.0f);
        } else if (session.targetDna.isHuman()) {
            targetH = session.targetDna.isBaby() ? (1.8f * 0.52f) : 1.8f;
        } else if (sampleResult instanceof MorphShapeApplier.CreatedEntity.Created(LivingEntity sample)) {
            targetH = Math.max(0.25f, sample.getBbHeight());
            if (session.targetDna.isBaby() && !(sample instanceof AgeableMob)) {
                targetH *= 0.58f;
            }
        } else {
            float rel = MobCompatRegistry.resolveTargetScale(session.targetDna.mobId());
            targetH = 1.8f * rel * (session.targetDna.isBaby() ? 0.58f : 1.0f);
        }
        return Math.max(0.28f, Math.min(6.0f, targetH / curH));
    }

    private static void applyTargetPehkuiScale(ServerLevel level, ServerPlayer player, MorphSession session, int durationTicks) {
        float targetScale = computePlayerTargetScaleRatio(level, player, session);
        MorphShapeApplier.applyPehkuiScale(player, targetScale, Math.max(10, durationTicks));
    }

    private static boolean tickMorphedState(ServerLevel level, ServerPlayer player, MorphSession session) {
        if (!player.isAlive()) {
            return true;
        }
        if (session.pendingShapeRestore) {
            if (player.tickCount < 2) {
                return true;
            }
            session.pendingShapeRestore = false;
            MorphShapeApplier.applyWoodwalkersShape(level, player, session, session.isCurrentlyBaby);
            if (session.targetDna.isHuman() && session.targetDna.hasCustomSkinUrl()) {
                PlayerDisguiseManager.applyFromTransformation(player, session.targetDna);
            } else {
                PlayerDisguiseManager.clearFromTransformation(player);
            }
            MorphNetworkSync.sync(player, session);
        }
        session.morphedTicks++;

        if (session.morphedTicks == 35 && !session.targetDna.isHuman() && !session.targetDna.isCustomAvatar()) {
            if (MorphVisualEffects.speciesAmbientSound(session.targetDna.mobId().getPath()) instanceof MorphVisualEffects.SpeciesVoice.Clip(SoundEvent voice)) {
                playWorldSound(level, player.blockPosition(), voice, SoundSource.PLAYERS, 0.85f, session.isCurrentlyBaby ? 1.35f : 1.0f);
            }
        }

        if (session.isCurrentlyBaby && !session.targetDna.isBabyLocked() && session.morphedTicks >= BABY_GROWTH_TICKS) {
            session.isCurrentlyBaby = false;
            MorphShapeApplier.applyWoodwalkersShape(level, player, session, false);
            playWorldSound(level, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.3f);
            BioSpliceParticles.send(level, ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 0.8, player.getZ(), 16, 0.4, 0.4, 0.4, 0.05);
            if (session.targetDna.isHuman()) {
                String targetUuid = session.targetDna.variant();
                if (!session.targetDna.hasCustomSkinUrl() && (targetUuid.isEmpty() || targetUuid.equals(player.getStringUUID()))) {
                    clearSavedState(level.getServer(), player.getUUID());
                    MorphNetworkSync.syncIdle(player);
                    return false;
                }
            }
            saveMorphedState(level.getServer(), player.getUUID(), session);
        }

        if (session.imperfect && session.morphedTicks % 240 == 0) {
            if (level.getRandom().nextFloat() < 0.25f) {
                player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 60, 0, false, false, false));
                BioSpliceParticles.send(level, ParticleTypes.PORTAL, player.getX(), player.getY() + 0.8, player.getZ(), 12, 0.3, 0.4, 0.3, 0.05);
            }
        }
        if ("copper_golem".equals(session.targetDna.mobId().getPath())) {
            CopperGolemMorphHandler.tickOxidation(level, player, session);
        }
        if ("armor_stand".equals(session.targetDna.mobId().getPath())) {
            ArmorStandMorphHandler.tickArmorStand(level, player, session);
        }
        if (session.morphedTicks % 40 == 0 || (player.tickCount <= 25 && player.tickCount % 5 == 0)) {
            MorphNetworkSync.sync(player, session);
        }
        return true;
    }

    private static void failRejection(ServerLevel level, ServerPlayer player, MorphSession session) {
        session.phase = MorphPhase.FAILED;
        player.setNoGravity(false);
        MorphShapeApplier.resetPehkui(player);
        clearShapeInternal(player);
        MorphInteractionManager.onPlayerUnmorphed(player);
        if (session.podBinding instanceof MorphSession.PodBinding.Bound(var podPos, var chamber)) {
            openChamberDoors(level, chamber, true);
            updatePod(level, podPos, MorphPhase.IDLE, 0, session.totalTicks, true);
            playWorldSound(level, podPos, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.0f, 0.8f);
        }
        MorphNetworkSync.sync(player, session);

        BioSpliceParticles.send(level, ParticleTypes.EXPLOSION, player.getX(), player.getY() + 1.0, player.getZ(), 4, 0.3, 0.4, 0.3, 0.05);

        Optional<Holder.Reference<DamageType>> holder = level.registryAccess()
                .lookupOrThrow(Registries.DAMAGE_TYPE)
                .get(BioSpliceRegistries.DNA_REJECTION_DAMAGE);
        DamageSource src = holder.map(DamageSource::new).orElse(level.damageSources().magic());
        player.hurtServer(level, src, Float.MAX_VALUE);
        MorphNetworkSync.syncIdle(player);
    }

    private static void updatePod(Level level, BlockPos pos, MorphPhase phase, int ticks, int totalTicks, boolean consume) {
        if (level.getBlockEntity(pos) instanceof TransformationPodBlockEntity pod) {
            if (consume) {
                pod.consumeVialsAndReset();
            } else {
                pod.updateRuntimeState(phase, ticks, totalTicks);
            }
        }
    }

    private static void updatePodProgress(
            Level level,
            BlockPos pos,
            MorphPhase phase,
            TransformProgressEngine progress,
            String subjectName,
            float targetScaleRatio
    ) {
        if (level.getBlockEntity(pos) instanceof TransformationPodBlockEntity pod) {
            int scaledProgress = Math.round(progress.overallProgress() * 1000.0f);
            pod.updateRuntimeState(
                    phase,
                    progress.stage(),
                    progress.scaleProgress(),
                    progress.limbsProgress(),
                    progress.torsoProgress(),
                    progress.headProgress(),
                    progress.overallProgress(),
                    scaledProgress,
                    1000,
                    subjectName,
                    targetScaleRatio
            );
        }
    }

    static void saveMorphedState(MinecraftServer server, UUID playerId, MorphSession session) {
        if (session.phase != MorphPhase.MORPHED) {
            return;
        }
        MorphPersistenceData.get(server).setMorph(playerId, new MorphPersistenceData.SavedMorph(
                session.targetDna,
                session.purity.value(),
                session.isCurrentlyBaby,
                session.morphedTicks,
                session.copperOxidation.weatherState().getSerializedName(),
                session.copperOxidation.isWaxed(),
                session.copperOxidation.toLegacyNextTick(),
                session.subjectName
        ));
    }

    private static void handoffChamberToEggIncubation(
            ServerLevel sl,
            ServerPlayer subject,
            BlockPos controllerPos,
            TransformationPodBlockEntity.ChamberLayout chamber,
            dev.biosplice.domain.containment.IncubationSpecies species
    ) {
        java.util.List<BlockPos> airlocks = new java.util.ArrayList<>();
        java.util.List<BlockPos> conduits = new java.util.ArrayList<>();
        java.util.List<BlockPos> arms = new java.util.ArrayList<>();
        @Nullable BlockPos helmetPos = null;
        for (BlockPos sp : chamber.structureBlocks()) {
            net.minecraft.world.level.block.Block sb = sl.getBlockState(sp).getBlock();
            if (sb instanceof dev.biosplice.block.AirlockDoorBlock) {
                airlocks.add(sp.immutable());
            } else if (sb instanceof dev.biosplice.block.StasisHelmetRigBlock && helmetPos == null) {
                helmetPos = sp.immutable();
            } else if (sb instanceof dev.biosplice.block.RestraintArmBlock || sb instanceof dev.biosplice.block.BioEmitterArmBlock) {
                arms.add(sp.immutable());
            }
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                BlockPos adj = sp.relative(d);
                if (sl.getBlockState(adj).getBlock() instanceof dev.biosplice.block.BioPipeBlock && !conduits.contains(adj)) {
                    conduits.add(adj.immutable());
                }
            }
        }
        net.minecraft.world.phys.AABB bounds = chamber.interiorBounds();
        int floorY = (int) Math.floor(bounds.minY);
        BlockPos subjectPos = helmetPos != null
                && helmetPos.getX() >= Math.floor(bounds.minX) && helmetPos.getX() < Math.ceil(bounds.maxX)
                && helmetPos.getZ() >= Math.floor(bounds.minZ) && helmetPos.getZ() < Math.ceil(bounds.maxZ)
                ? new BlockPos(helmetPos.getX(), floorY, helmetPos.getZ())
                : BlockPos.containing(bounds.getCenter().x, bounds.minY, bounds.getCenter().z);
        BlockPos eggPos = subjectPos;
        int[][] offsets = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, 1}, {1, -1}, {-1, -1}};
        for (int[] off : offsets) {
            BlockPos cand = subjectPos.offset(off[0], 0, off[1]);
            if (cand.getX() >= Math.floor(bounds.minX) && cand.getX() < Math.ceil(bounds.maxX)
                    && cand.getZ() >= Math.floor(bounds.minZ) && cand.getZ() < Math.ceil(bounds.maxZ)
                    && sl.getBlockState(cand).canBeReplaced()
                    && !sl.getBlockState(cand.below()).isAir()) {
                eggPos = cand.immutable();
                break;
            }
        }
        @Nullable BlockPos bestArm = null;
        double bestArmDist = Double.MAX_VALUE;
        for (BlockPos arm : arms) {
            double d = arm.distSqr(eggPos);
            if (d < bestArmDist) {
                bestArmDist = d;
                bestArm = arm;
            }
        }
        EggIncubationHandler.startChamberEggSequence(
                subject,
                species,
                controllerPos,
                airlocks,
                conduits,
                subjectPos,
                eggPos,
                helmetPos,
                bestArm
        );
    }

    private static void playWorldSound(ServerLevel level, BlockPos pos, net.minecraft.sounds.SoundEvent sound, SoundSource source, float volume, float pitch) {
        WorldAudio.play(level, pos, sound, source, volume, pitch);
    }

    private static void triggerPodExplosion(ServerLevel level, Vec3 c) {
        level.explode(null, c.x, c.y + 1.0, c.z, 3.0f, Level.ExplosionInteraction.NONE);
    }

    private static DamageSource genericExplosionDamage(ServerLevel level) {
        return level.damageSources().explosion(null, null);
    }

    private static void clearShapeInternal(ServerPlayer player) {
        updateShapeInternal(player, ShapeUpdate.ClearToHuman.INSTANCE);
    }

    private static void clearSavedState(MinecraftServer server, UUID playerId) {
        MorphPersistenceData.get(server).clearMorph(playerId);
    }
}

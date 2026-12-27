package dev.biosplice.morph;

import dev.biosplice.block.AirlockDoorBlock;
import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.domain.containment.BlockPosKey;
import dev.biosplice.domain.containment.BoundForm;
import dev.biosplice.domain.containment.ContainmentExitReason;
import dev.biosplice.domain.containment.ContainmentLedger;
import dev.biosplice.domain.containment.ContainmentState;
import dev.biosplice.domain.containment.EggBreakOutcome;
import dev.biosplice.domain.containment.EggCrackRules;
import dev.biosplice.domain.containment.IncubationRules;
import dev.biosplice.domain.containment.IncubationSpecies;
import dev.biosplice.domain.containment.ItemizedCarrier;
import dev.biosplice.domain.eggchamber.AbortReason;
import dev.biosplice.domain.eggchamber.BlockCoord;
import dev.biosplice.domain.eggchamber.ChamberAnchor;
import dev.biosplice.domain.eggchamber.ChamberContext;
import dev.biosplice.domain.eggchamber.DurationTicks;
import dev.biosplice.domain.eggchamber.ChamberEffect;
import dev.biosplice.domain.eggchamber.ChamberParticleKind;
import dev.biosplice.domain.eggchamber.ChamberSoundId;
import dev.biosplice.domain.eggchamber.MobMorphProfile;
import dev.biosplice.domain.eggchamber.MobMorphProfileRegistry;
import dev.biosplice.domain.eggchamber.PodRigMount;
import dev.biosplice.domain.eggchamber.StepOutcome;
import dev.biosplice.domain.eggchamber.TargetMobId;
import dev.biosplice.domain.eggchamber.TransformationEngine;
import dev.biosplice.domain.eggchamber.TransformationState;
import dev.biosplice.network.EggStageSyncPayload;
import dev.biosplice.registry.BioSpliceRegistries;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class EggIncubationHandler {
    public static final int SEALING_TICKS = 30;
    public static final int LIQUEFYING_TICKS = 95;
    public static final int SIPHONING_TICKS = 50;
    public static final int MATERIALIZING_TICKS = 45;
    public static final int HATCHING_TICKS = 60;

    public sealed interface StartResult permits StartResult.Started, StartResult.Rejected {
        record Started(IncubationSpecies species, BlockPos pos) implements StartResult {}
        record Rejected(String reason) implements StartResult {}
    }

    public record IncubationSnapshot(
            String phaseName,
            IncubationSpecies species,
            int percent,
            String playerName,
            boolean waterlogged,
            boolean onMoss,
            int heatPercent
    ) {}

    private enum SequencePhase {
        SEALING,
        LIQUEFYING,
        SIPHONING,
        MATERIALIZING,
        INCUBATING,
        ITEMIZED,
        HATCHING,
        CHAMBER_ENGINE
    }

    private record ActiveIncubation(
            ResourceKey<Level> dimension,
            BlockPos pos,
            BlockPos subjectPos,
            @Nullable BlockPos helmetPos,
            @Nullable BlockPos armPos,
            @Nullable BlockPos controllerPos,
            List<BlockPos> airlockDoors,
            List<BlockPos> conduitBlocks,
            Block expectedBlock,
            BoundForm.IncubatingEgg egg,
            EggCrackRules.ExertionState exertion,
            SequencePhase phase,
            int phaseTicks,
            String playerName,
            @Nullable UUID carrierPlayerId,
            TransformationState chamberState
    ) {}

    private static final Map<UUID, ActiveIncubation> ACTIVE = new HashMap<>();
    private static final Map<UUID, Integer> EXERTION_PULSES = new HashMap<>();

    private EggIncubationHandler() {}

    public static void init() {
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            ACTIVE.clear();
            EXERTION_PULSES.clear();
        });

        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
            if (!(level instanceof ServerLevel serverLevel)) return true;
            return handleBeforeBlockBreak(serverLevel, player instanceof ServerPlayer sp ? sp : null, pos);
        });

        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
            if (!(level instanceof ServerLevel serverLevel)) return;
            handleLethalBlockRemoved(serverLevel, pos, EggBreakOutcome.BreakCause.PLAYER_NO_SILK);
        });

        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (world.isClientSide() || !(world instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.PASS;
            }
            ItemStack held = serverPlayer.getItemInHand(hand);
            IncubatingEggComponent comp = held.get(BioSpliceRegistries.INCUBATING_EGG_COMPONENT);
            if (!(comp instanceof IncubatingEggComponent eggComp)) {
                return InteractionResult.PASS;
            }
            BlockPos placePos = hitResult.getBlockPos().relative(hitResult.getDirection());
            if (!serverLevel.getBlockState(placePos).canBeReplaced()) {
                return InteractionResult.FAIL;
            }
            if (tryReplaceItemizedEgg(serverLevel, serverPlayer, held, placePos, eggComp)) {
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayer player = handler.getPlayer();
            if (ACTIVE.remove(player.getUUID()) instanceof ActiveIncubation active) {
                ServerLevel level = server.getLevel(active.dimension());
                if (active.phase() == SequencePhase.CHAMBER_ENGINE && !(active.chamberState() instanceof TransformationState.Idle)) {
                    StepOutcome aborted = TransformationEngine.abort(active.chamberState(), AbortReason.PLAYER_DISCONNECTED);
                    if (level != null) {
                        executeEffects(level, player, active, aborted.effects());
                    }
                    releaseLedger(player.getUUID(), ContainmentExitReason.DISCONNECT_EJECT);
                    restorePlayerBody(player);
                    return;
                }
                if (level != null) {
                    if (active.phase() != SequencePhase.ITEMIZED && level.getBlockState(active.pos()).is(active.expectedBlock())) {
                        level.removeBlock(active.pos(), false);
                    }
                    releaseChamberAirlocks(level, active.airlockDoors());
                    notifyPodReset(level, active.controllerPos());
                }
                releaseLedger(player.getUUID(), ContainmentExitReason.DISCONNECT_EJECT);
                restorePlayerBody(player);
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(EggIncubationHandler::onServerTick);
    }

    public static void onPodRemoved(ServerLevel level, BlockPos controllerPos) {
        Iterator<Map.Entry<UUID, ActiveIncubation>> iter = ACTIVE.entrySet().iterator();
        while (iter.hasNext()) {
            Map.Entry<UUID, ActiveIncubation> entry = iter.next();
            ActiveIncubation active = entry.getValue();
            if (!active.dimension().equals(level.dimension())) continue;
            if (!(active.controllerPos() instanceof BlockPos cp) || !controllerPos.equals(cp)) continue;
            iter.remove();
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(entry.getKey());
            if (active.phase() == SequencePhase.CHAMBER_ENGINE && !(active.chamberState() instanceof TransformationState.Idle)) {
                StepOutcome aborted = TransformationEngine.abort(active.chamberState(), AbortReason.MULTIBLOCK_BROKEN);
                executeEffects(level, player, active, aborted.effects());
                if (player != null) {
                    restorePlayerBody(player);
                }
            } else {
                if (active.phase() != SequencePhase.ITEMIZED && level.getBlockState(active.pos()).is(active.expectedBlock())) {
                    level.removeBlock(active.pos(), false);
                }
                releaseChamberAirlocks(level, active.airlockDoors());
                if (player != null) {
                    restorePlayerBody(player);
                }
            }
            releaseLedger(entry.getKey(), ContainmentExitReason.BLOCK_BROKEN);
        }
    }

    public static boolean isBoundEggAt(ServerLevel level, BlockPos pos) {
        for (ActiveIncubation active : ACTIVE.values()) {
            if (active.dimension().equals(level.dimension())
                    && active.pos().equals(pos)
                    && (active.phase() == SequencePhase.INCUBATING
                            || active.phase() == SequencePhase.HATCHING
                            || active.chamberState() instanceof TransformationState.IncubationDelay
                            || active.chamberState() instanceof TransformationState.HatchComplete)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isIncubating(UUID playerId) {
        return ACTIVE.containsKey(playerId);
    }

    public static String statusSummary(ServerPlayer player) {
        ActiveIncubation active = ACTIVE.get(player.getUUID());
        if (active == null) {
            return "Not incubating";
        }
        if (active.phase() == SequencePhase.CHAMBER_ENGINE) {
            TransformationState s = active.chamberState();
            int pct = Math.round(s.stateDuration().fraction(s.stateTicks()).value() * 100.0f);
            return active.egg().species().name() + " | state=" + chamberPhaseLabel(s) + " | progress=" + pct + "%";
        }
        return active.egg().species().name() + " | phase=" + active.phase().name()
                + " | progress=" + active.egg().progressPercent() + "%"
                + " | stage=" + active.egg().crackStage() + "/" + active.egg().species().maxCrackStage()
                + " | strain=" + active.exertion().heat() + "%";
    }

    public static boolean forceHatch(ServerPlayer player) {
        ActiveIncubation active = ACTIVE.remove(player.getUUID());
        if (active == null) {
            return false;
        }
        if (player.level() instanceof ServerLevel level) {
            finishHatch(level, player, active);
            return true;
        }
        return false;
    }

    public static boolean cancelIncubation(ServerPlayer player) {
        ActiveIncubation active = ACTIVE.remove(player.getUUID());
        if (active == null) {
            return false;
        }
        if (player.level() instanceof ServerLevel level) {
            if (active.phase() == SequencePhase.CHAMBER_ENGINE && !(active.chamberState() instanceof TransformationState.Idle)) {
                StepOutcome aborted = TransformationEngine.abort(active.chamberState(), AbortReason.MANUAL_CANCEL);
                executeEffects(level, player, active, aborted.effects());
                releaseLedger(player.getUUID(), ContainmentExitReason.ADMIN_RESET);
                restorePlayerBody(player);
                return true;
            }
            if (active.phase() != SequencePhase.ITEMIZED && level.getBlockState(active.pos()).is(active.expectedBlock())) {
                level.removeBlock(active.pos(), false);
            }
            releaseChamberAirlocks(level, active.airlockDoors());
            notifyPodReset(level, active.controllerPos());
        }
        releaseLedger(player.getUUID(), ContainmentExitReason.ADMIN_RESET);
        restorePlayerBody(player);
        return true;
    }

    public static boolean isPodRunningEggSequence(ResourceKey<Level> dimension, BlockPos controllerPos) {
        for (ActiveIncubation active : ACTIVE.values()) {
            if (active.dimension().equals(dimension)
                    && active.controllerPos() instanceof BlockPos cp
                    && controllerPos.equals(cp)
                    && active.phase() != SequencePhase.ITEMIZED) {
                return true;
            }
        }
        return false;
    }

    public static Optional<IncubationSnapshot> activeSnapshotForPod(ResourceKey<Level> dimension, BlockPos controllerPos) {
        for (ActiveIncubation active : ACTIVE.values()) {
            if (active.dimension().equals(dimension)
                    && active.controllerPos() instanceof BlockPos cp
                    && controllerPos.equals(cp)) {
                return Optional.of(toSnapshot(active));
            }
        }
        return Optional.empty();
    }

    public static Optional<IncubationSnapshot> activeSnapshotAt(ResourceKey<Level> dimension, BlockPos pos) {
        for (ActiveIncubation active : ACTIVE.values()) {
            boolean matchesController = active.controllerPos() instanceof BlockPos cp && pos.equals(cp);
            if (active.dimension().equals(dimension)
                    && (active.pos().equals(pos) || matchesController)) {
                return Optional.of(toSnapshot(active));
            }
        }
        return Optional.empty();
    }

    private static IncubationSnapshot toSnapshot(ActiveIncubation active) {
        if (active.phase() == SequencePhase.CHAMBER_ENGINE) {
            TransformationState s = active.chamberState();
            int pct = Math.round(s.stateDuration().fraction(s.stateTicks()).value() * 100.0f);
            return new IncubationSnapshot(
                    chamberPhaseLabel(s),
                    active.egg().species(),
                    Math.min(100, Math.max(0, pct)),
                    active.playerName(),
                    active.egg().waterlogged(),
                    active.egg().onMoss(),
                    active.exertion().heat()
            );
        }
        int pct = switch (active.phase()) {
            case SEALING -> Math.round((active.phaseTicks() / (float) SEALING_TICKS) * 100.0f);
            case LIQUEFYING -> Math.round((active.phaseTicks() / (float) LIQUEFYING_TICKS) * 100.0f);
            case SIPHONING -> Math.round((active.phaseTicks() / (float) SIPHONING_TICKS) * 100.0f);
            case MATERIALIZING -> Math.round((active.phaseTicks() / (float) MATERIALIZING_TICKS) * 100.0f);
            case INCUBATING, ITEMIZED -> active.egg().progressPercent();
            case HATCHING -> Math.round((active.phaseTicks() / (float) HATCHING_TICKS) * 100.0f);
            case CHAMBER_ENGINE -> 0;
        };
        return new IncubationSnapshot(
                active.phase().name(),
                active.egg().species(),
                Math.min(100, Math.max(0, pct)),
                active.playerName(),
                active.egg().waterlogged(),
                active.egg().onMoss(),
                active.exertion().heat()
        );
    }

    public static StartResult startIncubation(ServerPlayer player, IncubationSpecies species) {
        if (!(player.level() instanceof ServerLevel level)) {
            return new StartResult.Rejected("Not in a server level");
        }
        BlockPos origin = resolvePlacementPos(level, player.blockPosition(), species);
        return startInternal(player, species, null, List.of(), List.of(), origin, origin, null, null, false);
    }

    public static StartResult startChamberEggSequence(
            ServerPlayer player,
            IncubationSpecies species,
            BlockPos controllerPos,
            List<BlockPos> airlockDoors,
            List<BlockPos> conduitBlocks,
            BlockPos subjectPos,
            BlockPos eggPos,
            @Nullable BlockPos helmetPos,
            @Nullable BlockPos armPos
    ) {
        return startInternal(
                player,
                species,
                controllerPos,
                List.copyOf(airlockDoors),
                List.copyOf(conduitBlocks),
                subjectPos,
                eggPos,
                helmetPos != null ? helmetPos.immutable() : null,
                armPos != null ? armPos.immutable() : null,
                true
        );
    }

    private static StartResult startInternal(
            ServerPlayer player,
            IncubationSpecies species,
            @Nullable BlockPos controllerPos,
            List<BlockPos> airlockDoors,
            List<BlockPos> conduitBlocks,
            BlockPos subjectPos,
            BlockPos eggPos,
            @Nullable BlockPos helmetPos,
            @Nullable BlockPos armPos,
            boolean runChamberAnimation
    ) {
        if (!(player.level() instanceof ServerLevel level)) {
            return new StartResult.Rejected("Not in a server level");
        }
        if (ACTIVE.containsKey(player.getUUID())) {
            return new StartResult.Rejected("Already incubating");
        }
        Optional<Block> blockOpt = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(species.blockId()));
        if (blockOpt.isEmpty()) {
            return new StartResult.Rejected("Egg block missing: " + species.blockId());
        }
        Block eggBlock = blockOpt.get();
        boolean waterlogged = isWaterPresent(level, eggPos, species);
        boolean onMoss = level.getBlockState(eggPos.below()).is(Blocks.MOSS_BLOCK);
        BoundForm.IncubatingEgg egg = IncubationRules.start(species, waterlogged, onMoss);

        if (runChamberAnimation) {
            Optional<TargetMobId> mobIdOpt = TargetMobId.parse(species.hatchedMobId());
            if (mobIdOpt.isEmpty()) {
                return new StartResult.Rejected("Invalid target mob id: " + species.hatchedMobId());
            }
            ChamberAnchor anchor = new ChamberAnchor(
                    level.dimension().identifier().toString(),
                    toCoord(subjectPos),
                    toCoord(eggPos),
                    toCoord(controllerPos != null ? controllerPos : subjectPos),
                    helmetPos != null ? new PodRigMount.Present(toCoord(helmetPos)) : PodRigMount.Absent.INSTANCE,
                    armPos != null ? new PodRigMount.Present(toCoord(armPos)) : PodRigMount.Absent.INSTANCE
            );
            StepOutcome started = TransformationEngine.step(
                    TransformationState.Idle.INSTANCE,
                    ChamberContext.start(player.getUUID(), mobIdOpt.orElseThrow(), anchor)
            );
            ActiveIncubation chamberActive = new ActiveIncubation(
                    level.dimension(),
                    eggPos.immutable(),
                    subjectPos.immutable(),
                    helmetPos,
                    armPos,
                    controllerPos != null ? controllerPos.immutable() : null,
                    airlockDoors,
                    conduitBlocks,
                    eggBlock,
                    egg,
                    EggCrackRules.ExertionState.INITIAL,
                    SequencePhase.CHAMBER_ENGINE,
                    0,
                    player.getScoreboardName(),
                    null,
                    started.nextState()
            );
            ACTIVE.put(player.getUUID(), chamberActive);
            EXERTION_PULSES.put(player.getUUID(), 0);
            executeEffects(level, player, chamberActive, started.effects());
            return new StartResult.Started(species, eggPos);
        }

        BlockPosKey key = new BlockPosKey(level.dimension().identifier().toString(), eggPos.getX(), eggPos.getY(), eggPos.getZ());
        ContainmentLedger.BindResult bindResult = MorphBehaviorGapsHandler.containmentLedger()
                .tryBindToBlock(player.getUUID(), key, egg, level.getGameTime());
        if (bindResult instanceof ContainmentLedger.BindResult.Occupied) {
            return new StartResult.Rejected("Egg spot is already occupied");
        }

        ActiveIncubation active = new ActiveIncubation(
                level.dimension(),
                eggPos.immutable(),
                eggPos.immutable(),
                null,
                null,
                null,
                List.of(),
                List.of(),
                eggBlock,
                egg,
                EggCrackRules.ExertionState.INITIAL,
                SequencePhase.INCUBATING,
                0,
                player.getScoreboardName(),
                null,
                TransformationState.Idle.INSTANCE
        );
        placeEggBlockIfMissing(level, active);
        ACTIVE.put(player.getUUID(), active);
        EXERTION_PULSES.put(player.getUUID(), 0);
        holdPlayerAtEgg(player, eggPos);
        syncClientEggState(player, active, level.getGameTime());
        return new StartResult.Started(species, eggPos);
    }

    public static void handleCrackExertion(ServerPlayer player, int actionKind) {
        ActiveIncubation active = ACTIVE.get(player.getUUID());
        if (active == null || active.phase() != SequencePhase.INCUBATING) {
            return;
        }
        if (!(player.level() instanceof ServerLevel level) || !level.dimension().equals(active.dimension())) {
            return;
        }
        long tick = level.getGameTime();
        double speedMult = BioSpliceConfig.get().eggCrackSpeedMultiplier;
        EggCrackRules.ExertionOutcome outcome = EggCrackRules.applyExertion(active.exertion(), tick, speedMult);
        switch (outcome) {
            case EggCrackRules.ExertionOutcome.Cooldown _ -> {}
            case EggCrackRules.ExertionOutcome.Overheated _ -> {
                level.playSound(null, active.pos(), SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.3f, 1.55f);
                syncClientEggState(player, active, tick);
            }
            case EggCrackRules.ExertionOutcome.Accepted accepted -> {
                BoundForm.IncubatingEgg prevEgg = active.egg();
                int prevStage = prevEgg.crackStage();
                int nextProgress = Math.min(prevEgg.requiredTicks(), prevEgg.progressTicks() + accepted.progressGain());
                BoundForm.IncubatingEgg nextEgg = new BoundForm.IncubatingEgg(
                        prevEgg.species(),
                        nextProgress,
                        prevEgg.requiredTicks(),
                        prevEgg.waterlogged(),
                        prevEgg.onMoss()
                );
                syncEggBlockStage(level, active.pos(), nextEgg);
                EXERTION_PULSES.merge(player.getUUID(), 1, Integer::sum);
                level.playSound(
                        null,
                        active.pos(),
                        actionKind == 1 ? SoundEvents.TURTLE_EGG_CRACK : SoundEvents.STONE_HIT,
                        SoundSource.BLOCKS,
                        0.65f,
                        0.85f + (nextEgg.progressPercent() * 0.005f)
                );
                level.sendParticles(
                        ParticleTypes.CRIT,
                        active.pos().getX() + 0.5,
                        active.pos().getY() + 0.35,
                        active.pos().getZ() + 0.5,
                        5,
                        0.2,
                        0.18,
                        0.2,
                        0.04
                );
                if (nextEgg.crackStage() > prevStage) {
                    level.sendParticles(
                            ParticleTypes.END_ROD,
                            active.pos().getX() + 0.5,
                            active.pos().getY() + 0.38,
                            active.pos().getZ() + 0.5,
                            10,
                            0.24,
                            0.2,
                            0.24,
                            0.04
                    );
                }
                if (accepted.triggeredOverheat()) {
                    level.playSound(null, active.pos(), SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.45f, 1.35f);
                }
                if (nextEgg.isReadyToHatch()) {
                    ActiveIncubation hatching = withPhase(active, nextEgg, accepted.nextState(), SequencePhase.HATCHING, 0);
                    ACTIVE.put(player.getUUID(), hatching);
                    level.playSound(null, active.pos(), SoundEvents.TURTLE_EGG_CRACK, SoundSource.BLOCKS, 1.0f, 1.15f);
                    syncClientEggState(player, hatching, tick);
                } else {
                    ActiveIncubation updated = withPhase(active, nextEgg, accepted.nextState(), SequencePhase.INCUBATING, 0);
                    ACTIVE.put(player.getUUID(), updated);
                    syncClientEggState(player, updated, tick);
                }
            }
        }
    }

    private static boolean handleBeforeBlockBreak(ServerLevel level, @Nullable ServerPlayer breaker, BlockPos pos) {
        if (!(findBoundPlayerAt(level.dimension(), pos) instanceof BoundPlayer.Found(UUID boundId))) {
            return true;
        }
        ActiveIncubation active = ACTIVE.get(boundId);
        if (active == null || (active.phase() != SequencePhase.INCUBATING && active.phase() != SequencePhase.HATCHING)) {
            return true;
        }
        boolean hasSilkTouch = breaker != null && hasSilkTouch(level, breaker.getMainHandItem());
        EggBreakOutcome outcome = EggBreakOutcome.evaluate(
                active.egg().species(),
                hasSilkTouch ? EggBreakOutcome.BreakCause.PLAYER_SILK_TOUCH : EggBreakOutcome.BreakCause.PLAYER_NO_SILK
        );
        if (outcome instanceof EggBreakOutcome.SilkPickedUp silk) {
            level.removeBlock(pos, false);
            ItemStack eggStack = createBoundEggStack(boundId, active, silk.useCapsuleFallback());
            ItemizedCarrier.IncubatingEggItem carrier = new ItemizedCarrier.IncubatingEggItem(
                    active.egg().species(),
                    active.egg().progressTicks(),
                    active.egg().requiredTicks(),
                    silk.useCapsuleFallback()
            );
            MorphBehaviorGapsHandler.containmentLedger().itemize(boundId, carrier, level.getGameTime());
            ACTIVE.put(boundId, new ActiveIncubation(
                    active.dimension(),
                    pos,
                    pos,
                    null,
                    null,
                    null,
                    List.of(),
                    List.of(),
                    active.expectedBlock(),
                    active.egg(),
                    active.exertion(),
                    SequencePhase.ITEMIZED,
                    0,
                    active.playerName(),
                    breaker != null ? breaker.getUUID() : null,
                    TransformationState.Idle.INSTANCE
            ));
            releaseChamberAirlocks(level, active.airlockDoors());
            notifyPodReset(level, active.controllerPos());
            if (breaker != null) {
                if (!breaker.getInventory().add(eggStack)) {
                    ItemEntity drop = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, eggStack);
                    level.addFreshEntity(drop);
                }
                breaker.sendOverlayMessage(
                        Component.literal("Picked up contained egg (" + active.playerName() + ") with Silk Touch").withStyle(ChatFormatting.AQUA)
                );
            }
            ServerPlayer boundPlayer = level.getServer().getPlayerList().getPlayer(boundId);
            if (boundPlayer != null) {
                boundPlayer.sendOverlayMessage(
                        Component.literal("Your egg was picked up intact with Silk Touch!").withStyle(ChatFormatting.YELLOW)
                );
            }
            return false;
        }
        return true;
    }

    private static boolean tryReplaceItemizedEgg(
            ServerLevel level,
            ServerPlayer placer,
            ItemStack held,
            BlockPos placePos,
            IncubatingEggComponent comp
    ) {
        UUID boundId = comp.playerId();
        ActiveIncubation existing = ACTIVE.get(boundId);
        if (existing == null || existing.phase() != SequencePhase.ITEMIZED) {
            return false;
        }
        IncubationSpecies species = comp.species();
        Optional<Block> blockOpt = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(species.blockId()));
        if (blockOpt.isEmpty()) {
            return false;
        }
        Block eggBlock = blockOpt.get();
        boolean waterlogged = isWaterPresent(level, placePos, species);
        boolean onMoss = level.getBlockState(placePos.below()).is(Blocks.MOSS_BLOCK);
        BoundForm.IncubatingEgg restoredEgg = new BoundForm.IncubatingEgg(
                species,
                comp.progressTicks(),
                comp.requiredTicks(),
                waterlogged,
                onMoss
        );
        BlockPosKey key = new BlockPosKey(level.dimension().identifier().toString(), placePos.getX(), placePos.getY(), placePos.getZ());
        ContainmentLedger.BindResult bindResult = MorphBehaviorGapsHandler.containmentLedger()
                .tryBindToBlock(boundId, key, restoredEgg, level.getGameTime());
        if (bindResult instanceof ContainmentLedger.BindResult.Occupied) {
            return false;
        }
        ActiveIncubation placed = new ActiveIncubation(
                level.dimension(),
                placePos.immutable(),
                placePos.immutable(),
                null,
                null,
                null,
                List.of(),
                List.of(),
                eggBlock,
                restoredEgg,
                EggCrackRules.ExertionState.INITIAL,
                SequencePhase.INCUBATING,
                0,
                comp.playerName(),
                null,
                TransformationState.Idle.INSTANCE
        );
        placeEggBlockIfMissing(level, placed);
        syncEggBlockStage(level, placePos, restoredEgg);
        ACTIVE.put(boundId, placed);
        if (!placer.isCreative()) {
            held.shrink(1);
        }
        level.playSound(null, placePos, SoundEvents.TURTLE_EGG_CRACK, SoundSource.BLOCKS, 0.75f, 1.25f);
        ServerPlayer boundPlayer = level.getServer().getPlayerList().getPlayer(boundId);
        if (boundPlayer != null) {
            holdPlayerAtEgg(boundPlayer, placePos);
            boundPlayer.sendOverlayMessage(Component.literal("Your egg was placed back down!").withStyle(ChatFormatting.GREEN));
        }
        return true;
    }

    private static void onServerTick(MinecraftServer server) {
        if (ACTIVE.isEmpty()) return;
        long tick = server.getTickCount();
        Iterator<Map.Entry<UUID, ActiveIncubation>> iter = ACTIVE.entrySet().iterator();
        while (iter.hasNext()) {
            Map.Entry<UUID, ActiveIncubation> entry = iter.next();
            UUID playerId = entry.getKey();
            ActiveIncubation active = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(playerId);
            ServerLevel dim = server.getLevel(active.dimension());

            if (active.phase() == SequencePhase.CHAMBER_ENGINE) {
                if (dim == null) {
                    iter.remove();
                    if (player != null) {
                        restorePlayerBody(player);
                    }
                    continue;
                }
                boolean multiblockIntact = active.controllerPos() == null
                        || (dim.isLoaded(active.controllerPos())
                                && dim.getBlockEntity(active.controllerPos()) instanceof TransformationPodBlockEntity);
                boolean playerConnected = player != null;
                boolean playerAlive = player != null && player.isAlive();
                boolean sameDimension = player != null && player.level().dimension().equals(active.dimension());
                double siphonSpeed = Math.max(BioSpliceConfig.MIN_EGG_SIPHON_SPEED, BioSpliceConfig.get().eggSiphonSpeedMultiplier);
                DurationTicks siphonDuration = new DurationTicks(Math.max(20, (int) Math.round(TransformationState.PIPE_TRANSFER_DURATION.value() / siphonSpeed)));
                double dissolveSpeed = Math.max(BioSpliceConfig.MIN_EGG_DISSOLVE_SPEED, BioSpliceConfig.get().eggDissolveSpeedMultiplier);
                DurationTicks dissolveDuration = new DurationTicks(Math.max(40, (int) Math.round(TransformationState.DISSOLVE_DURATION.value() / dissolveSpeed)));
                ChamberContext ctx = new ChamberContext(
                        Optional.empty(),
                        multiblockIntact,
                        playerAlive,
                        playerConnected,
                        sameDimension,
                        siphonDuration,
                        dissolveDuration
                );
                StepOutcome outcome = TransformationEngine.step(active.chamberState(), ctx);
                if (active.chamberState() instanceof TransformationState.IncubationDelay
                        && outcome.nextState() instanceof TransformationState.HatchComplete) {
                    ActiveIncubation incubating = new ActiveIncubation(
                            active.dimension(),
                            active.pos(),
                            active.subjectPos(),
                            active.helmetPos(),
                            active.armPos(),
                            active.controllerPos(),
                            active.airlockDoors(),
                            active.conduitBlocks(),
                            active.expectedBlock(),
                            active.egg(),
                            EggCrackRules.ExertionState.INITIAL,
                            SequencePhase.INCUBATING,
                            0,
                            active.playerName(),
                            active.carrierPlayerId(),
                            TransformationState.Idle.INSTANCE
                    );
                    entry.setValue(incubating);
                    placeEggBlockIfMissing(dim, incubating);
                    syncEggBlockStage(dim, incubating.pos(), incubating.egg());
                    releaseChamberAirlocks(dim, incubating.airlockDoors());
                    notifyPodReset(dim, incubating.controllerPos());
                    if (player != null) {
                        holdPlayerAtEgg(player, incubating.pos());
                        syncClientEggState(player, incubating, dim.getGameTime());
                    }
                    continue;
                }
                ActiveIncubation updated = withChamberState(active, outcome.nextState());
                if (outcome.nextState() instanceof TransformationState.Idle) {
                    iter.remove();
                } else {
                    entry.setValue(updated);
                }
                executeEffects(dim, player, updated, outcome.effects());
                if (outcome.nextState() instanceof TransformationState.Idle) {
                    releaseLedger(playerId, ContainmentExitReason.HATCHED);
                }
                continue;
            }

            if (player == null || !player.isAlive()) {
                if (dim != null) {
                    if (active.phase() != SequencePhase.ITEMIZED && dim.getBlockState(active.pos()).is(active.expectedBlock())) {
                        dim.removeBlock(active.pos(), false);
                    }
                    releaseChamberAirlocks(dim, active.airlockDoors());
                    notifyPodReset(dim, active.controllerPos());
                }
                releaseLedger(playerId, ContainmentExitReason.BLOCK_BROKEN);
                iter.remove();
                continue;
            }
            if (dim == null) {
                iter.remove();
                restorePlayerBody(player);
                continue;
            }
            switch (active.phase()) {
                case INCUBATING -> tickIncubating(dim, player, active, entry, iter, tick);
                case ITEMIZED -> tickItemized(server, player, active, entry);
                case HATCHING -> tickHatching(dim, player, active, entry, iter);
                case SEALING, LIQUEFYING, SIPHONING, MATERIALIZING, CHAMBER_ENGINE -> {}
            }
        }
    }

    private static void executeEffects(
            ServerLevel level,
            @Nullable ServerPlayer player,
            ActiveIncubation active,
            List<ChamberEffect> effects
    ) {
        for (ChamberEffect effect : effects) {
            switch (effect) {
                case ChamberEffect.SealAirlocks _ -> sealChamberAirlocks(level, active.airlockDoors());
                case ChamberEffect.ReleaseAirlocks _ -> releaseChamberAirlocks(level, active.airlockDoors());
                case ChamberEffect.LockPlayerAtCenter(_, var anchor) -> {
                    if (player != null) {
                        holdPlayerVisibleAtCenter(player, toBlockPos(anchor.centerPos()), active.chamberState());
                    }
                }
                case ChamberEffect.SetCameraBlend _ -> {}
                case ChamberEffect.RestoreCamera _ -> {
                    if (player != null) {
                        clearClientEggState(player);
                    }
                }
                case ChamberEffect.HidePlayerEntity _ -> {
                    if (player != null) {
                        player.setInvisible(true);
                        player.setNoGravity(true);
                    }
                }
                case ChamberEffect.UnhidePlayerEntity _ -> {
                    if (player != null) {
                        player.setInvisible(false);
                        player.setNoGravity(false);
                    }
                }
                case ChamberEffect.SyncHiddenPlayerToEgg(_, var anchor) -> {
                    if (player != null) {
                        holdPlayerAtEgg(player, toBlockPos(anchor.eggPedestalPos()));
                    }
                }
                case ChamberEffect.PlaceEggShellBlock _ -> {
                    placeEggBlockIfMissing(level, active);
                    syncEggBlockStage(level, active.pos(), active.egg());
                }
                case ChamberEffect.RemoveEggShellBlock _ -> {
                    if (level.getBlockState(active.pos()).is(active.expectedBlock())) {
                        level.removeBlock(active.pos(), false);
                    }
                }
                case ChamberEffect.PlaySound(var pos, var sound, float volume, float pitch) -> {
                    level.playSound(null, toBlockPos(pos), resolveSound(sound), SoundSource.BLOCKS, volume, pitch);
                }
                case ChamberEffect.SpawnParticleBurst(var pos, var kind, int count) -> {
                    level.sendParticles(
                            resolveParticle(kind),
                            pos.x() + 0.5,
                            pos.y() + 0.65,
                            pos.z() + 0.5,
                            count,
                            0.25,
                            0.25,
                            0.25,
                            0.03
                    );
                }
                case ChamberEffect.ResetPodController(var anchor) -> {
                    notifyPodReset(level, active.controllerPos() != null ? active.controllerPos() : toBlockPos(anchor.controllerPos()));
                }
                case ChamberEffect.RevealTransformedBabyPlayer(_, var targetMob, var anchor) -> {
                    if (player != null) {
                        finishChamberBabyReveal(level, player, active, targetMob, toBlockPos(anchor.eggPedestalPos()));
                    }
                }
                case ChamberEffect.BroadcastState(_, var state) -> {
                    if (player != null) {
                        syncClientChamberState(player, active, state);
                    }
                }
                case ChamberEffect.NotifyAbort(_, var reason) -> {
                    if (player != null) {
                        player.sendOverlayMessage(Component.literal(abortMessage(reason)).withStyle(ChatFormatting.RED));
                    }
                }
            }
        }
    }

    private static SoundEvent resolveSound(ChamberSoundId sound) {
        return switch (sound) {
            case AIRLOCK_SEAL -> SoundEvents.IRON_DOOR_CLOSE;
            case RIG_DESCEND -> SoundEvents.PISTON_EXTEND;
            case EGG_PRINTER -> SoundEvents.AMETHYST_BLOCK_CHIME;
            case VALVE_OPEN -> SoundEvents.COPPER_BULB_TURN_ON;
            case FLUID_POUR -> SoundEvents.BUCKET_EMPTY;
            case DISSOLVE_HUM -> SoundEvents.BUBBLE_COLUMN_WHIRLPOOL_INSIDE;
            case CONDUIT_SUCTION -> SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE;
            case ARM_INJECT -> SoundEvents.PISTON_CONTRACT;
            case EGG_PULSE -> SoundEvents.AMETHYST_BLOCK_PLACE;
            case EGG_CRACK -> SoundEvents.TURTLE_EGG_CRACK;
            case HATCH_BURST -> SoundEvents.TURTLE_EGG_HATCH;
            case ABORT_ALARM -> SoundEvents.IRON_DOOR_OPEN;
        };
    }

    private static ParticleOptions resolveParticle(ChamberParticleKind kind) {
        return switch (kind) {
            case SCAN_RING -> ParticleTypes.ELECTRIC_SPARK;
            case EGG_PRINT_SPARK -> ParticleTypes.END_ROD;
            case SPLASH_FOAM -> ParticleTypes.SPLASH;
            case DISSOLVE_VORTEX -> ParticleTypes.BUBBLE_POP;
            case CONDUIT_PULSE -> ParticleTypes.DRIPPING_WATER;
            case EGG_INJECT_DRIP -> ParticleTypes.FALLING_WATER;
            case HATCH_SHELL_BURST -> ParticleTypes.HAPPY_VILLAGER;
        };
    }

    private static String abortMessage(AbortReason reason) {
        return switch (reason) {
            case PLAYER_DISCONNECTED -> "Chamber sequence aborted: subject disconnected";
            case PLAYER_DIED -> "Chamber sequence aborted: subject incapacitated";
            case MULTIBLOCK_BROKEN -> "Chamber sequence aborted: chamber integrity lost";
            case DIMENSION_CHANGED -> "Chamber sequence aborted: subject left dimension";
            case MANUAL_CANCEL -> "Chamber sequence cancelled";
        };
    }

    private static String chamberPhaseLabel(TransformationState state) {
        return switch (state) {
            case TransformationState.Idle _ -> "IDLE";
            case TransformationState.LockIn _ -> "LOCK_IN";
            case TransformationState.Encapsulate _ -> "ENCAPSULATE";
            case TransformationState.BuildEgg _ -> "BUILD_EGG";
            case TransformationState.SubmergeAndPartialMorph _ -> "SUBMERGE_MORPH";
            case TransformationState.Dissolve _ -> "DISSOLVE";
            case TransformationState.PipeTransfer _ -> "PIPE_TRANSFER";
            case TransformationState.ArmInject _ -> "ARM_INJECT";
            case TransformationState.IncubationDelay _ -> "INCUBATION_DELAY";
            case TransformationState.HatchComplete _ -> "HATCH_COMPLETE";
        };
    }

    private static int legacyPhaseOrdinal(TransformationState state) {
        return switch (state) {
            case TransformationState.Idle _ -> 0;
            case TransformationState.LockIn _, TransformationState.Encapsulate _, TransformationState.BuildEgg _ -> 0;
            case TransformationState.SubmergeAndPartialMorph _, TransformationState.Dissolve _ -> 1;
            case TransformationState.PipeTransfer _ -> 2;
            case TransformationState.ArmInject _, TransformationState.IncubationDelay _ -> 3;
            case TransformationState.HatchComplete _ -> 6;
        };
    }

    private static void finishChamberBabyReveal(
            ServerLevel level,
            ServerPlayer player,
            ActiveIncubation active,
            TargetMobId targetMob,
            BlockPos eggPos
    ) {
        restorePlayerBody(player);
        player.teleportTo(eggPos.getX() + 0.5, eggPos.getY() + 0.1, eggPos.getZ() + 0.5);
        Identifier mobId = Identifier.parse(targetMob.value());
        DnaVialComponent hatchedDna = new DnaVialComponent(
                mobId,
                100.0,
                100,
                "",
                DnaLifeStage.BABY,
                level.getGameTime()
        );
        MorphManager.applyFusionTransformation(level, player, hatchedDna);
        MobMorphProfile profile = MobMorphProfileRegistry.resolveOrDefault(targetMob);
        MorphShapeApplier.applyBabyBaseScale(player, profile.babyScaleRange().endScale(), 4);
    }

    private static void syncClientChamberState(ServerPlayer player, ActiveIncubation active, TransformationState state) {
        if (state instanceof TransformationState.Idle) {
            clearClientEggState(player);
            return;
        }
        int pulse = EXERTION_PULSES.getOrDefault(player.getUUID(), 0);
        BlockPos helmet = active.helmetPos() != null ? active.helmetPos() : BlockPos.ZERO;
        BlockPos arm = active.armPos() != null ? active.armPos() : BlockPos.ZERO;
        ServerPlayNetworking.send(player, EggStageSyncPayload.withChamberState(
                legacyPhaseOrdinal(state),
                active.egg().species().hatchedMobId(),
                active.pos(),
                active.subjectPos(),
                helmet,
                active.helmetPos() != null,
                arm,
                active.armPos() != null,
                state.stateTicks().value(),
                state.stateDuration().value(),
                active.egg().progressPercent(),
                active.egg().crackStage(),
                active.exertion().heat(),
                active.exertion().lockoutTicks() > 0,
                pulse,
                state
        ));
    }

    private static void tickIncubating(
            ServerLevel level,
            ServerPlayer player,
            ActiveIncubation active,
            Map.Entry<UUID, ActiveIncubation> entry,
            Iterator<Map.Entry<UUID, ActiveIncubation>> iter,
            long tick
    ) {
        BlockPos pos = active.pos();
        holdPlayerAtEgg(player, pos);
        double speedMult = BioSpliceConfig.get().eggCrackSpeedMultiplier;
        EggCrackRules.ExertionState cooled = EggCrackRules.tickCool(active.exertion(), 1, speedMult);
        ActiveIncubation updatedState = withPhase(active, active.egg(), cooled, SequencePhase.INCUBATING, 0);
        entry.setValue(updatedState);

        if (cooled.lockoutTicks() > 0 && tick % 6L == 0L) {
            level.sendParticles(
                    ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    pos.getX() + 0.5,
                    pos.getY() + 0.45,
                    pos.getZ() + 0.5,
                    1,
                    0.12,
                    0.06,
                    0.12,
                    0.015
            );
        }

        if (tick % 5L == 0L && (active.exertion().heat() != cooled.heat() || active.exertion().lockoutTicks() != cooled.lockoutTicks())) {
            syncClientEggState(player, updatedState, tick);
        }

        if (tick % 20L != 0L) return;

        if (!level.getBlockState(pos).is(active.expectedBlock())) {
            iter.remove();
            triggerLethalBreach(level, player, updatedState, EggBreakOutcome.BreakCause.SUPPORT_REMOVED, "Your egg was destroyed!");
            return;
        }

        if (updatedState.egg().species().trampleable()) {
            AABB topBox = new AABB(pos.getX(), pos.getY() + 0.1, pos.getZ(), pos.getX() + 1.0, pos.getY() + 1.1, pos.getZ() + 1.0);
            List<LivingEntity> tramplers = level.getEntitiesOfClass(
                    LivingEntity.class,
                    topBox,
                    e -> !e.equals(player) && e.isAlive() && !e.isSpectator()
            );
            if (!tramplers.isEmpty()) {
                level.removeBlock(pos, false);
                iter.remove();
                level.playSound(null, pos, SoundEvents.TURTLE_EGG_BREAK, SoundSource.BLOCKS, 1.0f, 1.0f);
                triggerLethalBreach(level, player, updatedState, EggBreakOutcome.BreakCause.MOB_TRAMPLE, "Your egg was trampled!");
                return;
            }
        }

        boolean waterlogged = isWaterPresent(level, pos, updatedState.egg().species());
        boolean onMoss = level.getBlockState(pos.below()).is(Blocks.MOSS_BLOCK);
        long dayTime = level.getOverworldClockTime() % 24000L;
        int prevStage = updatedState.egg().crackStage();
        int passiveDelta = Math.max(1, (int) Math.round(20.0 * speedMult));
        IncubationRules.TickOutcome outcome = IncubationRules.tick(updatedState.egg(), passiveDelta, dayTime, waterlogged, onMoss);
        switch (outcome) {
            case IncubationRules.TickOutcome.Incubating incubating -> {
                BoundForm.IncubatingEgg nextEgg = incubating.updated();
                ActiveIncubation next = withPhase(updatedState, nextEgg, cooled, SequencePhase.INCUBATING, 0);
                entry.setValue(next);
                if (nextEgg.crackStage() != prevStage) {
                    syncEggBlockStage(level, pos, nextEgg);
                    level.playSound(null, pos, SoundEvents.TURTLE_EGG_CRACK, SoundSource.BLOCKS, 0.9f, 1.0f);
                    level.sendParticles(ParticleTypes.WAX_ON, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, 8, 0.25, 0.2, 0.25, 0.02);
                }
                syncClientEggState(player, next, tick);
            }
            case IncubationRules.TickOutcome.Hatched _ -> {
                level.playSound(null, pos, SoundEvents.TURTLE_EGG_CRACK, SoundSource.BLOCKS, 1.0f, 1.0f);
                ActiveIncubation hatching = withPhase(updatedState, updatedState.egg(), cooled, SequencePhase.HATCHING, 0);
                entry.setValue(hatching);
                syncClientEggState(player, hatching, tick);
            }
        }
    }

    private static void tickItemized(MinecraftServer server, ServerPlayer player, ActiveIncubation active, Map.Entry<UUID, ActiveIncubation> entry) {
        player.setNoGravity(true);
        player.setInvisible(true);
        player.setDeltaMovement(Vec3.ZERO);
        UUID boundId = player.getUUID();

        for (ServerPlayer candidate : server.getPlayerList().getPlayers()) {
            if (inventoryHasBoundEgg(candidate, boundId)) {
                if (!candidate.getUUID().equals(active.carrierPlayerId())) {
                    entry.setValue(new ActiveIncubation(
                            active.dimension(),
                            active.pos(),
                            active.subjectPos(),
                            active.helmetPos(),
                            active.armPos(),
                            active.controllerPos(),
                            active.airlockDoors(),
                            active.conduitBlocks(),
                            active.expectedBlock(),
                            active.egg(),
                            active.exertion(),
                            SequencePhase.ITEMIZED,
                            0,
                            active.playerName(),
                            candidate.getUUID(),
                            TransformationState.Idle.INSTANCE
                    ));
                }
                if (candidate.level() == player.level()) {
                    double dx = player.getX() - candidate.getX();
                    double dy = player.getY() - (candidate.getY() + 0.5);
                    double dz = player.getZ() - candidate.getZ();
                    if ((dx * dx + dy * dy + dz * dz) > 0.25) {
                        player.teleportTo(candidate.getX(), candidate.getY() + 0.5, candidate.getZ());
                    }
                }
                return;
            }
        }

        if (player.level() instanceof ServerLevel sl) {
            AABB searchBox = player.getBoundingBox().inflate(32.0);
            for (ItemEntity itemEntity : sl.getEntitiesOfClass(ItemEntity.class, searchBox)) {
                IncubatingEggComponent comp = itemEntity.getItem().get(BioSpliceRegistries.INCUBATING_EGG_COMPONENT);
                if (comp instanceof IncubatingEggComponent eggComp && boundId.equals(eggComp.playerId())) {
                    double dx = player.getX() - itemEntity.getX();
                    double dy = player.getY() - itemEntity.getY();
                    double dz = player.getZ() - itemEntity.getZ();
                    if ((dx * dx + dy * dy + dz * dz) > 0.25) {
                        player.teleportTo(itemEntity.getX(), itemEntity.getY(), itemEntity.getZ());
                    }
                    return;
                }
            }
        }
    }

    private static boolean inventoryHasBoundEgg(ServerPlayer carrier, UUID boundId) {
        var inv = carrier.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            IncubatingEggComponent comp = st.get(BioSpliceRegistries.INCUBATING_EGG_COMPONENT);
            if (comp instanceof IncubatingEggComponent eggComp && boundId.equals(eggComp.playerId())) {
                return true;
            }
        }
        return false;
    }

    private static void tickHatching(
            ServerLevel level,
            ServerPlayer player,
            ActiveIncubation active,
            Map.Entry<UUID, ActiveIncubation> entry,
            Iterator<Map.Entry<UUID, ActiveIncubation>> iter
    ) {
        BlockPos pos = active.pos();
        holdPlayerAtEgg(player, pos);
        int nextTick = active.phaseTicks() + 1;

        if (nextTick == 15 || nextTick == 35 || nextTick == 50) {
            level.playSound(null, pos, SoundEvents.TURTLE_EGG_CRACK, SoundSource.BLOCKS, 1.0f, 0.9f + nextTick * 0.008f);
            level.sendParticles(ParticleTypes.CRIT, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, 10, 0.28, 0.25, 0.28, 0.08);
        }

        if (nextTick >= HATCHING_TICKS) {
            iter.remove();
            finishHatch(level, player, active);
        } else {
            ActiveIncubation next = withPhase(active, active.egg(), active.exertion(), SequencePhase.HATCHING, nextTick);
            entry.setValue(next);
            if (nextTick % 2 == 0) {
                syncClientEggState(player, next, level.getGameTime());
            }
        }
    }

    private static void handleLethalBlockRemoved(ServerLevel level, BlockPos pos, EggBreakOutcome.BreakCause cause) {
        Iterator<Map.Entry<UUID, ActiveIncubation>> iter = ACTIVE.entrySet().iterator();
        while (iter.hasNext()) {
            Map.Entry<UUID, ActiveIncubation> entry = iter.next();
            ActiveIncubation active = entry.getValue();
            if (active.phase() == SequencePhase.ITEMIZED) continue;
            if (!active.dimension().equals(level.dimension()) || !active.pos().equals(pos)) continue;
            if (active.phase() == SequencePhase.CHAMBER_ENGINE
                    && !(active.chamberState() instanceof TransformationState.IncubationDelay
                            || active.chamberState() instanceof TransformationState.HatchComplete)) {
                continue;
            }
            iter.remove();
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
                triggerLethalBreach(level, player, active, cause, "Containment breach — your egg was shattered!");
            } else {
                releaseLedger(entry.getKey(), ContainmentExitReason.BLOCK_BROKEN);
                releaseChamberAirlocks(level, active.airlockDoors());
                notifyPodReset(level, active.controllerPos());
            }
        }
    }

    private static void triggerLethalBreach(
            ServerLevel level,
            ServerPlayer player,
            ActiveIncubation active,
            EggBreakOutcome.BreakCause cause,
            String message
    ) {
        EggBreakOutcome outcome = EggBreakOutcome.evaluate(active.egg().species(), cause);
        ContainmentExitReason reason = outcome instanceof EggBreakOutcome.LethalBreach breach
                ? breach.reason()
                : ContainmentExitReason.BLOCK_BROKEN;
        releaseLedger(player.getUUID(), reason);
        releaseChamberAirlocks(level, active.airlockDoors());
        notifyPodReset(level, active.controllerPos());
        restorePlayerBody(player);
        player.sendOverlayMessage(Component.literal(message).withStyle(ChatFormatting.RED));
        player.hurtServer(level, level.damageSources().genericKill(), Float.MAX_VALUE);
    }

    private static void finishHatch(ServerLevel level, ServerPlayer player, ActiveIncubation active) {
        BlockPos pos = active.pos();
        if (level.getBlockState(pos).is(active.expectedBlock())) {
            level.removeBlock(pos, false);
        }
        releaseLedger(player.getUUID(), ContainmentExitReason.HATCHED);
        restorePlayerBody(player);
        releaseChamberAirlocks(level, active.airlockDoors());
        notifyPodReset(level, active.controllerPos());

        Identifier mobId = Identifier.parse(active.egg().species().hatchedMobId());
        DnaVialComponent hatchedDna = new DnaVialComponent(
                mobId,
                100.0,
                100,
                "",
                DnaLifeStage.BABY,
                level.getGameTime()
        );
        MorphManager.applyFusionTransformation(level, player, hatchedDna);
        TargetMobId.parse(active.egg().species().hatchedMobId()).ifPresent(tid -> {
            MobMorphProfile profile = MobMorphProfileRegistry.resolveOrDefault(tid);
            MorphShapeApplier.applyBabyBaseScale(player, profile.babyScaleRange().endScale(), 4);
        });
        level.playSound(null, pos, SoundEvents.TURTLE_EGG_HATCH, SoundSource.PLAYERS, 1.0f, 1.0f);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, 22, 0.4, 0.4, 0.4, 0.06);
        level.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 14, 0.35, 0.35, 0.35, 0.05);
    }

    private static void placeEggBlockIfMissing(ServerLevel level, ActiveIncubation active) {
        BlockPos pos = active.pos();
        if (level.getBlockState(pos).is(active.expectedBlock())) {
            return;
        }
        BlockState placed = active.expectedBlock().defaultBlockState();
        if (placed.hasProperty(BlockStateProperties.WATERLOGGED) && active.egg().waterlogged()) {
            placed = placed.setValue(BlockStateProperties.WATERLOGGED, true);
        }
        level.setBlock(pos, placed, 3);
    }

    private static void syncEggBlockStage(ServerLevel level, BlockPos pos, BoundForm.IncubatingEgg egg) {
        BlockState current = level.getBlockState(pos);
        int stage = egg.crackStage();
        if (current.hasProperty(BlockStateProperties.HATCH)) {
            int clamped = Math.min(2, Math.max(0, stage));
            if (current.getValue(BlockStateProperties.HATCH) != clamped) {
                level.setBlock(pos, current.setValue(BlockStateProperties.HATCH, clamped), 3);
            }
            return;
        }
        for (Property<?> prop : current.getProperties()) {
            if (prop instanceof IntegerProperty intProp && "hydration".equals(prop.getName())) {
                int maxVal = intProp.getPossibleValues().stream().mapToInt(Integer::intValue).max().orElse(3);
                int clamped = Math.min(maxVal, Math.max(0, stage));
                if (current.getValue(intProp) != clamped) {
                    level.setBlock(pos, current.setValue(intProp, clamped), 3);
                }
                return;
            }
        }
    }

    private static ItemStack createBoundEggStack(UUID playerId, ActiveIncubation active, boolean capsuleFallback) {
        ItemStack base = switch (active.egg().species()) {
            case TURTLE_EGG -> new ItemStack(Items.TURTLE_EGG);
            case SNIFFER_EGG -> new ItemStack(Items.SNIFFER_EGG);
            case DRIED_GHAST -> new ItemStack(BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace("dried_ghast")).orElse(Items.TURTLE_EGG));
            case FROGSPAWN -> new ItemStack(capsuleFallback ? BioSpliceRegistries.DNA_VIAL : Items.FROGSPAWN);
        };
        return IncubatingEggComponent.attachToItem(
                base,
                playerId,
                active.playerName(),
                active.egg().species(),
                active.egg().progressTicks(),
                active.egg().requiredTicks(),
                capsuleFallback
        );
    }

    private static boolean hasSilkTouch(ServerLevel level, ItemStack stack) {
        if (stack.isEmpty()) return false;
        var enchantments = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        return enchantments.get(Enchantments.SILK_TOUCH)
                .map(holder -> EnchantmentHelper.getItemEnchantmentLevel(holder, stack) > 0)
                .orElse(false);
    }

    private sealed interface BoundPlayer permits BoundPlayer.None, BoundPlayer.Found {
        enum None implements BoundPlayer { INSTANCE }
        record Found(UUID playerId) implements BoundPlayer {}
    }

    private static BoundPlayer findBoundPlayerAt(ResourceKey<Level> dimension, BlockPos pos) {
        for (Map.Entry<UUID, ActiveIncubation> entry : ACTIVE.entrySet()) {
            ActiveIncubation active = entry.getValue();
            if (active.dimension().equals(dimension) && active.pos().equals(pos)) {
                return new BoundPlayer.Found(entry.getKey());
            }
        }
        return BoundPlayer.None.INSTANCE;
    }

    private static void notifyPodReset(ServerLevel level, @Nullable BlockPos controllerPos) {
        if (controllerPos != null
                && level.isLoaded(controllerPos)
                && level.getBlockEntity(controllerPos) instanceof TransformationPodBlockEntity pod) {
            pod.resetEggStageStatus();
        }
    }

    private static void sealChamberAirlocks(ServerLevel level, List<BlockPos> doors) {
        for (BlockPos doorPos : doors) {
            if (level.getBlockState(doorPos).getBlock() instanceof AirlockDoorBlock) {
                AirlockDoorBlock.setDoorState(level, doorPos, false, true, true);
            }
        }
    }

    private static void releaseChamberAirlocks(ServerLevel level, List<BlockPos> doors) {
        for (BlockPos doorPos : doors) {
            if (level.getBlockState(doorPos).getBlock() instanceof AirlockDoorBlock) {
                AirlockDoorBlock.setDoorState(level, doorPos, true, false, false);
                level.sendParticles(
                        ParticleTypes.CLOUD,
                        doorPos.getX() + 0.5,
                        doorPos.getY() + 0.9,
                        doorPos.getZ() + 0.5,
                        10,
                        0.35,
                        0.45,
                        0.35,
                        0.04
                );
            }
        }
    }

    private static ActiveIncubation withPhase(
            ActiveIncubation active,
            BoundForm.IncubatingEgg egg,
            EggCrackRules.ExertionState exertion,
            SequencePhase phase,
            int phaseTicks
    ) {
        return new ActiveIncubation(
                active.dimension(),
                active.pos(),
                active.subjectPos(),
                active.helmetPos(),
                active.armPos(),
                active.controllerPos(),
                active.airlockDoors(),
                active.conduitBlocks(),
                active.expectedBlock(),
                egg,
                exertion,
                phase,
                phaseTicks,
                active.playerName(),
                active.carrierPlayerId(),
                active.chamberState()
        );
    }

    private static ActiveIncubation withChamberState(ActiveIncubation active, TransformationState nextState) {
        return new ActiveIncubation(
                active.dimension(),
                active.pos(),
                active.subjectPos(),
                active.helmetPos(),
                active.armPos(),
                active.controllerPos(),
                active.airlockDoors(),
                active.conduitBlocks(),
                active.expectedBlock(),
                active.egg(),
                active.exertion(),
                active.phase(),
                nextState.stateTicks().value(),
                active.playerName(),
                active.carrierPlayerId(),
                nextState
        );
    }

    private static void releaseLedger(UUID playerId, ContainmentExitReason reason) {
        ContainmentLedger ledger = MorphBehaviorGapsHandler.containmentLedger();
        ContainmentState state = ledger.stateOf(playerId);
        if (state instanceof ContainmentState.WorldBound bound) {
            ledger.releaseWithToken(bound.token(), reason);
        } else if (state instanceof ContainmentState.Itemized itemized) {
            ledger.releaseWithToken(itemized.token(), reason);
        }
    }

    private static void holdPlayerVisibleAtCenter(ServerPlayer player, BlockPos pos, TransformationState chamberState) {
        double lift = switch (chamberState) {
            case TransformationState.SubmergeAndPartialMorph s -> {
                double lvl = s.fluidLevel().value();
                double norm = Math.max(0.0, (lvl - 0.10) / 0.90);
                yield norm * 0.74 + norm * 0.05 * Math.sin(s.elapsed().value() * 0.15);
            }
            case TransformationState.Dissolve s -> 0.74 + 0.07 * Math.sin(s.elapsed().value() * 0.15);
            case TransformationState.Idle _,
                 TransformationState.LockIn _,
                 TransformationState.Encapsulate _,
                 TransformationState.BuildEgg _,
                 TransformationState.PipeTransfer _,
                 TransformationState.ArmInject _,
                 TransformationState.IncubationDelay _,
                 TransformationState.HatchComplete _ -> 0.0;
        };
        player.setNoGravity(lift > 0.01);
        player.setDeltaMovement(Vec3.ZERO);
        double tx = pos.getX() + 0.5;
        double ty = pos.getY() + 0.06 + lift;
        double tz = pos.getZ() + 0.5;
        double dx = player.getX() - tx;
        double dy = player.getY() - ty;
        double dz = player.getZ() - tz;
        if ((dx * dx + dy * dy + dz * dz) > 0.0025) {
            player.teleportTo(tx, ty, tz);
        }
    }

    private static void holdPlayerAtEgg(ServerPlayer player, BlockPos pos) {
        player.setNoGravity(true);
        player.setInvisible(true);
        player.setDeltaMovement(Vec3.ZERO);
        double tx = pos.getX() + 0.5;
        double ty = pos.getY() + 0.1;
        double tz = pos.getZ() + 0.5;
        double dx = player.getX() - tx;
        double dy = player.getY() - ty;
        double dz = player.getZ() - tz;
        if ((dx * dx + dy * dy + dz * dz) > 0.01) {
            player.teleportTo(tx, ty, tz);
        }
    }

    private static void restorePlayerBody(ServerPlayer player) {
        MorphShapeApplier.resetPehkui(player);
        player.setNoGravity(false);
        player.setInvisible(false);
        EXERTION_PULSES.remove(player.getUUID());
        clearClientEggState(player);
    }

    private static void syncClientEggState(ServerPlayer player, ActiveIncubation active, long tick) {
        int duration = switch (active.phase()) {
            case SEALING -> SEALING_TICKS;
            case LIQUEFYING -> LIQUEFYING_TICKS;
            case SIPHONING -> SIPHONING_TICKS;
            case MATERIALIZING -> MATERIALIZING_TICKS;
            case HATCHING -> HATCHING_TICKS;
            case INCUBATING, ITEMIZED, CHAMBER_ENGINE -> 1;
        };
        int pulse = EXERTION_PULSES.getOrDefault(player.getUUID(), 0);
        BlockPos helmet = active.helmetPos() != null ? active.helmetPos() : BlockPos.ZERO;
        BlockPos arm = active.armPos() != null ? active.armPos() : BlockPos.ZERO;
        ServerPlayNetworking.send(player, EggStageSyncPayload.withChamberState(
                active.phase().ordinal(),
                active.egg().species().hatchedMobId(),
                active.pos(),
                active.subjectPos(),
                helmet,
                active.helmetPos() != null,
                arm,
                active.armPos() != null,
                active.phaseTicks(),
                duration,
                active.egg().progressPercent(),
                active.egg().crackStage(),
                active.exertion().heat(),
                active.exertion().lockoutTicks() > 0,
                pulse,
                active.chamberState()
        ));
    }

    private static void clearClientEggState(ServerPlayer player) {
        ServerPlayNetworking.send(player, EggStageSyncPayload.inactive());
    }

    private static BlockCoord toCoord(BlockPos pos) {
        return new BlockCoord(pos.getX(), pos.getY(), pos.getZ());
    }

    private static BlockPos toBlockPos(BlockCoord c) {
        return new BlockPos(c.x(), c.y(), c.z());
    }

    private static BlockPos resolvePlacementPos(ServerLevel level, BlockPos origin, IncubationSpecies species) {
        if (species == IncubationSpecies.FROGSPAWN) {
            if (level.getFluidState(origin).isSource()) {
                return origin.above();
            }
            if (level.getFluidState(origin.below()).isSource()) {
                return origin;
            }
        }
        return origin;
    }

    private static boolean isWaterPresent(ServerLevel level, BlockPos pos, IncubationSpecies species) {
        if (species == IncubationSpecies.FROGSPAWN) {
            return !level.getFluidState(pos.below()).isEmpty() || !level.getFluidState(pos).isEmpty();
        }
        BlockState state = level.getBlockState(pos);
        if (state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)) {
            return true;
        }
        return !level.getFluidState(pos).isEmpty();
    }
}

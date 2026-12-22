package dev.biosplice.compat.cobblemon;

import dev.biosplice.util.WorldAudio;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.config.BioSpliceParticles;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.morph.MorphManager;
import dev.tocraft.walkers.api.PlayerShape;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class CobblemonPokeBallHandler {
    private static final String EMPTY_POKEBALL_CLASS = "com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity";
    private static final Map<UUID, PokeBallCaptureState.CapturePhase> ACTIVE_CAPTURES = new HashMap<>();
    private static final Map<UUID, UUID> BALL_TO_PLAYER = new HashMap<>();
    private static final Map<UUID, GameType> SAVED_GAMEMODES = new HashMap<>();
    private static final Map<UUID, Long> BREAKOUT_COOLDOWN_UNTIL = new HashMap<>();
    private static final Map<UUID, CompoundTag> SAVED_PLAYER_POKEMON_NBT = new HashMap<>();

    public sealed interface HitAction permits HitAction.Ignore, HitAction.RedirectToProxy, HitAction.HandledFallback {
        enum Ignore implements HitAction { INSTANCE }
        record RedirectToProxy(Entity proxyEntity) implements HitAction {}
        enum HandledFallback implements HitAction { INSTANCE }
    }

    private sealed interface BallEntityRef permits BallEntityRef.Missing, BallEntityRef.Live {
        enum Missing implements BallEntityRef { INSTANCE }
        record Live(Entity entity) implements BallEntityRef {}

        static BallEntityRef resolve(ServerLevel level, boolean sameDim, UUID entityId) {
            if (!sameDim) {
                return Missing.INSTANCE;
            }
            Entity found = level.getEntity(entityId);
            return found instanceof Object && found.isAlive() ? new Live(found) : Missing.INSTANCE;
        }

        default boolean isPresent() {
            return this instanceof Live;
        }

        default CobblemonPartyBridge.PokeBallSource toPokeBallSource() {
            return switch (this) {
                case Missing _ -> CobblemonPartyBridge.PokeBallSource.None.INSTANCE;
                case Live(Entity e) -> new CobblemonPartyBridge.PokeBallSource.Thrown(e);
            };
        }
    }

    private sealed interface TrainerRef permits TrainerRef.Absent, TrainerRef.Online {
        enum Absent implements TrainerRef { INSTANCE }
        record Online(ServerPlayer player) implements TrainerRef {}

        static TrainerRef of(@Nullable ServerPlayer player) {
            return player instanceof ServerPlayer sp ? new Online(sp) : Absent.INSTANCE;
        }

        default String nameOr(String fallback) {
            return switch (this) {
                case Absent _ -> fallback;
                case Online(ServerPlayer p) -> p.getName().getString();
            };
        }
    }

    private CobblemonPokeBallHandler() {}

    private static void playWorldSound(ServerLevel level, Vec3 pos, SoundEvent sound, float volume, float pitch) {
        WorldAudio.play(level, pos.x, pos.y, pos.z, sound, SoundSource.PLAYERS, volume, pitch);
    }

    public static void init() {
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayer sp && ACTIVE_CAPTURES.containsKey(sp.getUUID())) {
                return false;
            }
            return true;
        });

        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (hand != InteractionHand.MAIN_HAND || world.isClientSide() || !(player instanceof ServerPlayer actor)) {
                return InteractionResult.PASS;
            }
            UUID capturedPlayerId = BALL_TO_PLAYER.get(entity.getUUID());
            if (!(capturedPlayerId instanceof UUID)) {
                return InteractionResult.PASS;
            }
            PokeBallCaptureState.CapturePhase phase = ACTIVE_CAPTURES.get(capturedPlayerId);
            if (!(phase instanceof PokeBallCaptureState.CapturePhase.Captured captured)) {
                return InteractionResult.SUCCESS;
            }
            ServerPlayer trapped = actor.level().getServer().getPlayerList().getPlayer(capturedPlayerId);
            if (trapped instanceof Object) {
                releaseCapturedPlayer(trapped, captured, new BallEntityRef.Live(entity), PokeBallCaptureState.ReleaseReason.TRAINER_RELEASED, new TrainerRef.Online(actor));
            } else {
                ACTIVE_CAPTURES.remove(capturedPlayerId);
                BALL_TO_PLAYER.remove(entity.getUUID());
                entity.discard();
            }
            return InteractionResult.SUCCESS;
        });

        ServerTickEvents.END_SERVER_TICK.register(CobblemonPokeBallHandler::tickAll);

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (handler.getPlayer() instanceof ServerPlayer) {
                forceReleaseOnDisconnect(server, handler.getPlayer());
            }
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (UUID id : new ArrayList<>(ACTIVE_CAPTURES.keySet())) {
                ServerPlayer sp = server.getPlayerList().getPlayer(id);
                if (sp instanceof ServerPlayer) {
                    forceReleaseOnDisconnect(server, sp);
                }
            }
            ACTIVE_CAPTURES.clear();
            BALL_TO_PLAYER.clear();
            SAVED_GAMEMODES.clear();
            BREAKOUT_COOLDOWN_UNTIL.clear();
        });
    }

    public static void onPlayerUnmorphed(ServerPlayer player) {
        PokeBallCaptureState.CapturePhase phase = ACTIVE_CAPTURES.get(player.getUUID());
        if (!(phase instanceof Object)) {
            return;
        }
        MinecraftServer server = player.level().getServer();
        if (phase instanceof PokeBallCaptureState.CapturePhase.PartyLinked linked) {
            Optional<CompoundTag> snap = CobblemonPartyBridge.snapshotAndRemoveProxy(server, linked.ownerId(), linked.proxyPokemonUuid());
            snap.ifPresent(tag -> SAVED_PLAYER_POKEMON_NBT.put(player.getUUID(), tag));
        } else if (phase instanceof PokeBallCaptureState.CapturePhase.NativeCapturing capturing) {
            discardEntityIfAlive(server, capturing.dimension(), capturing.proxyEntityId());
            discardEntityIfAlive(server, capturing.dimension(), capturing.ballEntityId());
        }
        TrainerRef trainerRef = TrainerRef.of(server.getPlayerList().getPlayer(phase.throwerId()));
        releaseCapturedPlayer(player, phase, BallEntityRef.Missing.INSTANCE, PokeBallCaptureState.ReleaseReason.UNMORPHED, trainerRef);
    }

    public static boolean isCobblemonPokeBall(Projectile projectile) {
        if (EMPTY_POKEBALL_CLASS.equals(projectile.getClass().getName())) {
            return true;
        }
        Identifier typeId = BuiltInRegistries.ENTITY_TYPE.getKey(projectile.getType());
        return "cobblemon".equals(typeId.getNamespace()) && typeId.getPath().contains("poke_ball");
    }

    public static boolean isCaptured(UUID playerId) {
        return ACTIVE_CAPTURES.containsKey(playerId);
    }

    public static boolean isTrackedCaptureBall(UUID ballEntityUuid) {
        return BALL_TO_PLAYER.containsKey(ballEntityUuid);
    }

    public static boolean shouldProtectCaptureBallFromDiscard(Entity entity) {
        return !entity.level().isClientSide() && BALL_TO_PLAYER.containsKey(entity.getUUID());
    }

    public static boolean isPokemonMorphed(UUID playerId) {
        return MorphManager.activeMorph(playerId) instanceof MorphManager.ActiveMorph.Morphed(Identifier mobId, _)
                && "cobblemon".equals(mobId.getNamespace());
    }

    public static boolean isPokemonMorphed(ServerPlayer player) {
        if (isPokemonMorphed(player.getUUID())) {
            return true;
        }
        net.minecraft.world.entity.LivingEntity shape = PlayerShape.getCurrentShape(player);
        if (shape instanceof net.minecraft.world.entity.LivingEntity living) {
            Identifier shapeId = BuiltInRegistries.ENTITY_TYPE.getKey(living.getType());
            return "cobblemon".equals(shapeId.getNamespace());
        }
        return false;
    }

    public static HitAction handlePokeBallHitPlayer(Projectile ball, ServerPlayer target) {
        if (target.level().isClientSide()) {
            return HitAction.Ignore.INSTANCE;
        }
        Entity owner = ball.getOwner();
        UUID throwerId = owner instanceof Object ? owner.getUUID() : new UUID(0L, 0L);
        long nowTick = target.level().getGameTime();
        long cooldownUntil = BREAKOUT_COOLDOWN_UNTIL.getOrDefault(target.getUUID(), 0L);
        PokeBallCaptureState.CaptureEligibility eligibility = PokeBallCaptureState.evaluateHit(
                isPokemonMorphed(target),
                ACTIVE_CAPTURES.containsKey(target.getUUID()),
                owner instanceof Object && owner.getUUID().equals(target.getUUID()),
                target.isAlive() && !target.isSpectator(),
                nowTick < cooldownUntil
        );
        if (!(eligibility instanceof PokeBallCaptureState.CaptureEligibility.Allowed)) {
            return HitAction.Ignore.INSTANCE;
        }

        String ballId = resolvePokeBallId(ball);
        float hpRatio = target.getMaxHealth() > 0.0f ? (target.getHealth() / target.getMaxHealth()) : 1.0f;
        Vec3 pos = target.position();

        if (owner instanceof ServerPlayer) {
            String variant = resolveMorphVariant(target);
            String speciesToken = PokeBallCaptureState.extractSpeciesToken(variant);
            boolean shiny = PokeBallCaptureState.isShinyVariant(variant);
            CompoundTag savedTag = SAVED_PLAYER_POKEMON_NBT.get(target.getUUID());
            CobblemonPartyBridge.SavedPokemonData savedData = savedTag instanceof CompoundTag
                    ? new CobblemonPartyBridge.SavedPokemonData.Restored(savedTag)
                    : CobblemonPartyBridge.SavedPokemonData.Fresh.INSTANCE;
            if (!speciesToken.isEmpty()
                    && CobblemonPartyBridge.spawnWildProxyForCapture(
                            target.level(),
                            target,
                            variant,
                            speciesToken,
                            shiny,
                            hpRatio,
                            savedData
                    ) instanceof CobblemonPartyBridge.WildProxySpawn.Spawned(
                            Entity proxyEntity,
                            UUID proxyPokemonUuid,
                            String resolvedSpecies
                    )) {
                enterSpectatorCaptureState(target);
                ACTIVE_CAPTURES.put(target.getUUID(), new PokeBallCaptureState.CapturePhase.NativeCapturing(
                        throwerId,
                        ball.getUUID(),
                        proxyEntity.getUUID(),
                        proxyPokemonUuid,
                        ballId,
                        resolvedSpecies,
                        target.level().dimension(),
                        pos,
                        0,
                        0
                ));
                String ballName = PokeBallCaptureState.formatBallName(ballId);
                target.sendOverlayMessage(Component.literal("Pulled into a " + ballName + "...").withStyle(ChatFormatting.RED));
                return new HitAction.RedirectToProxy(proxyEntity);
            }
        }

        double catchChance = PokeBallCaptureState.computeCatchChance(ballId, hpRatio);
        ball.setDeltaMovement(Vec3.ZERO);
        ball.setNoGravity(true);
        ball.setPos(pos.x, pos.y + 0.25, pos.z);
        trySetCaptureState(ball, "SHAKE");

        PokeBallCaptureState.CapturePhase.Shaking shaking = new PokeBallCaptureState.CapturePhase.Shaking(
                throwerId,
                ball.getUUID(),
                ballId,
                target.level().dimension(),
                new Vec3(pos.x, pos.y + 0.25, pos.z),
                0,
                0,
                PokeBallCaptureState.SHAKES_TO_CAPTURE,
                catchChance
        );
        ACTIVE_CAPTURES.put(target.getUUID(), shaking);
        BALL_TO_PLAYER.put(ball.getUUID(), target.getUUID());

        target.stopRiding();
        target.setDeltaMovement(Vec3.ZERO);
        target.setNoGravity(true);
        target.setInvisible(true);
        target.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 30, 4, true, false, false));
        target.teleportTo(pos.x, pos.y + 0.25, pos.z);

        ServerLevel sl = target.level();
        playWorldSound(sl, pos, SoundEvents.ENDER_PEARL_THROW, 0.9f, 1.35f);
        BioSpliceParticles.send(sl, new DustParticleOptions(0xEF4444, 1.35f),
                pos.x, pos.y + 0.5, pos.z, 18, 0.35, 0.4, 0.35, 0.02);

        String ballName = PokeBallCaptureState.formatBallName(ballId);
        target.sendOverlayMessage(Component.literal("Pulled into a " + ballName + "...").withStyle(ChatFormatting.RED));
        if (owner instanceof ServerPlayer thrower) {
            thrower.sendOverlayMessage(Component.literal("Attempting to catch " + target.getName().getString() + "...").withStyle(ChatFormatting.AQUA));
        }
        return HitAction.HandledFallback.INSTANCE;
    }

    private static void tickAll(MinecraftServer server) {
        if (ACTIVE_CAPTURES.isEmpty()) {
            return;
        }
        List<UUID> ids = new ArrayList<>(ACTIVE_CAPTURES.keySet());
        for (UUID id : ids) {
            PokeBallCaptureState.CapturePhase phase = ACTIVE_CAPTURES.get(id);
            if (!(phase instanceof Object)) {
                continue;
            }
            ServerPlayer target = server.getPlayerList().getPlayer(id);
            if (!(target instanceof Object) || !target.isAlive()) {
                ACTIVE_CAPTURES.remove(id);
                BALL_TO_PLAYER.remove(phase.ballEntityId());
                continue;
            }
            ServerLevel level = target.level();
            boolean stillPokemon = isPokemonMorphed(target);

            switch (phase) {
                case PokeBallCaptureState.CapturePhase.NativeCapturing capturing -> {
                    tickNativeCapturing(server, target, capturing, stillPokemon);
                }
                case PokeBallCaptureState.CapturePhase.Shaking shaking -> {
                    boolean sameDim = level.dimension().equals(shaking.dimension());
                    BallEntityRef ballRef = BallEntityRef.resolve(level, sameDim, shaking.ballEntityId());
                    double roll = target.getRandom().nextDouble();
                    PokeBallCaptureState.CaptureTickOutcome outcome = PokeBallCaptureState.stepShaking(
                            shaking, stillPokemon, sameDim, ballRef.isPresent(), roll
                    );
                    handleBallOutcome(server, target, ballRef, shaking, outcome);
                }
                case PokeBallCaptureState.CapturePhase.Captured captured -> {
                    boolean sameDim = level.dimension().equals(captured.dimension());
                    BallEntityRef ballRef = BallEntityRef.resolve(level, sameDim, captured.ballEntityId());
                    PokeBallCaptureState.CaptureTickOutcome outcome = PokeBallCaptureState.stepCaptured(
                            captured, stillPokemon, sameDim, ballRef.isPresent(), target.isShiftKeyDown(), false
                    );
                    handleBallOutcome(server, target, ballRef, captured, outcome);
                }
                case PokeBallCaptureState.CapturePhase.PartyLinked linked -> {
                    tickPartyLinked(server, target, linked, stillPokemon);
                }
            }
        }
    }

    private static void tickNativeCapturing(
            MinecraftServer server,
            ServerPlayer target,
            PokeBallCaptureState.CapturePhase.NativeCapturing capturing,
            boolean stillPokemon
    ) {
        ServerLevel level = target.level();
        boolean sameDim = level.dimension().equals(capturing.dimension());
        BallEntityRef ballRef = BallEntityRef.resolve(level, sameDim, capturing.ballEntityId());
        Entity proxyEntity = sameDim ? level.getEntity(capturing.proxyEntityId()) : null;
        Vec3 currentBallPos = ballRef instanceof BallEntityRef.Live(Entity liveBall)
                ? liveBall.position()
                : capturing.ballPos();
        Vec3 proxyExitPos = proxyEntity instanceof Entity && proxyEntity.isAlive()
                ? proxyEntity.position()
                : currentBallPos;
        PokeBallCaptureState.NativeFutureStatus futureStatus = ballRef instanceof BallEntityRef.Live(Entity liveBall)
                ? CobblemonPartyBridge.readCaptureFutureStatus(liveBall)
                : PokeBallCaptureState.NativeFutureStatus.PENDING;

        CobblemonPartyBridge.ProxyLookup lookup = CobblemonPartyBridge.findProxyAcrossOnlineTrainers(
                server, capturing.throwerId(), capturing.proxyPokemonUuid()
        );
        boolean proxyInStorage = lookup instanceof CobblemonPartyBridge.ProxyLookup.Found;
        PokeBallCaptureState.StorageKind resolvedStorageKind = PokeBallCaptureState.StorageKind.PARTY;
        UUID resolvedOwnerId = capturing.throwerId();
        String resolvedSpecies = capturing.syncedSpecies();
        if (lookup instanceof CobblemonPartyBridge.ProxyLookup.Found found) {
            resolvedOwnerId = found.ownerId();
            resolvedSpecies = found.speciesPath();
            resolvedStorageKind = found.storageKind();
        }

        PokeBallCaptureState.NativeCaptureOutcome outcome = PokeBallCaptureState.stepNativeCapturing(
                capturing,
                stillPokemon,
                sameDim,
                ballRef.isPresent(),
                futureStatus,
                proxyInStorage,
                resolvedStorageKind,
                resolvedOwnerId,
                resolvedSpecies,
                currentBallPos,
                proxyExitPos
        );

        switch (outcome) {
            case PokeBallCaptureState.NativeCaptureOutcome.ContinueCapturing(var next) -> {
                ACTIVE_CAPTURES.put(target.getUUID(), next);
                if (target.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
                    target.setGameMode(GameType.SPECTATOR);
                }
                target.setCamera(target);
                double watchX = next.ballPos().x;
                double watchY = next.ballPos().y + 0.6;
                double watchZ = next.ballPos().z;
                if (sameDim && target.distanceToSqr(watchX, watchY, watchZ) > 9.0) {
                    target.teleportTo(level, watchX, watchY, watchZ, Set.of(), target.getYRot(), target.getXRot(), false);
                }
            }
            case PokeBallCaptureState.NativeCaptureOutcome.CaughtIntoParty(var linked) -> {
                if (proxyEntity instanceof Entity && proxyEntity.isAlive()) {
                    proxyEntity.discard();
                }
                TrainerRef ownerRef = TrainerRef.of(server.getPlayerList().getPlayer(linked.ownerId()));
                PokeBallCaptureState.CapturePhase.PartyLinked initialLinked = linked;
                if (linked.storageKind() == PokeBallCaptureState.StorageKind.PC_BOX
                        && ownerRef instanceof TrainerRef.Online(ServerPlayer ownerPlayer)
                        && CobblemonPartyBridge.resolveActivePcAnchor(ownerPlayer)
                                instanceof CobblemonPartyBridge.PcAnchorLookup.AtBlock(ResourceKey<Level> pcDim, Vec3 pcPos)) {
                    initialLinked = new PokeBallCaptureState.CapturePhase.PartyLinked(
                            linked.ownerId(),
                            linked.proxyPokemonUuid(),
                            linked.pokeBallId(),
                            linked.syncedSpecies(),
                            PokeBallCaptureState.StorageKind.PC_BOX,
                            pcDim,
                            pcPos,
                            0,
                            0,
                            false
                    );
                }
                ACTIVE_CAPTURES.put(target.getUUID(), initialLinked);
                if (initialLinked.storageKind() == PokeBallCaptureState.StorageKind.PC_BOX) {
                    anchorSpectatorToPosition(server, target, initialLinked.dimension(), initialLinked.ballPos());
                    target.sendOverlayMessage(Component.literal(
                            "Caught by " + ownerRef.nameOr("a trainer") + " and sent to their PC box!"
                    ).withStyle(ChatFormatting.YELLOW));
                } else {
                    if (ownerRef instanceof TrainerRef.Online(ServerPlayer ownerPlayer)) {
                        syncSpectatorCamera(target, ownerPlayer);
                    }
                    String ballName = PokeBallCaptureState.formatBallName(initialLinked.pokeBallId());
                    target.sendOverlayMessage(Component.literal(
                            "Caught in " + ownerRef.nameOr("a trainer") + "'s " + ballName + "!"
                    ).withStyle(ChatFormatting.GOLD));
                }
            }
            case PokeBallCaptureState.NativeCaptureOutcome.BrokeFree(Vec3 exitPos) -> {
                if (proxyEntity instanceof Entity && proxyEntity.isAlive()) {
                    proxyEntity.discard();
                }
                TrainerRef trainerRef = TrainerRef.of(server.getPlayerList().getPlayer(capturing.throwerId()));
                releaseCapturedPlayerAt(target, capturing, exitPos, PokeBallCaptureState.ReleaseReason.BROKE_OUT_ROLL, trainerRef);
            }
            case PokeBallCaptureState.NativeCaptureOutcome.Abort(var reason, Vec3 exitPos) -> {
                if (proxyEntity instanceof Entity && proxyEntity.isAlive()) {
                    proxyEntity.discard();
                }
                if (ballRef instanceof BallEntityRef.Live(Entity liveBall)) {
                    liveBall.discard();
                }
                TrainerRef trainerRef = TrainerRef.of(server.getPlayerList().getPlayer(capturing.throwerId()));
                releaseCapturedPlayerAt(target, capturing, exitPos, reason, trainerRef);
            }
        }
    }

    private static void tickPartyLinked(
            MinecraftServer server,
            ServerPlayer target,
            PokeBallCaptureState.CapturePhase.PartyLinked linked,
            boolean stillPokemon
    ) {
        CobblemonPartyBridge.ProxyLookup lookup = CobblemonPartyBridge.findProxyAcrossOnlineTrainers(
                server, linked.ownerId(), linked.proxyPokemonUuid()
        );
        boolean proxyInStorage = lookup instanceof CobblemonPartyBridge.ProxyLookup.Found;
        PokeBallCaptureState.StorageKind currentStorageKind = linked.storageKind();
        UUID currentOwnerId = linked.ownerId();
        String currentSpecies = linked.syncedSpecies();
        CobblemonPartyBridge.LiveProxyEntity liveRef = CobblemonPartyBridge.LiveProxyEntity.InBall.INSTANCE;
        float proxyHpRatio = -1.0f;
        if (lookup instanceof CobblemonPartyBridge.ProxyLookup.Found found) {
            currentOwnerId = found.ownerId();
            currentSpecies = found.speciesPath();
            currentStorageKind = found.storageKind();
            liveRef = found.liveEntity();
            proxyHpRatio = found.healthRatio();
        }

        TrainerRef ownerRef = TrainerRef.of(server.getPlayerList().getPlayer(currentOwnerId));
        ResourceKey<Level> anchorDim = linked.dimension();
        Vec3 anchorPos = linked.ballPos();
        if (liveRef instanceof CobblemonPartyBridge.LiveProxyEntity.Deployed(Entity deployed)) {
            anchorDim = deployed.level().dimension();
            anchorPos = deployed.position();
        } else if (currentStorageKind == PokeBallCaptureState.StorageKind.PC_BOX) {
            if (linked.storageKind() != PokeBallCaptureState.StorageKind.PC_BOX
                    && ownerRef instanceof TrainerRef.Online(ServerPlayer ownerPlayer)) {
                if (CobblemonPartyBridge.resolveActivePcAnchor(ownerPlayer)
                        instanceof CobblemonPartyBridge.PcAnchorLookup.AtBlock(ResourceKey<Level> pcDim, Vec3 pcPos)) {
                    anchorDim = pcDim;
                    anchorPos = pcPos;
                } else {
                    anchorDim = ownerPlayer.level().dimension();
                    anchorPos = ownerPlayer.position().add(0.0, 0.5, 0.0);
                }
            }
        } else if (ownerRef instanceof TrainerRef.Online(ServerPlayer ownerPlayer)) {
            anchorDim = ownerPlayer.level().dimension();
            anchorPos = ownerPlayer.position();
        }

        PokeBallCaptureState.PartyTickOutcome outcome = PokeBallCaptureState.stepPartyLinked(
                linked,
                stillPokemon,
                proxyInStorage,
                currentStorageKind,
                currentOwnerId,
                currentSpecies,
                anchorDim,
                anchorPos,
                liveRef instanceof CobblemonPartyBridge.LiveProxyEntity.Deployed,
                target.isShiftKeyDown()
        );

        switch (outcome) {
            case PokeBallCaptureState.PartyTickOutcome.Synced(
                    var next, boolean ownerChanged, String evolvedSpecies, boolean sentOutChanged, boolean storageKindChanged, boolean strugglePulse
            ) -> {
                ACTIVE_CAPTURES.put(target.getUUID(), next);
                if (ownerChanged) {
                    target.sendOverlayMessage(Component.literal("Traded to " + ownerRef.nameOr("another trainer") + "!").withStyle(ChatFormatting.AQUA));
                }
                if (!evolvedSpecies.isEmpty()) {
                    if (MorphManager.evolveCobblemonMorph(target.level(), target, evolvedSpecies)) {
                        String pretty = PokeBallCaptureState.formatBallName(evolvedSpecies);
                        target.sendOverlayMessage(Component.literal("Evolved into " + pretty + "!").withStyle(ChatFormatting.GOLD));
                        BioSpliceParticles.send(target.level(), ParticleTypes.END_ROD,
                                anchorPos.x, anchorPos.y + 0.8, anchorPos.z, 20, 0.4, 0.5, 0.4, 0.04);
                    }
                }
                if (storageKindChanged) {
                    if (next.storageKind() == PokeBallCaptureState.StorageKind.PC_BOX) {
                        target.sendOverlayMessage(Component.literal("Stored inside a PC box").withStyle(ChatFormatting.YELLOW));
                    } else {
                        target.sendOverlayMessage(Component.literal("Moved into " + ownerRef.nameOr("your trainer") + "'s party").withStyle(ChatFormatting.AQUA));
                    }
                } else if (sentOutChanged) {
                    if (next.sentOut()) {
                        target.sendOverlayMessage(Component.literal("Sent out by " + ownerRef.nameOr("your trainer") + "!").withStyle(ChatFormatting.AQUA));
                    } else {
                        target.sendOverlayMessage(Component.literal("Recalled into Poké Ball").withStyle(ChatFormatting.GOLD));
                    }
                }
                if (proxyHpRatio >= 0.0f && target.isAlive()) {
                    float desiredHp = Math.max(1.0f, target.getMaxHealth() * proxyHpRatio);
                    if (Math.abs(target.getHealth() - desiredHp) > 1.5f) {
                        target.setHealth(desiredHp);
                    }
                }
                if (target.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
                    target.setGameMode(GameType.SPECTATOR);
                }
                if (liveRef instanceof CobblemonPartyBridge.LiveProxyEntity.Deployed(Entity deployed)) {
                    syncSpectatorCamera(target, deployed);
                } else if (next.storageKind() == PokeBallCaptureState.StorageKind.PC_BOX) {
                    anchorSpectatorToPosition(server, target, next.dimension(), next.ballPos());
                    if (!storageKindChanged && next.ticksLinked() % 40 == 0) {
                        target.sendOverlayMessage(Component.literal("Stored inside a PC box").withStyle(ChatFormatting.YELLOW));
                    }
                } else if (ownerRef instanceof TrainerRef.Online(ServerPlayer ownerPlayer)) {
                    syncSpectatorCamera(target, ownerPlayer);
                } else {
                    anchorSpectatorToPosition(server, target, next.dimension(), next.ballPos());
                }
                if (strugglePulse) {
                    playWorldSound(target.level(), anchorPos, SoundEvents.NOTE_BLOCK_HAT.value(), 0.65f, 1.25f);
                    BioSpliceParticles.send(target.level(), new DustParticleOptions(0xEF4444, 0.9f),
                            anchorPos.x, anchorPos.y + 0.4, anchorPos.z, 5, 0.2, 0.15, 0.2, 0.01);
                }
            }
            case PokeBallCaptureState.PartyTickOutcome.Release(var reason, Vec3 exitPos) -> {
                if (reason != PokeBallCaptureState.ReleaseReason.TRAINER_RELEASED) {
                    Optional<CompoundTag> snap = CobblemonPartyBridge.snapshotAndRemoveProxy(server, linked.ownerId(), linked.proxyPokemonUuid());
                    snap.ifPresent(tag -> SAVED_PLAYER_POKEMON_NBT.put(target.getUUID(), tag));
                }
                releaseCapturedPlayerAt(target, linked, exitPos, reason, ownerRef);
            }
        }
    }

    private static void handleBallOutcome(
            MinecraftServer server,
            ServerPlayer target,
            BallEntityRef ballRef,
            PokeBallCaptureState.CapturePhase prevPhase,
            PokeBallCaptureState.CaptureTickOutcome outcome
    ) {
        ServerLevel sl = target.level();
        switch (outcome) {
            case PokeBallCaptureState.CaptureTickOutcome.ContinueShaking(var next, boolean shakeJustTriggered) -> {
                ACTIVE_CAPTURES.put(target.getUUID(), next);
                holdInsideBall(target, ballRef, next.ballPos());
                if (shakeJustTriggered) {
                    playWorldSound(sl, next.ballPos(), SoundEvents.NOTE_BLOCK_HAT.value(), 0.85f, 0.85f + next.shakesCompleted() * 0.12f);
                    BioSpliceParticles.send(sl, new DustParticleOptions(0xF8FAFC, 1.0f),
                            next.ballPos().x, next.ballPos().y + 0.35, next.ballPos().z,
                            6, 0.2, 0.15, 0.2, 0.01);
                }
            }
            case PokeBallCaptureState.CaptureTickOutcome.ClickCaptured(var captured) -> {
                TrainerRef throwerRef = TrainerRef.of(server.getPlayerList().getPlayer(captured.throwerId()));
                boolean linkedToParty = false;
                if (throwerRef instanceof TrainerRef.Online(ServerPlayer thrower)) {
                    Optional<DnaVialComponent> dnaOpt = MorphManager.activeMorphDna(target.getUUID());
                    String variant = dnaOpt.map(DnaVialComponent::variant).orElse("");
                    if (variant.isBlank() && PlayerShape.getCurrentShape(target) instanceof net.minecraft.world.entity.LivingEntity shape) {
                        variant = MobCompatRegistry.extractVariant(shape);
                    }
                    String speciesToken = PokeBallCaptureState.extractSpeciesToken(variant);
                    boolean shiny = PokeBallCaptureState.isShinyVariant(variant);
                    CompoundTag savedTag = SAVED_PLAYER_POKEMON_NBT.get(target.getUUID());
                    CobblemonPartyBridge.SavedPokemonData savedData = savedTag instanceof CompoundTag
                            ? new CobblemonPartyBridge.SavedPokemonData.Restored(savedTag)
                            : CobblemonPartyBridge.SavedPokemonData.Fresh.INSTANCE;
                    if (!speciesToken.isEmpty()
                            && CobblemonPartyBridge.createAndAddToParty(thrower, target, speciesToken, shiny, savedData, ballRef.toPokeBallSource())
                                    instanceof CobblemonPartyBridge.PartyAddResult.Added(UUID proxyUuid, String resolvedSpecies)) {
                        BALL_TO_PLAYER.remove(captured.ballEntityId());
                        if (ballRef instanceof BallEntityRef.Live(Entity liveBall)) {
                            liveBall.discard();
                        }
                        PokeBallCaptureState.CapturePhase.PartyLinked linked = new PokeBallCaptureState.CapturePhase.PartyLinked(
                                thrower.getUUID(),
                                proxyUuid,
                                captured.pokeBallId(),
                                resolvedSpecies,
                                PokeBallCaptureState.StorageKind.PARTY,
                                thrower.level().dimension(),
                                thrower.position(),
                                0,
                                0,
                                false
                        );
                        ACTIVE_CAPTURES.put(target.getUUID(), linked);
                        enterSpectatorCaptureState(target);
                        syncSpectatorCamera(target, thrower);
                        linkedToParty = true;
                        playWorldSound(sl, captured.ballPos(), SoundEvents.PLAYER_LEVELUP, 0.8f, 1.35f);
                        BioSpliceParticles.send(sl, ParticleTypes.HAPPY_VILLAGER,
                                captured.ballPos().x, captured.ballPos().y + 0.45, captured.ballPos().z,
                                14, 0.3, 0.25, 0.3, 0.02);
                        String ballName = PokeBallCaptureState.formatBallName(captured.pokeBallId());
                        target.sendOverlayMessage(Component.literal("Caught in " + thrower.getName().getString() + "'s " + ballName + "!").withStyle(ChatFormatting.GOLD));
                        thrower.sendOverlayMessage(Component.literal("Gotcha! " + target.getName().getString() + " joined your Cobblemon party!").withStyle(ChatFormatting.GREEN));
                    }
                }
                if (!linkedToParty) {
                    ACTIVE_CAPTURES.put(target.getUUID(), captured);
                    holdInsideBall(target, ballRef, captured.ballPos());
                    if (ballRef instanceof BallEntityRef.Live(Entity liveBall)) {
                        trySetCaptureState(liveBall, "CAPTURED");
                    }
                    playWorldSound(sl, captured.ballPos(), SoundEvents.PLAYER_LEVELUP, 0.8f, 1.35f);
                    BioSpliceParticles.send(sl, ParticleTypes.HAPPY_VILLAGER,
                            captured.ballPos().x, captured.ballPos().y + 0.45, captured.ballPos().z,
                            12, 0.3, 0.25, 0.3, 0.02);
                    String ballName = PokeBallCaptureState.formatBallName(captured.pokeBallId());
                    target.sendOverlayMessage(Component.literal("Caught in a " + ballName + "!").withStyle(ChatFormatting.GOLD));
                    if (throwerRef instanceof TrainerRef.Online(ServerPlayer thrower)) {
                        thrower.sendOverlayMessage(Component.literal("Gotcha! Caught " + target.getName().getString() + " — right-click the ball to release.").withStyle(ChatFormatting.GREEN));
                    }
                }
            }
            case PokeBallCaptureState.CaptureTickOutcome.StayCaptured(var next, boolean strugglePulse) -> {
                ACTIVE_CAPTURES.put(target.getUUID(), next);
                holdInsideBall(target, ballRef, next.ballPos());
                if (strugglePulse) {
                    playWorldSound(sl, next.ballPos(), SoundEvents.NOTE_BLOCK_HAT.value(), 0.65f, 1.25f);
                    BioSpliceParticles.send(sl, new DustParticleOptions(0xEF4444, 0.9f),
                            next.ballPos().x, next.ballPos().y + 0.35, next.ballPos().z,
                            5, 0.18, 0.12, 0.18, 0.01);
                }
            }
            case PokeBallCaptureState.CaptureTickOutcome.Release(var reason, Vec3 exitPos) -> {
                TrainerRef throwerRef = TrainerRef.of(server.getPlayerList().getPlayer(prevPhase.throwerId()));
                releaseCapturedPlayer(target, prevPhase, ballRef, reason, throwerRef);
            }
        }
    }

    private static void enterSpectatorCaptureState(ServerPlayer target) {
        GameType prevMode = target.gameMode.getGameModeForPlayer();
        if (prevMode == GameType.SPECTATOR) {
            prevMode = GameType.SURVIVAL;
        }
        SAVED_GAMEMODES.putIfAbsent(target.getUUID(), prevMode);
        target.stopRiding();
        target.setDeltaMovement(Vec3.ZERO);
        target.setNoGravity(false);
        target.setInvisible(false);
        target.setGameMode(GameType.SPECTATOR);
        target.setCamera(target);
    }

    private static void restoreCapturedPlayerMode(ServerPlayer target) {
        target.setCamera(target);
        target.setInvisible(false);
        target.setNoGravity(false);
        target.setDeltaMovement(Vec3.ZERO);
        GameType saved = SAVED_GAMEMODES.remove(target.getUUID());
        if (saved != null) {
            target.setGameMode(saved);
        }
    }

    private static void anchorSpectatorToPosition(
            MinecraftServer server,
            ServerPlayer spectator,
            ResourceKey<Level> targetDim,
            Vec3 targetPos
    ) {
        spectator.setCamera(spectator);
        if (server.getLevel(targetDim) instanceof ServerLevel targetLevel) {
            if (spectator.level() != targetLevel || spectator.distanceToSqr(targetPos.x, targetPos.y, targetPos.z) > 0.25) {
                spectator.teleportTo(
                        targetLevel,
                        targetPos.x,
                        targetPos.y,
                        targetPos.z,
                        Set.of(),
                        spectator.getYRot(),
                        spectator.getXRot(),
                        false
                );
            }
        }
    }

    private static void syncSpectatorCamera(ServerPlayer spectator, Entity focusEntity) {
        if (focusEntity.level() instanceof ServerLevel focusLevel) {
            if (spectator.level() != focusLevel) {
                spectator.teleportTo(
                        focusLevel,
                        focusEntity.getX(),
                        focusEntity.getY(),
                        focusEntity.getZ(),
                        Set.of(),
                        focusEntity.getYRot(),
                        focusEntity.getXRot(),
                        false
                );
            }
            spectator.setCamera(focusEntity);
        }
    }

    private static String resolveMorphVariant(ServerPlayer target) {
        Optional<DnaVialComponent> dnaOpt = MorphManager.activeMorphDna(target.getUUID());
        String variant = dnaOpt.map(DnaVialComponent::variant).orElse("");
        if (variant.isBlank() && PlayerShape.getCurrentShape(target) instanceof net.minecraft.world.entity.LivingEntity shape) {
            variant = MobCompatRegistry.extractVariant(shape);
        }
        return variant;
    }

    private static void discardEntityIfAlive(MinecraftServer server, ResourceKey<Level> dimension, UUID entityId) {
        if (server.getLevel(dimension) instanceof ServerLevel lvl) {
            Entity found = lvl.getEntity(entityId);
            if (found != null && found.isAlive()) {
                found.discard();
            }
        }
    }

    private static void releaseCapturedPlayerAt(
            ServerPlayer target,
            PokeBallCaptureState.CapturePhase phase,
            Vec3 exitPos,
            PokeBallCaptureState.ReleaseReason reason,
            TrainerRef trainerRef
    ) {
        ACTIVE_CAPTURES.remove(target.getUUID());
        BALL_TO_PLAYER.remove(phase.ballEntityId());
        if (reason == PokeBallCaptureState.ReleaseReason.BROKE_OUT_ROLL
                || reason == PokeBallCaptureState.ReleaseReason.PLAYER_BROKE_FREE) {
            BREAKOUT_COOLDOWN_UNTIL.put(target.getUUID(), target.level().getGameTime() + PokeBallCaptureState.BREAKOUT_COOLDOWN_TICKS);
        }
        restoreCapturedPlayerMode(target);
        if (reason != PokeBallCaptureState.ReleaseReason.DIMENSION_CHANGED) {
            target.teleportTo(target.level(), exitPos.x, exitPos.y + 0.15, exitPos.z, Set.of(), target.getYRot(), target.getXRot(), true);
        }
        ServerLevel sl = target.level();
        if (reason != PokeBallCaptureState.ReleaseReason.BROKE_OUT_ROLL) {
            playWorldSound(sl, exitPos, SoundEvents.ENDER_EYE_DEATH, 0.9f, 1.2f);
            BioSpliceParticles.send(sl, new DustParticleOptions(0xF8FAFC, 1.35f),
                    exitPos.x, exitPos.y + 0.5, exitPos.z, 16, 0.35, 0.4, 0.35, 0.02);
        }

        String targetMsg = switch (reason) {
            case BROKE_OUT_ROLL -> "You broke free of the Poké Ball!";
            case PLAYER_BROKE_FREE -> "You wiggled free of the Poké Ball!";
            case TRAINER_RELEASED -> "Released back into the wild!";
            case UNMORPHED -> "Released from the Poké Ball (unmorphed)";
            case DIMENSION_CHANGED, BALL_DESTROYED -> "Released from the Poké Ball";
        };
        target.sendOverlayMessage(Component.literal(targetMsg).withStyle(ChatFormatting.YELLOW));
        if (trainerRef instanceof TrainerRef.Online(ServerPlayer trainer) && trainer != target) {
            String trainerMsg = switch (reason) {
                case BROKE_OUT_ROLL -> target.getName().getString() + " broke free!";
                case PLAYER_BROKE_FREE -> target.getName().getString() + " broke out of your party!";
                case TRAINER_RELEASED -> "Released " + target.getName().getString() + "!";
                case UNMORPHED, DIMENSION_CHANGED, BALL_DESTROYED -> target.getName().getString() + " left the Poké Ball.";
            };
            trainer.sendOverlayMessage(Component.literal(trainerMsg).withStyle(ChatFormatting.YELLOW));
        }
    }

    private static void holdPlayerAt(ServerPlayer target, Vec3 pos) {
        target.setDeltaMovement(Vec3.ZERO);
        target.setNoGravity(true);
        target.setInvisible(true);
        target.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 30, 4, true, false, false));
        if (target.distanceToSqr(pos.x, pos.y, pos.z) > 0.25) {
            target.teleportTo(pos.x, pos.y, pos.z);
        }
    }

    private static void holdInsideBall(ServerPlayer target, BallEntityRef ballRef, Vec3 pos) {
        if (ballRef instanceof BallEntityRef.Live(Entity ballEntity)) {
            ballEntity.setDeltaMovement(Vec3.ZERO);
            ballEntity.setNoGravity(true);
            ballEntity.setPos(pos.x, pos.y, pos.z);
        }
        holdPlayerAt(target, pos);
    }

    private static void releaseCapturedPlayer(
            ServerPlayer target,
            PokeBallCaptureState.CapturePhase phase,
            BallEntityRef ballRef,
            PokeBallCaptureState.ReleaseReason reason,
            TrainerRef trainerRef
    ) {
        ACTIVE_CAPTURES.remove(target.getUUID());
        BALL_TO_PLAYER.remove(phase.ballEntityId());
        if (reason == PokeBallCaptureState.ReleaseReason.BROKE_OUT_ROLL
                || reason == PokeBallCaptureState.ReleaseReason.PLAYER_BROKE_FREE) {
            BREAKOUT_COOLDOWN_UNTIL.put(target.getUUID(), target.level().getGameTime() + PokeBallCaptureState.BREAKOUT_COOLDOWN_TICKS);
        }
        restoreCapturedPlayerMode(target);
        Vec3 exitPos = trainerRef instanceof TrainerRef.Online(ServerPlayer t) && t.level().dimension().equals(target.level().dimension())
                ? t.position()
                : phase.ballPos();
        if (reason != PokeBallCaptureState.ReleaseReason.DIMENSION_CHANGED) {
            target.teleportTo(exitPos.x, exitPos.y + 0.15, exitPos.z);
        }
        if (ballRef instanceof BallEntityRef.Live(Entity ballEntity)) {
            if (reason == PokeBallCaptureState.ReleaseReason.TRAINER_RELEASED
                    && trainerRef instanceof TrainerRef.Online(ServerPlayer trainer)
                    && !trainer.isCreative()) {
                ItemStack returned = resolvePokeBallStack(ballEntity);
                if (!returned.isEmpty() && !trainer.getInventory().add(returned)) {
                    net.minecraft.world.Containers.dropItemStack(trainer.level(), trainer.getX(), trainer.getY(), trainer.getZ(), returned);
                }
            }
            ballEntity.discard();
        }
        ServerLevel sl = target.level();
        playWorldSound(sl, exitPos, SoundEvents.ENDER_EYE_DEATH, 0.9f, 1.2f);
        BioSpliceParticles.send(sl, new DustParticleOptions(0xF8FAFC, 1.35f),
                exitPos.x, exitPos.y + 0.5, exitPos.z, 16, 0.35, 0.4, 0.35, 0.02);

        String targetMsg = switch (reason) {
            case BROKE_OUT_ROLL -> "You broke free of the Poké Ball!";
            case PLAYER_BROKE_FREE -> "You wiggled free of the Poké Ball!";
            case TRAINER_RELEASED -> "Released back into the wild!";
            case UNMORPHED -> "Released from the Poké Ball (unmorphed)";
            case DIMENSION_CHANGED, BALL_DESTROYED -> "Released from the Poké Ball";
        };
        target.sendOverlayMessage(Component.literal(targetMsg).withStyle(ChatFormatting.YELLOW));
        if (trainerRef instanceof TrainerRef.Online(ServerPlayer trainer) && trainer != target) {
            String trainerMsg = switch (reason) {
                case BROKE_OUT_ROLL -> target.getName().getString() + " broke free!";
                case PLAYER_BROKE_FREE -> target.getName().getString() + " broke out of your party!";
                case TRAINER_RELEASED -> "Released " + target.getName().getString() + "!";
                case UNMORPHED, DIMENSION_CHANGED, BALL_DESTROYED -> target.getName().getString() + " left the Poké Ball.";
            };
            trainer.sendOverlayMessage(Component.literal(trainerMsg).withStyle(ChatFormatting.YELLOW));
        }
    }

    private static void forceReleaseOnDisconnect(MinecraftServer server, ServerPlayer player) {
        PokeBallCaptureState.CapturePhase phase = ACTIVE_CAPTURES.remove(player.getUUID());
        if (!(phase instanceof Object)) {
            return;
        }
        BALL_TO_PLAYER.remove(phase.ballEntityId());
        restoreCapturedPlayerMode(player);
        if (phase instanceof PokeBallCaptureState.CapturePhase.PartyLinked linked) {
            Optional<CompoundTag> snap = CobblemonPartyBridge.snapshotAndRemoveProxy(server, linked.ownerId(), linked.proxyPokemonUuid());
            snap.ifPresent(tag -> SAVED_PLAYER_POKEMON_NBT.put(player.getUUID(), tag));
        } else if (phase instanceof PokeBallCaptureState.CapturePhase.NativeCapturing capturing) {
            discardEntityIfAlive(server, capturing.dimension(), capturing.proxyEntityId());
            discardEntityIfAlive(server, capturing.dimension(), capturing.ballEntityId());
        } else {
            Entity ball = player.level().getEntity(phase.ballEntityId());
            if (ball instanceof Object) {
                ball.discard();
            }
        }
    }

    private static String resolvePokeBallId(Entity ball) {
        try {
            if (CobblemonPartyBridge.ReflectedHandle.of(ball).callNoArg("getPokeBall").callNoArg("getName")
                    instanceof CobblemonPartyBridge.ReflectedHandle.Present(Object name)) {
                return name.toString();
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return "poke_ball";
    }

    private static ItemStack resolvePokeBallStack(Entity ball) {
        try {
            return CobblemonPartyBridge.ReflectedHandle.of(ball)
                    .callNoArg("getPokeBall")
                    .call("stack", new Class<?>[]{int.class}, new Object[]{1})
                    .as(ItemStack.class)
                    .orElse(ItemStack.EMPTY);
        } catch (ReflectiveOperationException ignored) {
        }
        return ItemStack.EMPTY;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void trySetCaptureState(Entity ball, String enumName) {
        try {
            Class<?> stateCls = Class.forName(EMPTY_POKEBALL_CLASS + "$CaptureState", false, ball.getClass().getClassLoader());
            if (stateCls.isEnum()) {
                Object value = Enum.valueOf((Class<? extends Enum>) stateCls, enumName);
                Method setter = ball.getClass().getMethod("setCaptureState", stateCls);
                setter.invoke(ball, value);
            }
        } catch (ReflectiveOperationException | IllegalArgumentException ignored) {
        }
    }
}

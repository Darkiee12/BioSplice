package dev.biosplice.compat.cobblemon;

import dev.biosplice.config.BioSpliceParticles;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.morph.MorphManager;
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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class CobblemonPokeBallHandler {
    private static final String EMPTY_POKEBALL_CLASS = "com.cobblemon.mod.common.entity.pokeball.EmptyPokeBallEntity";
    private static final Map<UUID, PokeBallCaptureState.CapturePhase> ACTIVE_CAPTURES = new HashMap<>();
    private static final Map<UUID, UUID> BALL_TO_PLAYER = new HashMap<>();
    private static final Map<UUID, Long> BREAKOUT_COOLDOWN_UNTIL = new HashMap<>();
    private static final Map<UUID, CompoundTag> SAVED_PLAYER_POKEMON_NBT = new HashMap<>();

    private CobblemonPokeBallHandler() {}

    public static void init() {
        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (hand != InteractionHand.MAIN_HAND || world.isClientSide() || !(player instanceof ServerPlayer actor)) {
                return InteractionResult.PASS;
            }
            UUID capturedPlayerId = BALL_TO_PLAYER.get(entity.getUUID());
            if (capturedPlayerId == null) {
                return InteractionResult.PASS;
            }
            PokeBallCaptureState.CapturePhase phase = ACTIVE_CAPTURES.get(capturedPlayerId);
            if (!(phase instanceof PokeBallCaptureState.CapturePhase.Captured captured)) {
                return InteractionResult.SUCCESS;
            }
            ServerPlayer trapped = actor.level().getServer().getPlayerList().getPlayer(capturedPlayerId);
            if (trapped != null) {
                releaseCapturedPlayer(trapped, captured, entity, PokeBallCaptureState.ReleaseReason.TRAINER_RELEASED, actor);
            } else {
                ACTIVE_CAPTURES.remove(capturedPlayerId);
                BALL_TO_PLAYER.remove(entity.getUUID());
                entity.discard();
            }
            return InteractionResult.SUCCESS;
        });

        ServerTickEvents.END_SERVER_TICK.register(CobblemonPokeBallHandler::tickAll);

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (handler.getPlayer() != null) {
                forceReleaseOnDisconnect(server, handler.getPlayer());
            }
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (UUID id : new ArrayList<>(ACTIVE_CAPTURES.keySet())) {
                ServerPlayer sp = server.getPlayerList().getPlayer(id);
                if (sp != null) {
                    forceReleaseOnDisconnect(server, sp);
                }
            }
            ACTIVE_CAPTURES.clear();
            BALL_TO_PLAYER.clear();
            BREAKOUT_COOLDOWN_UNTIL.clear();
        });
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

    public static boolean isPokemonMorphed(UUID playerId) {
        return MorphManager.activeMorph(playerId) instanceof MorphManager.ActiveMorph.Morphed(Identifier mobId, _)
                && "cobblemon".equals(mobId.getNamespace());
    }

    public static boolean onPokeBallHitPlayer(Projectile ball, ServerPlayer target) {
        if (target.level().isClientSide()) {
            return false;
        }
        Entity owner = ball.getOwner();
        UUID throwerId = owner != null ? owner.getUUID() : new UUID(0L, 0L);
        long nowTick = target.level().getGameTime();
        long cooldownUntil = BREAKOUT_COOLDOWN_UNTIL.getOrDefault(target.getUUID(), 0L);
        PokeBallCaptureState.CaptureEligibility eligibility = PokeBallCaptureState.evaluateHit(
                isPokemonMorphed(target.getUUID()),
                ACTIVE_CAPTURES.containsKey(target.getUUID()),
                owner != null && owner.getUUID().equals(target.getUUID()),
                target.isAlive() && !target.isSpectator(),
                nowTick < cooldownUntil
        );
        if (!(eligibility instanceof PokeBallCaptureState.CaptureEligibility.Allowed)) {
            return false;
        }
        String ballId = resolvePokeBallId(ball);
        float hpRatio = target.getMaxHealth() > 0.0f ? (target.getHealth() / target.getMaxHealth()) : 1.0f;
        double catchChance = PokeBallCaptureState.computeCatchChance(ballId, hpRatio);
        Vec3 pos = target.position();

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
        sl.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ENDER_PEARL_THROW, SoundSource.PLAYERS, 0.9f, 1.35f);
        BioSpliceParticles.send(sl, new DustParticleOptions(0xEF4444, 1.35f),
                pos.x, pos.y + 0.5, pos.z, 18, 0.35, 0.4, 0.35, 0.02);

        String ballName = PokeBallCaptureState.formatBallName(ballId);
        target.sendOverlayMessage(Component.literal("Pulled into a " + ballName + "...").withStyle(ChatFormatting.RED));
        if (owner instanceof ServerPlayer thrower) {
            thrower.sendOverlayMessage(Component.literal("Attempting to catch " + target.getName().getString() + "...").withStyle(ChatFormatting.AQUA));
        }
        return true;
    }

    private static void tickAll(MinecraftServer server) {
        if (ACTIVE_CAPTURES.isEmpty()) {
            return;
        }
        List<UUID> ids = new ArrayList<>(ACTIVE_CAPTURES.keySet());
        for (UUID id : ids) {
            PokeBallCaptureState.CapturePhase phase = ACTIVE_CAPTURES.get(id);
            if (phase == null) {
                continue;
            }
            ServerPlayer target = server.getPlayerList().getPlayer(id);
            if (target == null || !target.isAlive()) {
                ACTIVE_CAPTURES.remove(id);
                BALL_TO_PLAYER.remove(phase.ballEntityId());
                continue;
            }
            ServerLevel level = target.level();
            boolean stillPokemon = isPokemonMorphed(id);

            switch (phase) {
                case PokeBallCaptureState.CapturePhase.Shaking shaking -> {
                    boolean sameDim = level.dimension().equals(shaking.dimension());
                    Entity ballEntity = sameDim ? level.getEntity(shaking.ballEntityId()) : null;
                    boolean ballPresent = ballEntity != null && ballEntity.isAlive();
                    double roll = target.getRandom().nextDouble();
                    PokeBallCaptureState.CaptureTickOutcome outcome = PokeBallCaptureState.stepShaking(
                            shaking, stillPokemon, sameDim, ballPresent, roll
                    );
                    handleBallOutcome(server, target, ballEntity, shaking, outcome);
                }
                case PokeBallCaptureState.CapturePhase.Captured captured -> {
                    boolean sameDim = level.dimension().equals(captured.dimension());
                    Entity ballEntity = sameDim ? level.getEntity(captured.ballEntityId()) : null;
                    boolean ballPresent = ballEntity != null && ballEntity.isAlive();
                    PokeBallCaptureState.CaptureTickOutcome outcome = PokeBallCaptureState.stepCaptured(
                            captured, stillPokemon, sameDim, ballPresent, target.isShiftKeyDown(), false
                    );
                    handleBallOutcome(server, target, ballEntity, captured, outcome);
                }
                case PokeBallCaptureState.CapturePhase.PartyLinked linked -> {
                    tickPartyLinked(server, target, linked, stillPokemon);
                }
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
        UUID currentOwnerId = linked.ownerId();
        String currentSpecies = linked.syncedSpecies();
        Entity liveEntity = null;
        float proxyHpRatio = -1.0f;
        if (lookup instanceof CobblemonPartyBridge.ProxyLookup.Found found) {
            currentOwnerId = found.ownerId();
            currentSpecies = found.speciesPath();
            liveEntity = found.liveEntity();
            proxyHpRatio = found.healthRatio();
        }

        ServerPlayer ownerPlayer = server.getPlayerList().getPlayer(currentOwnerId);
        ResourceKey<Level> anchorDim = linked.dimension();
        Vec3 anchorPos = linked.ballPos();
        if (liveEntity != null) {
            anchorDim = liveEntity.level().dimension();
            anchorPos = liveEntity.position();
        } else if (ownerPlayer != null) {
            anchorDim = ownerPlayer.level().dimension();
            anchorPos = ownerPlayer.position();
        }

        PokeBallCaptureState.PartyTickOutcome outcome = PokeBallCaptureState.stepPartyLinked(
                linked,
                stillPokemon,
                proxyInStorage,
                currentOwnerId,
                currentSpecies,
                anchorDim,
                anchorPos,
                liveEntity != null,
                target.isShiftKeyDown()
        );

        switch (outcome) {
            case PokeBallCaptureState.PartyTickOutcome.Synced(
                    var next, boolean ownerChanged, String evolvedSpecies, boolean sentOutChanged, boolean strugglePulse
            ) -> {
                ACTIVE_CAPTURES.put(target.getUUID(), next);
                if (ownerChanged) {
                    String newOwnerName = ownerPlayer != null ? ownerPlayer.getName().getString() : "another trainer";
                    target.sendOverlayMessage(Component.literal("Traded to " + newOwnerName + "!").withStyle(ChatFormatting.AQUA));
                }
                if (!evolvedSpecies.isEmpty()) {
                    if (MorphManager.evolveCobblemonMorph(target.level(), target, evolvedSpecies)) {
                        String pretty = PokeBallCaptureState.formatBallName(evolvedSpecies);
                        target.sendOverlayMessage(Component.literal("Evolved into " + pretty + "!").withStyle(ChatFormatting.GOLD));
                        BioSpliceParticles.send(target.level(), ParticleTypes.END_ROD,
                                anchorPos.x, anchorPos.y + 0.8, anchorPos.z, 20, 0.4, 0.5, 0.4, 0.04);
                    }
                }
                if (sentOutChanged) {
                    if (next.sentOut()) {
                        target.sendOverlayMessage(Component.literal("Sent out! Hold Sneak to break free.").withStyle(ChatFormatting.AQUA));
                    } else {
                        target.sendOverlayMessage(Component.literal("Recalled into Poké Ball — hold Sneak to break free.").withStyle(ChatFormatting.GOLD));
                    }
                }
                if (proxyHpRatio >= 0.0f && target.isAlive()) {
                    float desiredHp = Math.max(1.0f, target.getMaxHealth() * proxyHpRatio);
                    if (Math.abs(target.getHealth() - desiredHp) > 1.5f) {
                        target.setHealth(desiredHp);
                    }
                }
                if (anchorDim.equals(target.level().dimension())) {
                    double yOffset = next.sentOut() ? 0.0 : 0.4;
                    holdPlayerAt(target, new Vec3(anchorPos.x, anchorPos.y + yOffset, anchorPos.z));
                }
                if (strugglePulse) {
                    target.level().playSound(null, anchorPos.x, anchorPos.y, anchorPos.z,
                            SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS, 0.65f, 1.25f);
                    BioSpliceParticles.send(target.level(), new DustParticleOptions(0xEF4444, 0.9f),
                            anchorPos.x, anchorPos.y + 0.4, anchorPos.z, 5, 0.2, 0.15, 0.2, 0.01);
                }
            }
            case PokeBallCaptureState.PartyTickOutcome.Release(var reason, Vec3 exitPos) -> {
                if (reason != PokeBallCaptureState.ReleaseReason.TRAINER_RELEASED) {
                    Optional<CompoundTag> snap = CobblemonPartyBridge.snapshotAndRemoveProxy(server, linked.ownerId(), linked.proxyPokemonUuid());
                    snap.ifPresent(tag -> SAVED_PLAYER_POKEMON_NBT.put(target.getUUID(), tag));
                }
                releaseCapturedPlayer(target, linked, null, reason, ownerPlayer);
            }
        }
    }

    private static void handleBallOutcome(
            MinecraftServer server,
            ServerPlayer target,
            @Nullable Entity ballEntity,
            PokeBallCaptureState.CapturePhase prevPhase,
            PokeBallCaptureState.CaptureTickOutcome outcome
    ) {
        ServerLevel sl = target.level();
        switch (outcome) {
            case PokeBallCaptureState.CaptureTickOutcome.ContinueShaking(var next, boolean shakeJustTriggered) -> {
                ACTIVE_CAPTURES.put(target.getUUID(), next);
                holdInsideBall(target, ballEntity, next.ballPos());
                if (shakeJustTriggered) {
                    sl.playSound(null, next.ballPos().x, next.ballPos().y, next.ballPos().z,
                            SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS, 0.85f, 0.85f + next.shakesCompleted() * 0.12f);
                    BioSpliceParticles.send(sl, new DustParticleOptions(0xF8FAFC, 1.0f),
                            next.ballPos().x, next.ballPos().y + 0.35, next.ballPos().z,
                            6, 0.2, 0.15, 0.2, 0.01);
                }
            }
            case PokeBallCaptureState.CaptureTickOutcome.ClickCaptured(var captured) -> {
                ServerPlayer thrower = server.getPlayerList().getPlayer(captured.throwerId());
                boolean linkedToParty = false;
                if (thrower != null) {
                    Optional<DnaVialComponent> dnaOpt = MorphManager.activeMorphDna(target.getUUID());
                    String variant = dnaOpt.map(DnaVialComponent::variant).orElse("");
                    String speciesToken = PokeBallCaptureState.extractSpeciesToken(variant);
                    boolean shiny = PokeBallCaptureState.isShinyVariant(variant);
                    CompoundTag savedNbt = SAVED_PLAYER_POKEMON_NBT.get(target.getUUID());
                    if (!speciesToken.isEmpty()
                            && CobblemonPartyBridge.createAndAddToParty(thrower, target, speciesToken, shiny, savedNbt, ballEntity)
                                    instanceof CobblemonPartyBridge.PartyAddResult.Added(UUID proxyUuid, String resolvedSpecies)) {
                        BALL_TO_PLAYER.remove(captured.ballEntityId());
                        if (ballEntity != null) {
                            ballEntity.discard();
                        }
                        PokeBallCaptureState.CapturePhase.PartyLinked linked = new PokeBallCaptureState.CapturePhase.PartyLinked(
                                thrower.getUUID(),
                                proxyUuid,
                                captured.pokeBallId(),
                                resolvedSpecies,
                                thrower.level().dimension(),
                                thrower.position(),
                                0,
                                0,
                                false
                        );
                        ACTIVE_CAPTURES.put(target.getUUID(), linked);
                        holdPlayerAt(target, thrower.position().add(0.0, 0.4, 0.0));
                        linkedToParty = true;
                        sl.playSound(null, captured.ballPos().x, captured.ballPos().y, captured.ballPos().z,
                                SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.35f);
                        BioSpliceParticles.send(sl, ParticleTypes.HAPPY_VILLAGER,
                                captured.ballPos().x, captured.ballPos().y + 0.45, captured.ballPos().z,
                                14, 0.3, 0.25, 0.3, 0.02);
                        String ballName = PokeBallCaptureState.formatBallName(captured.pokeBallId());
                        target.sendOverlayMessage(Component.literal("Caught in " + thrower.getName().getString() + "'s " + ballName + "! Hold Sneak to break free.").withStyle(ChatFormatting.GOLD));
                        thrower.sendOverlayMessage(Component.literal("Gotcha! " + target.getName().getString() + " joined your Cobblemon party!").withStyle(ChatFormatting.GREEN));
                    }
                }
                if (!linkedToParty) {
                    ACTIVE_CAPTURES.put(target.getUUID(), captured);
                    holdInsideBall(target, ballEntity, captured.ballPos());
                    if (ballEntity != null) {
                        trySetCaptureState(ballEntity, "CAPTURED");
                    }
                    sl.playSound(null, captured.ballPos().x, captured.ballPos().y, captured.ballPos().z,
                            SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.35f);
                    BioSpliceParticles.send(sl, ParticleTypes.HAPPY_VILLAGER,
                            captured.ballPos().x, captured.ballPos().y + 0.45, captured.ballPos().z,
                            12, 0.3, 0.25, 0.3, 0.02);
                    String ballName = PokeBallCaptureState.formatBallName(captured.pokeBallId());
                    target.sendOverlayMessage(Component.literal("Caught in a " + ballName + "! Hold Sneak to break free.").withStyle(ChatFormatting.GOLD));
                    if (thrower != null) {
                        thrower.sendOverlayMessage(Component.literal("Gotcha! Caught " + target.getName().getString() + " — right-click the ball to release.").withStyle(ChatFormatting.GREEN));
                    }
                }
            }
            case PokeBallCaptureState.CaptureTickOutcome.StayCaptured(var next, boolean strugglePulse) -> {
                ACTIVE_CAPTURES.put(target.getUUID(), next);
                holdInsideBall(target, ballEntity, next.ballPos());
                if (strugglePulse) {
                    sl.playSound(null, next.ballPos().x, next.ballPos().y, next.ballPos().z,
                            SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS, 0.65f, 1.25f);
                    BioSpliceParticles.send(sl, new DustParticleOptions(0xEF4444, 0.9f),
                            next.ballPos().x, next.ballPos().y + 0.35, next.ballPos().z,
                            5, 0.18, 0.12, 0.18, 0.01);
                }
            }
            case PokeBallCaptureState.CaptureTickOutcome.Release(var reason, Vec3 exitPos) -> {
                ServerPlayer thrower = server.getPlayerList().getPlayer(prevPhase.throwerId());
                releaseCapturedPlayer(target, prevPhase, ballEntity, reason, thrower);
            }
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

    private static void holdInsideBall(ServerPlayer target, @Nullable Entity ballEntity, Vec3 pos) {
        if (ballEntity != null) {
            ballEntity.setDeltaMovement(Vec3.ZERO);
            ballEntity.setNoGravity(true);
            ballEntity.setPos(pos.x, pos.y, pos.z);
        }
        holdPlayerAt(target, pos);
    }

    private static void releaseCapturedPlayer(
            ServerPlayer target,
            PokeBallCaptureState.CapturePhase phase,
            @Nullable Entity ballEntity,
            PokeBallCaptureState.ReleaseReason reason,
            @Nullable ServerPlayer trainer
    ) {
        ACTIVE_CAPTURES.remove(target.getUUID());
        BALL_TO_PLAYER.remove(phase.ballEntityId());
        if (reason == PokeBallCaptureState.ReleaseReason.BROKE_OUT_ROLL
                || reason == PokeBallCaptureState.ReleaseReason.PLAYER_BROKE_FREE) {
            BREAKOUT_COOLDOWN_UNTIL.put(target.getUUID(), target.level().getGameTime() + PokeBallCaptureState.BREAKOUT_COOLDOWN_TICKS);
        }
        target.setInvisible(false);
        target.setNoGravity(false);
        target.setDeltaMovement(Vec3.ZERO);
        Vec3 exitPos = trainer != null && trainer.level().dimension().equals(target.level().dimension())
                ? trainer.position()
                : phase.ballPos();
        if (reason != PokeBallCaptureState.ReleaseReason.DIMENSION_CHANGED) {
            target.teleportTo(exitPos.x, exitPos.y + 0.15, exitPos.z);
        }
        if (ballEntity != null) {
            if (reason == PokeBallCaptureState.ReleaseReason.TRAINER_RELEASED && trainer != null && !trainer.isCreative()) {
                ItemStack returned = resolvePokeBallStack(ballEntity);
                if (!returned.isEmpty() && !trainer.getInventory().add(returned)) {
                    net.minecraft.world.Containers.dropItemStack(trainer.level(), trainer.getX(), trainer.getY(), trainer.getZ(), returned);
                }
            }
            ballEntity.discard();
        }
        ServerLevel sl = target.level();
        sl.playSound(null, exitPos.x, exitPos.y, exitPos.z, SoundEvents.ENDER_EYE_DEATH, SoundSource.PLAYERS, 0.9f, 1.2f);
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
        if (trainer != null && trainer != target) {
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
        if (phase == null) {
            return;
        }
        BALL_TO_PLAYER.remove(phase.ballEntityId());
        player.setInvisible(false);
        player.setNoGravity(false);
        if (phase instanceof PokeBallCaptureState.CapturePhase.PartyLinked linked) {
            Optional<CompoundTag> snap = CobblemonPartyBridge.snapshotAndRemoveProxy(server, linked.ownerId(), linked.proxyPokemonUuid());
            snap.ifPresent(tag -> SAVED_PLAYER_POKEMON_NBT.put(player.getUUID(), tag));
        } else {
            Entity ball = player.level().getEntity(phase.ballEntityId());
            if (ball != null) {
                ball.discard();
            }
        }
    }

    private static String resolvePokeBallId(Entity ball) {
        try {
            Method getPokeBall = ball.getClass().getMethod("getPokeBall");
            Object pokeBall = getPokeBall.invoke(ball);
            if (pokeBall != null) {
                Method getName = pokeBall.getClass().getMethod("getName");
                Object name = getName.invoke(pokeBall);
                if (name != null) {
                    return name.toString();
                }
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return "poke_ball";
    }

    private static ItemStack resolvePokeBallStack(Entity ball) {
        try {
            Method getPokeBall = ball.getClass().getMethod("getPokeBall");
            Object pokeBall = getPokeBall.invoke(ball);
            if (pokeBall != null) {
                Method stackMethod = pokeBall.getClass().getMethod("stack", int.class);
                Object result = stackMethod.invoke(pokeBall, 1);
                if (result instanceof ItemStack stack) {
                    return stack;
                }
            }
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

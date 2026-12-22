package dev.biosplice.morph;

import dev.biosplice.util.WorldAudio;
import dev.biosplice.config.BioSpliceParticles;
import dev.tocraft.walkers.api.PlayerShape;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NullMarked;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@NullMarked
public final class BeeNestShelterHandler {
    private static final Identifier SHELTER_USE_PHASE = Identifier.fromNamespaceAndPath("biosplice", "bee_nest_shelter");
    private static final int EXIT_GRACE_TICKS = 4;
    private static final Map<UUID, ActiveShelter> SHELTERED = new HashMap<>();

    private record ActiveShelter(
            BeeNestShelterState.ShelterSession.Inside state,
            GameType previousGameMode
    ) {}

    private BeeNestShelterHandler() {}

    public static void init() {
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayer sp && SHELTERED.containsKey(sp.getUUID())) {
                return false;
            }
            return true;
        });

        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (!(source.getDirectEntity() instanceof ServerPlayer attacker)) {
                return;
            }
            boolean directMelee = source.getEntity() == attacker;
            BeeStingState.StingOutcome outcome = BeeStingState.evaluateSting(
                    directMelee,
                    isBeeMorph(attacker),
                    isSheltered(attacker.getUUID()),
                    entity == attacker,
                    entity.isAlive(),
                    blocked,
                    damageTaken,
                    attacker.level().getDifficulty()
            );
            if (outcome instanceof BeeStingState.StingOutcome.ApplyPoison(int durationTicks, int amplifier, boolean embedStinger)) {
                entity.addEffect(new MobEffectInstance(MobEffects.POISON, durationTicks, amplifier), attacker);
                if (embedStinger) {
                    entity.setStingerCount(entity.getStingerCount() + 1);
                }
                if (attacker.level() instanceof ServerLevel sl) {
                    WorldAudio.play(sl, entity.blockPosition(), SoundEvents.BEE_STING, SoundSource.PLAYERS, 1.0f, 1.0f);
                }
            }
        });

        UseBlockCallback.EVENT.addPhaseOrdering(SHELTER_USE_PHASE, Event.DEFAULT_PHASE);
        UseBlockCallback.EVENT.register(SHELTER_USE_PHASE, (player, world, hand, hitResult) -> {
            if (hand != InteractionHand.MAIN_HAND) {
                return InteractionResult.PASS;
            }
            BlockPos pos = hitResult.getBlockPos();
            BlockState state = world.getBlockState(pos);
            if (!(state.getBlock() instanceof BeehiveBlock)) {
                return InteractionResult.PASS;
            }
            ItemStack held = player.getItemInHand(hand);
            if (held.is(Items.SHEARS) || held.is(Items.GLASS_BOTTLE)) {
                return InteractionResult.PASS;
            }
            if (world.isClientSide()) {
                if (!player.isSpectator() && !player.isOnFire() && PlayerShape.getCurrentShape(player) instanceof Bee) {
                    return InteractionResult.SUCCESS;
                }
                return InteractionResult.PASS;
            }
            if (!(player instanceof ServerPlayer sp)) {
                return InteractionResult.PASS;
            }
            if (!isBeeMorph(sp)) {
                return InteractionResult.PASS;
            }
            BeeNestShelterState.HiveKind hiveKind = BeeNestShelterState.HiveKind.fromBlock(state.getBlock());
            int existingBees = world.getBlockEntity(pos) instanceof BeehiveBlockEntity beehive
                    ? beehive.getOccupantCount()
                    : 0;
            BeeNestShelterState.HiveOccupancy occupancy = BeeNestShelterState.HiveOccupancy.of(
                    existingBees,
                    countShelteredInHive(sp.level().dimension(), pos)
            );
            BeeNestShelterState.EntryEligibility eligibility = BeeNestShelterState.evaluateEntry(
                    hiveKind,
                    true,
                    SHELTERED.containsKey(sp.getUUID()),
                    occupancy,
                    sp.isOnFire(),
                    sp.isSpectator()
            );
            return switch (eligibility) {
                case BeeNestShelterState.EntryEligibility.Allowed(var kind, var nextOccupancy) -> {
                    enterHive(sp, pos, kind, nextOccupancy);
                    yield InteractionResult.SUCCESS;
                }
                case BeeNestShelterState.EntryEligibility.Denied(var kind, var reason, var currentOccupancy) -> switch (reason) {
                    case HIVE_FULL -> {
                        sp.sendOverlayMessage(Component.literal(
                                kind.displayName() + " is full (" + currentOccupancy.formattedFraction() + ")"
                        ).withStyle(ChatFormatting.YELLOW));
                        yield InteractionResult.SUCCESS;
                    }
                    case ON_FIRE -> {
                        sp.sendOverlayMessage(Component.literal(
                                "Cannot enter " + kind.displayName() + " while burning!"
                        ).withStyle(ChatFormatting.RED));
                        yield InteractionResult.SUCCESS;
                    }
                    case ALREADY_SHELTERED -> InteractionResult.SUCCESS;
                    case NOT_BEE_MORPH, SPECTATOR -> InteractionResult.PASS;
                };
            };
        });

        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (world instanceof ServerLevel sl && state.getBlock() instanceof BeehiveBlock) {
                ejectAllInHive(sl, pos, BeeNestShelterState.EjectReason.HIVE_BROKEN);
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(BeeNestShelterHandler::tickAll);

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (handler.getPlayer() instanceof ServerPlayer sp) {
                forceReleaseOnDisconnect(sp);
            }
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (UUID id : new ArrayList<>(SHELTERED.keySet())) {
                if (server.getPlayerList().getPlayer(id) instanceof ServerPlayer sp) {
                    forceReleaseOnDisconnect(sp);
                }
            }
            SHELTERED.clear();
        });
    }

    public static void onPlayerUnmorphed(ServerPlayer player) {
        if (!(SHELTERED.get(player.getUUID()) instanceof ActiveShelter active)) {
            return;
        }
        releasePlayer(player, active, active.state().entryPos(), BeeNestShelterState.EjectReason.UNMORPHED);
    }

    private static boolean isBeeMorph(ServerPlayer player) {
        return MorphManager.activeMorph(player.getUUID()).isSpecies("bee")
                || PlayerShape.getCurrentShape(player) instanceof Bee;
    }

    public static boolean isSheltered(UUID playerId) {
        return SHELTERED.containsKey(playerId);
    }

    public static int countShelteredInHive(ResourceKey<Level> dim, BlockPos pos) {
        int count = 0;
        for (ActiveShelter active : SHELTERED.values()) {
            BeeNestShelterState.ShelterSession.Inside inside = active.state();
            if (inside.dimension().equals(dim) && inside.hivePos().equals(pos)) {
                count++;
            }
        }
        return count;
    }

    private static void enterHive(
            ServerPlayer player,
            BlockPos hivePos,
            BeeNestShelterState.HiveKind hiveKind,
            BeeNestShelterState.HiveOccupancy occupancy
    ) {
        Vec3 entryPos = player.position();
        GameType prevMode = player.gameMode.getGameModeForPlayer();
        if (prevMode == GameType.SPECTATOR) {
            prevMode = GameType.SURVIVAL;
        }
        BeeNestShelterState.ShelterSession.Inside session = new BeeNestShelterState.ShelterSession.Inside(
                player.level().dimension(),
                hivePos,
                hiveKind,
                entryPos,
                0,
                false
        );
        SHELTERED.put(player.getUUID(), new ActiveShelter(session, prevMode));
        player.stopRiding();
        player.setDeltaMovement(Vec3.ZERO);
        player.setGameMode(GameType.SPECTATOR);
        player.setCamera(player);
        if (player.level() instanceof ServerLevel sl) {
            player.teleportTo(
                    sl,
                    hivePos.getX() + 0.5,
                    hivePos.getY() + 0.5,
                    hivePos.getZ() + 0.5,
                    Set.of(),
                    player.getYRot(),
                    player.getXRot(),
                    false
            );
            WorldAudio.play(sl, hivePos, SoundEvents.BEEHIVE_ENTER, SoundSource.BLOCKS, 1.0f, 1.0f);
            BioSpliceParticles.send(sl, ParticleTypes.FALLING_NECTAR,
                    hivePos.getX() + 0.5, hivePos.getY() + 0.5, hivePos.getZ() + 0.5,
                    10, 0.35, 0.25, 0.35, 0.01);
        }
        player.sendOverlayMessage(Component.literal(
                "Sheltered inside " + hiveKind.displayName() + " (" + occupancy.formattedFraction() + ") — press Sneak to exit"
        ).withStyle(ChatFormatting.GOLD));
    }

    private static void tickAll(MinecraftServer server) {
        if (SHELTERED.isEmpty()) {
            return;
        }
        List<UUID> ids = new ArrayList<>(SHELTERED.keySet());
        for (UUID id : ids) {
            if (!(SHELTERED.get(id) instanceof ActiveShelter active)) {
                continue;
            }
            BeeNestShelterState.ShelterSession.Inside current = active.state();
            if (!(server.getPlayerList().getPlayer(id) instanceof ServerPlayer player) || !player.isAlive()) {
                SHELTERED.remove(id);
                continue;
            }
            ServerLevel level = player.level();
            boolean sameDim = level.dimension().equals(current.dimension());
            BlockState blockState = sameDim ? level.getBlockState(current.hivePos()) : Blocks.AIR.defaultBlockState();
            boolean hiveIntact = sameDim && blockState.getBlock() instanceof BeehiveBlock;
            boolean hiveBurning = sameDim && level.getBlockEntity(current.hivePos()) instanceof BeehiveBlockEntity be && be.isFireNearby();
            boolean stillBee = isBeeMorph(player);
            Direction facing = hiveIntact && blockState.hasProperty(BeehiveBlock.FACING)
                    ? blockState.getValue(BeehiveBlock.FACING)
                    : Direction.SOUTH;
            Vec3 exitPos = hiveIntact
                    ? resolveSafeExitPosition(level, current.hivePos(), facing, current.entryPos())
                    : current.entryPos();

            BeeNestShelterState.TickOutcome outcome = BeeNestShelterState.step(
                    current,
                    stillBee,
                    hiveIntact,
                    hiveBurning,
                    current.ticksInside() >= EXIT_GRACE_TICKS && player.isShiftKeyDown(),
                    sameDim,
                    exitPos
            );

            switch (outcome) {
                case BeeNestShelterState.TickOutcome.Continue(var next, boolean shouldHeal, boolean shouldDepositHoney) -> {
                    SHELTERED.put(id, new ActiveShelter(next, active.previousGameMode()));
                    if (player.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
                        player.setGameMode(GameType.SPECTATOR);
                    }
                    player.setCamera(player);
                    player.setDeltaMovement(Vec3.ZERO);
                    double cx = current.hivePos().getX() + 0.5;
                    double cy = current.hivePos().getY() + 0.5;
                    double cz = current.hivePos().getZ() + 0.5;
                    if (player.distanceToSqr(cx, cy, cz) > 0.04) {
                        player.teleportTo(level, cx, cy, cz, Set.of(), player.getYRot(), player.getXRot(), false);
                    }
                    if (shouldHeal && player.getHealth() < player.getMaxHealth()) {
                        player.heal(1.0f);
                    }
                    String hiveName = next.hiveKind().displayName();
                    boolean depositedNow = false;
                    if (shouldDepositHoney && hiveIntact && blockState.hasProperty(BeehiveBlock.HONEY_LEVEL)) {
                        int honey = blockState.getValue(BeehiveBlock.HONEY_LEVEL);
                        if (honey < BeehiveBlock.MAX_HONEY_LEVELS) {
                            level.setBlock(current.hivePos(), blockState.setValue(BeehiveBlock.HONEY_LEVEL, honey + 1), 3);
                            WorldAudio.play(level, current.hivePos(), SoundEvents.BEEHIVE_DRIP, SoundSource.BLOCKS, 0.8f, 1.1f);
                            player.sendOverlayMessage(Component.literal("Deposited honey in " + hiveName + "!").withStyle(ChatFormatting.GOLD));
                            depositedNow = true;
                        }
                    }
                    if (!depositedNow && next.ticksInside() % 40 == 0) {
                        int storedBees = level.getBlockEntity(current.hivePos()) instanceof BeehiveBlockEntity be
                                ? be.getOccupantCount()
                                : 0;
                        BeeNestShelterState.HiveOccupancy liveOccupancy = BeeNestShelterState.HiveOccupancy.of(
                                storedBees,
                                countShelteredInHive(level.dimension(), current.hivePos())
                        );
                        player.sendOverlayMessage(Component.literal(
                                "Sheltered inside " + hiveName + " (" + liveOccupancy.formattedFraction() + ") — press Sneak to exit"
                        ).withStyle(ChatFormatting.GOLD));
                    }
                }
                case BeeNestShelterState.TickOutcome.Eject(var reason, Vec3 targetExit) -> {
                    releasePlayer(player, active, targetExit, reason);
                }
            }
        }
    }

    private static Vec3 resolveSafeExitPosition(ServerLevel level, BlockPos hivePos, Direction facing, Vec3 fallbackEntry) {
        BlockPos front = hivePos.relative(facing);
        if (level.getBlockState(front).getCollisionShape(level, front).isEmpty()) {
            return BeeNestShelterState.computeExitPosition(hivePos, facing);
        }
        return fallbackEntry;
    }

    private static void ejectAllInHive(ServerLevel level, BlockPos hivePos, BeeNestShelterState.EjectReason reason) {
        List<Map.Entry<UUID, ActiveShelter>> toEject = new ArrayList<>();
        for (Map.Entry<UUID, ActiveShelter> entry : SHELTERED.entrySet()) {
            BeeNestShelterState.ShelterSession.Inside inside = entry.getValue().state();
            if (inside.dimension().equals(level.dimension()) && inside.hivePos().equals(hivePos)) {
                toEject.add(entry);
            }
        }
        for (Map.Entry<UUID, ActiveShelter> entry : toEject) {
            if (level.getServer().getPlayerList().getPlayer(entry.getKey()) instanceof ServerPlayer player) {
                releasePlayer(player, entry.getValue(), entry.getValue().state().entryPos(), reason);
            } else {
                SHELTERED.remove(entry.getKey());
            }
        }
    }

    private static void releasePlayer(
            ServerPlayer player,
            ActiveShelter active,
            Vec3 exitPos,
            BeeNestShelterState.EjectReason reason
    ) {
        SHELTERED.remove(player.getUUID());
        BlockPos hivePos = active.state().hivePos();
        String hiveName = active.state().hiveKind().displayName();
        player.setCamera(player);
        player.setGameMode(active.previousGameMode());
        player.setDeltaMovement(Vec3.ZERO);
        if (reason != BeeNestShelterState.EjectReason.DIMENSION_CHANGED && player.level() instanceof ServerLevel sl) {
            player.teleportTo(sl, exitPos.x, exitPos.y, exitPos.z, Set.of(), player.getYRot(), player.getXRot(), true);
        }
        if (player.level() instanceof ServerLevel sl) {
            WorldAudio.play(sl, hivePos, SoundEvents.BEEHIVE_EXIT, SoundSource.BLOCKS, 1.0f, 1.0f);
            BioSpliceParticles.send(sl, ParticleTypes.FALLING_NECTAR,
                    exitPos.x, exitPos.y + 0.4, exitPos.z,
                    8, 0.25, 0.2, 0.25, 0.02);
        }
        String msg = switch (reason) {
            case PLAYER_EXITED -> "Exited " + hiveName;
            case HIVE_BROKEN -> hiveName + " was broken!";
            case UNMORPHED -> "Ejected from " + hiveName;
            case HIVE_BURNING -> "Smoked out of " + hiveName + "!";
            case DIMENSION_CHANGED -> "Left " + hiveName;
        };
        player.sendOverlayMessage(Component.literal(msg).withStyle(ChatFormatting.YELLOW));
    }

    private static void forceReleaseOnDisconnect(ServerPlayer player) {
        if (!(SHELTERED.remove(player.getUUID()) instanceof ActiveShelter active)) {
            return;
        }
        player.setCamera(player);
        player.setGameMode(active.previousGameMode());
        Vec3 entry = active.state().entryPos();
        if (player.level() instanceof ServerLevel sl) {
            player.teleportTo(sl, entry.x, entry.y, entry.z, Set.of(), player.getYRot(), player.getXRot(), true);
        }
    }
}

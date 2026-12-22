package dev.biosplice.morph;

import dev.biosplice.config.BioSpliceParticles;
import dev.tocraft.walkers.api.PlayerShape;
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
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BeehiveBlock;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class BeeNestShelterHandler {
    private static final Identifier SHELTER_USE_PHASE = Identifier.fromNamespaceAndPath("biosplice", "bee_nest_shelter");
    private static final int EXIT_GRACE_TICKS = 4;
    private static final Map<UUID, BeeNestShelterState.ShelterSession.Inside> SHELTERED = new HashMap<>();

    private BeeNestShelterHandler() {}

    public static void init() {
        UseBlockCallback.EVENT.addPhaseOrdering(SHELTER_USE_PHASE, Event.DEFAULT_PHASE);
        UseBlockCallback.EVENT.register(SHELTER_USE_PHASE, (player, world, hand, hitResult) -> {
            if (hand != InteractionHand.MAIN_HAND || world.isClientSide() || !(player instanceof ServerPlayer sp)) {
                return InteractionResult.PASS;
            }
            BlockPos pos = hitResult.getBlockPos();
            BlockState state = world.getBlockState(pos);
            if (!(state.getBlock() instanceof BeehiveBlock)) {
                return InteractionResult.PASS;
            }
            ItemStack held = sp.getItemInHand(hand);
            if (held.is(Items.SHEARS) || held.is(Items.GLASS_BOTTLE)) {
                return InteractionResult.PASS;
            }
            boolean isBee = isBeeMorph(sp);
            if (!isBee) {
                return InteractionResult.PASS;
            }
            int existingBees = world.getBlockEntity(pos) instanceof BeehiveBlockEntity beehive
                    ? beehive.getOccupantCount()
                    : 0;
            int shelteredHere = countShelteredInHive(sp.level().dimension(), pos);
            BeeNestShelterState.EntryEligibility eligibility = BeeNestShelterState.evaluateEntry(
                    true,
                    SHELTERED.containsKey(sp.getUUID()),
                    existingBees,
                    shelteredHere,
                    sp.isOnFire(),
                    sp.isSpectator()
            );
            return switch (eligibility) {
                case BeeNestShelterState.EntryEligibility.Allowed _ -> {
                    enterHive(sp, pos);
                    yield InteractionResult.SUCCESS;
                }
                case BeeNestShelterState.EntryEligibility.Denied(var reason) -> {
                    if (reason == BeeNestShelterState.DeniedReason.HIVE_FULL) {
                        sp.sendOverlayMessage(Component.literal("Bee Nest is full (3/3)").withStyle(ChatFormatting.YELLOW));
                        yield InteractionResult.SUCCESS;
                    }
                    if (reason == BeeNestShelterState.DeniedReason.ON_FIRE) {
                        sp.sendOverlayMessage(Component.literal("Cannot enter Bee Nest while burning!").withStyle(ChatFormatting.RED));
                        yield InteractionResult.SUCCESS;
                    }
                    yield InteractionResult.PASS;
                }
            };
        });

        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (world instanceof ServerLevel sl && state.getBlock() instanceof BeehiveBlock) {
                ejectAllInHive(sl, pos, BeeNestShelterState.EjectReason.HIVE_BROKEN);
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(BeeNestShelterHandler::tickAll);

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (handler.getPlayer() != null) {
                forceReleaseOnDisconnect(handler.getPlayer());
            }
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (UUID id : new ArrayList<>(SHELTERED.keySet())) {
                ServerPlayer sp = server.getPlayerList().getPlayer(id);
                if (sp != null) {
                    forceReleaseOnDisconnect(sp);
                }
            }
            SHELTERED.clear();
        });
    }

    private static boolean isBeeMorph(ServerPlayer player) {
        return MorphManager.activeMorph(player.getUUID()).isSpecies("bee")
                || PlayerShape.getCurrentShape(player) instanceof Bee;
    }

    public static boolean isSheltered(UUID playerId) {
        return SHELTERED.containsKey(playerId);
    }

    private static int countShelteredInHive(net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dim, BlockPos pos) {
        int count = 0;
        for (BeeNestShelterState.ShelterSession.Inside inside : SHELTERED.values()) {
            if (inside.dimension().equals(dim) && inside.hivePos().equals(pos)) {
                count++;
            }
        }
        return count;
    }

    private static void enterHive(ServerPlayer player, BlockPos hivePos) {
        Vec3 entryPos = player.position();
        BeeNestShelterState.ShelterSession.Inside session = new BeeNestShelterState.ShelterSession.Inside(
                player.level().dimension(),
                hivePos,
                entryPos,
                0,
                false
        );
        SHELTERED.put(player.getUUID(), session);
        player.stopRiding();
        player.setDeltaMovement(Vec3.ZERO);
        player.setNoGravity(true);
        player.setInvisible(true);
        player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 30, 4, true, false, false));
        player.teleportTo(hivePos.getX() + 0.5, hivePos.getY() + 0.25, hivePos.getZ() + 0.5);
        if (player.level() instanceof ServerLevel sl) {
            sl.playSound(null, hivePos, SoundEvents.BEEHIVE_ENTER, SoundSource.BLOCKS, 1.0f, 1.0f);
            BioSpliceParticles.send(sl, ParticleTypes.FALLING_NECTAR,
                    hivePos.getX() + 0.5, hivePos.getY() + 0.5, hivePos.getZ() + 0.5,
                    10, 0.35, 0.25, 0.35, 0.01);
        }
        player.sendOverlayMessage(Component.literal("Sheltered inside Bee Nest — press Sneak to exit").withStyle(ChatFormatting.GOLD));
    }

    private static void tickAll(MinecraftServer server) {
        if (SHELTERED.isEmpty()) {
            return;
        }
        List<UUID> ids = new ArrayList<>(SHELTERED.keySet());
        for (UUID id : ids) {
            BeeNestShelterState.ShelterSession.Inside current = SHELTERED.get(id);
            if (current == null) {
                continue;
            }
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player == null || !player.isAlive()) {
                SHELTERED.remove(id);
                continue;
            }
            ServerLevel level = player.level();
            boolean sameDim = level.dimension().equals(current.dimension());
            BlockState blockState = sameDim ? level.getBlockState(current.hivePos()) : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
            boolean hiveIntact = sameDim && blockState.getBlock() instanceof BeehiveBlock;
            boolean hiveBurning = sameDim && level.getBlockEntity(current.hivePos()) instanceof BeehiveBlockEntity be && be.isFireNearby();
            boolean stillBee = isBeeMorph(player);
            Direction facing = hiveIntact && blockState.hasProperty(BeehiveBlock.FACING)
                    ? blockState.getValue(BeehiveBlock.FACING)
                    : Direction.SOUTH;
            Vec3 exitPos = hiveIntact
                    ? BeeNestShelterState.computeExitPosition(current.hivePos(), facing)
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
                    SHELTERED.put(id, next);
                    player.setDeltaMovement(Vec3.ZERO);
                    player.setNoGravity(true);
                    player.setInvisible(true);
                    player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 30, 4, true, false, false));
                    double cx = current.hivePos().getX() + 0.5;
                    double cy = current.hivePos().getY() + 0.25;
                    double cz = current.hivePos().getZ() + 0.5;
                    if (player.distanceToSqr(cx, cy, cz) > 0.16) {
                        player.teleportTo(cx, cy, cz);
                    }
                    if (shouldHeal && player.getHealth() < player.getMaxHealth()) {
                        player.heal(1.0f);
                    }
                    if (shouldDepositHoney && hiveIntact && blockState.hasProperty(BeehiveBlock.HONEY_LEVEL)) {
                        int honey = blockState.getValue(BeehiveBlock.HONEY_LEVEL);
                        if (honey < BeehiveBlock.MAX_HONEY_LEVELS) {
                            level.setBlock(current.hivePos(), blockState.setValue(BeehiveBlock.HONEY_LEVEL, honey + 1), 3);
                            level.playSound(null, current.hivePos(), SoundEvents.BEEHIVE_DRIP, SoundSource.BLOCKS, 0.8f, 1.1f);
                            player.sendOverlayMessage(Component.literal("Deposited honey in Bee Nest!").withStyle(ChatFormatting.GOLD));
                        }
                    }
                }
                case BeeNestShelterState.TickOutcome.Eject(var reason, Vec3 targetExit) -> {
                    releasePlayer(player, current.hivePos(), targetExit, reason);
                }
            }
        }
    }

    private static void ejectAllInHive(ServerLevel level, BlockPos hivePos, BeeNestShelterState.EjectReason reason) {
        List<Map.Entry<UUID, BeeNestShelterState.ShelterSession.Inside>> toEject = new ArrayList<>();
        for (Map.Entry<UUID, BeeNestShelterState.ShelterSession.Inside> entry : SHELTERED.entrySet()) {
            if (entry.getValue().dimension().equals(level.dimension()) && entry.getValue().hivePos().equals(hivePos)) {
                toEject.add(entry);
            }
        }
        for (Map.Entry<UUID, BeeNestShelterState.ShelterSession.Inside> entry : toEject) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player != null) {
                releasePlayer(player, hivePos, entry.getValue().entryPos(), reason);
            } else {
                SHELTERED.remove(entry.getKey());
            }
        }
    }

    private static void releasePlayer(ServerPlayer player, BlockPos hivePos, Vec3 exitPos, BeeNestShelterState.EjectReason reason) {
        SHELTERED.remove(player.getUUID());
        player.setInvisible(false);
        player.setNoGravity(false);
        player.setDeltaMovement(Vec3.ZERO);
        if (reason != BeeNestShelterState.EjectReason.DIMENSION_CHANGED) {
            player.teleportTo(exitPos.x, exitPos.y, exitPos.z);
        }
        if (player.level() instanceof ServerLevel sl) {
            sl.playSound(null, hivePos, SoundEvents.BEEHIVE_EXIT, SoundSource.BLOCKS, 1.0f, 1.0f);
            BioSpliceParticles.send(sl, ParticleTypes.FALLING_NECTAR,
                    exitPos.x, exitPos.y + 0.4, exitPos.z,
                    8, 0.25, 0.2, 0.25, 0.02);
        }
        String msg = switch (reason) {
            case PLAYER_EXITED -> "Exited Bee Nest";
            case HIVE_BROKEN -> "Bee Nest was broken!";
            case UNMORPHED -> "Ejected from Bee Nest";
            case HIVE_BURNING -> "Smoked out of Bee Nest!";
            case DIMENSION_CHANGED -> "Left Bee Nest";
        };
        player.sendOverlayMessage(Component.literal(msg).withStyle(ChatFormatting.YELLOW));
    }

    private static void forceReleaseOnDisconnect(ServerPlayer player) {
        BeeNestShelterState.ShelterSession.Inside inside = SHELTERED.remove(player.getUUID());
        if (inside == null) {
            return;
        }
        player.setInvisible(false);
        player.setNoGravity(false);
        player.teleportTo(inside.entryPos().x, inside.entryPos().y, inside.entryPos().z);
    }
}

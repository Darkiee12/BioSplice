package dev.biosplice.morph;

import dev.biosplice.util.WorldAudio;
import dev.biosplice.config.BioSpliceParticles;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.tocraft.walkers.api.PlayerShape;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Bucketable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class BucketedPlayerHandler {
    private static final int CREATIVE_CURSOR_GRACE_TICKS = 600;
    private static final Map<UUID, BucketedStand> BUCKETED = new HashMap<>();

    private sealed interface CreativeCursorHold permits CreativeCursorHold.None, CreativeCursorHold.Held {
        enum None implements CreativeCursorHold { INSTANCE }
        record Held(UUID carrierId, String carrierName, int remainingTicks) implements CreativeCursorHold {}
    }

    private static final class BucketedStand {
        final UUID playerId;
        final UUID instanceId;
        final String mobPath;
        final GameType previousGameMode;
        ArmorStandRules.ItemizedLocation location;
        int groundAgeTicks;
        int missingGraceTicks;
        CreativeCursorHold cursorHold;

        BucketedStand(
                UUID playerId,
                UUID instanceId,
                String mobPath,
                GameType previousGameMode,
                ArmorStandRules.ItemizedLocation location
        ) {
            this.playerId = playerId;
            this.instanceId = instanceId;
            this.mobPath = mobPath;
            this.previousGameMode = previousGameMode;
            this.location = location;
            this.groundAgeTicks = 0;
            this.missingGraceTicks = 0;
            this.cursorHold = CreativeCursorHold.None.INSTANCE;
        }
    }

    private sealed interface BucketSearch permits BucketSearch.NotFound, BucketSearch.Found {
        enum NotFound implements BucketSearch { INSTANCE }
        record Found(ArmorStandRules.ItemizedLocation location) implements BucketSearch {}
    }

    private sealed interface ContainerLookup permits ContainerLookup.Missing, ContainerLookup.Found {
        enum Missing implements ContainerLookup { INSTANCE }
        record Found(BlockPos pos) implements ContainerLookup {}
    }

    private sealed interface DroppedBucketLookup permits DroppedBucketLookup.Missing, DroppedBucketLookup.Found {
        enum Missing implements DroppedBucketLookup { INSTANCE }
        record Found(ItemEntity itemEntity) implements DroppedBucketLookup {}
    }

    private BucketedPlayerHandler() {}

    public static void init() {
        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (!(entity instanceof Player targetPlayer)
                    || player == targetPlayer
                    || player.isSpectator()
                    || !player.isAlive()
                    || targetPlayer.isSpectator()
                    || !targetPlayer.isAlive()) {
                return InteractionResult.PASS;
            }
            ItemStack held = player.getItemInHand(hand);
            if (!held.is(Items.WATER_BUCKET) && !held.is(Items.BUCKET)) {
                return InteractionResult.PASS;
            }
            if (world.isClientSide()) {
                if (PlayerShape.getCurrentShape(targetPlayer) instanceof Bucketable bucketable
                        && bucketable.canBePickedUpWithBucket(held)) {
                    return InteractionResult.SUCCESS;
                }
                return InteractionResult.PASS;
            }
            if (!(player instanceof ServerPlayer actor)
                    || !(targetPlayer instanceof ServerPlayer target)
                    || !(world instanceof ServerLevel level)) {
                return InteractionResult.PASS;
            }
            return tryScoopPlayer(level, actor, target, hand, held);
        });

        UseItemCallback.EVENT.register((player, world, hand) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (!(stack.get(BioSpliceRegistries.BUCKETED_PLAYER_COMPONENT) instanceof BucketedPlayerComponent comp)) {
                return InteractionResult.PASS;
            }
            if (world.isClientSide()) {
                return InteractionResult.SUCCESS;
            }
            if (!(player instanceof ServerPlayer actor) || !(world instanceof ServerLevel level)) {
                return InteractionResult.PASS;
            }
            return tryReleaseFromHand(level, actor, hand, stack, comp);
        });

        ServerTickEvents.END_SERVER_TICK.register(BucketedPlayerHandler::tickBucketedPlayers);

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer joined = handler.player;
            if (BUCKETED.containsKey(joined.getUUID())) {
                joined.setGameMode(GameType.SPECTATOR);
            }
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (BucketedStand stand : BUCKETED.values()) {
                if (server.getPlayerList().getPlayer(stand.playerId) instanceof ServerPlayer subject) {
                    subject.setCamera(subject);
                    subject.setGameMode(stand.previousGameMode);
                }
            }
            BUCKETED.clear();
        });
    }

    public static boolean isBucketed(UUID playerId) {
        return BUCKETED.containsKey(playerId);
    }

    public static void onPlayerUnmorphed(ServerPlayer player) {
        BucketedStand removed = BUCKETED.remove(player.getUUID());
        if (removed instanceof BucketedStand stand) {
            player.setCamera(player);
            player.setGameMode(stand.previousGameMode);
        }
        if (player.level() instanceof ServerLevel sl) {
            purgeAllBucketedPlayerItems(sl.getServer(), player.getUUID());
            if (removed instanceof BucketedStand stand) {
                purgeContainerIfStored(sl.getServer(), player.getUUID(), stand.location);
            }
        }
    }

    public static void onCreativeSlotCleared(ServerPlayer actor, ItemStack previousStack) {
        if (!(previousStack.get(BioSpliceRegistries.BUCKETED_PLAYER_COMPONENT) instanceof BucketedPlayerComponent comp)) {
            return;
        }
        if (BUCKETED.get(comp.playerId()) instanceof BucketedStand stand
                && stand.instanceId.equals(comp.instanceId())) {
            stand.cursorHold = new CreativeCursorHold.Held(
                    actor.getUUID(),
                    actor.getName().getString(),
                    CREATIVE_CURSOR_GRACE_TICKS
            );
        }
    }

    public static void onCreativeInventoryClosed(UUID actorId) {
        for (BucketedStand stand : BUCKETED.values()) {
            if (stand.cursorHold instanceof CreativeCursorHold.Held held && held.carrierId().equals(actorId)) {
                stand.cursorHold = CreativeCursorHold.None.INSTANCE;
            }
        }
    }

    public static boolean allowCreativeSlotPacket(ServerPlayer actor, int targetSlotNum, ItemStack incoming) {
        if (!(incoming.get(BioSpliceRegistries.BUCKETED_PLAYER_COMPONENT) instanceof BucketedPlayerComponent comp)) {
            return true;
        }
        if (!(actor.level() instanceof ServerLevel level)) {
            return false;
        }
        if (!(BUCKETED.get(comp.playerId()) instanceof BucketedStand stand)
                || !stand.instanceId.equals(comp.instanceId())) {
            return false;
        }
        boolean anotherCopyExists = existsActiveCopyElsewhere(level.getServer(), stand, actor, targetSlotNum);
        ArmorStandRules.CreativeSlotAction action = ArmorStandRules.evaluateCreativeSlot(
                true,
                true,
                anotherCopyExists,
                incoming.getCount()
        );
        if (action instanceof ArmorStandRules.CreativeSlotAction.Allow) {
            stand.cursorHold = CreativeCursorHold.None.INSTANCE;
            return true;
        }
        return false;
    }

    public static ItemStack tryDispenseBucketedPlayer(
            ServerLevel level,
            BlockPos targetPos,
            Direction facing,
            ItemStack stack
    ) {
        if (!(stack.get(BioSpliceRegistries.BUCKETED_PLAYER_COMPONENT) instanceof BucketedPlayerComponent comp)) {
            return stack;
        }
        BucketedPlayerRules.ReleaseValidation result = releaseBucketedPlayer(
                level,
                targetPos,
                ReleaseContext.Dispenser.INSTANCE,
                facing.toYRot(),
                stack,
                comp
        );
        return switch (result) {
            case BucketedPlayerRules.ReleaseValidation.Allowed _ -> new ItemStack(Items.BUCKET);
            case BucketedPlayerRules.ReleaseValidation.StaleCopy _ -> {
                stack.setCount(0);
                yield new ItemStack(Items.BUCKET);
            }
            case BucketedPlayerRules.ReleaseValidation.SubjectOffline _,
                    BucketedPlayerRules.ReleaseValidation.BlockedSpace _ -> stack;
        };
    }

    private static InteractionResult tryScoopPlayer(
            ServerLevel level,
            ServerPlayer actor,
            ServerPlayer target,
            InteractionHand hand,
            ItemStack held
    ) {
        if (!(MorphManager.activeMorph(target.getUUID()) instanceof MorphManager.ActiveMorph.Morphed morphed)) {
            return InteractionResult.PASS;
        }
        BucketedPlayerRules.ScoopDecision decision = BucketedPlayerRules.evaluateScoop(
                morphed.mobPath(),
                BUCKETED.containsKey(target.getUUID()),
                held.is(Items.WATER_BUCKET),
                held.is(Items.BUCKET)
        );
        if (!(decision instanceof BucketedPlayerRules.ScoopDecision.Scoop(BucketedPlayerRules.BucketSpecies species))) {
            return InteractionResult.PASS;
        }
        BucketedStand existing = BUCKETED.get(target.getUUID());
        purgeAllBucketedPlayerItems(level.getServer(), target.getUUID());
        if (existing instanceof BucketedStand stand) {
            purgeContainerIfStored(level.getServer(), target.getUUID(), stand.location);
        }

        ItemStack baseBucket;
        SoundEvent pickupSound;
        if (PlayerShape.getCurrentShape(target) instanceof Bucketable bucketable) {
            baseBucket = bucketable.getBucketItemStack().copy();
            bucketable.saveToBucketTag(baseBucket);
            pickupSound = bucketable.getPickupSound();
        } else {
            baseBucket = fallbackBucketFor(species);
            pickupSound = fallbackPickupSoundFor(species);
        }

        UUID instanceId = UUID.randomUUID();
        ItemStack filledBucket = BucketedPlayerComponent.attachToBucket(
                baseBucket,
                target,
                species.mobPath(),
                level.getGameTime(),
                instanceId
        );

        ArmorStandRules.ItemizedLocation initialLocation;
        if (held.getCount() == 1) {
            actor.setItemInHand(hand, filledBucket);
            initialLocation = new ArmorStandRules.ItemizedLocation.CarriedByPlayer(
                    actor.getUUID(),
                    actor.getName().getString()
            );
        } else {
            if (!actor.hasInfiniteMaterials()) {
                held.shrink(1);
            }
            if (actor.getInventory().add(filledBucket)) {
                initialLocation = new ArmorStandRules.ItemizedLocation.CarriedByPlayer(
                        actor.getUUID(),
                        actor.getName().getString()
                );
            } else {
                ItemEntity dropped = new ItemEntity(level, actor.getX(), actor.getY() + 0.5, actor.getZ(), filledBucket);
                dropped.setDefaultPickUpDelay();
                level.addFreshEntity(dropped);
                initialLocation = new ArmorStandRules.ItemizedLocation.GroundItem(
                        level.dimension(),
                        dropped.getUUID(),
                        dropped.getX(),
                        dropped.getY(),
                        dropped.getZ()
                );
            }
        }
        actor.inventoryMenu.broadcastFullState();

        for (Entity passenger : List.copyOf(target.getPassengers())) {
            passenger.stopRiding();
        }
        if (target.isPassenger()) {
            target.stopRiding();
        }

        GameType prevMode = target.gameMode.getGameModeForPlayer();
        if (prevMode == GameType.SPECTATOR) {
            prevMode = GameType.SURVIVAL;
        }
        BUCKETED.put(target.getUUID(), new BucketedStand(
                target.getUUID(),
                instanceId,
                species.mobPath(),
                prevMode,
                initialLocation
        ));
        target.setGameMode(GameType.SPECTATOR);
        if (initialLocation instanceof ArmorStandRules.ItemizedLocation.CarriedByPlayer) {
            target.setCamera(actor);
        }

        WorldAudio.play(level, target.blockPosition(), pickupSound, SoundSource.PLAYERS, 1.0f, 1.0f);
        if (species.isAquatic()) {
            BioSpliceParticles.send(level, ParticleTypes.SPLASH, target.getX(), target.getY() + 0.4, target.getZ(), 14, 0.25, 0.2, 0.25, 0.08);
        } else {
            BioSpliceParticles.send(level, ParticleTypes.CLOUD, target.getX(), target.getY() + 0.4, target.getZ(), 10, 0.25, 0.2, 0.25, 0.03);
        }
        actor.sendOverlayMessage(Component.literal("Scooped " + target.getName().getString() + " into a " + species.displayName() + " Bucket!")
                .withStyle(ChatFormatting.AQUA));
        target.sendOverlayMessage(Component.literal("Scooped into a " + species.displayName() + " Bucket by " + actor.getName().getString() + "!")
                .withStyle(ChatFormatting.GOLD));
        return InteractionResult.SUCCESS;
    }

    private static InteractionResult tryReleaseFromHand(
            ServerLevel level,
            ServerPlayer actor,
            InteractionHand hand,
            ItemStack stack,
            BucketedPlayerComponent comp
    ) {
        Vec3 eye = actor.getEyePosition();
        Vec3 look = actor.getViewVector(1.0f);
        BlockHitResult hit = level.clip(new ClipContext(
                eye,
                eye.add(look.scale(actor.blockInteractionRange())),
                ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE,
                actor
        ));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return InteractionResult.PASS;
        }
        BlockPos clickedPos = hit.getBlockPos();
        Direction dir = hit.getDirection();
        BlockPos relativePos = clickedPos.relative(dir);
        if (!level.mayInteract(actor, clickedPos) || !actor.mayUseItemAt(relativePos, dir, stack)) {
            return InteractionResult.FAIL;
        }
        BlockState clickedState = level.getBlockState(clickedPos);
        boolean canWaterlog = clickedState.getBlock() instanceof LiquidBlockContainer
                && stack.getItem() instanceof MobBucketItem mobBucket
                && mobBucket.getContent() == Fluids.WATER;
        BlockPos placePos = canWaterlog ? clickedPos : relativePos;

        BucketedPlayerRules.ReleaseValidation result = releaseBucketedPlayer(
                level,
                placePos,
                new ReleaseContext.PlayerUse(actor, hit),
                actor.getYRot(),
                stack,
                comp
        );
        return switch (result) {
            case BucketedPlayerRules.ReleaseValidation.Allowed _ -> {
                actor.setItemInHand(hand, new ItemStack(Items.BUCKET));
                actor.inventoryMenu.broadcastFullState();
                yield InteractionResult.SUCCESS;
            }
            case BucketedPlayerRules.ReleaseValidation.StaleCopy _ -> {
                stack.setCount(0);
                actor.setItemInHand(hand, new ItemStack(Items.BUCKET));
                actor.inventoryMenu.broadcastFullState();
                actor.sendOverlayMessage(Component.literal("That bucket copy is no longer active")
                        .withStyle(ChatFormatting.YELLOW));
                yield InteractionResult.SUCCESS;
            }
            case BucketedPlayerRules.ReleaseValidation.SubjectOffline _ -> {
                actor.sendOverlayMessage(Component.literal(comp.playerName() + " is not online")
                        .withStyle(ChatFormatting.YELLOW));
                yield InteractionResult.FAIL;
            }
            case BucketedPlayerRules.ReleaseValidation.BlockedSpace _ -> {
                actor.sendOverlayMessage(Component.literal("Cannot release " + comp.playerName() + " here")
                        .withStyle(ChatFormatting.YELLOW));
                yield InteractionResult.FAIL;
            }
        };
    }

    private sealed interface ReleaseContext permits ReleaseContext.Dispenser, ReleaseContext.PlayerUse {
        enum Dispenser implements ReleaseContext { INSTANCE }

        record PlayerUse(ServerPlayer actor, BlockHitResult hitResult) implements ReleaseContext {}
    }

    private static BucketedPlayerRules.ReleaseValidation releaseBucketedPlayer(
            ServerLevel targetLevel,
            BlockPos placePos,
            ReleaseContext releaseContext,
            float yaw,
            ItemStack stack,
            BucketedPlayerComponent comp
    ) {
        MinecraftServer server = targetLevel.getServer();
        BucketedStand active = BUCKETED.get(comp.playerId());
        ServerPlayer subject = server.getPlayerList().getPlayer(comp.playerId());
        boolean subjectOnline = subject instanceof ServerPlayer;
        boolean subjectIsBucketable = subject instanceof ServerPlayer && isBucketableMorph(subject);
        boolean hasActive = active instanceof BucketedStand;
        boolean instanceMatches = active instanceof BucketedStand stand && stand.instanceId.equals(comp.instanceId());
        boolean spaceClear = isReleaseSpaceClear(targetLevel, placePos, stack);
        BucketedPlayerRules.ReleaseValidation validation = BucketedPlayerRules.evaluateRelease(
                subjectOnline,
                subjectIsBucketable,
                hasActive,
                instanceMatches,
                spaceClear
        );
        if (!(validation instanceof BucketedPlayerRules.ReleaseValidation.Allowed) || !(subject instanceof ServerPlayer) || !(active instanceof BucketedStand)) {
            return validation;
        }
        if (stack.getItem() instanceof MobBucketItem mobBucket) {
            boolean emptied = switch (releaseContext) {
                case ReleaseContext.Dispenser _ -> mobBucket.emptyContents(null, targetLevel, placePos, null);
                case ReleaseContext.PlayerUse(ServerPlayer actor, BlockHitResult hitResult) ->
                        mobBucket.emptyContents(actor, targetLevel, placePos, hitResult);
            };
            if (!emptied) {
                return BucketedPlayerRules.ReleaseValidation.BlockedSpace.INSTANCE;
            }
        } else {
            WorldAudio.play(targetLevel, placePos, SoundEvents.BUCKET_EMPTY_FISH, SoundSource.PLAYERS, 1.0f, 1.0f);
        }

        BUCKETED.remove(comp.playerId());
        GameType restoreMode = active.previousGameMode;
        stack.setCount(0);
        purgeAllBucketedPlayerItems(server, comp.playerId());
        purgeContainerIfStored(server, comp.playerId(), active.location);

        subject.setCamera(subject);
        subject.setGameMode(restoreMode);
        subject.setAirSupply(subject.getMaxAirSupply());
        subject.teleportTo(
                targetLevel,
                placePos.getX() + 0.5,
                placePos.getY() + 0.1,
                placePos.getZ() + 0.5,
                Set.of(),
                yaw,
                0.0f,
                true
        );
        subject.setYHeadRot(yaw);
        subject.setYBodyRot(yaw);
        BioSpliceParticles.send(targetLevel, ParticleTypes.SPLASH, placePos.getX() + 0.5, placePos.getY() + 0.4, placePos.getZ() + 0.5, 12, 0.25, 0.2, 0.25, 0.08);
        subject.sendOverlayMessage(Component.literal("Released from bucket!").withStyle(ChatFormatting.AQUA));
        return BucketedPlayerRules.ReleaseValidation.Allowed.INSTANCE;
    }

    private static boolean isBucketableMorph(ServerPlayer player) {
        if (!(MorphManager.activeMorph(player.getUUID()) instanceof MorphManager.ActiveMorph.Morphed morphed)) {
            return false;
        }
        return BucketedPlayerRules.lookupSpecies(morphed.mobPath()) instanceof BucketedPlayerRules.SpeciesLookup.Supported;
    }

    private static boolean isReleaseSpaceClear(ServerLevel level, BlockPos pos, ItemStack stack) {
        BlockState state = level.getBlockState(pos);
        if (state.canBeReplaced()) {
            return true;
        }
        return state.getBlock() instanceof LiquidBlockContainer
                && stack.getItem() instanceof MobBucketItem mobBucket
                && mobBucket.getContent() == Fluids.WATER;
    }

    private static void tickBucketedPlayers(MinecraftServer server) {
        if (BUCKETED.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, BucketedStand>> it = BUCKETED.entrySet().iterator();
        while (it.hasNext()) {
            BucketedStand stand = it.next().getValue();
            if (!(server.getPlayerList().getPlayer(stand.playerId) instanceof ServerPlayer subject)) {
                continue;
            }
            if (subject.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
                subject.setGameMode(GameType.SPECTATOR);
            }
            if (locateBucketedPlayer(server, stand) instanceof BucketSearch.Found(ArmorStandRules.ItemizedLocation found)) {
                stand.location = found;
                stand.missingGraceTicks = 0;
                stand.cursorHold = CreativeCursorHold.None.INSTANCE;
                deduplicateActiveBucket(server, stand, found);
                syncSpectatorToLocation(server, subject, stand, found);
            } else if (stand.cursorHold instanceof CreativeCursorHold.Held held
                    && held.remainingTicks() > 0
                    && server.getPlayerList().getPlayer(held.carrierId()) instanceof ServerPlayer carrier
                    && carrier.hasInfiniteMaterials()) {
                stand.cursorHold = new CreativeCursorHold.Held(held.carrierId(), held.carrierName(), held.remainingTicks() - 1);
                stand.missingGraceTicks = 0;
                syncSpectatorToLocation(
                        server,
                        subject,
                        stand,
                        new ArmorStandRules.ItemizedLocation.CarriedByPlayer(held.carrierId(), held.carrierName())
                );
            } else {
                stand.cursorHold = CreativeCursorHold.None.INSTANCE;
                stand.missingGraceTicks++;
                if (stand.missingGraceTicks >= 5) {
                    it.remove();
                    purgeAllBucketedPlayerItems(server, stand.playerId);
                    purgeContainerIfStored(server, stand.playerId, stand.location);
                    handleBucketDestroyedOrDespawned(subject, stand);
                }
            }
        }
    }

    private static BucketSearch locateBucketedPlayer(MinecraftServer server, BucketedStand stand) {
        for (ServerPlayer carrier : server.getPlayerList().getPlayers()) {
            if (carrier.getUUID().equals(stand.playerId)) {
                continue;
            }
            if (inventoryContainsActiveBucket(carrier.getInventory(), stand)
                    || matchesActiveBucketStack(carrier.containerMenu.getCarried(), stand)) {
                return new BucketSearch.Found(new ArmorStandRules.ItemizedLocation.CarriedByPlayer(
                        carrier.getUUID(),
                        carrier.getName().getString()
                ));
            }
        }

        if (stand.location instanceof ArmorStandRules.ItemizedLocation.GroundItem ground) {
            if (server.getLevel(ground.dimension()) instanceof ServerLevel lvl) {
                Entity entity = lvl.getEntity(ground.itemEntityId());
                if (entity instanceof ItemEntity itemEntity && itemEntity.isAlive() && !itemEntity.isRemoved()
                        && matchesActiveBucketStack(itemEntity.getItem(), stand)) {
                    stand.groundAgeTicks = itemEntity.getAge();
                    return new BucketSearch.Found(new ArmorStandRules.ItemizedLocation.GroundItem(
                            ground.dimension(),
                            itemEntity.getUUID(),
                            itemEntity.getX(),
                            itemEntity.getY(),
                            itemEntity.getZ()
                    ));
                }
                if (findNearbyContainerWithBucket(lvl, BlockPos.containing(ground.x(), ground.y(), ground.z()), stand)
                        instanceof ContainerLookup.Found(BlockPos containerPos)) {
                    return new BucketSearch.Found(new ArmorStandRules.ItemizedLocation.StoredInContainer(ground.dimension(), containerPos));
                }
            }
        }

        if (stand.location instanceof ArmorStandRules.ItemizedLocation.StoredInContainer stored) {
            if (server.getLevel(stored.dimension()) instanceof ServerLevel lvl) {
                if (containerContainsActiveBucket(lvl, stored.containerPos(), stand)) {
                    return new BucketSearch.Found(stored);
                }
                if (findNearbyContainerWithBucket(lvl, stored.containerPos(), stand)
                        instanceof ContainerLookup.Found(BlockPos moved)) {
                    return new BucketSearch.Found(new ArmorStandRules.ItemizedLocation.StoredInContainer(stored.dimension(), moved));
                }
                if (findNearbyItemEntity(lvl, stored.containerPos(), stand)
                        instanceof DroppedBucketLookup.Found(ItemEntity droppedNearby)) {
                    stand.groundAgeTicks = droppedNearby.getAge();
                    return new BucketSearch.Found(new ArmorStandRules.ItemizedLocation.GroundItem(
                            stored.dimension(),
                            droppedNearby.getUUID(),
                            droppedNearby.getX(),
                            droppedNearby.getY(),
                            droppedNearby.getZ()
                    ));
                }
            }
        }

        if (stand.location instanceof ArmorStandRules.ItemizedLocation.CarriedByPlayer carried) {
            if (server.getPlayerList().getPlayer(carried.carrierId()) instanceof ServerPlayer prevCarrier
                    && prevCarrier.level() instanceof ServerLevel lvl) {
                if (findNearbyItemEntity(lvl, prevCarrier.blockPosition(), stand)
                        instanceof DroppedBucketLookup.Found(ItemEntity dropped)) {
                    stand.groundAgeTicks = dropped.getAge();
                    return new BucketSearch.Found(new ArmorStandRules.ItemizedLocation.GroundItem(
                            lvl.dimension(),
                            dropped.getUUID(),
                            dropped.getX(),
                            dropped.getY(),
                            dropped.getZ()
                    ));
                }
                if (findNearbyContainerWithBucket(lvl, prevCarrier.blockPosition(), stand)
                        instanceof ContainerLookup.Found(BlockPos placedInContainer)) {
                    return new BucketSearch.Found(new ArmorStandRules.ItemizedLocation.StoredInContainer(lvl.dimension(), placedInContainer));
                }
            }
        }

        for (ServerLevel lvl : server.getAllLevels()) {
            for (ItemEntity itemEntity : lvl.getEntities(EntityTypeTest.forClass(ItemEntity.class),
                    e -> e.isAlive() && !e.isRemoved() && matchesActiveBucketStack(e.getItem(), stand))) {
                stand.groundAgeTicks = itemEntity.getAge();
                return new BucketSearch.Found(new ArmorStandRules.ItemizedLocation.GroundItem(
                        lvl.dimension(),
                        itemEntity.getUUID(),
                        itemEntity.getX(),
                        itemEntity.getY(),
                        itemEntity.getZ()
                ));
            }
        }

        return BucketSearch.NotFound.INSTANCE;
    }

    private static void syncSpectatorToLocation(
            MinecraftServer server,
            ServerPlayer subject,
            BucketedStand stand,
            ArmorStandRules.ItemizedLocation location
    ) {
        String label = BucketedPlayerRules.displayLabelFor(stand.mobPath);
        switch (location) {
            case ArmorStandRules.ItemizedLocation.GroundItem ground -> {
                if (server.getLevel(ground.dimension()) instanceof ServerLevel lvl) {
                    subject.setCamera(subject);
                    if (subject.level() != lvl || subject.distanceToSqr(ground.x(), ground.y() + 0.5, ground.z()) > 0.25) {
                        subject.teleportTo(lvl, ground.x(), ground.y() + 0.5, ground.z(), Set.of(), subject.getYRot(), subject.getXRot(), false);
                    }
                }
                if (server.getTickCount() % 20 == 0) {
                    subject.sendOverlayMessage(Component.literal(
                            "Dropped in a " + label + " Bucket — despawns in " + ArmorStandRules.formatDespawnRemaining(stand.groundAgeTicks)
                    ).withStyle(ChatFormatting.GOLD));
                }
            }
            case ArmorStandRules.ItemizedLocation.CarriedByPlayer carried -> {
                if (server.getPlayerList().getPlayer(carried.carrierId()) instanceof ServerPlayer carrier
                        && carrier.level() instanceof ServerLevel lvl) {
                    if (subject.level() != lvl) {
                        subject.teleportTo(lvl, carrier.getX(), carrier.getY(), carrier.getZ(), Set.of(), carrier.getYRot(), carrier.getXRot(), false);
                    }
                    subject.setCamera(carrier);
                }
                if (server.getTickCount() % 20 == 0) {
                    subject.sendOverlayMessage(Component.literal("Carried in a " + label + " Bucket by " + carried.carrierName())
                            .withStyle(ChatFormatting.AQUA));
                }
            }
            case ArmorStandRules.ItemizedLocation.StoredInContainer stored -> {
                if (server.getLevel(stored.dimension()) instanceof ServerLevel lvl) {
                    subject.setCamera(subject);
                    double cx = stored.containerPos().getX() + 0.5;
                    double cy = stored.containerPos().getY() + 0.5;
                    double cz = stored.containerPos().getZ() + 0.5;
                    if (subject.level() != lvl || subject.distanceToSqr(cx, cy, cz) > 0.25) {
                        subject.teleportTo(lvl, cx, cy, cz, Set.of(), subject.getYRot(), subject.getXRot(), false);
                    }
                }
                if (server.getTickCount() % 20 == 0) {
                    subject.sendOverlayMessage(Component.literal("Stored inside a container in a " + label + " Bucket")
                            .withStyle(ChatFormatting.YELLOW));
                }
            }
        }
    }

    private static void handleBucketDestroyedOrDespawned(ServerPlayer subject, BucketedStand stand) {
        subject.setCamera(subject);
        subject.setGameMode(stand.previousGameMode);
        if (subject.level() instanceof ServerLevel lvl) {
            boolean despawned = BucketedPlayerRules.isDespawnDeath(stand.groundAgeTicks);
            String label = BucketedPlayerRules.displayLabelFor(stand.mobPath);
            String msg = despawned
                    ? "Your " + label + " Bucket despawned after 5 minutes!"
                    : "Your " + label + " Bucket was destroyed!";
            subject.sendOverlayMessage(Component.literal(msg).withStyle(ChatFormatting.RED));
            DamageSource src = despawned
                    ? lvl.registryAccess()
                            .lookupOrThrow(Registries.DAMAGE_TYPE)
                            .get(BioSpliceRegistries.ARMOR_STAND_DESPAWN_DAMAGE)
                            .map(DamageSource::new)
                            .orElseGet(() -> lvl.damageSources().genericKill())
                    : lvl.damageSources().genericKill();
            subject.hurtServer(lvl, src, Float.MAX_VALUE);
        }
    }

    private static boolean matchesBucketStack(ItemStack stack, UUID playerId) {
        if (stack.isEmpty()) {
            return false;
        }
        return stack.get(BioSpliceRegistries.BUCKETED_PLAYER_COMPONENT) instanceof BucketedPlayerComponent comp
                && comp.playerId().equals(playerId);
    }

    private static boolean matchesActiveBucketStack(ItemStack stack, BucketedStand stand) {
        if (stack.isEmpty()) {
            return false;
        }
        return stack.get(BioSpliceRegistries.BUCKETED_PLAYER_COMPONENT) instanceof BucketedPlayerComponent comp
                && comp.playerId().equals(stand.playerId)
                && comp.instanceId().equals(stand.instanceId);
    }

    private static boolean inventoryContainsActiveBucket(Inventory inv, BucketedStand stand) {
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (matchesActiveBucketStack(inv.getItem(i), stand)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containerContainsActiveBucket(ServerLevel level, BlockPos pos, BucketedStand stand) {
        if (!level.isLoaded(pos)) {
            return false;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof Container container)) {
            return false;
        }
        for (int i = 0; i < container.getContainerSize(); i++) {
            if (matchesActiveBucketStack(container.getItem(i), stand)) {
                return true;
            }
        }
        return false;
    }

    private static ContainerLookup findNearbyContainerWithBucket(ServerLevel level, BlockPos center, BucketedStand stand) {
        for (int dx = -4; dx <= 4; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -4; dz <= 4; dz++) {
                    BlockPos p = center.offset(dx, dy, dz);
                    if (containerContainsActiveBucket(level, p, stand)) {
                        return new ContainerLookup.Found(p.immutable());
                    }
                }
            }
        }
        return ContainerLookup.Missing.INSTANCE;
    }

    private static DroppedBucketLookup findNearbyItemEntity(ServerLevel level, BlockPos center, BucketedStand stand) {
        AABB box = AABB.ofSize(Vec3.atCenterOf(center), 16.0, 12.0, 16.0);
        for (ItemEntity itemEntity : level.getEntitiesOfClass(ItemEntity.class, box)) {
            if (itemEntity.isAlive() && !itemEntity.isRemoved() && matchesActiveBucketStack(itemEntity.getItem(), stand)) {
                return new DroppedBucketLookup.Found(itemEntity);
            }
        }
        return DroppedBucketLookup.Missing.INSTANCE;
    }

    private static boolean existsActiveCopyElsewhere(
            MinecraftServer server,
            BucketedStand stand,
            ServerPlayer actor,
            int targetInventoryMenuSlot
    ) {
        ItemStack excludedSlotStack = (targetInventoryMenuSlot >= 1 && targetInventoryMenuSlot <= 45)
                ? actor.inventoryMenu.getSlot(targetInventoryMenuSlot).getItem()
                : ItemStack.EMPTY;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Inventory inv = player.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack candidate = inv.getItem(i);
                if (player == actor && candidate == excludedSlotStack) {
                    continue;
                }
                if (matchesActiveBucketStack(candidate, stand)) {
                    return true;
                }
            }
            if (matchesActiveBucketStack(player.containerMenu.getCarried(), stand)) {
                return true;
            }
        }
        for (ServerLevel lvl : server.getAllLevels()) {
            for (ItemEntity itemEntity : lvl.getEntities(EntityTypeTest.forClass(ItemEntity.class),
                    e -> e.isAlive() && !e.isRemoved() && matchesActiveBucketStack(e.getItem(), stand))) {
                return true;
            }
        }
        if (stand.location instanceof ArmorStandRules.ItemizedLocation.StoredInContainer stored
                && server.getLevel(stored.dimension()) instanceof ServerLevel lvl
                && containerContainsActiveBucket(lvl, stored.containerPos(), stand)) {
            return true;
        }
        return false;
    }

    private static void deduplicateActiveBucket(
            MinecraftServer server,
            BucketedStand stand,
            ArmorStandRules.ItemizedLocation canonicalLocation
    ) {
        boolean canonicalClaimed = false;
        if (canonicalLocation instanceof ArmorStandRules.ItemizedLocation.CarriedByPlayer carried) {
            if (server.getPlayerList().getPlayer(carried.carrierId()) instanceof ServerPlayer carrier) {
                canonicalClaimed = deduplicatePlayerInventory(carrier, stand, false);
            }
        } else if (canonicalLocation instanceof ArmorStandRules.ItemizedLocation.StoredInContainer stored) {
            if (server.getLevel(stored.dimension()) instanceof ServerLevel lvl) {
                canonicalClaimed = deduplicateContainer(lvl, stored.containerPos(), stand, false);
            }
        } else if (canonicalLocation instanceof ArmorStandRules.ItemizedLocation.GroundItem ground) {
            if (server.getLevel(ground.dimension()) instanceof ServerLevel lvl
                    && lvl.getEntity(ground.itemEntityId()) instanceof ItemEntity canonicalEntity
                    && canonicalEntity.isAlive()
                    && !canonicalEntity.isRemoved()
                    && matchesActiveBucketStack(canonicalEntity.getItem(), stand)) {
                if (canonicalEntity.getItem().getCount() > 1) {
                    canonicalEntity.getItem().setCount(1);
                }
                canonicalClaimed = true;
            }
        }

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (canonicalLocation instanceof ArmorStandRules.ItemizedLocation.CarriedByPlayer carried
                    && player.getUUID().equals(carried.carrierId())) {
                continue;
            }
            canonicalClaimed = deduplicatePlayerInventory(player, stand, canonicalClaimed);
        }

        if (stand.location instanceof ArmorStandRules.ItemizedLocation.StoredInContainer stored
                && !(canonicalLocation instanceof ArmorStandRules.ItemizedLocation.StoredInContainer)
                && server.getLevel(stored.dimension()) instanceof ServerLevel lvl) {
            canonicalClaimed = deduplicateContainer(lvl, stored.containerPos(), stand, canonicalClaimed);
        }

        for (ServerLevel lvl : server.getAllLevels()) {
            for (ItemEntity itemEntity : lvl.getEntities(EntityTypeTest.forClass(ItemEntity.class),
                    e -> e.isAlive() && !e.isRemoved() && matchesBucketStack(e.getItem(), stand.playerId))) {
                if (canonicalLocation instanceof ArmorStandRules.ItemizedLocation.GroundItem ground
                        && canonicalClaimed
                        && itemEntity.getUUID().equals(ground.itemEntityId())) {
                    continue;
                }
                ArmorStandRules.CopyDisposition disposition = ArmorStandRules.evaluateCopy(
                        true,
                        matchesActiveBucketStack(itemEntity.getItem(), stand),
                        canonicalClaimed
                );
                switch (disposition) {
                    case ArmorStandRules.CopyDisposition.KeepCanonical _ -> {
                        if (itemEntity.getItem().getCount() > 1) {
                            itemEntity.getItem().setCount(1);
                        }
                        canonicalClaimed = true;
                    }
                    case ArmorStandRules.CopyDisposition.PurgeDuplicate _,
                            ArmorStandRules.CopyDisposition.PurgeStale _ -> itemEntity.discard();
                }
            }
        }
    }

    private static boolean deduplicatePlayerInventory(ServerPlayer player, BucketedStand stand, boolean alreadyClaimed) {
        boolean claimed = alreadyClaimed;
        boolean modified = false;
        boolean carrierIsSubject = player.getUUID().equals(stand.playerId);
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (!matchesBucketStack(item, stand.playerId)) {
                continue;
            }
            ArmorStandRules.CopyDisposition disposition = ArmorStandRules.evaluateCopy(
                    !carrierIsSubject,
                    matchesActiveBucketStack(item, stand),
                    claimed
            );
            switch (disposition) {
                case ArmorStandRules.CopyDisposition.KeepCanonical _ -> {
                    if (item.getCount() > 1) {
                        item.setCount(1);
                        modified = true;
                    }
                    claimed = true;
                }
                case ArmorStandRules.CopyDisposition.PurgeDuplicate _,
                        ArmorStandRules.CopyDisposition.PurgeStale _ -> {
                    inv.setItem(i, ItemStack.EMPTY);
                    modified = true;
                }
            }
        }
        ItemStack carried = player.containerMenu.getCarried();
        if (matchesBucketStack(carried, stand.playerId)) {
            ArmorStandRules.CopyDisposition disposition = ArmorStandRules.evaluateCopy(
                    !carrierIsSubject,
                    matchesActiveBucketStack(carried, stand),
                    claimed
            );
            switch (disposition) {
                case ArmorStandRules.CopyDisposition.KeepCanonical _ -> {
                    if (carried.getCount() > 1) {
                        carried.setCount(1);
                        modified = true;
                    }
                    claimed = true;
                }
                case ArmorStandRules.CopyDisposition.PurgeDuplicate _,
                        ArmorStandRules.CopyDisposition.PurgeStale _ -> {
                    player.containerMenu.setCarried(ItemStack.EMPTY);
                    modified = true;
                }
            }
        }
        if (modified) {
            player.inventoryMenu.broadcastFullState();
        }
        return claimed;
    }

    private static boolean deduplicateContainer(ServerLevel level, BlockPos pos, BucketedStand stand, boolean alreadyClaimed) {
        if (!level.isLoaded(pos)) {
            return alreadyClaimed;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof Container container)) {
            return alreadyClaimed;
        }
        boolean claimed = alreadyClaimed;
        boolean modified = false;
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack item = container.getItem(i);
            if (!matchesBucketStack(item, stand.playerId)) {
                continue;
            }
            ArmorStandRules.CopyDisposition disposition = ArmorStandRules.evaluateCopy(
                    true,
                    matchesActiveBucketStack(item, stand),
                    claimed
            );
            switch (disposition) {
                case ArmorStandRules.CopyDisposition.KeepCanonical _ -> {
                    if (item.getCount() > 1) {
                        item.setCount(1);
                        modified = true;
                    }
                    claimed = true;
                }
                case ArmorStandRules.CopyDisposition.PurgeDuplicate _,
                        ArmorStandRules.CopyDisposition.PurgeStale _ -> {
                    container.setItem(i, ItemStack.EMPTY);
                    modified = true;
                }
            }
        }
        if (modified) {
            container.setChanged();
        }
        return claimed;
    }

    private static void purgeAllBucketedPlayerItems(MinecraftServer server, UUID playerId) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            boolean modified = false;
            Inventory inv = p.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                if (matchesBucketStack(inv.getItem(i), playerId)) {
                    inv.setItem(i, ItemStack.EMPTY);
                    modified = true;
                }
            }
            if (matchesBucketStack(p.containerMenu.getCarried(), playerId)) {
                p.containerMenu.setCarried(ItemStack.EMPTY);
                modified = true;
            }
            if (modified) {
                p.inventoryMenu.broadcastFullState();
            }
        }
        for (ServerLevel lvl : server.getAllLevels()) {
            for (ItemEntity itemEntity : lvl.getEntities(EntityTypeTest.forClass(ItemEntity.class),
                    e -> e.isAlive() && !e.isRemoved() && matchesBucketStack(e.getItem(), playerId))) {
                itemEntity.discard();
            }
        }
    }

    private static void purgeContainerIfStored(
            MinecraftServer server,
            UUID playerId,
            ArmorStandRules.ItemizedLocation location
    ) {
        if (location instanceof ArmorStandRules.ItemizedLocation.StoredInContainer stored
                && server.getLevel(stored.dimension()) instanceof ServerLevel lvl
                && lvl.isLoaded(stored.containerPos())
                && lvl.getBlockEntity(stored.containerPos()) instanceof Container container) {
            boolean modified = false;
            for (int i = 0; i < container.getContainerSize(); i++) {
                if (matchesBucketStack(container.getItem(i), playerId)) {
                    container.setItem(i, ItemStack.EMPTY);
                    modified = true;
                }
            }
            if (modified) {
                container.setChanged();
            }
        }
    }

    private static ItemStack fallbackBucketFor(BucketedPlayerRules.BucketSpecies species) {
        return switch (species) {
            case AXOLOTL -> new ItemStack(Items.AXOLOTL_BUCKET);
            case TADPOLE -> new ItemStack(Items.TADPOLE_BUCKET);
            case COD -> new ItemStack(Items.COD_BUCKET);
            case SALMON -> new ItemStack(Items.SALMON_BUCKET);
            case PUFFERFISH -> new ItemStack(Items.PUFFERFISH_BUCKET);
            case TROPICAL_FISH -> new ItemStack(Items.TROPICAL_FISH_BUCKET);
            case SULFUR_CUBE -> new ItemStack(Items.SULFUR_CUBE_BUCKET);
        };
    }

    private static SoundEvent fallbackPickupSoundFor(BucketedPlayerRules.BucketSpecies species) {
        return switch (species) {
            case AXOLOTL -> SoundEvents.BUCKET_FILL_AXOLOTL;
            case TADPOLE -> SoundEvents.BUCKET_FILL_TADPOLE;
            case SULFUR_CUBE -> SoundEvents.BUCKET_FILL_SULFUR_CUBE;
            case COD, SALMON, PUFFERFISH, TROPICAL_FISH -> SoundEvents.BUCKET_FILL_FISH;
        };
    }
}

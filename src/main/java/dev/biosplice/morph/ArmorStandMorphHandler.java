package dev.biosplice.morph;

import org.jspecify.annotations.Nullable;
import dev.biosplice.config.BioSpliceParticles;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.tocraft.walkers.api.PlayerShape;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class ArmorStandMorphHandler {
    private static final Identifier IMMOBILE_MODIFIER_ID = BioSpliceRegistries.id("armor_stand_immobile");
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,
            EquipmentSlot.LEGS,
            EquipmentSlot.FEET
    };
    private static final Map<UUID, Long> LAST_HIT_TICK = new HashMap<>();
    private static final Map<UUID, ItemizedStand> ITEMIZED = new HashMap<>();

    private static final class ItemizedStand {
        final UUID playerId;
        final GameType previousGameMode;
        ArmorStandRules.ItemizedLocation location;
        int groundAgeTicks;
        int missingGraceTicks;

        ItemizedStand(UUID playerId, GameType previousGameMode, ArmorStandRules.ItemizedLocation location) {
            this.playerId = playerId;
            this.previousGameMode = previousGameMode;
            this.location = location;
            this.groundAgeTicks = 0;
            this.missingGraceTicks = 0;
        }
    }

    private sealed interface SlotChoice permits SlotChoice.None, SlotChoice.Selected {
        enum None implements SlotChoice { INSTANCE }
        record Selected(EquipmentSlot slot) implements SlotChoice {}
    }

    private sealed interface ItemizedSearch permits ItemizedSearch.NotFound, ItemizedSearch.Found {
        enum NotFound implements ItemizedSearch { INSTANCE }
        record Found(ArmorStandRules.ItemizedLocation location) implements ItemizedSearch {}
    }

    private sealed interface ContainerLookup permits ContainerLookup.Missing, ContainerLookup.Found {
        enum Missing implements ContainerLookup { INSTANCE }
        record Found(BlockPos pos) implements ContainerLookup {}
    }

    private sealed interface DroppedStandLookup permits DroppedStandLookup.Missing, DroppedStandLookup.Found {
        enum Missing implements DroppedStandLookup { INSTANCE }
        record Found(ItemEntity itemEntity) implements DroppedStandLookup {}
    }

    private ArmorStandMorphHandler() {}

    private static void playWorldSound(ServerLevel level, BlockPos pos, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, pos, sound, SoundSource.PLAYERS, volume, pitch);
    }

    public static void init() {
        ServerLivingEntityEvents.ALLOW_DAMAGE.register(ArmorStandMorphHandler::onAllowDamage);

        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (world.isClientSide() || !(player instanceof ServerPlayer actor)) {
                return InteractionResult.PASS;
            }
            ItemStack stack = actor.getItemInHand(hand);
            if (!stack.is(Items.ARMOR_STAND)) {
                return InteractionResult.PASS;
            }
            ArmorStandPlayerComponent comp = stack.get(BioSpliceRegistries.ARMOR_STAND_PLAYER_COMPONENT);
            if (comp == null) {
                return InteractionResult.PASS;
            }
            ServerLevel serverLevel = (ServerLevel) world;
            BlockPos clickedPos = hitResult.getBlockPos();
            BlockPos placePos = serverLevel.getBlockState(clickedPos).canBeReplaced()
                    ? clickedPos
                    : clickedPos.relative(hitResult.getDirection());
            float yaw = ArmorStandRules.snapPlacementYaw(actor.getYRot());
            if (placeItemizedPlayer(serverLevel, placePos, yaw, stack, comp)) {
                return InteractionResult.SUCCESS;
            }
            actor.sendOverlayMessage(Component.literal(comp.playerName() + " is not online or cannot be placed here")
                    .withStyle(ChatFormatting.YELLOW));
            return InteractionResult.FAIL;
        });

        ServerTickEvents.END_SERVER_TICK.register(ArmorStandMorphHandler::tickItemizedPlayers);

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer joined = handler.player;
            ItemizedStand stand = ITEMIZED.get(joined.getUUID());
            if (stand != null) {
                joined.setGameMode(GameType.SPECTATOR);
            }
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (ItemizedStand stand : ITEMIZED.values()) {
                ServerPlayer player = server.getPlayerList().getPlayer(stand.playerId);
                if (player != null) {
                    player.setCamera(player);
                    player.setGameMode(stand.previousGameMode);
                }
            }
            ITEMIZED.clear();
            LAST_HIT_TICK.clear();
        });
    }

    public static boolean isArmorStandMorph(ServerPlayer player) {
        return MorphManager.activeMorph(player.getUUID()).isSpecies("armor_stand");
    }

    public static boolean isItemized(UUID playerId) {
        return ITEMIZED.containsKey(playerId);
    }

    static void tickArmorStand(ServerLevel level, ServerPlayer player, MorphSession session) {
        if (ITEMIZED.containsKey(player.getUUID())) {
            return;
        }
        applyImmobilityModifiers(player);
        player.setAirSupply(player.getMaxAirSupply());
        if (session.morphedTicks % 10 == 0) {
            player.removeEffect(MobEffects.POISON);
            player.removeEffect(MobEffects.WITHER);
            player.removeEffect(MobEffects.HUNGER);
            player.removeEffect(MobEffects.NAUSEA);
        }
        if (player.isOnFire() && session.morphedTicks % 15 == 0) {
            BioSpliceParticles.send(level, ParticleTypes.FLAME, player.getX(), player.getY() + 1.0, player.getZ(), 6, 0.25, 0.55, 0.25, 0.02);
            BioSpliceParticles.send(level, ParticleTypes.SMOKE, player.getX(), player.getY() + 1.2, player.getZ(), 6, 0.25, 0.5, 0.25, 0.03);
            emitWoodChips(level, player, 4);
            player.hurtServer(level, level.damageSources().onFire(), 2.0f);
        }
        if (session.morphedTicks % 10 == 0) {
            syncArmorToShape(player);
        }
    }

    static InteractionResult handlePlayerInteract(
            ServerLevel level,
            ServerPlayer actor,
            ServerPlayer target,
            ItemStack held,
            @Nullable Vec3 hitLocation
    ) {
        if (ITEMIZED.containsKey(target.getUUID())) {
            return InteractionResult.PASS;
        }
        if (!held.isEmpty()) {
            if (resolveWearableSlot(target, held) instanceof SlotChoice.Selected(EquipmentSlot targetSlot)) {
                ItemStack existing = target.getItemBySlot(targetSlot).copy();
                ItemStack toEquip = held.copyWithCount(1);
                target.setItemSlot(targetSlot, toEquip);
                if (!actor.isCreative()) {
                    held.shrink(1);
                    if (!existing.isEmpty()) {
                        if (held.isEmpty()) {
                            actor.setItemInHand(InteractionHand.MAIN_HAND, existing);
                        } else if (!actor.getInventory().add(existing)) {
                            Containers.dropItemStack(level, actor.getX(), actor.getY() + 0.5, actor.getZ(), existing);
                        }
                    }
                }
                syncArmorToShape(target);
                playWorldSound(level, target.blockPosition(), SoundEvents.ARMOR_EQUIP_GENERIC.value(), 1.0f, 1.0f);
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        }

        double relY = hitLocation != null ? (hitLocation.y - target.getY()) : 1.0;
        EquipmentSlot clickedSlot = ArmorStandRules.slotForClickHeight(relY);
        SlotChoice stripChoice = !target.getItemBySlot(clickedSlot).isEmpty()
                ? new SlotChoice.Selected(clickedSlot)
                : firstEquippedArmorSlot(target);
        if (!(stripChoice instanceof SlotChoice.Selected(EquipmentSlot stripSlot))) {
            return InteractionResult.PASS;
        }
        ItemStack removed = target.getItemBySlot(stripSlot).copy();
        target.setItemSlot(stripSlot, ItemStack.EMPTY);
        actor.setItemInHand(InteractionHand.MAIN_HAND, removed);
        syncArmorToShape(target);
        playWorldSound(level, target.blockPosition(), SoundEvents.ARMOR_STAND_HIT, 0.85f, 1.1f);
        return InteractionResult.SUCCESS;
    }

    public static boolean tryDispenseArmorStandPlayer(
            ServerLevel level,
            BlockPos targetPos,
            Direction facing,
            ItemStack stack
    ) {
        ArmorStandPlayerComponent comp = stack.get(BioSpliceRegistries.ARMOR_STAND_PLAYER_COMPONENT);
        if (comp == null) {
            return false;
        }
        return placeItemizedPlayer(level, targetPos, facing.toYRot(), stack, comp);
    }

    static void onPlayerUnmorphed(ServerPlayer player) {
        removeImmobilityModifiers(player);
        LAST_HIT_TICK.remove(player.getUUID());
        ItemizedStand removed = ITEMIZED.remove(player.getUUID());
        if (removed != null) {
            player.setCamera(player);
            player.setGameMode(removed.previousGameMode);
            if (player.level() instanceof ServerLevel sl) {
                purgePlayerStandItems(sl.getServer(), player.getUUID());
            }
        }
    }

    private static boolean onAllowDamage(LivingEntity entity, DamageSource source, float amount) {
        if (!(entity instanceof ServerPlayer target) || !(target.level() instanceof ServerLevel level)) {
            return true;
        }
        if (!isArmorStandMorph(target) || ITEMIZED.containsKey(target.getUUID())) {
            return true;
        }
        long gameTime = level.getGameTime();
        long lastHit = LAST_HIT_TICK.getOrDefault(target.getUUID(), -1L);
        long ticksSinceLast = lastHit < 0L ? -1L : (gameTime - lastHit);

        Entity direct = source.getDirectEntity();
        Entity attacker = source.getEntity();
        boolean isCreativeAttacker = attacker instanceof ServerPlayer sp && sp.isCreative();
        ItemStack weapon = attacker instanceof LivingEntity le ? le.getMainHandItem() : ItemStack.EMPTY;
        boolean isAxeHit = direct == attacker && weapon.is(ItemTags.AXES);
        boolean isCriticalHit = direct == attacker
                && attacker instanceof ServerPlayer sp
                && !sp.onGround()
                && sp.fallDistance > 0.0f
                && !sp.isInWater()
                && !sp.onClimbable();
        boolean isFireAspect = direct == attacker && hasFireAspect(level, weapon);
        boolean isProjectile = direct instanceof Projectile;
        boolean isFlamingProjectile = direct instanceof Projectile && direct.isOnFire();
        boolean isMelee = direct == attacker && attacker instanceof LivingEntity;
        boolean isCactus = source.is(DamageTypes.CACTUS);
        boolean isDrownWallStarve = source.is(DamageTypes.DROWN)
                || source.is(DamageTypes.IN_WALL)
                || source.is(DamageTypes.STARVE);
        boolean isLavaInWater = source.is(DamageTypes.LAVA) && target.isInWater();
        boolean isFireOrLava = source.is(DamageTypeTags.IS_FIRE);
        boolean isExplosionOrFirework = source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypes.FIREWORKS);

        ArmorStandRules.DamageOutcome outcome = ArmorStandRules.classifyDamage(new ArmorStandRules.DamageContext(
                isCactus,
                isDrownWallStarve,
                isLavaInWater,
                isFireOrLava,
                isExplosionOrFirework,
                isCreativeAttacker,
                isAxeHit,
                isCriticalHit,
                isFireAspect,
                isProjectile,
                isFlamingProjectile,
                isMelee,
                ticksSinceLast
        ));

        return switch (outcome) {
            case CANCEL_IMMUNE -> false;
            case WOBBLE_ONLY -> {
                LAST_HIT_TICK.put(target.getUUID(), gameTime);
                emitWoodChips(level, target, 8);
                playWorldSound(level, target.blockPosition(), SoundEvents.ARMOR_STAND_HIT, 1.0f, 1.0f);
                target.needsSync = true;
                level.broadcastEntityEvent(target, (byte) 32);
                target.sendOverlayMessage(Component.literal("*clack*").withStyle(ChatFormatting.GOLD));
                yield false;
            }
            case BREAK_TO_ITEM -> {
                LAST_HIT_TICK.remove(target.getUUID());
                itemizePlayer(level, target);
                yield false;
            }
            case DESTROY_NO_ITEM -> {
                destroyStandWithoutItem(level, target, false);
                yield true;
            }
            case FIRE_BURN -> {
                if (isFireAspect || isFlamingProjectile) {
                    target.igniteForSeconds(6.0f);
                }
                emitWoodChips(level, target, 6);
                BioSpliceParticles.send(level, ParticleTypes.FLAME, target.getX(), target.getY() + 1.0, target.getZ(), 8, 0.3, 0.5, 0.3, 0.03);
                playWorldSound(level, target.blockPosition(), SoundEvents.ARMOR_STAND_HIT, 0.9f, 0.85f);
                if (amount >= target.getHealth()) {
                    destroyStandWithoutItem(level, target, true);
                }
                yield true;
            }
            case PASSTHROUGH -> true;
        };
    }

    private static void itemizePlayer(ServerLevel level, ServerPlayer target) {
        dropEquippedArmor(level, target);
        emitWoodChips(level, target, 18);
        playWorldSound(level, target.blockPosition(), SoundEvents.ARMOR_STAND_BREAK, 1.0f, 1.0f);

        ItemStack standStack = ArmorStandPlayerComponent.createStack(target, level.getGameTime());
        ItemEntity dropped = new ItemEntity(level, target.getX(), target.getY() + 0.5, target.getZ(), standStack);
        dropped.setDefaultPickUpDelay();
        level.addFreshEntity(dropped);

        GameType prevMode = target.gameMode.getGameModeForPlayer();
        if (prevMode == GameType.SPECTATOR) {
            prevMode = GameType.SURVIVAL;
        }
        ITEMIZED.put(target.getUUID(), new ItemizedStand(
                target.getUUID(),
                prevMode,
                new ArmorStandRules.ItemizedLocation.GroundItem(
                        level.dimension(),
                        dropped.getUUID(),
                        dropped.getX(),
                        dropped.getY(),
                        dropped.getZ()
                )
        ));
        removeImmobilityModifiers(target);
        target.setGameMode(GameType.SPECTATOR);
        target.sendOverlayMessage(Component.literal("Broken into an Armor Stand item! Despawns in 5:00 if not picked up.")
                .withStyle(ChatFormatting.GOLD));
    }

    private static void destroyStandWithoutItem(ServerLevel level, ServerPlayer target, boolean burned) {
        dropEquippedArmor(level, target);
        emitWoodChips(level, target, 24);
        BioSpliceParticles.send(level, ParticleTypes.LARGE_SMOKE, target.getX(), target.getY() + 1.0, target.getZ(), 14, 0.35, 0.6, 0.35, 0.04);
        if (burned) {
            BioSpliceParticles.send(level, ParticleTypes.FLAME, target.getX(), target.getY() + 1.0, target.getZ(), 14, 0.35, 0.6, 0.35, 0.05);
            playWorldSound(level, target.blockPosition(), SoundEvents.FIRE_EXTINGUISH, 0.8f, 1.0f);
        }
        playWorldSound(level, target.blockPosition(), SoundEvents.ARMOR_STAND_BREAK, 1.0f, 0.8f);
    }

    private static boolean placeItemizedPlayer(
            ServerLevel targetLevel,
            BlockPos placePos,
            float yaw,
            ItemStack stack,
            ArmorStandPlayerComponent comp
    ) {
        MinecraftServer server = targetLevel.getServer();
        ServerPlayer subject = server.getPlayerList().getPlayer(comp.playerId());
        if (subject == null) {
            return false;
        }
        if (!targetLevel.getBlockState(placePos).canBeReplaced()
                || !targetLevel.getBlockState(placePos.above()).canBeReplaced()) {
            return false;
        }
        ItemizedStand stand = ITEMIZED.remove(comp.playerId());
        GameType restoreMode = stand != null ? stand.previousGameMode : GameType.SURVIVAL;
        stack.shrink(1);

        subject.setCamera(subject);
        subject.setGameMode(restoreMode);
        subject.teleportTo(
                targetLevel,
                placePos.getX() + 0.5,
                placePos.getY(),
                placePos.getZ() + 0.5,
                Set.of(),
                yaw,
                0.0f,
                true
        );
        subject.setYHeadRot(yaw);
        subject.setYBodyRot(yaw);
        applyImmobilityModifiers(subject);
        syncArmorToShape(subject);
        playWorldSound(targetLevel, placePos, SoundEvents.ARMOR_STAND_PLACE, 1.0f, 1.0f);
        emitWoodChips(targetLevel, subject, 10);
        subject.sendOverlayMessage(Component.literal("Placed back down as an Armor Stand").withStyle(ChatFormatting.AQUA));
        return true;
    }

    private static void tickItemizedPlayers(MinecraftServer server) {
        if (ITEMIZED.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, ItemizedStand>> it = ITEMIZED.entrySet().iterator();
        while (it.hasNext()) {
            ItemizedStand stand = it.next().getValue();
            ServerPlayer subject = server.getPlayerList().getPlayer(stand.playerId);
            if (subject == null) {
                continue;
            }
            if (subject.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
                subject.setGameMode(GameType.SPECTATOR);
            }
            if (locateItemizedPlayer(server, stand) instanceof ItemizedSearch.Found(ArmorStandRules.ItemizedLocation found)) {
                stand.location = found;
                stand.missingGraceTicks = 0;
                syncSpectatorToLocation(server, subject, stand, found);
            } else {
                stand.missingGraceTicks++;
                if (stand.missingGraceTicks >= 5) {
                    it.remove();
                    handleItemDestroyedOrDespawned(subject, stand);
                }
            }
        }
    }

    private static ItemizedSearch locateItemizedPlayer(MinecraftServer server, ItemizedStand stand) {
        for (ServerPlayer carrier : server.getPlayerList().getPlayers()) {
            if (carrier.getUUID().equals(stand.playerId)) {
                continue;
            }
            if (inventoryContainsPlayerStand(carrier.getInventory(), stand.playerId)
                    || matchesStandStack(carrier.containerMenu.getCarried(), stand.playerId)) {
                return new ItemizedSearch.Found(new ArmorStandRules.ItemizedLocation.CarriedByPlayer(
                        carrier.getUUID(),
                        carrier.getName().getString()
                ));
            }
        }

        if (stand.location instanceof ArmorStandRules.ItemizedLocation.GroundItem ground) {
            ServerLevel lvl = server.getLevel(ground.dimension());
            if (lvl != null) {
                Entity entity = lvl.getEntity(ground.itemEntityId());
                if (entity instanceof ItemEntity itemEntity && itemEntity.isAlive() && !itemEntity.isRemoved()
                        && matchesStandStack(itemEntity.getItem(), stand.playerId)) {
                    stand.groundAgeTicks = itemEntity.getAge();
                    return new ItemizedSearch.Found(new ArmorStandRules.ItemizedLocation.GroundItem(
                            ground.dimension(),
                            itemEntity.getUUID(),
                            itemEntity.getX(),
                            itemEntity.getY(),
                            itemEntity.getZ()
                    ));
                }
                if (findNearbyContainerWithStand(lvl, BlockPos.containing(ground.x(), ground.y(), ground.z()), stand.playerId)
                        instanceof ContainerLookup.Found(BlockPos containerPos)) {
                    return new ItemizedSearch.Found(new ArmorStandRules.ItemizedLocation.StoredInContainer(ground.dimension(), containerPos));
                }
            }
        }

        if (stand.location instanceof ArmorStandRules.ItemizedLocation.StoredInContainer stored) {
            ServerLevel lvl = server.getLevel(stored.dimension());
            if (lvl != null) {
                if (containerContainsPlayerStand(lvl, stored.containerPos(), stand.playerId)) {
                    return new ItemizedSearch.Found(stored);
                }
                if (findNearbyContainerWithStand(lvl, stored.containerPos(), stand.playerId)
                        instanceof ContainerLookup.Found(BlockPos moved)) {
                    return new ItemizedSearch.Found(new ArmorStandRules.ItemizedLocation.StoredInContainer(stored.dimension(), moved));
                }
                if (findNearbyItemEntity(lvl, stored.containerPos(), stand.playerId)
                        instanceof DroppedStandLookup.Found(ItemEntity droppedNearby)) {
                    stand.groundAgeTicks = droppedNearby.getAge();
                    return new ItemizedSearch.Found(new ArmorStandRules.ItemizedLocation.GroundItem(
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
            ServerPlayer prevCarrier = server.getPlayerList().getPlayer(carried.carrierId());
            if (prevCarrier != null && prevCarrier.level() instanceof ServerLevel lvl) {
                if (findNearbyItemEntity(lvl, prevCarrier.blockPosition(), stand.playerId)
                        instanceof DroppedStandLookup.Found(ItemEntity dropped)) {
                    stand.groundAgeTicks = dropped.getAge();
                    return new ItemizedSearch.Found(new ArmorStandRules.ItemizedLocation.GroundItem(
                            lvl.dimension(),
                            dropped.getUUID(),
                            dropped.getX(),
                            dropped.getY(),
                            dropped.getZ()
                    ));
                }
                if (findNearbyContainerWithStand(lvl, prevCarrier.blockPosition(), stand.playerId)
                        instanceof ContainerLookup.Found(BlockPos placedInContainer)) {
                    return new ItemizedSearch.Found(new ArmorStandRules.ItemizedLocation.StoredInContainer(lvl.dimension(), placedInContainer));
                }
            }
        }

        return ItemizedSearch.NotFound.INSTANCE;
    }

    private static void syncSpectatorToLocation(
            MinecraftServer server,
            ServerPlayer subject,
            ItemizedStand stand,
            ArmorStandRules.ItemizedLocation location
    ) {
        switch (location) {
            case ArmorStandRules.ItemizedLocation.GroundItem ground -> {
                ServerLevel lvl = server.getLevel(ground.dimension());
                if (lvl != null) {
                    subject.setCamera(subject);
                    if (subject.level() != lvl || subject.distanceToSqr(ground.x(), ground.y() + 0.5, ground.z()) > 0.25) {
                        subject.teleportTo(lvl, ground.x(), ground.y() + 0.5, ground.z(), Set.of(), subject.getYRot(), subject.getXRot(), false);
                    }
                }
                if (server.getTickCount() % 20 == 0) {
                    subject.sendOverlayMessage(Component.literal(
                            "Dropped as an Armor Stand — despawns in " + ArmorStandRules.formatDespawnRemaining(stand.groundAgeTicks)
                    ).withStyle(ChatFormatting.GOLD));
                }
            }
            case ArmorStandRules.ItemizedLocation.CarriedByPlayer carried -> {
                ServerPlayer carrier = server.getPlayerList().getPlayer(carried.carrierId());
                if (carrier != null && carrier.level() instanceof ServerLevel lvl) {
                    if (subject.level() != lvl) {
                        subject.teleportTo(lvl, carrier.getX(), carrier.getY(), carrier.getZ(), Set.of(), carrier.getYRot(), carrier.getXRot(), false);
                    }
                    subject.setCamera(carrier);
                }
                if (server.getTickCount() % 20 == 0) {
                    subject.sendOverlayMessage(Component.literal("Carried as an Armor Stand by " + carried.carrierName())
                            .withStyle(ChatFormatting.AQUA));
                }
            }
            case ArmorStandRules.ItemizedLocation.StoredInContainer stored -> {
                ServerLevel lvl = server.getLevel(stored.dimension());
                if (lvl != null) {
                    subject.setCamera(subject);
                    double cx = stored.containerPos().getX() + 0.5;
                    double cy = stored.containerPos().getY() + 0.5;
                    double cz = stored.containerPos().getZ() + 0.5;
                    if (subject.level() != lvl || subject.distanceToSqr(cx, cy, cz) > 0.25) {
                        subject.teleportTo(lvl, cx, cy, cz, Set.of(), subject.getYRot(), subject.getXRot(), false);
                    }
                }
                if (server.getTickCount() % 20 == 0) {
                    subject.sendOverlayMessage(Component.literal("Stored inside a container as an Armor Stand")
                            .withStyle(ChatFormatting.YELLOW));
                }
            }
        }
    }

    private static void handleItemDestroyedOrDespawned(ServerPlayer subject, ItemizedStand stand) {
        subject.setCamera(subject);
        subject.setGameMode(stand.previousGameMode);
        if (subject.level() instanceof ServerLevel lvl) {
            boolean despawned = stand.groundAgeTicks >= ArmorStandRules.DESPAWN_LIFETIME_TICKS - 40;
            String msg = despawned
                    ? "Your Armor Stand item despawned after 5 minutes!"
                    : "Your Armor Stand item was destroyed!";
            subject.sendOverlayMessage(Component.literal(msg).withStyle(ChatFormatting.RED));
            subject.hurtServer(lvl, lvl.damageSources().genericKill(), Float.MAX_VALUE);
        }
    }

    private static void applyImmobilityModifiers(ServerPlayer player) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && !speed.hasModifier(IMMOBILE_MODIFIER_ID)) {
            speed.addTransientModifier(new AttributeModifier(
                    IMMOBILE_MODIFIER_ID,
                    -1.0,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
            ));
        }
        AttributeInstance jump = player.getAttribute(Attributes.JUMP_STRENGTH);
        if (jump != null && !jump.hasModifier(IMMOBILE_MODIFIER_ID)) {
            jump.addTransientModifier(new AttributeModifier(
                    IMMOBILE_MODIFIER_ID,
                    -1.0,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
            ));
        }
    }

    private static void removeImmobilityModifiers(ServerPlayer player) {
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.removeModifier(IMMOBILE_MODIFIER_ID);
        }
        AttributeInstance jump = player.getAttribute(Attributes.JUMP_STRENGTH);
        if (jump != null) {
            jump.removeModifier(IMMOBILE_MODIFIER_ID);
        }
    }

    private static void syncArmorToShape(ServerPlayer player) {
        LivingEntity shape = PlayerShape.getCurrentShape(player);
        if (shape instanceof ArmorStand stand) {
            for (EquipmentSlot slot : ARMOR_SLOTS) {
                stand.setItemSlot(slot, player.getItemBySlot(slot).copy());
            }
            MorphManager.updateShapeInternal(player, stand);
        }
    }

    private static SlotChoice resolveWearableSlot(ServerPlayer target, ItemStack stack) {
        if (stack.is(Items.CARVED_PUMPKIN) || stack.is(ItemTags.SKULLS)) {
            return new SlotChoice.Selected(EquipmentSlot.HEAD);
        }
        EquipmentSlot slot = target.getEquipmentSlotForItem(stack);
        if (slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR) {
            return new SlotChoice.Selected(slot);
        }
        return SlotChoice.None.INSTANCE;
    }

    private static SlotChoice firstEquippedArmorSlot(ServerPlayer target) {
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            if (!target.getItemBySlot(slot).isEmpty()) {
                return new SlotChoice.Selected(slot);
            }
        }
        return SlotChoice.None.INSTANCE;
    }

    private static void dropEquippedArmor(ServerLevel level, ServerPlayer target) {
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack worn = target.getItemBySlot(slot);
            if (!worn.isEmpty()) {
                Containers.dropItemStack(level, target.getX(), target.getY() + 0.5, target.getZ(), worn.copy());
                target.setItemSlot(slot, ItemStack.EMPTY);
            }
        }
        syncArmorToShape(target);
    }

    private static boolean hasFireAspect(ServerLevel level, ItemStack weapon) {
        if (weapon.isEmpty()) {
            return false;
        }
        Optional<Holder.Reference<Enchantment>> fireAspect = level.registryAccess()
                .lookupOrThrow(Registries.ENCHANTMENT)
                .get(Enchantments.FIRE_ASPECT);
        return fireAspect.map(ref -> EnchantmentHelper.getItemEnchantmentLevel(ref, weapon) > 0).orElse(false);
    }

    private static void emitWoodChips(ServerLevel level, ServerPlayer target, int count) {
        BlockParticleOption chips = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.defaultBlockState());
        BioSpliceParticles.send(level, chips, target.getX(), target.getY() + 1.0, target.getZ(), count, 0.25, 0.5, 0.25, 0.08);
    }

    private static boolean matchesStandStack(ItemStack stack, UUID playerId) {
        if (stack.isEmpty() || !stack.is(Items.ARMOR_STAND)) {
            return false;
        }
        ArmorStandPlayerComponent comp = stack.get(BioSpliceRegistries.ARMOR_STAND_PLAYER_COMPONENT);
        return comp != null && comp.playerId().equals(playerId);
    }

    private static boolean inventoryContainsPlayerStand(Inventory inv, UUID playerId) {
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (matchesStandStack(inv.getItem(i), playerId)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containerContainsPlayerStand(ServerLevel level, BlockPos pos, UUID playerId) {
        if (!level.isLoaded(pos)) {
            return false;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof Container container)) {
            return false;
        }
        for (int i = 0; i < container.getContainerSize(); i++) {
            if (matchesStandStack(container.getItem(i), playerId)) {
                return true;
            }
        }
        return false;
    }

    private static ContainerLookup findNearbyContainerWithStand(ServerLevel level, BlockPos center, UUID playerId) {
        for (int dx = -4; dx <= 4; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -4; dz <= 4; dz++) {
                    BlockPos p = center.offset(dx, dy, dz);
                    if (containerContainsPlayerStand(level, p, playerId)) {
                        return new ContainerLookup.Found(p.immutable());
                    }
                }
            }
        }
        return ContainerLookup.Missing.INSTANCE;
    }

    private static DroppedStandLookup findNearbyItemEntity(ServerLevel level, BlockPos center, UUID playerId) {
        var box = net.minecraft.world.phys.AABB.ofSize(Vec3.atCenterOf(center), 16.0, 12.0, 16.0);
        for (ItemEntity itemEntity : level.getEntitiesOfClass(ItemEntity.class, box)) {
            if (itemEntity.isAlive() && !itemEntity.isRemoved() && matchesStandStack(itemEntity.getItem(), playerId)) {
                return new DroppedStandLookup.Found(itemEntity);
            }
        }
        return DroppedStandLookup.Missing.INSTANCE;
    }

    private static void purgePlayerStandItems(MinecraftServer server, UUID playerId) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Inventory inv = p.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                if (matchesStandStack(inv.getItem(i), playerId)) {
                    inv.setItem(i, ItemStack.EMPTY);
                }
            }
            if (matchesStandStack(p.containerMenu.getCarried(), playerId)) {
                p.containerMenu.setCarried(ItemStack.EMPTY);
            }
        }
    }
}

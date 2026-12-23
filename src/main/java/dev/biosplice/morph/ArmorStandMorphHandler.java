package dev.biosplice.morph;

import dev.biosplice.util.WorldAudio;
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
import net.minecraft.world.level.entity.EntityTypeTest;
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

    private static final int CREATIVE_CURSOR_GRACE_TICKS = 600;

    private sealed interface CreativeCursorHold permits CreativeCursorHold.None, CreativeCursorHold.Held {
        enum None implements CreativeCursorHold { INSTANCE }
        record Held(UUID carrierId, String carrierName, int remainingTicks) implements CreativeCursorHold {}
    }

    private static final class ItemizedStand {
        final UUID playerId;
        final UUID instanceId;
        final GameType previousGameMode;
        ArmorStandRules.ItemizedLocation location;
        int groundAgeTicks;
        int missingGraceTicks;
        CreativeCursorHold cursorHold;

        ItemizedStand(UUID playerId, UUID instanceId, GameType previousGameMode, ArmorStandRules.ItemizedLocation location) {
            this.playerId = playerId;
            this.instanceId = instanceId;
            this.previousGameMode = previousGameMode;
            this.location = location;
            this.groundAgeTicks = 0;
            this.missingGraceTicks = 0;
            this.cursorHold = CreativeCursorHold.None.INSTANCE;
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
        WorldAudio.play(level, pos, sound, SoundSource.PLAYERS, volume, pitch);
    }

    public static void init() {
        ServerLivingEntityEvents.ALLOW_DAMAGE.register(ArmorStandMorphHandler::onAllowDamage);

        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (!stack.is(Items.ARMOR_STAND)) {
                return InteractionResult.PASS;
            }
            if (!(stack.get(BioSpliceRegistries.ARMOR_STAND_PLAYER_COMPONENT) instanceof ArmorStandPlayerComponent comp)) {
                return InteractionResult.PASS;
            }
            if (world.isClientSide()) {
                return InteractionResult.SUCCESS;
            }
            if (!(player instanceof ServerPlayer actor) || !(world instanceof ServerLevel serverLevel)) {
                return InteractionResult.PASS;
            }
            BlockPos clickedPos = hitResult.getBlockPos();
            BlockPos placePos = serverLevel.getBlockState(clickedPos).canBeReplaced()
                    ? clickedPos
                    : clickedPos.relative(hitResult.getDirection());
            float yaw = ArmorStandRules.snapPlacementYaw(actor.getYRot());
            ArmorStandRules.PlacementValidation result = placeItemizedPlayer(serverLevel, placePos, yaw, stack, comp);
            return switch (result) {
                case ArmorStandRules.PlacementValidation.Allowed _ -> {
                    actor.setItemInHand(hand, ItemStack.EMPTY);
                    actor.inventoryMenu.broadcastFullState();
                    yield InteractionResult.SUCCESS;
                }
                case ArmorStandRules.PlacementValidation.StaleCopy _ -> {
                    stack.setCount(0);
                    actor.setItemInHand(hand, ItemStack.EMPTY);
                    actor.inventoryMenu.broadcastFullState();
                    actor.sendOverlayMessage(Component.literal("That Armor Stand copy is no longer active")
                            .withStyle(ChatFormatting.YELLOW));
                    yield InteractionResult.SUCCESS;
                }
                case ArmorStandRules.PlacementValidation.SubjectOffline _ -> {
                    actor.sendOverlayMessage(Component.literal(comp.playerName() + " is not online")
                            .withStyle(ChatFormatting.YELLOW));
                    yield InteractionResult.FAIL;
                }
                case ArmorStandRules.PlacementValidation.BlockedSpace _ -> {
                    actor.sendOverlayMessage(Component.literal("Not enough room to place " + comp.playerName())
                            .withStyle(ChatFormatting.YELLOW));
                    yield InteractionResult.FAIL;
                }
            };
        });

        ServerTickEvents.END_SERVER_TICK.register(ArmorStandMorphHandler::tickItemizedPlayers);

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer joined = handler.player;
            if (ITEMIZED.get(joined.getUUID()) instanceof ItemizedStand stand) {
                joined.setGameMode(GameType.SPECTATOR);
            }
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (ItemizedStand stand : ITEMIZED.values()) {
                if (server.getPlayerList().getPlayer(stand.playerId) instanceof ServerPlayer player) {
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

    sealed interface InteractHitPoint {
        enum Unspecified implements InteractHitPoint { INSTANCE }

        record At(Vec3 location) implements InteractHitPoint {}
    }

    static InteractionResult handlePlayerInteract(
            ServerLevel level,
            ServerPlayer actor,
            ServerPlayer target,
            ItemStack held,
            InteractHitPoint hitPoint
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

        double relY = hitPoint instanceof InteractHitPoint.At(Vec3 location) ? (location.y - target.getY()) : 1.0;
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
        if (!(stack.get(BioSpliceRegistries.ARMOR_STAND_PLAYER_COMPONENT) instanceof ArmorStandPlayerComponent comp)) {
            return false;
        }
        ArmorStandRules.PlacementValidation result = placeItemizedPlayer(level, targetPos, facing.toYRot(), stack, comp);
        return switch (result) {
            case ArmorStandRules.PlacementValidation.Allowed _ -> true;
            case ArmorStandRules.PlacementValidation.StaleCopy _ -> {
                stack.setCount(0);
                yield false;
            }
            case ArmorStandRules.PlacementValidation.SubjectOffline _,
                    ArmorStandRules.PlacementValidation.BlockedSpace _ -> false;
        };
    }

    public static void onCreativeSlotCleared(ServerPlayer actor, ItemStack previousStack) {
        if (!(previousStack.get(BioSpliceRegistries.ARMOR_STAND_PLAYER_COMPONENT) instanceof ArmorStandPlayerComponent comp)) {
            return;
        }
        if (ITEMIZED.get(comp.playerId()) instanceof ItemizedStand stand
                && stand.instanceId.equals(comp.instanceId())) {
            stand.cursorHold = new CreativeCursorHold.Held(
                    actor.getUUID(),
                    actor.getName().getString(),
                    CREATIVE_CURSOR_GRACE_TICKS
            );
        }
    }

    public static void onCreativeInventoryClosed(UUID actorId) {
        for (ItemizedStand stand : ITEMIZED.values()) {
            if (stand.cursorHold instanceof CreativeCursorHold.Held held && held.carrierId().equals(actorId)) {
                stand.cursorHold = CreativeCursorHold.None.INSTANCE;
            }
        }
    }

    public static boolean allowCreativeSlotPacket(ServerPlayer actor, int targetSlotNum, ItemStack incoming) {
        if (!(incoming.get(BioSpliceRegistries.ARMOR_STAND_PLAYER_COMPONENT) instanceof ArmorStandPlayerComponent comp)) {
            return true;
        }
        if (!(actor.level() instanceof ServerLevel level)) {
            return false;
        }
        if (!(ITEMIZED.get(comp.playerId()) instanceof ItemizedStand stand)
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

    static void onPlayerUnmorphed(ServerPlayer player) {
        removeImmobilityModifiers(player);
        LAST_HIT_TICK.remove(player.getUUID());
        ItemizedStand removed = ITEMIZED.remove(player.getUUID());
        if (removed instanceof ItemizedStand stand) {
            player.setCamera(player);
            player.setGameMode(stand.previousGameMode);
        }
        if (player.level() instanceof ServerLevel sl) {
            purgeAllPlayerStandItems(sl.getServer(), player.getUUID());
            if (removed instanceof ItemizedStand stand) {
                purgeContainerIfStored(sl.getServer(), player.getUUID(), stand.location);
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
        ItemizedStand existing = ITEMIZED.get(target.getUUID());
        purgeAllPlayerStandItems(level.getServer(), target.getUUID());
        if (existing instanceof ItemizedStand stand) {
            purgeContainerIfStored(level.getServer(), target.getUUID(), stand.location);
        }
        dropEquippedArmor(level, target);
        emitWoodChips(level, target, 18);
        playWorldSound(level, target.blockPosition(), SoundEvents.ARMOR_STAND_BREAK, 1.0f, 1.0f);

        UUID instanceId = UUID.randomUUID();
        ItemStack standStack = ArmorStandPlayerComponent.createStack(target, level.getGameTime(), instanceId);
        ItemEntity dropped = new ItemEntity(level, target.getX(), target.getY() + 0.5, target.getZ(), standStack);
        dropped.setDefaultPickUpDelay();
        level.addFreshEntity(dropped);

        GameType prevMode = target.gameMode.getGameModeForPlayer();
        if (prevMode == GameType.SPECTATOR) {
            prevMode = GameType.SURVIVAL;
        }
        ITEMIZED.put(target.getUUID(), new ItemizedStand(
                target.getUUID(),
                instanceId,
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

    private static ArmorStandRules.PlacementValidation placeItemizedPlayer(
            ServerLevel targetLevel,
            BlockPos placePos,
            float yaw,
            ItemStack stack,
            ArmorStandPlayerComponent comp
    ) {
        MinecraftServer server = targetLevel.getServer();
        ItemizedStand activeStand = ITEMIZED.get(comp.playerId());
        ServerPlayer subject = server.getPlayerList().getPlayer(comp.playerId());
        boolean subjectOnline = subject instanceof ServerPlayer;
        boolean subjectIsArmorStand = subject instanceof ServerPlayer && isArmorStandMorph(subject);
        boolean hasActiveItemization = activeStand instanceof ItemizedStand;
        boolean instanceMatches = activeStand instanceof ItemizedStand stand && stand.instanceId.equals(comp.instanceId());
        boolean spaceClear = targetLevel.getBlockState(placePos).canBeReplaced()
                && targetLevel.getBlockState(placePos.above()).canBeReplaced();
        ArmorStandRules.PlacementValidation validation = ArmorStandRules.evaluatePlacement(
                subjectOnline,
                subjectIsArmorStand,
                hasActiveItemization,
                instanceMatches,
                spaceClear
        );
        if (!(validation instanceof ArmorStandRules.PlacementValidation.Allowed) || !(subject instanceof ServerPlayer) || !(activeStand instanceof ItemizedStand)) {
            return validation;
        }
        ITEMIZED.remove(comp.playerId());
        GameType restoreMode = activeStand.previousGameMode;
        stack.setCount(0);
        purgeAllPlayerStandItems(server, comp.playerId());
        purgeContainerIfStored(server, comp.playerId(), activeStand.location);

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
        return ArmorStandRules.PlacementValidation.Allowed.INSTANCE;
    }

    private static void tickItemizedPlayers(MinecraftServer server) {
        if (ITEMIZED.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, ItemizedStand>> it = ITEMIZED.entrySet().iterator();
        while (it.hasNext()) {
            ItemizedStand stand = it.next().getValue();
            if (!(server.getPlayerList().getPlayer(stand.playerId) instanceof ServerPlayer subject)) {
                continue;
            }
            if (subject.gameMode.getGameModeForPlayer() != GameType.SPECTATOR) {
                subject.setGameMode(GameType.SPECTATOR);
            }
            if (locateItemizedPlayer(server, stand) instanceof ItemizedSearch.Found(ArmorStandRules.ItemizedLocation found)) {
                stand.location = found;
                stand.missingGraceTicks = 0;
                stand.cursorHold = CreativeCursorHold.None.INSTANCE;
                deduplicateActiveStand(server, stand, found);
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
                    purgeAllPlayerStandItems(server, stand.playerId);
                    purgeContainerIfStored(server, stand.playerId, stand.location);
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
            if (inventoryContainsActiveStand(carrier.getInventory(), stand)
                    || matchesActiveStandStack(carrier.containerMenu.getCarried(), stand)) {
                return new ItemizedSearch.Found(new ArmorStandRules.ItemizedLocation.CarriedByPlayer(
                        carrier.getUUID(),
                        carrier.getName().getString()
                ));
            }
        }

        if (stand.location instanceof ArmorStandRules.ItemizedLocation.GroundItem ground) {
            if (server.getLevel(ground.dimension()) instanceof ServerLevel lvl) {
                Entity entity = lvl.getEntity(ground.itemEntityId());
                if (entity instanceof ItemEntity itemEntity && itemEntity.isAlive() && !itemEntity.isRemoved()
                        && matchesActiveStandStack(itemEntity.getItem(), stand)) {
                    stand.groundAgeTicks = itemEntity.getAge();
                    return new ItemizedSearch.Found(new ArmorStandRules.ItemizedLocation.GroundItem(
                            ground.dimension(),
                            itemEntity.getUUID(),
                            itemEntity.getX(),
                            itemEntity.getY(),
                            itemEntity.getZ()
                    ));
                }
                if (findNearbyContainerWithStand(lvl, BlockPos.containing(ground.x(), ground.y(), ground.z()), stand)
                        instanceof ContainerLookup.Found(BlockPos containerPos)) {
                    return new ItemizedSearch.Found(new ArmorStandRules.ItemizedLocation.StoredInContainer(ground.dimension(), containerPos));
                }
            }
        }

        if (stand.location instanceof ArmorStandRules.ItemizedLocation.StoredInContainer stored) {
            if (server.getLevel(stored.dimension()) instanceof ServerLevel lvl) {
                if (containerContainsActiveStand(lvl, stored.containerPos(), stand)) {
                    return new ItemizedSearch.Found(stored);
                }
                if (findNearbyContainerWithStand(lvl, stored.containerPos(), stand)
                        instanceof ContainerLookup.Found(BlockPos moved)) {
                    return new ItemizedSearch.Found(new ArmorStandRules.ItemizedLocation.StoredInContainer(stored.dimension(), moved));
                }
                if (findNearbyItemEntity(lvl, stored.containerPos(), stand)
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
            if (server.getPlayerList().getPlayer(carried.carrierId()) instanceof ServerPlayer prevCarrier && prevCarrier.level() instanceof ServerLevel lvl) {
                if (findNearbyItemEntity(lvl, prevCarrier.blockPosition(), stand)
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
                if (findNearbyContainerWithStand(lvl, prevCarrier.blockPosition(), stand)
                        instanceof ContainerLookup.Found(BlockPos placedInContainer)) {
                    return new ItemizedSearch.Found(new ArmorStandRules.ItemizedLocation.StoredInContainer(lvl.dimension(), placedInContainer));
                }
            }
        }

        for (ServerLevel lvl : server.getAllLevels()) {
            for (ItemEntity itemEntity : lvl.getEntities(EntityTypeTest.forClass(ItemEntity.class),
                    e -> e.isAlive() && !e.isRemoved() && matchesActiveStandStack(e.getItem(), stand))) {
                stand.groundAgeTicks = itemEntity.getAge();
                return new ItemizedSearch.Found(new ArmorStandRules.ItemizedLocation.GroundItem(
                        lvl.dimension(),
                        itemEntity.getUUID(),
                        itemEntity.getX(),
                        itemEntity.getY(),
                        itemEntity.getZ()
                ));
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
                if (server.getLevel(ground.dimension()) instanceof ServerLevel lvl) {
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
                if (server.getPlayerList().getPlayer(carried.carrierId()) instanceof ServerPlayer carrier && carrier.level() instanceof ServerLevel lvl) {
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

    private static void applyImmobilityModifiers(ServerPlayer player) {
        if (player.getAttribute(Attributes.MOVEMENT_SPEED) instanceof AttributeInstance speed && !speed.hasModifier(IMMOBILE_MODIFIER_ID)) {
            speed.addTransientModifier(new AttributeModifier(
                    IMMOBILE_MODIFIER_ID,
                    -1.0,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
            ));
        }
        if (player.getAttribute(Attributes.JUMP_STRENGTH) instanceof AttributeInstance jump && !jump.hasModifier(IMMOBILE_MODIFIER_ID)) {
            jump.addTransientModifier(new AttributeModifier(
                    IMMOBILE_MODIFIER_ID,
                    -1.0,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
            ));
        }
    }

    private static void removeImmobilityModifiers(ServerPlayer player) {
        if (player.getAttribute(Attributes.MOVEMENT_SPEED) instanceof AttributeInstance speed) {
            speed.removeModifier(IMMOBILE_MODIFIER_ID);
        }
        if (player.getAttribute(Attributes.JUMP_STRENGTH) instanceof AttributeInstance jump) {
            jump.removeModifier(IMMOBILE_MODIFIER_ID);
        }
    }

    private static void syncArmorToShape(ServerPlayer player) {
        LivingEntity shape = PlayerShape.getCurrentShape(player);
        if (shape instanceof ArmorStand stand) {
            for (EquipmentSlot slot : ARMOR_SLOTS) {
                stand.setItemSlot(slot, player.getItemBySlot(slot).copy());
            }
            MorphManager.updateShapeInternal(player, new MorphManager.ShapeUpdate.ApplyCreature(stand));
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
        return stack.get(BioSpliceRegistries.ARMOR_STAND_PLAYER_COMPONENT) instanceof ArmorStandPlayerComponent comp
                && comp.playerId().equals(playerId);
    }

    private static boolean matchesActiveStandStack(ItemStack stack, ItemizedStand stand) {
        if (stack.isEmpty() || !stack.is(Items.ARMOR_STAND)) {
            return false;
        }
        return stack.get(BioSpliceRegistries.ARMOR_STAND_PLAYER_COMPONENT) instanceof ArmorStandPlayerComponent comp
                && comp.playerId().equals(stand.playerId)
                && comp.instanceId().equals(stand.instanceId);
    }

    private static boolean inventoryContainsActiveStand(Inventory inv, ItemizedStand stand) {
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (matchesActiveStandStack(inv.getItem(i), stand)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containerContainsActiveStand(ServerLevel level, BlockPos pos, ItemizedStand stand) {
        if (!level.isLoaded(pos)) {
            return false;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof Container container)) {
            return false;
        }
        for (int i = 0; i < container.getContainerSize(); i++) {
            if (matchesActiveStandStack(container.getItem(i), stand)) {
                return true;
            }
        }
        return false;
    }

    private static ContainerLookup findNearbyContainerWithStand(ServerLevel level, BlockPos center, ItemizedStand stand) {
        for (int dx = -4; dx <= 4; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -4; dz <= 4; dz++) {
                    BlockPos p = center.offset(dx, dy, dz);
                    if (containerContainsActiveStand(level, p, stand)) {
                        return new ContainerLookup.Found(p.immutable());
                    }
                }
            }
        }
        return ContainerLookup.Missing.INSTANCE;
    }

    private static DroppedStandLookup findNearbyItemEntity(ServerLevel level, BlockPos center, ItemizedStand stand) {
        var box = net.minecraft.world.phys.AABB.ofSize(Vec3.atCenterOf(center), 16.0, 12.0, 16.0);
        for (ItemEntity itemEntity : level.getEntitiesOfClass(ItemEntity.class, box)) {
            if (itemEntity.isAlive() && !itemEntity.isRemoved() && matchesActiveStandStack(itemEntity.getItem(), stand)) {
                return new DroppedStandLookup.Found(itemEntity);
            }
        }
        return DroppedStandLookup.Missing.INSTANCE;
    }

    private static boolean existsActiveCopyElsewhere(
            MinecraftServer server,
            ItemizedStand stand,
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
                if (matchesActiveStandStack(candidate, stand)) {
                    return true;
                }
            }
            if (matchesActiveStandStack(player.containerMenu.getCarried(), stand)) {
                return true;
            }
        }
        for (ServerLevel lvl : server.getAllLevels()) {
            for (ItemEntity itemEntity : lvl.getEntities(EntityTypeTest.forClass(ItemEntity.class),
                    e -> e.isAlive() && !e.isRemoved() && matchesActiveStandStack(e.getItem(), stand))) {
                return true;
            }
        }
        if (stand.location instanceof ArmorStandRules.ItemizedLocation.StoredInContainer stored
                && server.getLevel(stored.dimension()) instanceof ServerLevel lvl
                && containerContainsActiveStand(lvl, stored.containerPos(), stand)) {
            return true;
        }
        return false;
    }

    private static void deduplicateActiveStand(
            MinecraftServer server,
            ItemizedStand stand,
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
                    && matchesActiveStandStack(canonicalEntity.getItem(), stand)) {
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
                    e -> e.isAlive() && !e.isRemoved() && matchesStandStack(e.getItem(), stand.playerId))) {
                if (canonicalLocation instanceof ArmorStandRules.ItemizedLocation.GroundItem ground
                        && canonicalClaimed
                        && itemEntity.getUUID().equals(ground.itemEntityId())) {
                    continue;
                }
                ArmorStandRules.CopyDisposition disposition = ArmorStandRules.evaluateCopy(
                        true,
                        matchesActiveStandStack(itemEntity.getItem(), stand),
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

    private static boolean deduplicatePlayerInventory(ServerPlayer player, ItemizedStand stand, boolean alreadyClaimed) {
        boolean claimed = alreadyClaimed;
        boolean modified = false;
        boolean carrierIsSubject = player.getUUID().equals(stand.playerId);
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (!matchesStandStack(item, stand.playerId)) {
                continue;
            }
            ArmorStandRules.CopyDisposition disposition = ArmorStandRules.evaluateCopy(
                    !carrierIsSubject,
                    matchesActiveStandStack(item, stand),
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
        if (matchesStandStack(carried, stand.playerId)) {
            ArmorStandRules.CopyDisposition disposition = ArmorStandRules.evaluateCopy(
                    !carrierIsSubject,
                    matchesActiveStandStack(carried, stand),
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

    private static boolean deduplicateContainer(ServerLevel level, BlockPos pos, ItemizedStand stand, boolean alreadyClaimed) {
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
            if (!matchesStandStack(item, stand.playerId)) {
                continue;
            }
            ArmorStandRules.CopyDisposition disposition = ArmorStandRules.evaluateCopy(
                    true,
                    matchesActiveStandStack(item, stand),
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

    private static void purgeAllPlayerStandItems(MinecraftServer server, UUID playerId) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            boolean modified = false;
            Inventory inv = p.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                if (matchesStandStack(inv.getItem(i), playerId)) {
                    inv.setItem(i, ItemStack.EMPTY);
                    modified = true;
                }
            }
            if (matchesStandStack(p.containerMenu.getCarried(), playerId)) {
                p.containerMenu.setCarried(ItemStack.EMPTY);
                modified = true;
            }
            if (modified) {
                p.inventoryMenu.broadcastFullState();
            }
        }
        for (ServerLevel lvl : server.getAllLevels()) {
            for (ItemEntity itemEntity : lvl.getEntities(EntityTypeTest.forClass(ItemEntity.class),
                    e -> e.isAlive() && !e.isRemoved() && matchesStandStack(e.getItem(), playerId))) {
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
                if (matchesStandStack(container.getItem(i), playerId)) {
                    container.setItem(i, ItemStack.EMPTY);
                    modified = true;
                }
            }
            if (modified) {
                container.setChanged();
            }
        }
    }
}

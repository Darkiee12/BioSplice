package dev.biosplice.morph;

import dev.tocraft.walkers.api.PlayerShape;
import dev.biosplice.network.LeashSyncPayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.cow.CowSoundVariants;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MorphInteractionManager {
    private static final Map<UUID, Long> MILK_COOLDOWNS = new HashMap<>();
    private static final Map<UUID, Long> BRUSH_COOLDOWNS = new HashMap<>();
    private static final Map<UUID, SimpleContainer> SADDLEBAGS = new HashMap<>();
    private static final Map<UUID, UUID> LEASHES = new HashMap<>();
    private static final Map<UUID, ItemStack> EQUIPPED_SADDLES = new HashMap<>();
    private static final Map<UUID, ItemStack> EQUIPPED_BODY_ARMOR = new HashMap<>();
    private static final Map<UUID, Long> LAST_SNEAK_TAP = new HashMap<>();
    private static final Map<UUID, Boolean> PREV_SNEAK = new HashMap<>();

    private MorphInteractionManager() {}

    public static void init() {
        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (hand != InteractionHand.MAIN_HAND || !(entity instanceof ServerPlayer target) || !(player instanceof ServerPlayer actor)) {
                return InteractionResult.PASS;
            }
            if (world.isClientSide() || actor == target || actor.isSpectator() || target.isSpectator() || !target.isAlive()) {
                return InteractionResult.PASS;
            }
            Identifier morphId = MorphManager.activeMorphId(target.getUUID());
            if (morphId == null) {
                return InteractionResult.PASS;
            }
            return handleInteraction((ServerLevel) world, actor, target, morphId.getPath(), actor.getItemInHand(hand));
        });

        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp)) {
                return InteractionResult.PASS;
            }
            Identifier morphId = MorphManager.activeMorphId(sp.getUUID());
            if (morphId == null) {
                return InteractionResult.PASS;
            }
            ItemStack held = sp.getItemInHand(hand);
            if ("copper_golem".equals(morphId.getPath())) {
                if (held.is(Items.HONEYCOMB) && MorphManager.tryWaxCopperGolem((ServerLevel) world, sp, sp, held)) {
                    return InteractionResult.SUCCESS;
                }
                if (held.is(ItemTags.AXES) && MorphManager.tryScrapeCopperGolem((ServerLevel) world, sp, sp, held)) {
                    return InteractionResult.SUCCESS;
                }
            }
            if (tryToggleMobGear((ServerLevel) world, sp, sp, morphId.getPath(), held)) {
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.PASS;
        });

        ServerTickEvents.END_SERVER_TICK.register(MorphInteractionManager::tickLeashes);
        ServerLifecycleEvents.SERVER_STOPPING.register(MorphInteractionManager::onServerStopping);
    }

    private static InteractionResult handleInteraction(
            ServerLevel level,
            ServerPlayer actor,
            ServerPlayer target,
            String mob,
            ItemStack held
    ) {
        if (held.is(Items.LEAD)) {
            UUID currentHolder = LEASHES.get(target.getUUID());
            if (currentHolder != null && currentHolder.equals(actor.getUUID())) {
                releaseLeash(level, target, actor, true);
                return InteractionResult.SUCCESS;
            }
            if (currentHolder == null) {
                LEASHES.put(target.getUUID(), actor.getUUID());
                if (!actor.isCreative()) {
                    held.shrink(1);
                }
                level.playSound(null, target.blockPosition(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 0.8f, 1.0f);
                target.sendOverlayMessage(Component.literal("Leashed by " + actor.getName().getString() + " — double-tap Shift to break free").withStyle(ChatFormatting.YELLOW));
                broadcastLeashes(level);
                return InteractionResult.SUCCESS;
            }
        }

        if (tryToggleMobGear(level, actor, target, mob, held)) {
            return InteractionResult.SUCCESS;
        }

        if ("copper_golem".equals(mob)) {
            if (held.is(Items.HONEYCOMB) && MorphManager.tryWaxCopperGolem(level, actor, target, held)) {
                return InteractionResult.SUCCESS;
            }
            if (held.is(ItemTags.AXES) && MorphManager.tryScrapeCopperGolem(level, actor, target, held)) {
                return InteractionResult.SUCCESS;
            }
        }

        if ("armadillo".equals(mob) && held.is(Items.BRUSH)) {
            long now = level.getGameTime();
            long until = BRUSH_COOLDOWNS.getOrDefault(target.getUUID(), 0L);
            if (now < until) {
                int sec = (int) Math.ceil((until - now) / 20.0);
                actor.sendOverlayMessage(Component.literal("Wait " + sec + "s before brushing again").withStyle(ChatFormatting.YELLOW));
                return InteractionResult.FAIL;
            }
            BRUSH_COOLDOWNS.put(target.getUUID(), now + 600L);
            if (!actor.isCreative()) {
                held.hurtAndBreak(16, actor, EquipmentSlot.MAINHAND);
            }
            ItemStack scute = new ItemStack(Items.ARMADILLO_SCUTE);
            if (!actor.getInventory().add(scute)) {
                actor.spawnAtLocation(level, scute);
            }
            level.playSound(null, target.blockPosition(), SoundEvents.ARMADILLO_BRUSH, SoundSource.PLAYERS, 1.0f, 1.0f);
            level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + 0.4, target.getZ(), 8, 0.25, 0.2, 0.25, 0.04);
            return InteractionResult.SUCCESS;
        }

        if ("cow".equals(mob) && held.is(Items.BUCKET)) {
            long now = level.getGameTime();
            long until = MILK_COOLDOWNS.getOrDefault(target.getUUID(), 0L);
            if (now < until) {
                int sec = (int) Math.ceil((until - now) / 20.0);
                actor.sendOverlayMessage(Component.literal("Wait " + sec + "s before milking again").withStyle(ChatFormatting.YELLOW));
                return InteractionResult.FAIL;
            }
            MILK_COOLDOWNS.put(target.getUUID(), now + 600L);
            if (!actor.isCreative()) {
                held.shrink(1);
            }
            ItemStack milk = new ItemStack(Items.MILK_BUCKET);
            if (!actor.getInventory().add(milk)) {
                actor.spawnAtLocation(level, milk);
            }
            level.playSound(null, target.blockPosition(), SoundEvents.COW_MILK, SoundSource.PLAYERS, 1.0f, 1.0f);
            level.playSound(null, target.blockPosition(), SoundEvents.COW_SOUNDS.get(CowSoundVariants.SoundSet.CLASSIC).ambientSound().value(), SoundSource.PLAYERS, 0.7f, 1.0f);
            return InteractionResult.SUCCESS;
        }

        if (("donkey".equals(mob) || "camel".equals(mob)) && actor.isShiftKeyDown()) {
            UUID targetId = target.getUUID();
            SimpleContainer bag = SADDLEBAGS.computeIfAbsent(targetId, k -> new SimpleContainer(27) {
                @Override
                public boolean stillValid(Player p) {
                    if (!(p.level() instanceof ServerLevel sl)) {
                        return false;
                    }
                    ServerPlayer owner = sl.getServer().getPlayerList().getPlayer(targetId);
                    return owner != null
                            && owner.isAlive()
                            && owner.level() == p.level()
                            && SADDLEBAGS.get(targetId) == this
                            && p.distanceToSqr(owner) <= 64.0;
                }
            });
            String title = "donkey".equals(mob) ? "Donkey Saddlebag" : "Camel Saddlebag";
            actor.openMenu(new SimpleMenuProvider(
                    (id, inv, p) -> ChestMenu.threeRows(id, inv, bag),
                    Component.literal(title)
            ));
            level.playSound(null, target.blockPosition(), SoundEvents.HORSE_SADDLE.value(), SoundSource.PLAYERS, 0.7f, 1.1f);
            return InteractionResult.SUCCESS;
        }

        if (tryFeedTreat(level, actor, target, mob, held)) {
            return InteractionResult.SUCCESS;
        }

        if (("horse".equals(mob) || "donkey".equals(mob) || "camel".equals(mob)) && !actor.isShiftKeyDown()) {
            if (!target.getPassengers().contains(actor) && target.getPassengers().size() < ("camel".equals(mob) ? 2 : 1)) {
                actor.startRiding(target, true, true);
                level.playSound(null, target.blockPosition(), SoundEvents.HORSE_SADDLE.value(), SoundSource.PLAYERS, 0.7f, 1.0f);
                return InteractionResult.SUCCESS;
            }
        }

        if ("parrot".equals(mob) && held.isEmpty() && !actor.isShiftKeyDown()) {
            if (!actor.getPassengers().contains(target) && actor.getPassengers().isEmpty()) {
                target.startRiding(actor, true, true);
                level.playSound(null, target.blockPosition(), SoundEvents.PARROT_AMBIENT, SoundSource.PLAYERS, 0.8f, 1.2f);
                return InteractionResult.SUCCESS;
            }
        }

        return InteractionResult.PASS;
    }

    private static boolean tryFeedTreat(ServerLevel level, ServerPlayer actor, ServerPlayer target, String mob, ItemStack held) {
        if (held.isEmpty()) {
            return false;
        }
        boolean matched = switch (mob) {
            case "wolf" -> held.is(Items.BONE) || held.is(Items.COOKED_BEEF) || held.is(Items.BEEF);
            case "cat" -> held.is(Items.COD) || held.is(Items.SALMON);
            case "frog" -> held.is(Items.SLIME_BALL);
            case "horse", "donkey", "camel", "cow", "llama" -> held.is(Items.WHEAT) || held.is(Items.APPLE) || held.is(Items.GOLDEN_CARROT);
            case "parrot", "chicken" -> held.is(Items.WHEAT_SEEDS) || held.is(Items.MELON_SEEDS);
            case "panda" -> held.is(Items.BAMBOO);
            case "rabbit" -> held.is(Items.CARROT) || held.is(Items.GOLDEN_CARROT) || held.is(Items.DANDELION);
            case "armadillo" -> held.is(Items.SPIDER_EYE);
            case "polar_bear" -> held.is(Items.COD) || held.is(Items.SALMON);
            default -> false;
        };
        if (!matched) {
            return false;
        }
        if (!actor.isCreative()) {
            held.shrink(1);
        }
        target.addEffect(new MobEffectInstance(MobEffects.SPEED, 200, 0, false, true));
        if ("frog".equals(mob)) {
            target.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 200, 1, false, true));
        } else {
            target.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 0, false, true));
        }
        level.sendParticles(ParticleTypes.HEART, target.getX(), target.getY() + target.getBbHeight() + 0.2, target.getZ(), 5, 0.35, 0.25, 0.35, 0.02);
        level.playSound(null, target.blockPosition(), SoundEvents.GENERIC_EAT.value(), SoundSource.PLAYERS, 0.8f, 1.1f);
        return true;
    }

    private static void tickLeashes(MinecraftServer server) {
        if (LEASHES.isEmpty()) {
            return;
        }
        boolean changed = false;
        Iterator<Map.Entry<UUID, UUID>> it = LEASHES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, UUID> entry = it.next();
            ServerPlayer leashed = server.getPlayerList().getPlayer(entry.getKey());
            ServerPlayer holder = server.getPlayerList().getPlayer(entry.getValue());
            if (leashed == null || holder == null || leashed.level() != holder.level()
                    || MorphManager.activeMorphId(leashed.getUUID()) == null) {
                if (holder != null && holder.level() instanceof ServerLevel sl) {
                    returnLead(sl, holder);
                }
                it.remove();
                changed = true;
                continue;
            }
            ServerLevel level = (ServerLevel) leashed.level();
            boolean sneaking = leashed.isShiftKeyDown();
            boolean prev = PREV_SNEAK.getOrDefault(leashed.getUUID(), false);
            PREV_SNEAK.put(leashed.getUUID(), sneaking);
            if (sneaking && !prev) {
                long now = level.getGameTime();
                long last = LAST_SNEAK_TAP.getOrDefault(leashed.getUUID(), -100L);
                LAST_SNEAK_TAP.put(leashed.getUUID(), now);
                if (now - last <= 12L) {
                    it.remove();
                    returnLead(level, holder);
                    level.playSound(null, leashed.blockPosition(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.8f, 1.0f);
                    leashed.sendOverlayMessage(Component.literal("Broke free from leash").withStyle(ChatFormatting.AQUA));
                    changed = true;
                    continue;
                }
            }

            Vec3 delta = holder.position().subtract(leashed.position());
            double dist = delta.length();
            if (dist > 13.0) {
                it.remove();
                returnLead(level, holder);
                level.playSound(null, leashed.blockPosition(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.8f, 1.0f);
                changed = true;
            } else if (dist > 5.5) {
                Vec3 pull = delta.normalize().scale(Math.min(0.45, (dist - 5.5) * 0.14));
                leashed.setDeltaMovement(leashed.getDeltaMovement().scale(0.6).add(pull));
                leashed.needsSync = true;
            }
        }
        if (changed) {
            for (ServerLevel sl : server.getAllLevels()) {
                broadcastLeashes(sl);
            }
        }
    }

    private static void releaseLeash(ServerLevel level, ServerPlayer target, ServerPlayer holder, boolean returnItem) {
        LEASHES.remove(target.getUUID());
        if (returnItem && holder != null) {
            returnLead(level, holder);
        }
        level.playSound(null, target.blockPosition(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.8f, 1.0f);
        broadcastLeashes(level);
    }

    private static void returnLead(ServerLevel level, ServerPlayer holder) {
        if (!holder.isCreative()) {
            ItemStack lead = new ItemStack(Items.LEAD);
            if (!holder.getInventory().add(lead)) {
                holder.spawnAtLocation(level, lead);
            }
        }
    }

    public static void onPlayerUnmorphed(ServerPlayer player) {
        if (player == null) {
            return;
        }
        UUID id = player.getUUID();
        MILK_COOLDOWNS.remove(id);
        LAST_SNEAK_TAP.remove(id);
        PREV_SNEAK.remove(id);
        UUID holderId = LEASHES.remove(id);
        if (holderId != null && player.level() instanceof ServerLevel sl) {
            ServerPlayer holder = sl.getServer().getPlayerList().getPlayer(holderId);
            if (holder != null && holder.level() instanceof ServerLevel holderLevel) {
                returnLead(holderLevel, holder);
            }
            broadcastLeashes(sl);
        }
        SimpleContainer bag = SADDLEBAGS.remove(id);
        if (bag != null && player.level() instanceof ServerLevel sl) {
            flushSaddlebag(sl, player, bag);
        }
        ItemStack saddle = EQUIPPED_SADDLES.remove(id);
        if (saddle != null && !saddle.isEmpty() && player.level() instanceof ServerLevel sl) {
            returnItem(sl, player, saddle);
        }
        ItemStack armor = EQUIPPED_BODY_ARMOR.remove(id);
        if (armor != null && !armor.isEmpty() && player.level() instanceof ServerLevel sl) {
            returnItem(sl, player, armor);
        }
        for (Entity passenger : List.copyOf(player.getPassengers())) {
            passenger.stopRiding();
        }
        if (player.getVehicle() instanceof ServerPlayer) {
            player.stopRiding();
        }
    }

    private static void onServerStopping(MinecraftServer server) {
        for (Map.Entry<UUID, SimpleContainer> entry : new ArrayList<>(SADDLEBAGS.entrySet())) {
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());
            if (owner != null && owner.level() instanceof ServerLevel sl) {
                flushSaddlebag(sl, owner, entry.getValue());
            }
        }
        for (Map.Entry<UUID, ItemStack> entry : new ArrayList<>(EQUIPPED_SADDLES.entrySet())) {
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());
            if (owner != null && owner.level() instanceof ServerLevel sl && !entry.getValue().isEmpty()) {
                returnItem(sl, owner, entry.getValue());
            }
        }
        for (Map.Entry<UUID, ItemStack> entry : new ArrayList<>(EQUIPPED_BODY_ARMOR.entrySet())) {
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());
            if (owner != null && owner.level() instanceof ServerLevel sl && !entry.getValue().isEmpty()) {
                returnItem(sl, owner, entry.getValue());
            }
        }
        SADDLEBAGS.clear();
        EQUIPPED_SADDLES.clear();
        EQUIPPED_BODY_ARMOR.clear();
        LEASHES.clear();
        MILK_COOLDOWNS.clear();
        LAST_SNEAK_TAP.clear();
        PREV_SNEAK.clear();
    }

    public static boolean hasEquippedSaddle(UUID playerId) {
        ItemStack stack = EQUIPPED_SADDLES.get(playerId);
        return stack != null && !stack.isEmpty();
    }

    public static boolean hasEquippedBodyArmor(UUID playerId) {
        ItemStack stack = EQUIPPED_BODY_ARMOR.get(playerId);
        return stack != null && !stack.isEmpty();
    }

    public static boolean hasWolfArmor(UUID playerId) {
        ItemStack stack = EQUIPPED_BODY_ARMOR.get(playerId);
        return stack != null && !stack.isEmpty() && stack.is(Items.WOLF_ARMOR);
    }

    public static boolean hasNonEmptySaddlebag(UUID playerId) {
        SimpleContainer bag = SADDLEBAGS.get(playerId);
        if (bag == null) {
            return false;
        }
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (!bag.getItem(i).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    public static boolean isLeashed(UUID playerId) {
        return LEASHES.containsKey(playerId);
    }

    private static boolean tryToggleMobGear(
            ServerLevel level,
            ServerPlayer actor,
            ServerPlayer target,
            String mob,
            ItemStack held
    ) {
        UUID id = target.getUUID();
        boolean equine = "horse".equals(mob) || "donkey".equals(mob) || "camel".equals(mob);
        boolean horse = "horse".equals(mob);
        boolean wolf = "wolf".equals(mob);
        if (!equine && !wolf) {
            return false;
        }

        if (equine && held.is(Items.SADDLE) && !hasEquippedSaddle(id)) {
            ItemStack equipped = held.copyWithCount(1);
            if (!actor.isCreative()) {
                held.shrink(1);
            }
            EQUIPPED_SADDLES.put(id, equipped);
            syncShapeEquipment(target);
            level.playSound(null, target.blockPosition(), SoundEvents.HORSE_SADDLE.value(), SoundSource.PLAYERS, 0.85f, 1.0f);
            target.sendOverlayMessage(Component.literal("Saddle equipped").withStyle(ChatFormatting.AQUA));
            return true;
        }

        if (horse && isHorseArmor(held) && !hasEquippedBodyArmor(id)) {
            ItemStack equipped = held.copyWithCount(1);
            if (!actor.isCreative()) {
                held.shrink(1);
            }
            EQUIPPED_BODY_ARMOR.put(id, equipped);
            syncShapeEquipment(target);
            level.playSound(null, target.blockPosition(), SoundEvents.HORSE_ARMOR.value(), SoundSource.PLAYERS, 0.85f, 1.0f);
            target.sendOverlayMessage(Component.literal("Horse armor equipped").withStyle(ChatFormatting.AQUA));
            return true;
        }

        if (wolf && held.is(Items.WOLF_ARMOR) && !hasEquippedBodyArmor(id)) {
            ItemStack equipped = held.copyWithCount(1);
            if (!actor.isCreative()) {
                held.shrink(1);
            }
            EQUIPPED_BODY_ARMOR.put(id, equipped);
            syncShapeEquipment(target);
            level.playSound(null, target.blockPosition(), SoundEvents.ARMOR_EQUIP_WOLF.value(), SoundSource.PLAYERS, 0.85f, 1.0f);
            target.sendOverlayMessage(Component.literal("Wolf armor equipped").withStyle(ChatFormatting.AQUA));
            return true;
        }

        boolean unequipAction = actor.isShiftKeyDown()
                && (held.is(Items.SHEARS) || (held.isEmpty() && (horse || wolf) && actor != target));
        if (unequipAction) {
            ItemStack armor = EQUIPPED_BODY_ARMOR.remove(id);
            if (armor != null && !armor.isEmpty()) {
                syncShapeEquipment(target);
                returnItem(level, actor, armor);
                level.playSound(null, target.blockPosition(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.8f, 1.0f);
                target.sendOverlayMessage(Component.literal("Mob armor removed").withStyle(ChatFormatting.YELLOW));
                return true;
            }
            ItemStack saddle = EQUIPPED_SADDLES.remove(id);
            if (saddle != null && !saddle.isEmpty()) {
                syncShapeEquipment(target);
                returnItem(level, actor, saddle);
                level.playSound(null, target.blockPosition(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.8f, 1.0f);
                target.sendOverlayMessage(Component.literal("Saddle removed").withStyle(ChatFormatting.YELLOW));
                return true;
            }
        }
        return false;
    }

    private static boolean isHorseArmor(ItemStack stack) {
        return stack.is(Items.LEATHER_HORSE_ARMOR)
                || stack.is(Items.COPPER_HORSE_ARMOR)
                || stack.is(Items.IRON_HORSE_ARMOR)
                || stack.is(Items.GOLDEN_HORSE_ARMOR)
                || stack.is(Items.DIAMOND_HORSE_ARMOR)
                || stack.is(Items.NETHERITE_HORSE_ARMOR);
    }

    private static void syncShapeEquipment(ServerPlayer player) {
        LivingEntity shape = PlayerShape.getCurrentShape(player);
        if (shape == null) {
            return;
        }
        ItemStack saddle = EQUIPPED_SADDLES.getOrDefault(player.getUUID(), ItemStack.EMPTY);
        ItemStack armor = EQUIPPED_BODY_ARMOR.getOrDefault(player.getUUID(), ItemStack.EMPTY);
        shape.setItemSlot(EquipmentSlot.SADDLE, saddle.isEmpty() ? ItemStack.EMPTY : saddle.copy());
        shape.setItemSlot(EquipmentSlot.BODY, armor.isEmpty() ? ItemStack.EMPTY : armor.copy());
        PlayerShape.updateShapes(player, shape);
    }

    private static void returnItem(ServerLevel level, ServerPlayer recipient, ItemStack stack) {
        if (!recipient.getInventory().add(stack)) {
            recipient.spawnAtLocation(level, stack);
        }
    }

    private static void flushSaddlebag(ServerLevel level, ServerPlayer owner, SimpleContainer bag) {
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!stack.isEmpty()) {
                if (!owner.getInventory().add(stack)) {
                    owner.spawnAtLocation(level, stack);
                }
            }
        }
        bag.clearContent();
    }

    private static void broadcastLeashes(ServerLevel level) {
        List<LeashSyncPayload.LeashLink> links = new ArrayList<>();
        for (Map.Entry<UUID, UUID> entry : LEASHES.entrySet()) {
            ServerPlayer leashed = level.getServer().getPlayerList().getPlayer(entry.getKey());
            ServerPlayer holder = level.getServer().getPlayerList().getPlayer(entry.getValue());
            if (leashed != null && holder != null && leashed.level() == level && holder.level() == level) {
                links.add(new LeashSyncPayload.LeashLink(leashed.getId(), holder.getId()));
            }
        }
        LeashSyncPayload payload = new LeashSyncPayload(links);
        for (ServerPlayer viewer : level.players()) {
            ServerPlayNetworking.send(viewer, payload);
        }
    }
}

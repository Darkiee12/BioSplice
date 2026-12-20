package dev.biosplice.morph;

import dev.biosplice.config.BioSpliceParticles;

import dev.tocraft.walkers.api.PlayerShape;
import dev.biosplice.network.LeashSyncPayload;
import dev.biosplice.network.MountSteerApplyPayload;
import dev.biosplice.network.MountSteerInputPayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MorphInteractionManager {
    private record LeashTarget(UUID holderPlayerId, ResourceKey<Level> fenceDim, BlockPos fencePos) {
        boolean isFence() {
            return fencePos != null && fenceDim != null;
        }
    }

    private static final Map<UUID, Long> MILK_COOLDOWNS = new HashMap<>();
    private static final Map<UUID, Long> BRUSH_COOLDOWNS = new HashMap<>();
    private static final Map<UUID, SimpleContainer> SADDLEBAGS = new HashMap<>();
    private static final Map<UUID, LeashTarget> LEASHES = new HashMap<>();
    private static final Map<UUID, ItemStack> EQUIPPED_SADDLES = new HashMap<>();
    private static final Map<UUID, ItemStack> EQUIPPED_BODY_ARMOR = new HashMap<>();
    private static final Map<UUID, Long> LAST_SNEAK_TAP = new HashMap<>();
    private static final Map<UUID, Boolean> PREV_SNEAK = new HashMap<>();
    private static final Map<UUID, Long> ACTIVE_STEER_TICKS = new HashMap<>();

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

        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer actor)) {
                return InteractionResult.PASS;
            }
            BlockPos pos = hitResult.getBlockPos();
            if (!world.getBlockState(pos).is(BlockTags.FENCES)) {
                return InteractionResult.PASS;
            }
            return handleFenceLeashInteraction((ServerLevel) world, actor, pos);
        });

        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (world instanceof ServerLevel sl && state.is(BlockTags.FENCES)) {
                releaseFenceLeashes(sl, pos);
            }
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
        LeashTarget existingLeash = LEASHES.get(target.getUUID());
        if (existingLeash != null && (held.isEmpty() || held.is(Items.LEAD))) {
            boolean actorIsHolder = !existingLeash.isFence() && actor.getUUID().equals(existingLeash.holderPlayerId());
            if (actorIsHolder || existingLeash.isFence()) {
                releaseLeash(level, target, actor, true);
                return InteractionResult.SUCCESS;
            }
        }
        if (held.is(Items.LEAD)) {
            if (existingLeash != null) {
                actor.sendOverlayMessage(Component.literal("Already leashed").withStyle(ChatFormatting.YELLOW));
                return InteractionResult.SUCCESS;
            }
            if (target.isVehicle() || target.isPassenger()) {
                actor.sendOverlayMessage(Component.literal("Cannot leash while ridden").withStyle(ChatFormatting.YELLOW));
                return InteractionResult.SUCCESS;
            }
            LEASHES.put(target.getUUID(), new LeashTarget(actor.getUUID(), null, null));
            if (!actor.isCreative()) {
                held.shrink(1);
            }
            level.playSound(null, target.blockPosition(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 0.8f, 1.0f);
            target.sendOverlayMessage(Component.literal("Leashed by " + actor.getName().getString() + " — double-tap Shift to break free").withStyle(ChatFormatting.YELLOW));
            broadcastLeashes(level);
            return InteractionResult.SUCCESS;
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
            BioSpliceParticles.send(level, ParticleTypes.CRIT, target.getX(), target.getY() + 0.4, target.getZ(), 8, 0.25, 0.2, 0.25, 0.04);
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
                LeashTarget existingTarget = LEASHES.get(target.getUUID());
                if (existingTarget != null) {
                    if (existingTarget.isFence()) {
                        LEASHES.remove(target.getUUID());
                        ServerLevel fenceLevel = level.getServer().getLevel(existingTarget.fenceDim());
                        if (fenceLevel != null) {
                            Block.popResource(fenceLevel, existingTarget.fencePos(), new ItemStack(Items.LEAD));
                        }
                        level.playSound(null, target.blockPosition(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.8f, 1.0f);
                        broadcastLeashes(level);
                    } else {
                        ServerPlayer existingHolder = level.getServer().getPlayerList().getPlayer(existingTarget.holderPlayerId());
                        releaseLeash(level, target, existingHolder, true);
                    }
                }
                actor.startRiding(target, true, true);
                level.playSound(null, target.blockPosition(), SoundEvents.HORSE_SADDLE.value(), SoundSource.PLAYERS, 0.7f, 1.0f);
                if (hasEquippedSaddle(target.getUUID())) {
                    actor.sendOverlayMessage(Component.literal("Riding " + target.getName().getString() + " — use WASD + Space to steer").withStyle(ChatFormatting.AQUA));
                    target.sendOverlayMessage(Component.literal(actor.getName().getString() + " is steering you — press Shift to buck off").withStyle(ChatFormatting.YELLOW));
                }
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
        BioSpliceParticles.send(level, ParticleTypes.HEART, target.getX(), target.getY() + target.getBbHeight() + 0.2, target.getZ(), 5, 0.35, 0.25, 0.35, 0.02);
        level.playSound(null, target.blockPosition(), SoundEvents.GENERIC_EAT.value(), SoundSource.PLAYERS, 0.8f, 1.1f);
        return true;
    }

    public static void handleMountSteerInput(ServerPlayer rider, MountSteerInputPayload payload) {
        if (rider == null || payload == null || !rider.isAlive() || rider.isSpectator()
                || !(rider.getVehicle() instanceof ServerPlayer mount)
                || !mount.isAlive() || mount.isSpectator()) {
            return;
        }
        if (mount.getFirstPassenger() != rider || !hasEquippedSaddle(mount.getUUID())) {
            return;
        }
        long now = mount.level().getGameTime();
        ACTIVE_STEER_TICKS.put(mount.getUUID(), now);
        ServerPlayNetworking.send(mount, new MountSteerApplyPayload(
                payload.forward(), payload.strafe(), payload.yaw(), payload.jumping(), true));
    }

    private static void tickLeashes(MinecraftServer server) {
        if (!ACTIVE_STEER_TICKS.isEmpty()) {
            Iterator<Map.Entry<UUID, Long>> steerIt = ACTIVE_STEER_TICKS.entrySet().iterator();
            while (steerIt.hasNext()) {
                Map.Entry<UUID, Long> entry = steerIt.next();
                ServerPlayer mount = server.getPlayerList().getPlayer(entry.getKey());
                if (mount == null || !mount.isAlive() || mount.getPassengers().isEmpty() || !hasEquippedSaddle(mount.getUUID())) {
                    if (mount != null) {
                        ServerPlayNetworking.send(mount, MountSteerApplyPayload.INACTIVE);
                    }
                    steerIt.remove();
                    continue;
                }
                if (mount.isShiftKeyDown()) {
                    for (Entity passenger : List.copyOf(mount.getPassengers())) {
                        passenger.stopRiding();
                    }
                    ServerPlayNetworking.send(mount, MountSteerApplyPayload.INACTIVE);
                    mount.sendOverlayMessage(Component.literal("Bucked off rider").withStyle(ChatFormatting.AQUA));
                    steerIt.remove();
                    continue;
                }
                long now = mount.level().getGameTime();
                if (now - entry.getValue() > 6L) {
                    ServerPlayNetworking.send(mount, MountSteerApplyPayload.INACTIVE);
                    steerIt.remove();
                }
            }
        }
        if (LEASHES.isEmpty()) {
            return;
        }
        boolean changed = false;
        Iterator<Map.Entry<UUID, LeashTarget>> it = LEASHES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, LeashTarget> entry = it.next();
            ServerPlayer leashed = server.getPlayerList().getPlayer(entry.getKey());
            LeashTarget target = entry.getValue();
            if (leashed == null || MorphManager.activeMorphId(leashed.getUUID()) == null
                    || leashed.isVehicle() || leashed.isPassenger()) {
                if (target.isFence()) {
                    ServerLevel fenceLevel = server.getLevel(target.fenceDim());
                    if (fenceLevel != null) {
                        Block.popResource(fenceLevel, target.fencePos(), new ItemStack(Items.LEAD));
                    }
                } else {
                    ServerPlayer holder = server.getPlayerList().getPlayer(target.holderPlayerId());
                    if (holder != null && holder.level() instanceof ServerLevel sl) {
                        returnLead(sl, holder);
                    }
                }
                it.remove();
                changed = true;
                continue;
            }
            ServerLevel level = (ServerLevel) leashed.level();
            Vec3 anchorPos;
            ServerPlayer holder = null;
            if (target.isFence()) {
                if (!level.dimension().equals(target.fenceDim()) || !level.getBlockState(target.fencePos()).is(BlockTags.FENCES)) {
                    ServerLevel fenceLevel = server.getLevel(target.fenceDim());
                    if (fenceLevel != null) {
                        Block.popResource(fenceLevel, target.fencePos(), new ItemStack(Items.LEAD));
                    }
                    level.playSound(null, leashed.blockPosition(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.8f, 1.0f);
                    it.remove();
                    changed = true;
                    continue;
                }
                anchorPos = Vec3.atCenterOf(target.fencePos());
            } else {
                holder = server.getPlayerList().getPlayer(target.holderPlayerId());
                if (holder == null || holder.level() != level) {
                    if (holder != null && holder.level() instanceof ServerLevel sl) {
                        returnLead(sl, holder);
                    }
                    it.remove();
                    changed = true;
                    continue;
                }
                anchorPos = holder.position();
            }

            boolean sneaking = leashed.isShiftKeyDown();
            boolean prev = PREV_SNEAK.getOrDefault(leashed.getUUID(), false);
            PREV_SNEAK.put(leashed.getUUID(), sneaking);
            if (sneaking && !prev) {
                long now = level.getGameTime();
                long last = LAST_SNEAK_TAP.getOrDefault(leashed.getUUID(), -100L);
                LAST_SNEAK_TAP.put(leashed.getUUID(), now);
                if (now - last <= 12L) {
                    it.remove();
                    if (target.isFence()) {
                        Block.popResource(level, target.fencePos(), new ItemStack(Items.LEAD));
                    } else if (holder != null) {
                        returnLead(level, holder);
                    }
                    level.playSound(null, leashed.blockPosition(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.8f, 1.0f);
                    leashed.sendOverlayMessage(Component.literal("Broke free from leash").withStyle(ChatFormatting.AQUA));
                    changed = true;
                    continue;
                }
            }

            Vec3 delta = anchorPos.subtract(leashed.position());
            double dist = delta.length();
            if (dist > 13.0) {
                it.remove();
                if (target.isFence()) {
                    Block.popResource(level, target.fencePos(), new ItemStack(Items.LEAD));
                } else if (holder != null) {
                    returnLead(level, holder);
                }
                level.playSound(null, leashed.blockPosition(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.8f, 1.0f);
                changed = true;
            } else if (dist > 4.5) {
                double strength = Math.min(0.42, (dist - 4.5) * 0.11);
                Vec3 dir = delta.scale(1.0 / dist);
                Vec3 cur = leashed.getDeltaMovement();
                double vx = cur.x * 0.72 + dir.x * strength;
                double vz = cur.z * 0.72 + dir.z * strength;
                double vy = cur.y;
                if (leashed.onGround() && (leashed.horizontalCollision || anchorPos.y - leashed.getY() > 0.65)) {
                    vy = Math.max(vy, 0.42);
                } else if (dir.y > 0.25) {
                    vy = cur.y * 0.75 + dir.y * strength * 0.65;
                }
                leashed.setDeltaMovement(vx, vy, vz);
                leashed.needsSync = true;
            }
        }
        if (changed) {
            for (ServerLevel sl : server.getAllLevels()) {
                broadcastLeashes(sl);
            }
        }
    }

    private static InteractionResult handleFenceLeashInteraction(ServerLevel level, ServerPlayer actor, BlockPos pos) {
        BlockPos immutable = pos.immutable();
        List<UUID> heldByActor = new ArrayList<>();
        for (Map.Entry<UUID, LeashTarget> entry : LEASHES.entrySet()) {
            LeashTarget lt = entry.getValue();
            if (!lt.isFence() && actor.getUUID().equals(lt.holderPlayerId())) {
                ServerPlayer leashed = level.getServer().getPlayerList().getPlayer(entry.getKey());
                if (leashed != null && leashed.level() == level && leashed.distanceToSqr(Vec3.atCenterOf(immutable)) <= 169.0) {
                    heldByActor.add(entry.getKey());
                }
            }
        }
        if (!heldByActor.isEmpty()) {
            for (UUID leashedId : heldByActor) {
                LEASHES.put(leashedId, new LeashTarget(null, level.dimension(), immutable));
                ServerPlayer leashed = level.getServer().getPlayerList().getPlayer(leashedId);
                if (leashed != null) {
                    leashed.sendOverlayMessage(Component.literal("Tied to a fence — double-tap Shift to break free").withStyle(ChatFormatting.YELLOW));
                }
            }
            level.playSound(null, immutable, SoundEvents.LEAD_TIED, SoundSource.BLOCKS, 0.85f, 1.0f);
            actor.sendOverlayMessage(Component.literal("Tied leash to fence").withStyle(ChatFormatting.AQUA));
            broadcastLeashes(level);
            return InteractionResult.SUCCESS;
        }

        List<UUID> tiedToFence = new ArrayList<>();
        for (Map.Entry<UUID, LeashTarget> entry : LEASHES.entrySet()) {
            LeashTarget lt = entry.getValue();
            if (lt.isFence() && level.dimension().equals(lt.fenceDim()) && immutable.equals(lt.fencePos())) {
                tiedToFence.add(entry.getKey());
            }
        }
        if (!tiedToFence.isEmpty()) {
            boolean releaseCompletely = actor.isShiftKeyDown();
            for (UUID leashedId : tiedToFence) {
                if (releaseCompletely) {
                    LEASHES.remove(leashedId);
                    returnLead(level, actor);
                } else {
                    LEASHES.put(leashedId, new LeashTarget(actor.getUUID(), null, null));
                }
            }
            level.playSound(null, immutable, releaseCompletely ? SoundEvents.LEAD_BREAK : SoundEvents.LEAD_TIED, SoundSource.BLOCKS, 0.85f, 1.0f);
            actor.sendOverlayMessage(Component.literal(releaseCompletely ? "Untied from fence" : "Picked up leash from fence").withStyle(ChatFormatting.AQUA));
            broadcastLeashes(level);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    private static void releaseFenceLeashes(ServerLevel level, BlockPos pos) {
        boolean changed = false;
        Iterator<Map.Entry<UUID, LeashTarget>> it = LEASHES.entrySet().iterator();
        while (it.hasNext()) {
            LeashTarget lt = it.next().getValue();
            if (lt.isFence() && level.dimension().equals(lt.fenceDim()) && pos.equals(lt.fencePos())) {
                it.remove();
                Block.popResource(level, pos, new ItemStack(Items.LEAD));
                changed = true;
            }
        }
        if (changed) {
            level.playSound(null, pos, SoundEvents.LEAD_BREAK, SoundSource.BLOCKS, 0.8f, 1.0f);
            broadcastLeashes(level);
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
        LeashTarget leashTarget = LEASHES.remove(id);
        if (leashTarget != null && player.level() instanceof ServerLevel sl) {
            if (leashTarget.isFence()) {
                ServerLevel fenceLevel = sl.getServer().getLevel(leashTarget.fenceDim());
                if (fenceLevel != null) {
                    Block.popResource(fenceLevel, leashTarget.fencePos(), new ItemStack(Items.LEAD));
                }
            } else {
                ServerPlayer holder = sl.getServer().getPlayerList().getPlayer(leashTarget.holderPlayerId());
                if (holder != null && holder.level() instanceof ServerLevel holderLevel) {
                    returnLead(holderLevel, holder);
                }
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
        ACTIVE_STEER_TICKS.clear();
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
        MorphManager.updateShapeInternal(player, shape);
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
        for (Map.Entry<UUID, LeashTarget> entry : LEASHES.entrySet()) {
            ServerPlayer leashed = level.getServer().getPlayerList().getPlayer(entry.getKey());
            if (leashed == null || leashed.level() != level) {
                continue;
            }
            LeashTarget target = entry.getValue();
            if (target.isFence()) {
                if (level.dimension().equals(target.fenceDim())) {
                    Vec3 c = Vec3.atCenterOf(target.fencePos());
                    links.add(new LeashSyncPayload.LeashLink(leashed.getId(), -1, true, c.x, c.y, c.z));
                }
            } else {
                ServerPlayer holder = level.getServer().getPlayerList().getPlayer(target.holderPlayerId());
                if (holder != null && holder.level() == level) {
                    links.add(new LeashSyncPayload.LeashLink(leashed.getId(), holder.getId(), false, 0.0, 0.0, 0.0));
                }
            }
        }
        LeashSyncPayload payload = new LeashSyncPayload(links);
        for (ServerPlayer viewer : level.players()) {
            ServerPlayNetworking.send(viewer, payload);
        }
    }
}

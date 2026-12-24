package dev.biosplice.morph;

import dev.biosplice.util.WorldAudio;
import dev.biosplice.config.BioSpliceParticles;
import dev.biosplice.network.LeashSyncPayload;
import dev.biosplice.network.MountSteerApplyPayload;
import dev.biosplice.network.MountSteerInputPayload;
import dev.biosplice.type.SignedUnit;
import dev.biosplice.type.YawDegrees;
import dev.tocraft.walkers.api.PlayerShape;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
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
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.cow.CowSoundVariants;
import net.minecraft.world.entity.animal.equine.AbstractChestedHorse;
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
import java.util.Objects;
import java.util.UUID;

public final class MorphInteractionManager {
    private static final Map<UUID, Long> MILK_COOLDOWNS = new HashMap<>();
    private static final Map<UUID, Long> BRUSH_COOLDOWNS = new HashMap<>();
    private static final Map<UUID, SimpleContainer> SADDLEBAGS = new HashMap<>();
    private static final Map<UUID, LeashTarget> LEASHES = new HashMap<>();
    private static final Map<UUID, ItemStack> EQUIPPED_SADDLES = new HashMap<>();
    private static final Map<UUID, ItemStack> EQUIPPED_BODY_ARMOR = new HashMap<>();
    private static final Map<UUID, Long> ACTIVE_STEER_TICKS = new HashMap<>();
    private static final Map<UUID, Long> LURE_BOOST_UNTIL = new HashMap<>();

    private sealed interface LeashState permits LeashState.Unleashed, LeashState.Leashed {
        enum Unleashed implements LeashState {
            INSTANCE
        }

        record Leashed(LeashTarget target) implements LeashState {}
    }

    private sealed interface SaddlebagSlot permits SaddlebagSlot.Absent, SaddlebagSlot.Present {
        enum Absent implements SaddlebagSlot {
            INSTANCE
        }

        record Present(SimpleContainer bag) implements SaddlebagSlot {}
    }

    private static LeashState leashOf(UUID playerId) {
        return LEASHES.get(playerId) instanceof LeashTarget target ? new LeashState.Leashed(target) : LeashState.Unleashed.INSTANCE;
    }

    private static LeashState takeLeash(UUID playerId) {
        return LEASHES.remove(playerId) instanceof LeashTarget target ? new LeashState.Leashed(target) : LeashState.Unleashed.INSTANCE;
    }

    private static SaddlebagSlot saddlebagOf(UUID playerId) {
        return SADDLEBAGS.get(playerId) instanceof SimpleContainer bag ? new SaddlebagSlot.Present(bag) : SaddlebagSlot.Absent.INSTANCE;
    }

    private static SaddlebagSlot takeSaddlebag(UUID playerId) {
        return SADDLEBAGS.remove(playerId) instanceof SimpleContainer bag ? new SaddlebagSlot.Present(bag) : SaddlebagSlot.Absent.INSTANCE;
    }

    private static ItemStack equippedSaddle(UUID playerId) {
        return EQUIPPED_SADDLES.getOrDefault(playerId, ItemStack.EMPTY);
    }

    private static ItemStack takeEquippedSaddle(UUID playerId) {
        return Objects.requireNonNullElse(EQUIPPED_SADDLES.remove(playerId), ItemStack.EMPTY);
    }

    private static ItemStack equippedBodyArmor(UUID playerId) {
        return EQUIPPED_BODY_ARMOR.getOrDefault(playerId, ItemStack.EMPTY);
    }

    private static ItemStack takeEquippedBodyArmor(UUID playerId) {
        return Objects.requireNonNullElse(EQUIPPED_BODY_ARMOR.remove(playerId), ItemStack.EMPTY);
    }

    private static void playWorldSound(ServerLevel level, BlockPos pos, SoundEvent sound, SoundSource source, float volume, float pitch) {
        WorldAudio.play(level, pos, sound, source, volume, pitch);
    }

    private static void dropLeadAtFence(MinecraftServer server, LeashTarget.TiedToFence fence) {
        if (server.getLevel(fence.dimension()) instanceof ServerLevel fenceLevel) {
            Block.popResource(fenceLevel, fence.fencePos(), new ItemStack(Items.LEAD));
        }
    }

    private static void returnLeadToHolder(MinecraftServer server, LeashTarget.HeldByPlayer held) {
        if (server.getPlayerList().getPlayer(held.holderPlayerId()) instanceof ServerPlayer holder && holder.level() instanceof ServerLevel sl) {
            returnLead(sl, holder);
        }
    }

    private MorphInteractionManager() {}

    public static void init() {
        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer actor)) {
                return InteractionResult.PASS;
            }
            if (world.isClientSide() || actor.isSpectator() || !actor.isAlive()) {
                return InteractionResult.PASS;
            }
            if (entity instanceof Chicken chicken) {
                if (!actor.isShiftKeyDown() && chicken.isAlive() && chicken.getPassengers().isEmpty()) {
                    if (MorphManager.activeMorph(actor.getUUID()) instanceof MorphManager.ActiveMorph.Morphed actorMorph
                            && MobInteractionProfile.canRideAsJockey(actorMorph.mobPath(), actorMorph.baby(), "chicken")) {
                        actor.startRiding(chicken, true, true);
                        return InteractionResult.SUCCESS;
                    }
                }
                return InteractionResult.PASS;
            }
            if (!(entity instanceof ServerPlayer target) || actor == target || target.isSpectator() || !target.isAlive()) {
                return InteractionResult.PASS;
            }
            if (!(MorphManager.activeMorph(target.getUUID()) instanceof MorphManager.ActiveMorph.Morphed targetMorph)) {
                return handleUnmorphedTraitLeash((ServerLevel) world, actor, target, actor.getItemInHand(hand));
            }
            if ("armor_stand".equals(targetMorph.mobPath())) {
                ArmorStandMorphHandler.InteractHitPoint hitPoint = hitResult instanceof net.minecraft.world.phys.HitResult hr
                        ? new ArmorStandMorphHandler.InteractHitPoint.At(hr.getLocation())
                        : ArmorStandMorphHandler.InteractHitPoint.Unspecified.INSTANCE;
                return ArmorStandMorphHandler.handlePlayerInteract(
                        (ServerLevel) world,
                        actor,
                        target,
                        actor.getItemInHand(hand),
                        hitPoint
                );
            }
            return handleInteraction((ServerLevel) world, actor, target, targetMorph.mobPath(), actor.getItemInHand(hand));
        });

        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (world.isClientSide() || !(player instanceof ServerPlayer sp)) {
                return InteractionResult.PASS;
            }
            if (tryBoostSteerableMount((ServerLevel) world, sp, hand)) {
                return InteractionResult.SUCCESS;
            }
            if (hand != InteractionHand.MAIN_HAND) {
                return InteractionResult.PASS;
            }
            if (!(MorphManager.activeMorph(sp.getUUID()) instanceof MorphManager.ActiveMorph.Morphed spMorph)) {
                return InteractionResult.PASS;
            }
            ItemStack held = sp.getItemInHand(hand);
            if ("copper_golem".equals(spMorph.mobPath())) {
                if (held.is(Items.HONEYCOMB) && MorphManager.tryWaxCopperGolem((ServerLevel) world, sp, sp, held)) {
                    return InteractionResult.SUCCESS;
                }
                if (held.is(ItemTags.AXES) && MorphManager.tryScrapeCopperGolem((ServerLevel) world, sp, sp, held)) {
                    return InteractionResult.SUCCESS;
                }
            }
            if (tryToggleMobGear((ServerLevel) world, sp, sp, spMorph.mobPath(), held)) {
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

        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (world instanceof ServerLevel sl
                    && player instanceof ServerPlayer sp
                    && state.is(BlockTags.FENCES)
                    && isLeashedToFence(sp.getUUID(), sl.dimension(), pos)) {
                sp.sendOverlayMessage(Component.literal("Cannot break the fence you are leashed to").withStyle(ChatFormatting.RED));
                return false;
            }
            return true;
        });

        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (world instanceof ServerLevel sl && state.is(BlockTags.FENCES)) {
                releaseFenceLeashes(sl, pos);
            }
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer joined = handler.player;
            if (joined.level() instanceof ServerLevel sl) {
                sendLeashesToPlayer(sl, joined);
            }
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                onPlayerDisconnect(server, handler.player));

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
        MobInteractionProfile profile = MobInteractionProfile.forMobPath(mob);
        LeashState leashState = leashOf(target.getUUID());
        if (leashState instanceof LeashState.Leashed(var existingLeash) && (held.isEmpty() || held.is(Items.LEAD))) {
            boolean canUntie = switch (existingLeash) {
                case LeashTarget.HeldByPlayer heldTarget -> actor.getUUID().equals(heldTarget.holderPlayerId());
                case LeashTarget.TiedToFence ignored -> true;
            };
            if (canUntie) {
                releaseLeash(level, target, actor);
                target.sendOverlayMessage(Component.literal("Leash released").withStyle(ChatFormatting.AQUA));
                return InteractionResult.SUCCESS;
            }
        }
        if (held.is(Items.LEAD)) {
            if (!profile.leashable()) {
                actor.sendOverlayMessage(Component.literal("Cannot leash this form").withStyle(ChatFormatting.YELLOW));
                return InteractionResult.SUCCESS;
            }
            if (leashState instanceof LeashState.Leashed) {
                actor.sendOverlayMessage(Component.literal("Already leashed").withStyle(ChatFormatting.YELLOW));
                return InteractionResult.SUCCESS;
            }
            if (target.isVehicle() || target.isPassenger()) {
                actor.sendOverlayMessage(Component.literal("Cannot leash while ridden").withStyle(ChatFormatting.YELLOW));
                return InteractionResult.SUCCESS;
            }
            LEASHES.put(target.getUUID(), new LeashTarget.HeldByPlayer(actor.getUUID()));
            if (!actor.isCreative()) {
                held.shrink(1);
            }
            playWorldSound(level, target.blockPosition(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 0.8f, 1.0f);
            target.sendOverlayMessage(Component.literal("Leashed by " + actor.getName().getString()).withStyle(ChatFormatting.YELLOW));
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

        if ("creeper".equals(mob)) {
            InteractionResult igniteResult = CreeperMorphHandler.tryIgnitePlayer(level, actor, target, held);
            if (igniteResult != InteractionResult.PASS) {
                return igniteResult;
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
            playWorldSound(level, target.blockPosition(), SoundEvents.ARMADILLO_BRUSH, SoundSource.PLAYERS, 1.0f, 1.0f);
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
            playWorldSound(level, target.blockPosition(), SoundEvents.COW_MILK, SoundSource.PLAYERS, 1.0f, 1.0f);
            java.util.Optional.ofNullable(SoundEvents.COW_SOUNDS.get(CowSoundVariants.SoundSet.CLASSIC))
                    .ifPresent(cowSound -> playWorldSound(level, target.blockPosition(), cowSound.ambientSound().value(), SoundSource.PLAYERS, 0.7f, 1.0f));
            return InteractionResult.SUCCESS;
        }

        if (profile.hasSaddlebag() && actor.isShiftKeyDown()) {
            UUID targetId = target.getUUID();
            SimpleContainer bag = SADDLEBAGS.computeIfAbsent(targetId, k -> new SimpleContainer(27) {
                @Override
                public boolean stillValid(Player p) {
                    if (!(p.level() instanceof ServerLevel sl)) {
                        return false;
                    }
                    return sl.getServer().getPlayerList().getPlayer(targetId) instanceof ServerPlayer owner
                            && owner.isAlive()
                            && owner.level() == p.level()
                            && SADDLEBAGS.get(targetId) == this
                            && p.distanceToSqr(owner) <= 64.0;
                }
            });
            String title = switch (mob) {
                case "donkey" -> "Donkey Saddlebag";
                case "mule" -> "Mule Saddlebag";
                default -> "Camel Saddlebag";
            };
            actor.openMenu(new SimpleMenuProvider(
                    (id, inv, p) -> ChestMenu.threeRows(id, inv, bag),
                    Component.literal(title)
            ));
            playWorldSound(level, target.blockPosition(), SoundEvents.HORSE_SADDLE.value(), SoundSource.PLAYERS, 0.7f, 1.1f);
            return InteractionResult.SUCCESS;
        }

        if (tryFeedTreat(level, actor, target, mob, held)) {
            return InteractionResult.SUCCESS;
        }

        if (profile.isRideable() && !actor.isShiftKeyDown()) {
            boolean saddled = hasEquippedSaddle(target.getUUID());
            if (!saddled && !profile.canMountWithoutSaddle()) {
                actor.sendOverlayMessage(Component.literal("Equip a saddle first").withStyle(ChatFormatting.YELLOW));
                return InteractionResult.SUCCESS;
            }
            if (!target.getPassengers().contains(actor) && target.getPassengers().size() < profile.maxRiders()) {
                if (leashOf(target.getUUID()) instanceof LeashState.Leashed(var existingTarget)) {
                    releaseLeashTarget(level.getServer(), level, target, existingTarget);
                }
                actor.startRiding(target, true, true);
                playWorldSound(level, target.blockPosition(), SoundEvents.HORSE_SADDLE.value(), SoundSource.PLAYERS, 0.7f, 1.0f);
                if (saddled && target.getFirstPassenger() == actor) {
                    ACTIVE_STEER_TICKS.put(target.getUUID(), level.getGameTime());
                    ServerPlayNetworking.send(target, new MountSteerApplyPayload(
                            SignedUnit.ZERO, SignedUnit.ZERO, YawDegrees.ofWrapped(actor.getYRot()), false, true
                    ));
                    actor.sendOverlayMessage(Component.literal("Riding " + target.getName().getString() + " — use WASD + Space to steer").withStyle(ChatFormatting.AQUA));
                    target.sendOverlayMessage(Component.literal(actor.getName().getString() + " is steering you — press Shift to buck off").withStyle(ChatFormatting.YELLOW));
                }
                return InteractionResult.SUCCESS;
            }
        }

        if ("parrot".equals(mob) && held.isEmpty() && !actor.isShiftKeyDown()) {
            if (!actor.getPassengers().contains(target) && actor.getPassengers().isEmpty()) {
                target.startRiding(actor, true, true);
                playWorldSound(level, target.blockPosition(), SoundEvents.PARROT_AMBIENT, SoundSource.PLAYERS, 0.8f, 1.2f);
                return InteractionResult.SUCCESS;
            }
        }

        if ("chicken".equals(mob) && !actor.isShiftKeyDown() && target.getPassengers().isEmpty()) {
            if (MorphManager.activeMorph(actor.getUUID()) instanceof MorphManager.ActiveMorph.Morphed actorMorph
                    && MobInteractionProfile.canRideAsJockey(actorMorph.mobPath(), actorMorph.baby(), "chicken")) {
                actor.startRiding(target, true, true);
                return InteractionResult.SUCCESS;
            }
        }

        return InteractionResult.PASS;
    }

    private static InteractionResult handleUnmorphedTraitLeash(
            ServerLevel level,
            ServerPlayer actor,
            ServerPlayer target,
            ItemStack held
    ) {
        LeashState leashState = leashOf(target.getUUID());
        if (leashState instanceof LeashState.Leashed(var existingLeash) && (held.isEmpty() || held.is(Items.LEAD))) {
            boolean canUntie = switch (existingLeash) {
                case LeashTarget.HeldByPlayer heldTarget -> actor.getUUID().equals(heldTarget.holderPlayerId());
                case LeashTarget.TiedToFence ignored -> true;
            };
            if (canUntie) {
                releaseLeash(level, target, actor);
                target.sendOverlayMessage(Component.literal("Leash released").withStyle(ChatFormatting.AQUA));
                return InteractionResult.SUCCESS;
            }
        }
        if (held.is(Items.LEAD) && dev.biosplice.trait.TraitAttachments.get(target).isLeashPermitted()) {
            if (leashState instanceof LeashState.Leashed) {
                actor.sendOverlayMessage(Component.literal("Already leashed").withStyle(ChatFormatting.YELLOW));
                return InteractionResult.SUCCESS;
            }
            if (target.isVehicle() || target.isPassenger()) {
                actor.sendOverlayMessage(Component.literal("Cannot leash while ridden").withStyle(ChatFormatting.YELLOW));
                return InteractionResult.SUCCESS;
            }
            LEASHES.put(target.getUUID(), new LeashTarget.HeldByPlayer(actor.getUUID()));
            if (!actor.isCreative()) {
                held.shrink(1);
            }
            playWorldSound(level, target.blockPosition(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 0.8f, 1.0f);
            target.sendOverlayMessage(Component.literal("Leashed by " + actor.getName().getString()).withStyle(ChatFormatting.YELLOW));
            broadcastLeashes(level);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    private static void releaseLeashTarget(
            MinecraftServer server,
            ServerLevel fallbackLevel,
            ServerPlayer target,
            LeashTarget existingTarget
    ) {
        LEASHES.remove(target.getUUID());
        switch (existingTarget) {
            case LeashTarget.TiedToFence fence -> {
                dropLeadAtFence(server, fence);
                playWorldSound(fallbackLevel, target.blockPosition(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.8f, 1.0f);
            }
            case LeashTarget.HeldByPlayer held -> {
                if (server.getPlayerList().getPlayer(held.holderPlayerId()) instanceof ServerPlayer holder && holder.level() instanceof ServerLevel holderLevel) {
                    returnLead(holderLevel, holder);
                } else {
                    Block.popResource(fallbackLevel, target.blockPosition(), new ItemStack(Items.LEAD));
                }
                playWorldSound(fallbackLevel, target.blockPosition(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.8f, 1.0f);
            }
        }
        broadcastLeashes(fallbackLevel);
    }

    private static boolean tryFeedTreat(ServerLevel level, ServerPlayer actor, ServerPlayer target, String mob, ItemStack held) {
        if (held.isEmpty()) {
            return false;
        }
        boolean matched = switch (mob) {
            case "wolf" -> held.is(Items.BONE) || held.is(Items.COOKED_BEEF) || held.is(Items.BEEF);
            case "cat" -> held.is(Items.COD) || held.is(Items.SALMON);
            case "frog" -> held.is(Items.SLIME_BALL);
            case "horse", "donkey", "mule", "camel", "cow", "llama" -> held.is(Items.WHEAT) || held.is(Items.APPLE) || held.is(Items.GOLDEN_CARROT);
            case "pig" -> held.is(Items.CARROT) || held.is(Items.POTATO) || held.is(Items.BEETROOT);
            case "strider" -> held.is(Items.WARPED_FUNGUS);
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
        playWorldSound(level, target.blockPosition(), SoundEvents.GENERIC_EAT.value(), SoundSource.PLAYERS, 0.8f, 1.1f);
        return true;
    }

    private static boolean tryBoostSteerableMount(ServerLevel level, ServerPlayer rider, InteractionHand hand) {
        if (!(rider.getVehicle() instanceof ServerPlayer mount)
                || mount.getFirstPassenger() != rider
                || !mount.isAlive()
                || mount.isSpectator()
                || !hasEquippedSaddle(mount.getUUID())) {
            return false;
        }
        String mountMob = MorphManager.activeMorph(mount.getUUID()).mobPathOrEmpty();
        VanillaShapeBehaviorExtractor.ShapePresence mountShape = PlayerShape.getCurrentShape(mount) instanceof LivingEntity entity
                ? new VanillaShapeBehaviorExtractor.ShapePresence.Active(entity)
                : VanillaShapeBehaviorExtractor.ShapePresence.None.INSTANCE;
        if (!(VanillaShapeBehaviorExtractor.requiredSteerLure(mountShape, mountMob)
                instanceof VanillaShapeBehaviorExtractor.SteerLure.Required lure)) {
            return false;
        }
        ItemStack held = rider.getItemInHand(hand);
        if (!held.is(lure.item())) {
            return false;
        }
        long now = level.getGameTime();
        if (now < LURE_BOOST_UNTIL.getOrDefault(mount.getUUID(), 0L)) {
            return false;
        }
        LURE_BOOST_UNTIL.put(mount.getUUID(), now + 60L);
        mount.addEffect(new MobEffectInstance(MobEffects.SPEED, 60, 1, true, false));
        if (!rider.isCreative()) {
            EquipmentSlot slot = hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
            held.hurtAndBreak(lure.boostDurabilityCost(), rider, slot);
            if (held.isEmpty()) {
                rider.setItemInHand(hand, new ItemStack(Items.FISHING_ROD));
            }
        }
        playWorldSound(level, mount.blockPosition(), lure.boostSound(), SoundSource.PLAYERS, 0.85f, 1.2f);
        return true;
    }

    public static void handleMountSteerInput(ServerPlayer rider, MountSteerInputPayload payload) {
        if (!rider.isAlive() || rider.isSpectator()
                || !(rider.getVehicle() instanceof ServerPlayer mount)
                || !mount.isAlive() || mount.isSpectator()) {
            return;
        }
        if (mount.getFirstPassenger() != rider || !hasEquippedSaddle(mount.getUUID())) {
            return;
        }
        String mountMob = MorphManager.activeMorph(mount.getUUID()).mobPathOrEmpty();
        long now = mount.level().getGameTime();
        VanillaShapeBehaviorExtractor.ShapePresence mountShape = PlayerShape.getCurrentShape(mount) instanceof LivingEntity entity
                ? new VanillaShapeBehaviorExtractor.ShapePresence.Active(entity)
                : VanillaShapeBehaviorExtractor.ShapePresence.None.INSTANCE;
        if (VanillaShapeBehaviorExtractor.requiredSteerLure(mountShape, mountMob)
                instanceof VanillaShapeBehaviorExtractor.SteerLure.Required lure) {
            boolean holdingLure = rider.getMainHandItem().is(lure.item()) || rider.getOffhandItem().is(lure.item());
            if (!holdingLure) {
                ACTIVE_STEER_TICKS.remove(mount.getUUID());
                ServerPlayNetworking.send(mount, MountSteerApplyPayload.INACTIVE);
                return;
            }
            ACTIVE_STEER_TICKS.put(mount.getUUID(), now);
            ServerPlayNetworking.send(mount, new MountSteerApplyPayload(
                    SignedUnit.ofClamped(1.0f), SignedUnit.ZERO, payload.yaw(), false, true));
            return;
        }
        ACTIVE_STEER_TICKS.put(mount.getUUID(), now);
        ServerPlayNetworking.send(mount, new MountSteerApplyPayload(
                payload.forward(), payload.strafe(), payload.yaw(), payload.jumping(), true));
    }

    private static void onPlayerDisconnect(MinecraftServer server, ServerPlayer disconnecting) {
        UUID id = disconnecting.getUUID();
        boolean leashChanged = false;

        if (takeLeash(id) instanceof LeashState.Leashed(var ownLeash)) {
            switch (ownLeash) {
                case LeashTarget.TiedToFence fence -> {
                    dropLeadAtFence(server, fence);
                }
                case LeashTarget.HeldByPlayer held -> {
                    if (server.getPlayerList().getPlayer(held.holderPlayerId()) instanceof ServerPlayer holder && holder.level() instanceof ServerLevel holderLevel) {
                        returnLead(holderLevel, holder);
                        holder.sendOverlayMessage(Component.literal("Leash released — subject disconnected").withStyle(ChatFormatting.YELLOW));
                    }
                }
            }
            leashChanged = true;
        }

        Iterator<Map.Entry<UUID, LeashTarget>> it = LEASHES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, LeashTarget> entry = it.next();
            if (entry.getValue() instanceof LeashTarget.HeldByPlayer held && id.equals(held.holderPlayerId())) {
                it.remove();
                if (disconnecting.level() instanceof ServerLevel holderLevel) {
                    returnLead(holderLevel, disconnecting);
                }
                if (server.getPlayerList().getPlayer(entry.getKey()) instanceof ServerPlayer leashed && leashed.level() instanceof ServerLevel leashedLevel) {
                    playWorldSound(leashedLevel, leashed.blockPosition(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.8f, 1.0f);
                    leashed.sendOverlayMessage(Component.literal("Leash released — holder disconnected").withStyle(ChatFormatting.AQUA));
                }
                leashChanged = true;
            }
        }

        if (disconnecting.getVehicle() instanceof ServerPlayer mount) {
            boolean wasPrimaryRider = mount.getFirstPassenger() == disconnecting;
            disconnecting.stopRiding();
            if (wasPrimaryRider) {
                ACTIVE_STEER_TICKS.remove(mount.getUUID());
                LURE_BOOST_UNTIL.remove(mount.getUUID());
                ServerPlayNetworking.send(mount, MountSteerApplyPayload.INACTIVE);
            }
        }

        if (!disconnecting.getPassengers().isEmpty()) {
            ACTIVE_STEER_TICKS.remove(id);
            LURE_BOOST_UNTIL.remove(id);
            for (Entity passenger : List.copyOf(disconnecting.getPassengers())) {
                passenger.stopRiding();
            }
        } else {
            ACTIVE_STEER_TICKS.remove(id);
            LURE_BOOST_UNTIL.remove(id);
        }

        if (leashChanged) {
            for (ServerLevel sl : server.getAllLevels()) {
                broadcastLeashes(sl);
            }
        }
    }

    private static void tickLeashes(MinecraftServer server) {
        if (!ACTIVE_STEER_TICKS.isEmpty()) {
            Iterator<Map.Entry<UUID, Long>> steerIt = ACTIVE_STEER_TICKS.entrySet().iterator();
            while (steerIt.hasNext()) {
                Map.Entry<UUID, Long> entry = steerIt.next();
                ServerPlayer mount = server.getPlayerList().getPlayer(entry.getKey());
                if (!(mount instanceof ServerPlayer) || !mount.isAlive() || mount.isSpectator()
                        || !(mount.getFirstPassenger() instanceof ServerPlayer rider)
                        || !rider.isAlive() || rider.isSpectator()
                        || !hasEquippedSaddle(mount.getUUID())) {
                    if (mount instanceof ServerPlayer) {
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
            LeashTarget target = entry.getValue();
            if (!(server.getPlayerList().getPlayer(entry.getKey()) instanceof ServerPlayer leashed) || !leashed.isAlive() || leashed.isSpectator()
                    || !MorphManager.activeMorph(leashed.getUUID()).isMorphed()
                    || leashed.isVehicle() || leashed.isPassenger()) {
                switch (target) {
                    case LeashTarget.TiedToFence fence -> {
                        dropLeadAtFence(server, fence);
                    }
                    case LeashTarget.HeldByPlayer held -> {
                        returnLeadToHolder(server, held);
                    }
                }
                it.remove();
                changed = true;
                continue;
            }
            ServerLevel level = (ServerLevel) leashed.level();
            switch (target) {
                case LeashTarget.TiedToFence fence -> {
                    if (!level.dimension().equals(fence.dimension())
                            || !level.getBlockState(fence.fencePos()).is(BlockTags.FENCES)) {
                        dropLeadAtFence(server, fence);
                        playWorldSound(level, leashed.blockPosition(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.8f, 1.0f);
                        leashed.sendOverlayMessage(Component.literal("Leash released").withStyle(ChatFormatting.AQUA));
                        it.remove();
                        changed = true;
                        continue;
                    }
                    Vec3 anchorPos = Vec3.atCenterOf(fence.fencePos());
                    double dist = anchorPos.distanceTo(leashed.position());
                    if (dist > LeashTarget.FENCE_CLAMP_THRESHOLD) {
                        Vec3 clamped = LeashTarget.clampToRadius(leashed.position(), anchorPos, LeashTarget.MAX_FENCE_RADIUS);
                        leashed.teleportTo(clamped.x, clamped.y, clamped.z);
                        leashed.setDeltaMovement(Vec3.ZERO);
                        leashed.needsSync = true;
                    } else if (dist > LeashTarget.ELASTIC_PULL_START) {
                        Vec3 nextVel = LeashTarget.computeTetherVelocity(
                                leashed.position(), anchorPos, leashed.getDeltaMovement(),
                                leashed.onGround(), leashed.horizontalCollision
                        );
                        leashed.setDeltaMovement(nextVel);
                        leashed.needsSync = true;
                    }
                }
                case LeashTarget.HeldByPlayer held -> {
                    ServerPlayer holder = server.getPlayerList().getPlayer(held.holderPlayerId());
                    if (!(holder instanceof ServerPlayer) || !holder.isAlive() || holder.isSpectator() || holder.level() != level) {
                        if (holder instanceof ServerPlayer && holder.level() instanceof ServerLevel sl) {
                            returnLead(sl, holder);
                        } else {
                            Block.popResource(level, leashed.blockPosition(), new ItemStack(Items.LEAD));
                        }
                        playWorldSound(level, leashed.blockPosition(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.8f, 1.0f);
                        leashed.sendOverlayMessage(Component.literal("Leash released — you have control again").withStyle(ChatFormatting.AQUA));
                        it.remove();
                        changed = true;
                        continue;
                    }
                    Vec3 anchorPos = holder.position();
                    double dist = anchorPos.distanceTo(leashed.position());
                    if (dist > LeashTarget.MAX_HOLDER_SNAP_DISTANCE) {
                        it.remove();
                        returnLead(level, holder);
                        playWorldSound(level, leashed.blockPosition(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.8f, 1.0f);
                        leashed.sendOverlayMessage(Component.literal("Leash snapped — you have control again").withStyle(ChatFormatting.AQUA));
                        changed = true;
                    } else if (dist > LeashTarget.ELASTIC_PULL_START) {
                        Vec3 nextVel = LeashTarget.computeTetherVelocity(
                                leashed.position(), anchorPos, leashed.getDeltaMovement(),
                                leashed.onGround(), leashed.horizontalCollision
                        );
                        leashed.setDeltaMovement(nextVel);
                        leashed.needsSync = true;
                    }
                }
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
            if (entry.getValue() instanceof LeashTarget.HeldByPlayer held
                    && actor.getUUID().equals(held.holderPlayerId())) {
                if (level.getServer().getPlayerList().getPlayer(entry.getKey()) instanceof ServerPlayer leashed && leashed.level() == level && leashed.distanceToSqr(Vec3.atCenterOf(immutable)) <= 169.0) {
                    heldByActor.add(entry.getKey());
                }
            }
        }
        if (!heldByActor.isEmpty()) {
            for (UUID leashedId : heldByActor) {
                LEASHES.put(leashedId, new LeashTarget.TiedToFence(level.dimension(), immutable));
                if (level.getServer().getPlayerList().getPlayer(leashedId) instanceof ServerPlayer leashed) {
                    leashed.sendOverlayMessage(Component.literal("Tied to a fence").withStyle(ChatFormatting.YELLOW));
                }
            }
            playWorldSound(level, immutable, SoundEvents.LEAD_TIED, SoundSource.BLOCKS, 0.85f, 1.0f);
            actor.sendOverlayMessage(Component.literal("Tied leash to fence").withStyle(ChatFormatting.AQUA));
            broadcastLeashes(level);
            return InteractionResult.SUCCESS;
        }

        List<UUID> tiedToFence = new ArrayList<>();
        for (Map.Entry<UUID, LeashTarget> entry : LEASHES.entrySet()) {
            if (entry.getValue() instanceof LeashTarget.TiedToFence fence
                    && level.dimension().equals(fence.dimension())
                    && immutable.equals(fence.fencePos())) {
                tiedToFence.add(entry.getKey());
            }
        }
        if (!tiedToFence.isEmpty()) {
            if (tiedToFence.contains(actor.getUUID())) {
                actor.sendOverlayMessage(Component.literal("You cannot untie your own leash").withStyle(ChatFormatting.RED));
                return InteractionResult.FAIL;
            }
            boolean releaseCompletely = actor.isShiftKeyDown();
            for (UUID leashedId : tiedToFence) {
                if (releaseCompletely) {
                    LEASHES.remove(leashedId);
                    returnLead(level, actor);
                    if (level.getServer().getPlayerList().getPlayer(leashedId) instanceof ServerPlayer leashed) {
                        leashed.sendOverlayMessage(Component.literal("Untied from fence").withStyle(ChatFormatting.AQUA));
                    }
                } else {
                    LEASHES.put(leashedId, new LeashTarget.HeldByPlayer(actor.getUUID()));
                    if (level.getServer().getPlayerList().getPlayer(leashedId) instanceof ServerPlayer leashed) {
                        leashed.sendOverlayMessage(Component.literal("Leashed by " + actor.getName().getString()).withStyle(ChatFormatting.YELLOW));
                    }
                }
            }
            playWorldSound(level, immutable, releaseCompletely ? SoundEvents.LEAD_BREAK : SoundEvents.LEAD_TIED, SoundSource.BLOCKS, 0.85f, 1.0f);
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
            Map.Entry<UUID, LeashTarget> entry = it.next();
            if (entry.getValue() instanceof LeashTarget.TiedToFence fence
                    && level.dimension().equals(fence.dimension())
                    && pos.equals(fence.fencePos())) {
                it.remove();
                Block.popResource(level, pos, new ItemStack(Items.LEAD));
                if (level.getServer().getPlayerList().getPlayer(entry.getKey()) instanceof ServerPlayer leashed) {
                    leashed.sendOverlayMessage(Component.literal("Fence broken — leash released").withStyle(ChatFormatting.AQUA));
                }
                changed = true;
            }
        }
        if (changed) {
            playWorldSound(level, pos, SoundEvents.LEAD_BREAK, SoundSource.BLOCKS, 0.8f, 1.0f);
            broadcastLeashes(level);
        }
    }

    private static void releaseLeash(ServerLevel level, ServerPlayer target, ServerPlayer holder) {
        LEASHES.remove(target.getUUID());
        returnLead(level, holder);
        playWorldSound(level, target.blockPosition(), SoundEvents.LEAD_BREAK, SoundSource.PLAYERS, 0.8f, 1.0f);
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
        ArmorStandMorphHandler.onPlayerUnmorphed(player);
        BucketedPlayerHandler.onPlayerUnmorphed(player);
        BeeNestShelterHandler.onPlayerUnmorphed(player);
        dev.biosplice.compat.cobblemon.CobblemonPokeBallHandler.onPlayerUnmorphed(player);
        UUID id = player.getUUID();
        CreeperMorphHandler.clearFuse(id);
        MILK_COOLDOWNS.remove(id);
        BRUSH_COOLDOWNS.remove(id);
        ACTIVE_STEER_TICKS.remove(id);
        LURE_BOOST_UNTIL.remove(id);
        ServerPlayNetworking.send(player, MountSteerApplyPayload.INACTIVE);
        if (takeLeash(id) instanceof LeashState.Leashed(var leashTarget) && player.level() instanceof ServerLevel sl) {
            switch (leashTarget) {
                case LeashTarget.TiedToFence fence -> {
                    if (sl.getServer().getLevel(fence.dimension()) instanceof ServerLevel fenceLevel) {
                        Block.popResource(fenceLevel, fence.fencePos(), new ItemStack(Items.LEAD));
                    }
                }
                case LeashTarget.HeldByPlayer held -> {
                    if (sl.getServer().getPlayerList().getPlayer(held.holderPlayerId()) instanceof ServerPlayer holder && holder.level() instanceof ServerLevel holderLevel) {
                        returnLead(holderLevel, holder);
                    }
                }
            }
            broadcastLeashes(sl);
        }
        if (takeSaddlebag(id) instanceof SaddlebagSlot.Present(var bag) && player.level() instanceof ServerLevel sl) {
            flushSaddlebag(sl, player, bag);
        }
        ItemStack saddle = takeEquippedSaddle(id);
        if (!saddle.isEmpty() && player.level() instanceof ServerLevel sl) {
            returnItem(sl, player, saddle);
        }
        ItemStack armor = takeEquippedBodyArmor(id);
        if (!armor.isEmpty() && player.level() instanceof ServerLevel sl) {
            returnItem(sl, player, armor);
        }
        for (Entity passenger : List.copyOf(player.getPassengers())) {
            passenger.stopRiding();
        }
        if (player.getVehicle() instanceof ServerPlayer) {
            player.stopRiding();
        }
    }

    public static List<ItemStack> extractEquippedGearForDrone(ServerPlayer player) {
        UUID id = player.getUUID();
        List<ItemStack> extracted = new ArrayList<>();
        if (takeSaddlebag(id) instanceof SaddlebagSlot.Present(var bag)) {
            for (int i = 0; i < bag.getContainerSize(); i++) {
                ItemStack s = bag.getItem(i);
                if (!s.isEmpty()) {
                    extracted.add(s.copy());
                    bag.setItem(i, ItemStack.EMPTY);
                }
            }
        }
        ItemStack saddle = takeEquippedSaddle(id);
        if (!saddle.isEmpty()) {
            extracted.add(saddle.copy());
        }
        ItemStack armor = takeEquippedBodyArmor(id);
        if (!armor.isEmpty()) {
            extracted.add(armor.copy());
        }
        for (Entity passenger : List.copyOf(player.getPassengers())) {
            passenger.stopRiding();
        }
        if (player.getVehicle() instanceof ServerPlayer) {
            player.stopRiding();
        }
        return extracted;
    }

    private static void onServerStopping(MinecraftServer server) {
        for (Map.Entry<UUID, SimpleContainer> entry : new ArrayList<>(SADDLEBAGS.entrySet())) {
            if (server.getPlayerList().getPlayer(entry.getKey()) instanceof ServerPlayer owner && owner.level() instanceof ServerLevel sl) {
                flushSaddlebag(sl, owner, entry.getValue());
            }
        }
        for (Map.Entry<UUID, ItemStack> entry : new ArrayList<>(EQUIPPED_SADDLES.entrySet())) {
            if (server.getPlayerList().getPlayer(entry.getKey()) instanceof ServerPlayer owner && owner.level() instanceof ServerLevel sl && !entry.getValue().isEmpty()) {
                returnItem(sl, owner, entry.getValue());
            }
        }
        for (Map.Entry<UUID, ItemStack> entry : new ArrayList<>(EQUIPPED_BODY_ARMOR.entrySet())) {
            if (server.getPlayerList().getPlayer(entry.getKey()) instanceof ServerPlayer owner && owner.level() instanceof ServerLevel sl && !entry.getValue().isEmpty()) {
                returnItem(sl, owner, entry.getValue());
            }
        }
        SADDLEBAGS.clear();
        EQUIPPED_SADDLES.clear();
        EQUIPPED_BODY_ARMOR.clear();
        LEASHES.clear();
        MILK_COOLDOWNS.clear();
        BRUSH_COOLDOWNS.clear();
        ACTIVE_STEER_TICKS.clear();
        LURE_BOOST_UNTIL.clear();
    }

    public static boolean hasEquippedSaddle(UUID playerId) {
        return !equippedSaddle(playerId).isEmpty();
    }

    public static boolean hasEquippedBodyArmor(UUID playerId) {
        return !equippedBodyArmor(playerId).isEmpty();
    }

    public static boolean hasWolfArmor(UUID playerId) {
        ItemStack stack = equippedBodyArmor(playerId);
        return !stack.isEmpty() && stack.is(Items.WOLF_ARMOR);
    }

    public static boolean hasNonEmptySaddlebag(UUID playerId) {
        if (!(saddlebagOf(playerId) instanceof SaddlebagSlot.Present(var bag))) {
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

    public static boolean isLeashedToFence(UUID playerId, ResourceKey<Level> dimension, BlockPos pos) {
        return leashOf(playerId) instanceof LeashState.Leashed(LeashTarget.TiedToFence fence)
                && dimension.equals(fence.dimension())
                && pos.equals(fence.fencePos());
    }

    private static boolean tryToggleMobGear(
            ServerLevel level,
            ServerPlayer actor,
            ServerPlayer target,
            String mob,
            ItemStack held
    ) {
        MobInteractionProfile profile = MobInteractionProfile.forMobPath(mob);
        if (!profile.canEquipSaddle() && profile.bodyArmorKind() == MobInteractionProfile.BodyArmorKind.NONE) {
            return false;
        }
        UUID id = target.getUUID();

        if (profile.canEquipSaddle() && held.is(Items.SADDLE) && !hasEquippedSaddle(id)) {
            ItemStack equipped = held.copyWithCount(1);
            if (!actor.isCreative()) {
                held.shrink(1);
            }
            EQUIPPED_SADDLES.put(id, equipped);
            syncShapeEquipment(target);
            playWorldSound(level, target.blockPosition(), SoundEvents.HORSE_SADDLE.value(), SoundSource.PLAYERS, 0.85f, 1.0f);
            target.sendOverlayMessage(Component.literal("Saddle equipped").withStyle(ChatFormatting.AQUA));
            return true;
        }

        if (profile.bodyArmorKind() == MobInteractionProfile.BodyArmorKind.HORSE_ARMOR
                && isHorseArmor(held) && !hasEquippedBodyArmor(id)) {
            ItemStack equipped = held.copyWithCount(1);
            if (!actor.isCreative()) {
                held.shrink(1);
            }
            EQUIPPED_BODY_ARMOR.put(id, equipped);
            syncShapeEquipment(target);
            playWorldSound(level, target.blockPosition(), SoundEvents.HORSE_ARMOR.value(), SoundSource.PLAYERS, 0.85f, 1.0f);
            target.sendOverlayMessage(Component.literal("Horse armor equipped").withStyle(ChatFormatting.AQUA));
            return true;
        }

        if (profile.bodyArmorKind() == MobInteractionProfile.BodyArmorKind.WOLF_ARMOR
                && held.is(Items.WOLF_ARMOR) && !hasEquippedBodyArmor(id)) {
            ItemStack equipped = held.copyWithCount(1);
            if (!actor.isCreative()) {
                held.shrink(1);
            }
            EQUIPPED_BODY_ARMOR.put(id, equipped);
            syncShapeEquipment(target);
            playWorldSound(level, target.blockPosition(), SoundEvents.ARMOR_EQUIP_WOLF.value(), SoundSource.PLAYERS, 0.85f, 1.0f);
            target.sendOverlayMessage(Component.literal("Wolf armor equipped").withStyle(ChatFormatting.AQUA));
            return true;
        }

        boolean unequipAction = actor.isShiftKeyDown()
                && (held.is(Items.SHEARS) || (held.isEmpty() && actor != target
                && (profile.bodyArmorKind() != MobInteractionProfile.BodyArmorKind.NONE || profile.saddleKind() == MobInteractionProfile.SaddleKind.STEERABLE)));
        if (unequipAction) {
            ItemStack armor = takeEquippedBodyArmor(id);
            if (!armor.isEmpty()) {
                syncShapeEquipment(target);
                returnItem(level, actor, armor);
                playWorldSound(level, target.blockPosition(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.8f, 1.0f);
                target.sendOverlayMessage(Component.literal("Mob armor removed").withStyle(ChatFormatting.YELLOW));
                return true;
            }
            ItemStack saddle = takeEquippedSaddle(id);
            if (!saddle.isEmpty()) {
                ACTIVE_STEER_TICKS.remove(id);
                LURE_BOOST_UNTIL.remove(id);
                ServerPlayNetworking.send(target, MountSteerApplyPayload.INACTIVE);
                if (!profile.canMountWithoutSaddle()) {
                    for (Entity passenger : List.copyOf(target.getPassengers())) {
                        passenger.stopRiding();
                    }
                }
                syncShapeEquipment(target);
                returnItem(level, actor, saddle);
                playWorldSound(level, target.blockPosition(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.8f, 1.0f);
                target.sendOverlayMessage(Component.literal("Saddle removed").withStyle(ChatFormatting.YELLOW));
                return true;
            }
        }
        return false;
    }

    public static int stripMobGear(ServerLevel level, ServerPlayer target) {
        UUID id = target.getUUID();
        int removed = 0;
        ItemStack armor = takeEquippedBodyArmor(id);
        if (!armor.isEmpty()) {
            returnItem(level, target, armor);
            removed++;
        }
        ItemStack saddle = takeEquippedSaddle(id);
        if (!saddle.isEmpty()) {
            ACTIVE_STEER_TICKS.remove(id);
            LURE_BOOST_UNTIL.remove(id);
            ServerPlayNetworking.send(target, MountSteerApplyPayload.INACTIVE);
            for (Entity passenger : List.copyOf(target.getPassengers())) {
                passenger.stopRiding();
            }
            returnItem(level, target, saddle);
            removed++;
        }
        if (takeSaddlebag(id) instanceof SaddlebagSlot.Present(var bag) && !bag.isEmpty()) {
            flushSaddlebag(level, target, bag);
            removed++;
        }
        if (removed > 0) {
            syncShapeEquipment(target);
            playWorldSound(level, target.blockPosition(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.8f, 1.0f);
            target.sendOverlayMessage(Component.literal("Attached mob gear removed").withStyle(ChatFormatting.YELLOW));
        }
        return removed;
    }

    private static boolean isHorseArmor(ItemStack stack) {
        return stack.is(Items.LEATHER_HORSE_ARMOR)
                || stack.is(Items.COPPER_HORSE_ARMOR)
                || stack.is(Items.IRON_HORSE_ARMOR)
                || stack.is(Items.GOLDEN_HORSE_ARMOR)
                || stack.is(Items.DIAMOND_HORSE_ARMOR)
                || stack.is(Items.NETHERITE_HORSE_ARMOR);
    }

    static void syncShapeEquipment(ServerPlayer player) {
        if (!(PlayerShape.getCurrentShape(player) instanceof LivingEntity shape)) {
            return;
        }
        ItemStack saddle = equippedSaddle(player.getUUID());
        ItemStack armor = equippedBodyArmor(player.getUUID());
        shape.setItemSlot(EquipmentSlot.SADDLE, saddle.isEmpty() ? ItemStack.EMPTY : saddle.copy());
        shape.setItemSlot(EquipmentSlot.BODY, armor.isEmpty() ? ItemStack.EMPTY : armor.copy());
        if (shape instanceof AbstractChestedHorse chested) {
            boolean hasBagItems = saddlebagOf(player.getUUID()) instanceof SaddlebagSlot.Present(var bag) && !bag.isEmpty();
            chested.setChest(hasBagItems);
        }
        MorphManager.updateShapeInternal(player, new MorphManager.ShapeUpdate.ApplyCreature(shape));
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

    private static LeashSyncPayload buildLeashesPayload(ServerLevel level) {
        List<LeashSyncPayload.LeashLink> links = new ArrayList<>();
        for (Map.Entry<UUID, LeashTarget> entry : LEASHES.entrySet()) {
            if (!(level.getServer().getPlayerList().getPlayer(entry.getKey()) instanceof ServerPlayer leashed) || leashed.level() != level) {
                continue;
            }
            switch (entry.getValue()) {
                case LeashTarget.TiedToFence fence -> {
                    if (level.dimension().equals(fence.dimension())) {
                        Vec3 c = Vec3.atCenterOf(fence.fencePos());
                        links.add(new LeashSyncPayload.LeashLink(leashed.getId(), -1, true, c.x, c.y, c.z));
                    }
                }
                case LeashTarget.HeldByPlayer held -> {
                    if (level.getServer().getPlayerList().getPlayer(held.holderPlayerId()) instanceof ServerPlayer holder && holder.level() == level) {
                        links.add(new LeashSyncPayload.LeashLink(leashed.getId(), holder.getId(), false, 0.0, 0.0, 0.0));
                    }
                }
            }
        }
        return new LeashSyncPayload(links);
    }

    private static void sendLeashesToPlayer(ServerLevel level, ServerPlayer viewer) {
        ServerPlayNetworking.send(viewer, buildLeashesPayload(level));
    }

    private static void broadcastLeashes(ServerLevel level) {
        LeashSyncPayload payload = buildLeashesPayload(level);
        for (ServerPlayer viewer : level.players()) {
            ServerPlayNetworking.send(viewer, payload);
        }
    }
}

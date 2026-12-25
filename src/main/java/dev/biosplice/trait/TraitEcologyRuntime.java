package dev.biosplice.trait;

import dev.biosplice.domain.trait.BuiltInTraits;
import dev.biosplice.domain.trait.PlayerTraitProfile;
import dev.biosplice.domain.trait.TraitEcologyRules;
import dev.biosplice.morph.MorphManager;
import dev.biosplice.morph.PhobiaRule;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class TraitEcologyRuntime {
    private static final Map<UUID, Long> PREDATOR_HIT_COOLDOWNS = new HashMap<>();
    private static final Map<UUID, Long> MILK_COOLDOWNS = new HashMap<>();
    private static final Map<UUID, Integer> EGG_TICKS = new HashMap<>();
    private static final Set<UUID> SHEARED_WOOL = new HashSet<>();
    private static final Map<UUID, Long> RAM_CHARGE_UNTIL = new HashMap<>();

    private TraitEcologyRuntime() {}

    public static void clearAll() {
        PREDATOR_HIT_COOLDOWNS.clear();
        MILK_COOLDOWNS.clear();
        EGG_TICKS.clear();
        SHEARED_WOOL.clear();
        RAM_CHARGE_UNTIL.clear();
    }

    public static void clearPlayer(UUID playerId) {
        PREDATOR_HIT_COOLDOWNS.remove(playerId);
        MILK_COOLDOWNS.remove(playerId);
        EGG_TICKS.remove(playerId);
        SHEARED_WOOL.remove(playerId);
        RAM_CHARGE_UNTIL.remove(playerId);
    }

    public static void markRamCharge(UUID playerId, long untilTick) {
        RAM_CHARGE_UNTIL.put(playerId, untilTick);
    }

    public static void tickContinuous(
            ServerPlayer player,
            PlayerTraitProfile profile,
            Set<String> socialKinds,
            boolean morphed,
            long tick
    ) {
        boolean repelSpiders = socialKinds.contains("spider_repellent");
        boolean repelCreepers = socialKinds.contains("creeper_repellent");
        if (repelSpiders || repelCreepers) {
            applyMobRepellents(player, repelSpiders, repelCreepers, tick);
        }
        if ((tick % 4L) == 0L) {
            tickSummonedVexes(player);
        }
        if (!player.isCreative() && !player.isSpectator() && !player.isPassenger()) {
            PhobiaRule phobia = TraitEcologyRules.phobiaRuleFor(socialKinds);
            if (phobia.isActive()) {
                applyMagneticPhobia(player, phobia);
            }
            if (!morphed && TraitEcologyRules.shouldFlopOnLand(
                    profile.sculpt().posture(),
                    player.isInWaterOrRain(),
                    player.onGround()
            )) {
                Vec3 vel = player.getDeltaMovement();
                if (tick % 18L == 0L && vel.horizontalDistanceSqr() > 0.0004) {
                    player.setDeltaMovement(vel.x * 1.15, Math.max(vel.y, 0.24), vel.z * 1.15);
                    player.needsSync = true;
                    player.level().playSound(null, player.blockPosition(), SoundEvents.COD_FLOP, SoundSource.PLAYERS, 0.45f, 1.05f);
                }
            }
            Long ramUntil = RAM_CHARGE_UNTIL.get(player.getUUID());
            boolean ramCharging = ramUntil != null && tick <= ramUntil;
            if (tick % 2L == 0L && TraitEcologyRules.shouldTrampleFoliage(
                    profile.hasTrait(BuiltInTraits.RAVAGER_TRAMPLE),
                    player.isSprinting(),
                    ramCharging
            )) {
                trampleCollidingFoliage(player);
            }
        }
    }

    private static void trampleCollidingFoliage(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel sl)) {
            return;
        }
        AABB box = player.getBoundingBox().inflate(0.35, 0.1, 0.35);
        int minX = (int) Math.floor(box.minX);
        int maxX = (int) Math.floor(box.maxX);
        int minY = (int) Math.floor(box.minY);
        int maxY = (int) Math.floor(box.maxY);
        int minZ = (int) Math.floor(box.minZ);
        int maxZ = (int) Math.floor(box.maxZ);
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    BlockState state = sl.getBlockState(pos);
                    if (isTrampleableFoliage(state) && sl.mayInteract(player, pos)) {
                        sl.destroyBlock(pos, true, player);
                    }
                }
            }
        }
    }

    private static boolean isTrampleableFoliage(BlockState state) {
        return state.is(BlockTags.LEAVES)
                || state.is(BlockTags.CROPS)
                || state.is(BlockTags.FLOWERS)
                || state.is(BlockTags.SAPLINGS)
                || state.is(Blocks.SHORT_GRASS)
                || state.is(Blocks.TALL_GRASS)
                || state.is(Blocks.FERN)
                || state.is(Blocks.LARGE_FERN)
                || state.is(Blocks.BAMBOO)
                || state.is(Blocks.SUGAR_CANE)
                || state.is(Blocks.SWEET_BERRY_BUSH)
                || state.is(Blocks.SNOW);
    }

    private static void applyMagneticPhobia(ServerPlayer player, PhobiaRule phobia) {
        double radius = phobia.keepDistance() + 1.5;
        AABB scan = player.getBoundingBox().inflate(radius, PhobiaRule.VERTICAL_RANGE, radius);
        List<Vec3> threats = new ArrayList<>();
        for (Mob mob : player.level().getEntitiesOfClass(Mob.class, scan, Mob::isAlive)) {
            String mobPath = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
            if (phobia.fears(mobPath)) {
                threats.add(mob.position());
            }
        }
        for (ServerPlayer other : player.level().getEntitiesOfClass(ServerPlayer.class, scan, p -> p != player && p.isAlive() && !p.isSpectator())) {
            if (MorphManager.activeMorph(other.getUUID()) instanceof MorphManager.ActiveMorph.Morphed m && phobia.fears(m.mobPath())) {
                threats.add(other.position());
            }
        }
        if (threats.isEmpty()) {
            return;
        }
        Vec3 cur = player.getDeltaMovement();
        Vec3 next = PhobiaRule.computeMagneticRepulsion(cur, player.position(), threats, phobia);
        if (next != cur) {
            player.setDeltaMovement(next);
            player.needsSync = true;
        }
    }

    public static boolean shouldBlockMobTarget(Mob mob, LivingEntity target) {
        if (!mob.entityTags().isEmpty()) {
            String targetOwnerTag = "biosplice_summon:" + target.getUUID();
            for (String tag : mob.entityTags()) {
                if (!tag.startsWith("biosplice_summon:")) {
                    continue;
                }
                if (tag.equals(targetOwnerTag) || target.entityTags().contains(tag)) {
                    return true;
                }
            }
        }
        if (target instanceof ServerPlayer player) {
            if (mob instanceof Creeper) {
                boolean morphed = MorphManager.activeMorph(player.getUUID()) instanceof MorphManager.ActiveMorph.Morphed;
                return TraitAttachments.get(player).activeTraitsDuringMorph(morphed).contains(BuiltInTraits.CREEPER_REPELLENT);
            }
            String path = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
            if ("spider".equals(path) || "cave_spider".equals(path)) {
                boolean morphed = MorphManager.activeMorph(player.getUUID()) instanceof MorphManager.ActiveMorph.Morphed;
                return TraitAttachments.get(player).activeTraitsDuringMorph(morphed).contains(BuiltInTraits.SPIDER_REPELLENT);
            }
        }
        return false;
    }

    public static void commandSummonedVexes(ServerPlayer owner, LivingEntity target) {
        String summonTag = "biosplice_summon:" + owner.getUUID();
        if (!target.isAlive() || target == owner || target.entityTags().contains(summonTag)) {
            return;
        }
        List<Vex> summons = owner.level().getEntitiesOfClass(
                Vex.class,
                AABB.ofSize(owner.position(), 32.0, 16.0, 32.0),
                v -> v.isAlive() && v.entityTags().contains(summonTag)
        );
        for (Vex vex : summons) {
            vex.setTarget(target);
            vex.setBoundOrigin(target.blockPosition());
        }
    }

    private static void tickSummonedVexes(ServerPlayer player) {
        String summonTag = "biosplice_summon:" + player.getUUID();
        List<Vex> summons = player.level().getEntitiesOfClass(
                Vex.class,
                AABB.ofSize(player.position(), 32.0, 16.0, 32.0),
                v -> v.isAlive() && v.entityTags().contains(summonTag)
        );
        if (summons.isEmpty()) {
            return;
        }
        LivingEntity fallbackTarget = resolveSummonFallbackTarget(player, summonTag);
        for (Vex vex : summons) {
            LivingEntity cur = vex.getTarget();
            if (cur == player || (cur != null && (!cur.isAlive() || cur.entityTags().contains(summonTag)))) {
                vex.setTarget(null);
                vex.setLastHurtByMob(null);
                cur = null;
            }
            if (cur == null && fallbackTarget != null) {
                vex.setTarget(fallbackTarget);
                cur = fallbackTarget;
            }
            vex.setBoundOrigin(cur != null ? cur.blockPosition() : player.blockPosition());
        }
    }

    private static @org.jspecify.annotations.Nullable LivingEntity resolveSummonFallbackTarget(ServerPlayer player, String summonTag) {
        LivingEntity hurtMob = player.getLastHurtMob();
        if (hurtMob != null && hurtMob.isAlive() && hurtMob != player && !hurtMob.entityTags().contains(summonTag)
                && (player.tickCount - player.getLastHurtMobTimestamp()) <= 160) {
            return hurtMob;
        }
        LivingEntity attacker = player.getLastHurtByMob();
        if (attacker != null && attacker.isAlive() && attacker != player && !attacker.entityTags().contains(summonTag)) {
            return attacker;
        }
        return player.level().getEntitiesOfClass(
                LivingEntity.class,
                AABB.ofSize(player.position(), 18.0, 8.0, 18.0),
                e -> e != player && e.isAlive() && !e.entityTags().contains(summonTag) && e instanceof Enemy
        ).stream().min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(player))).orElse(null);
    }

    private static void applyMobRepellents(
            ServerPlayer player,
            boolean repelSpiders,
            boolean repelCreepers,
            long tick
    ) {
        AABB scan = AABB.ofSize(player.position(), 14.0, 6.0, 14.0);
        boolean updatePath = (tick % 4L) == 0L;
        for (Mob mob : player.level().getEntitiesOfClass(Mob.class, scan, Mob::isAlive)) {
            boolean match = false;
            if (repelCreepers && mob instanceof Creeper creeper) {
                match = true;
                creeper.setSwellDir(-1);
            } else if (repelSpiders) {
                String path = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
                match = "spider".equals(path) || "cave_spider".equals(path);
            }
            if (!match) {
                continue;
            }
            if (mob.getTarget() == player) {
                mob.setTarget(null);
            }
            if (mob.getLastHurtByMob() == player) {
                mob.setLastHurtByMob(null);
            }
            Vec3 away = mob.position().subtract(player.position());
            Vec3 horiz = new Vec3(away.x, 0.0, away.z);
            double distSq = horiz.lengthSqr();
            Vec3 dir = distSq > 1e-4 ? horiz.normalize() : new Vec3(1.0, 0.0, 0.0);
            if (updatePath || mob.getNavigation().isDone()) {
                mob.getNavigation().moveTo(
                        mob.getX() + dir.x * 7.0,
                        mob.getY(),
                        mob.getZ() + dir.z * 7.0,
                        1.35
                );
            }
            if (distSq < 42.25) {
                double dist = Math.sqrt(distSq);
                double proximity = Math.max(0.0, Math.min(1.0, (6.5 - dist) / 6.5));
                double speed = 0.22 + 0.24 * proximity;
                Vec3 vel = mob.getDeltaMovement();
                double curAway = vel.x * dir.x + vel.z * dir.z;
                if (curAway < speed) {
                    mob.setDeltaMovement(dir.x * speed, vel.y, dir.z * speed);
                }
            }
        }
    }

    public static void tickPeriodic(
            ServerPlayer player,
            Set<String> passiveKinds,
            Set<String> socialKinds
    ) {
        boolean survival = !player.isCreative() && !player.isSpectator();

        if (survival && socialKinds.contains("piglin_rivalry")) {
            for (Mob mob : player.level().getEntitiesOfClass(Mob.class, AABB.ofSize(player.position(), 16.0, 8.0, 16.0), Mob::isAlive)) {
                String path = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
                if (TraitEcologyRules.isPiglinRival(path) && mob.getTarget() == null) {
                    mob.setTarget(player);
                }
            }
        }

        if (survival && socialKinds.contains("wither_rivalry")) {
            for (Mob mob : player.level().getEntitiesOfClass(Mob.class, AABB.ofSize(player.position(), 16.0, 8.0, 16.0), Mob::isAlive)) {
                String path = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
                if (TraitEcologyRules.isWitherRival(path) && mob.getTarget() == null) {
                    mob.setTarget(player);
                }
            }
        }

        if (survival && socialKinds.contains("enderman_hostility")) {
            for (Mob mob : player.level().getEntitiesOfClass(Mob.class, AABB.ofSize(player.position(), 16.0, 8.0, 16.0), Mob::isAlive)) {
                String path = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
                if ("enderman".equals(path) && mob.getTarget() == null) {
                    mob.setTarget(player);
                }
            }
        }

        if (socialKinds.contains("hostile_neutrality")) {
            for (Mob mob : player.level().getEntitiesOfClass(Mob.class, AABB.ofSize(player.position(), 16.0, 8.0, 16.0), Mob::isAlive)) {
                if (mob.getType().getCategory() == MobCategory.MONSTER
                        && mob.getTarget() == player
                        && mob.getLastHurtByMob() != player) {
                    String path = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
                    if (!TraitEcologyRules.isBossMob(path)) {
                        mob.setTarget(null);
                    }
                }
            }
            if (survival) {
                for (IronGolem golem : player.level().getEntitiesOfClass(IronGolem.class, AABB.ofSize(player.position(), 16.0, 8.0, 16.0), IronGolem::isAlive)) {
                    if (golem.getTarget() == null) {
                        golem.setTarget(player);
                    }
                }
            }
            for (Villager villager : player.level().getEntitiesOfClass(Villager.class, AABB.ofSize(player.position(), 10.0, 6.0, 10.0), Villager::isAlive)) {
                Vec3 away = villager.position().subtract(player.position());
                Vec3 dir = away.lengthSqr() > 0.01 ? away.normalize() : new Vec3(1.0, 0.0, 0.0);
                villager.setDeltaMovement(dir.x * 0.28, villager.getDeltaMovement().y, dir.z * 0.28);
            }
        }

        if (socialKinds.contains("polar_bear_kinship")) {
            for (Mob mob : player.level().getEntitiesOfClass(Mob.class, AABB.ofSize(player.position(), 16.0, 8.0, 16.0), Mob::isAlive)) {
                String path = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
                if ("polar_bear".equals(path) && mob.getTarget() == player && mob.getLastHurtByMob() != player) {
                    mob.setTarget(null);
                    if (mob instanceof NeutralMob neutral) {
                        neutral.stopBeingAngry();
                    }
                }
            }
        }

        if (survival && passiveKinds.contains("egg_laying")) {
            int ticks = EGG_TICKS.merge(player.getUUID(), 20, Integer::sum);
            if (ticks >= TraitEcologyRules.EGG_LAY_INTERVAL_TICKS) {
                EGG_TICKS.put(player.getUUID(), 0);
                if (player.level() instanceof ServerLevel sl) {
                    player.spawnAtLocation(sl, new ItemStack(Items.EGG));
                    sl.playSound(null, player.blockPosition(), SoundEvents.CHICKEN_EGG, SoundSource.PLAYERS, 1.0f, 1.0f);
                }
            }
        } else {
            EGG_TICKS.remove(player.getUUID());
        }
    }

    public static void handlePredatorAndRivalryHit(ServerPlayer attacker, LivingEntity target, Set<String> socialKinds, long now) {
        Long until = PREDATOR_HIT_COOLDOWNS.get(attacker.getUUID());
        if (until != null && now < until) {
            return;
        }
        String targetPath = BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()).getPath();
        boolean baby = target.isBaby();
        boolean inWater = target.isInWater();
        float bonus = TraitEcologyRules.bonusDamageAgainst(socialKinds, targetPath, baby, inWater);
        if (bonus <= 0.0f) {
            return;
        }
        PREDATOR_HIT_COOLDOWNS.put(attacker.getUUID(), now + 8L);
        if (attacker.level() instanceof ServerLevel sl) {
            target.hurtServer(sl, sl.damageSources().playerAttack(attacker), bonus);
        }
        if (socialKinds.contains("fox_predator") && TraitEcologyRules.isFoxPrey(targetPath, baby, inWater)) {
            attacker.addEffect(new MobEffectInstance(MobEffects.SPEED, 40, 0, true, false, true));
        }
    }

    public static InteractionResult handlePlayerEntityInteract(ServerPlayer actor, ServerPlayer target, InteractionHand hand) {
        ItemStack held = actor.getItemInHand(hand);
        Set<String> targetSocial = TraitRuntimeHandler.activeSocialKindsFor(target);
        if (held.is(Items.BUCKET) && targetSocial.contains("milk_production")) {
            return tryMilkPlayer(actor, target, held);
        }
        if (held.is(Items.SHEARS) && targetSocial.contains("wool_growth")) {
            return tryShearPlayer(actor, target, hand, held);
        }
        return InteractionResult.PASS;
    }

    public static InteractionResult handleSelfItemUse(ServerPlayer player, InteractionHand hand) {
        if (!player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getItemInHand(hand);
        Set<String> social = TraitRuntimeHandler.activeSocialKindsFor(player);
        if (held.is(Items.BUCKET) && social.contains("milk_production")) {
            return tryMilkPlayer(player, player, held);
        }
        if (held.is(Items.SHEARS) && social.contains("wool_growth")) {
            return tryShearPlayer(player, player, hand, held);
        }
        return InteractionResult.PASS;
    }

    private static InteractionResult tryMilkPlayer(ServerPlayer actor, ServerPlayer target, ItemStack held) {
        long now = actor.level().getGameTime();
        long until = MILK_COOLDOWNS.getOrDefault(target.getUUID(), 0L);
        if (now < until) {
            long sec = Math.max(1L, (until - now + 19L) / 20L);
            actor.sendOverlayMessage(Component.literal("Wait " + sec + "s before milking again").withStyle(ChatFormatting.YELLOW));
            return InteractionResult.SUCCESS;
        }
        MILK_COOLDOWNS.put(target.getUUID(), now + TraitEcologyRules.MILK_COOLDOWN_TICKS);
        if (!actor.isCreative()) {
            held.shrink(1);
        }
        ItemStack milk = new ItemStack(Items.MILK_BUCKET);
        if (!actor.getInventory().add(milk) && actor.level() instanceof ServerLevel sl) {
            actor.spawnAtLocation(sl, milk);
        }
        actor.level().playSound(null, target.blockPosition(), SoundEvents.COW_MILK, SoundSource.PLAYERS, 1.0f, 1.0f);
        return InteractionResult.SUCCESS;
    }

    private static InteractionResult tryShearPlayer(ServerPlayer actor, ServerPlayer target, InteractionHand hand, ItemStack held) {
        if (SHEARED_WOOL.contains(target.getUUID())) {
            actor.sendOverlayMessage(Component.literal("Wool is sheared — graze on grass to regrow").withStyle(ChatFormatting.YELLOW));
            return InteractionResult.SUCCESS;
        }
        SHEARED_WOOL.add(target.getUUID());
        int count = 1 + target.getRandom().nextInt(3);
        if (target.level() instanceof ServerLevel sl) {
            target.spawnAtLocation(sl, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("white_wool")), count));
            sl.playSound(null, target.blockPosition(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 1.0f, 1.0f);
        }
        if (!actor.isCreative()) {
            EquipmentSlot slot = hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
            held.hurtAndBreak(1, actor, slot);
        }
        return InteractionResult.SUCCESS;
    }

    public static boolean handleWoolGraze(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel sl)) {
            return false;
        }
        BlockPos feet = player.blockPosition();
        BlockPos below = feet.below();
        BlockState atFeet = sl.getBlockState(feet);
        BlockState under = sl.getBlockState(below);
        boolean grazed = false;
        if (atFeet.is(Blocks.SHORT_GRASS) || atFeet.is(Blocks.TALL_GRASS) || atFeet.is(Blocks.FERN)) {
            sl.destroyBlock(feet, false);
            grazed = true;
        } else if (under.is(Blocks.GRASS_BLOCK)) {
            sl.setBlockAndUpdate(below, Blocks.DIRT.defaultBlockState());
            sl.playSound(null, below, SoundEvents.GRASS_BREAK, SoundSource.BLOCKS, 0.9f, 1.0f);
            grazed = true;
        }
        if (!grazed) {
            player.sendOverlayMessage(Component.literal("Stand on grass to graze").withStyle(ChatFormatting.YELLOW));
            return false;
        }
        boolean regrew = SHEARED_WOOL.remove(player.getUUID());
        player.getFoodData().eat(2, 0.2f);
        if (regrew) {
            player.sendOverlayMessage(Component.literal("Grazed grass — wool coat regrown!").withStyle(ChatFormatting.GREEN));
        }
        return true;
    }
}

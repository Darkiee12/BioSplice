package dev.biosplice.morph;

import dev.biosplice.util.WorldAudio;
import dev.biosplice.config.BioSpliceParticles;
import dev.tocraft.walkers.api.PlayerShape;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.armadillo.Armadillo;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MorphEcologyHandler {
    public enum FroglightDropKind {
        TEMPERATE,
        COLD,
        WARM;

        public static FroglightDropKind fromVariantPath(String variantPath) {
            if (variantPath.isBlank()) {
                return TEMPERATE;
            }
            return switch (variantPath.toLowerCase(java.util.Locale.ROOT)) {
                case "cold" -> COLD;
                case "warm" -> WARM;
                default -> TEMPERATE;
            };
        }

        public Item item() {
            return switch (this) {
                case TEMPERATE -> Items.OCHRE_FROGLIGHT;
                case COLD -> Items.VERDANT_FROGLIGHT;
                case WARM -> Items.PEARLESCENT_FROGLIGHT;
            };
        }
    }

    private static final int SHORT_DEHYDRATION_GRACE_TICKS = 300;
    private static final int LONG_DEHYDRATION_GRACE_TICKS = 2400;
    private static final long FROGLIGHT_DROP_COOLDOWN_TICKS = 200L;
    private static final Map<UUID, Integer> DRY_TICKS = new HashMap<>();
    private static final Map<UUID, Long> FROGLIGHT_COOLDOWNS = new HashMap<>();

    private MorphEcologyHandler() {}

    public static boolean shouldCrumbleInDaylight(boolean brightOutside, boolean canSeeSky, boolean creative) {
        return brightOutside && canSeeSky && !creative;
    }

    public static boolean isSmallFrogPrey(String mobPath, boolean isBaby) {
        return isBaby && ("magma_cube".equals(mobPath) || "slime".equals(mobPath));
    }

    public static boolean dropsFroglightOnFrogAttack(String mobPath, boolean isBaby) {
        return isBaby && "magma_cube".equals(mobPath);
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(MorphEcologyHandler::tickAll);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            DRY_TICKS.clear();
            FROGLIGHT_COOLDOWNS.clear();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            DRY_TICKS.remove(handler.player.getUUID());
            FROGLIGHT_COOLDOWNS.remove(handler.player.getUUID());
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (entity instanceof ServerPlayer victim && victim.isAlive() && victim.level() instanceof ServerLevel sl) {
                if (MorphManager.activeMorph(victim.getUUID()) instanceof MorphManager.ActiveMorph.Morphed morphed) {
                    MorphSpeciesTraits.SpeciesProfile profile = MorphSpeciesTraits.forSpecies(morphed.mobPath());
                    if (profile.hasWeakness(MorphSpeciesTraits.Weakness.SNOWBALL_VULNERABLE)
                            && source.getDirectEntity() instanceof Snowball) {
                        victim.hurtServer(sl, sl.damageSources().freeze(), 3.0f);
                    }
                    if (source.getEntity() instanceof Frog frog
                            && dropsFroglightOnFrogAttack(morphed.mobPath(), morphed.baby())) {
                        long now = sl.getGameTime();
                        long until = FROGLIGHT_COOLDOWNS.getOrDefault(victim.getUUID(), 0L);
                        if (now >= until) {
                            FROGLIGHT_COOLDOWNS.put(victim.getUUID(), now + FROGLIGHT_DROP_COOLDOWN_TICKS);
                            String variantPath = frog.getVariant().unwrapKey()
                                    .map(k -> k.identifier().getPath())
                                    .orElse("temperate");
                            ItemStack drop = new ItemStack(FroglightDropKind.fromVariantPath(variantPath).item());
                            victim.spawnAtLocation(sl, drop);
                            frog.playEatingSound();
                        }
                    }
                    if (source.getEntity() instanceof LivingEntity attacker && attacker != victim) {
                        alertNeutralMobPack(sl, victim, attacker);
                    }
                }
            }
            if (entity instanceof LivingEntity target && target.isAlive()
                    && source.getEntity() instanceof ServerPlayer attacker
                    && attacker.isAlive()
                    && attacker.level() instanceof ServerLevel sl
                    && target != attacker) {
                alertNeutralMobPack(sl, attacker, target);
            }
        });
    }

    private static void tickAll(MinecraftServer server) {
        long gameTime = server.overworld().getGameTime();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!player.isAlive() || player.isSpectator()) {
                DRY_TICKS.remove(player.getUUID());
                continue;
            }
            if (!(MorphManager.activeMorph(player.getUUID()) instanceof MorphManager.ActiveMorph.Morphed morphed)) {
                DRY_TICKS.remove(player.getUUID());
                continue;
            }
            String mobPath = morphed.mobPath();
            MorphSpeciesTraits.SpeciesProfile profile = MorphSpeciesTraits.forSpecies(mobPath);
            ServerLevel level = (ServerLevel) player.level();
            tickVanillaAiInfluences(level, player, mobPath);
            if (profile == MorphSpeciesTraits.SpeciesProfile.EMPTY) {
                DRY_TICKS.remove(player.getUUID());
                continue;
            }
            tickContinuousTraits(level, player, profile);
            if (gameTime % 5 == 0) {
                tickPeriodicTraits(level, player, profile, gameTime);
                tickMobEcology(level, player, profile);
                tickFrogPredation(level, player, mobPath);
            }
        }
    }

    private static void tickContinuousTraits(ServerLevel level, ServerPlayer player, MorphSpeciesTraits.SpeciesProfile profile) {
        if (profile.hasTalent(MorphSpeciesTraits.Talent.NO_FALL_DAMAGE)) {
            player.fallDistance = 0.0f;
        }
        if (profile.hasTalent(MorphSpeciesTraits.Talent.FREEZE_IMMUNE)) {
            player.setTicksFrozen(0);
        }
        if (profile.hasTalent(MorphSpeciesTraits.Talent.WALL_CLIMB) && player.horizontalCollision && !player.isShiftKeyDown()) {
            Vec3 vel = player.getDeltaMovement();
            if (vel.y < 0.22) {
                player.setDeltaMovement(vel.x, 0.22, vel.z);
                player.fallDistance = 0.0f;
                player.needsSync = true;
            }
        }
        if (profile.hasWeakness(MorphSpeciesTraits.Weakness.HEAVY_SINK) && player.isInWater() && !player.isCreative()) {
            Vec3 vel = player.getDeltaMovement();
            if (vel.y > -0.18) {
                player.setDeltaMovement(vel.x, vel.y - 0.035, vel.z);
                player.needsSync = true;
            }
        }
        if (profile.hasTalent(MorphSpeciesTraits.Talent.SNOW_TRAIL) && player.onGround()) {
            BlockPos feet = player.blockPosition();
            if (level.getBiome(feet).value().getBaseTemperature() < 0.8f
                    && level.getBlockState(feet).isAir()
                    && Blocks.SNOW.defaultBlockState().canSurvive(level, feet)) {
                level.setBlockAndUpdate(feet, Blocks.SNOW.defaultBlockState());
            }
        }
    }

    private static void tickVanillaAiInfluences(ServerLevel level, ServerPlayer player, String mobPath) {
        if (player.isCreative() || player.isSpectator() || player.isPassenger() || MorphManager.isSubjectActive(player.getUUID())) {
            return;
        }
        VanillaShapeBehaviorExtractor.ShapePresence shape = PlayerShape.getCurrentShape(player) instanceof LivingEntity entity
                ? new VanillaShapeBehaviorExtractor.ShapePresence.Active(entity)
                : VanillaShapeBehaviorExtractor.ShapePresence.None.INSTANCE;
        Vec3 cur = player.getDeltaMovement();
        Vec3 next = cur;

        List<PhobiaRule.ThreatPoint> threats = VanillaShapeBehaviorExtractor.collectAvoidThreats(level, player, shape, mobPath);
        if (!threats.isEmpty()) {
            next = PhobiaRule.computeMagneticRepulsionWithDistances(next, player.position(), threats, PhobiaRule.DEFAULT_MAX_PUSH_SPEED);
        }

        List<Vec3> lures = VanillaShapeBehaviorExtractor.collectTemptLures(level, player, shape);
        if (!lures.isEmpty()) {
            next = TemptRule.computeMagneticTemptation(next, player.position(), lures, TemptRule.DEFAULT);
        }

        if (next != cur) {
            player.setDeltaMovement(next);
            player.needsSync = true;
        }
    }

    private static void alertNeutralMobPack(ServerLevel level, ServerPlayer morphedPlayer, LivingEntity target) {
        LivingEntity shape = PlayerShape.getCurrentShape(morphedPlayer);
        if (!(shape instanceof NeutralMob)) {
            return;
        }
        AABB scan = morphedPlayer.getBoundingBox().inflate(16.0);
        for (Mob ally : level.getEntitiesOfClass(Mob.class, scan, Mob::isAlive)) {
            if (ally.getType() != shape.getType() || ally == target || !(ally instanceof NeutralMob neutral)) {
                continue;
            }
            if (ally instanceof TamableAnimal tamable
                    && tamable.isTame()
                    && !(tamable.getOwnerReference() instanceof EntityReference<?> ownerRef
                    && morphedPlayer.getUUID().equals(ownerRef.getUUID()))) {
                continue;
            }
            neutral.setPersistentAngerTarget(EntityReference.of(target));
            neutral.startPersistentAngerTimer();
            neutral.setTarget(target);
        }
    }

    private static void tickPeriodicTraits(
            ServerLevel level,
            ServerPlayer player,
            MorphSpeciesTraits.SpeciesProfile profile,
            long gameTime
    ) {
        if (profile.hasTalent(MorphSpeciesTraits.Talent.SHELL_CURL) && player.isShiftKeyDown()) {
            player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 15, 2, false, false, false));
            player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 15, 2, false, false, false));
            if (gameTime % 10 == 0) {
                BioSpliceParticles.send(level, ParticleTypes.CRIT, player.getX(), player.getY() + 0.35, player.getZ(), 2, 0.2, 0.1, 0.2, 0.01);
            }
        }
        if (profile.hasTalent(MorphSpeciesTraits.Talent.AGILITY)) {
            player.addEffect(new MobEffectInstance(MobEffects.SPEED, 25, 0, false, false, false));
        }
        if (profile.hasTalent(MorphSpeciesTraits.Talent.HIGH_JUMP)) {
            player.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 25, 1, false, false, false));
        }
        if (profile.hasTalent(MorphSpeciesTraits.Talent.FIRE_IMMUNE)) {
            player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 30, 0, false, false, false));
        }
        if (profile.hasTalent(MorphSpeciesTraits.Talent.SLOW_FALL) && !player.onGround() && player.getDeltaMovement().y < -0.08) {
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 15, 0, false, false, false));
        }
        if (profile.hasTalent(MorphSpeciesTraits.Talent.WATER_BREATHING)) {
            player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 30, 0, false, false, false));
        }
        if (profile.hasTalent(MorphSpeciesTraits.Talent.SWIM_GRACE) && player.isInWater()) {
            player.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, 25, 0, false, false, false));
        }
        if (profile.hasTalent(MorphSpeciesTraits.Talent.HEAVY_ARMOR)) {
            player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 25, 0, false, false, false));
        }
        if (profile.hasTalent(MorphSpeciesTraits.Talent.PASSIVE_REGEN)
                && gameTime % 10 == 0
                && player.getHealth() < player.getMaxHealth()) {
            player.heal(1.0f);
            BioSpliceParticles.send(level, ParticleTypes.GLOW, player.getX(), player.getY() + player.getBbHeight() * 0.6, player.getZ(), 2, 0.25, 0.25, 0.25, 0.01);
        }
        if (profile.hasTalent(MorphSpeciesTraits.Talent.CAVE_NIGHT_VISION)) {
            int light = level.getMaxLocalRawBrightness(player.blockPosition());
            if (light <= 7) {
                player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 220, 0, false, false, false));
            }
        }
        if (profile.hasTalent(MorphSpeciesTraits.Talent.COBWEB_IMMUNE)) {
            BlockState atFeet = level.getBlockState(player.blockPosition());
            if (atFeet.is(Blocks.COBWEB)) {
                player.makeStuckInBlock(atFeet, Vec3.ZERO);
            }
        }

        if (player.isCreative()) {
            DRY_TICKS.remove(player.getUUID());
            return;
        }

        if (profile.hasWeakness(MorphSpeciesTraits.Weakness.WATER_SENSITIVE)
                && player.isInWaterOrRain()
                && gameTime % 20 == 0) {
            player.hurtServer(level, level.damageSources().drown(), 1.5f);
            BioSpliceParticles.send(level, ParticleTypes.SMOKE, player.getX(), player.getY() + 0.8, player.getZ(), 6, 0.25, 0.4, 0.25, 0.02);
        }

        if (profile.hasWeakness(MorphSpeciesTraits.Weakness.HEAT_MELT)) {
            float temp = level.getBiome(player.blockPosition()).value().getBaseTemperature();
            if ((temp >= 1.0f || player.isInWaterOrRain()) && gameTime % 20 == 0) {
                player.hurtServer(level, level.damageSources().onFire(), 1.0f);
                BioSpliceParticles.send(level, ParticleTypes.FALLING_WATER, player.getX(), player.getY() + 0.9, player.getZ(), 5, 0.25, 0.3, 0.25, 0.02);
            }
        }

        if (profile.hasWeakness(MorphSpeciesTraits.Weakness.HEAT_FATIGUE)) {
            float temp = level.getBiome(player.blockPosition()).value().getBaseTemperature();
            if (temp >= 1.0f) {
                player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 30, 0, false, false, false));
            }
        }

        if (profile.hasWeakness(MorphSpeciesTraits.Weakness.SUNBURN)) {
            BlockPos head = BlockPos.containing(player.getX(), player.getEyeY(), player.getZ());
            boolean sunlit = level.isBrightOutside()
                    && !level.isRaining()
                    && level.canSeeSky(head)
                    && !player.isInWaterOrRain()
                    && player.getItemBySlot(EquipmentSlot.HEAD).isEmpty();
            if (sunlit && gameTime % 20 == 0) {
                player.igniteForSeconds(3.0f);
            }
        }

        if (profile.hasWeakness(MorphSpeciesTraits.Weakness.DAYLIGHT_CRUMBLE)) {
            BlockPos head = BlockPos.containing(player.getX(), player.getEyeY(), player.getZ());
            if (shouldCrumbleInDaylight(level.isBrightOutside(), level.canSeeSky(head), player.isCreative())
                    && gameTime % 20 == 0) {
                player.hurtServer(level, level.damageSources().dryOut(), 2.0f);
                BioSpliceParticles.send(level, ParticleTypes.WHITE_ASH, player.getX(), player.getY() + 0.9, player.getZ(), 8, 0.3, 0.5, 0.3, 0.02);
                WorldAudio.play(level, player.blockPosition(), SoundEvents.CREAKING_SWAY, SoundSource.PLAYERS, 0.85f, 1.0f);
            }
        }

        boolean shortDry = profile.hasWeakness(MorphSpeciesTraits.Weakness.LAND_DEHYDRATION_SHORT);
        boolean longDry = profile.hasWeakness(MorphSpeciesTraits.Weakness.LAND_DEHYDRATION_LONG);
        if (shortDry || longDry) {
            if (player.isInWaterOrRain()) {
                DRY_TICKS.remove(player.getUUID());
            } else {
                int dry = DRY_TICKS.getOrDefault(player.getUUID(), 0) + 5;
                DRY_TICKS.put(player.getUUID(), dry);
                int grace = shortDry ? SHORT_DEHYDRATION_GRACE_TICKS : LONG_DEHYDRATION_GRACE_TICKS;
                if (dry > grace && gameTime % 20 == 0) {
                    player.hurtServer(level, level.damageSources().dryOut(), 1.0f);
                    BioSpliceParticles.send(level, ParticleTypes.BUBBLE_POP, player.getX(), player.getY() + 0.5, player.getZ(), 4, 0.25, 0.25, 0.25, 0.02);
                }
            }
        } else {
            DRY_TICKS.remove(player.getUUID());
        }

        if (profile.hasWeakness(MorphSpeciesTraits.Weakness.ARMADILLO_FEAR)) {
            AABB near = player.getBoundingBox().inflate(7.0);
            boolean nearArmadillo = !level.getEntitiesOfClass(Armadillo.class, near, Armadillo::isAlive).isEmpty();
            if (!nearArmadillo) {
                for (ServerPlayer other : level.getEntitiesOfClass(ServerPlayer.class, near, p -> p != player && p.isAlive())) {
                    if (MorphManager.activeMorph(other.getUUID()).isSpecies("armadillo")) {
                        nearArmadillo = true;
                        break;
                    }
                }
            }
            if (nearArmadillo) {
                player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 30, 0, false, false, false));
                player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 0, false, false, false));
            }
        }
    }

    private static void tickMobEcology(ServerLevel level, ServerPlayer player, MorphSpeciesTraits.SpeciesProfile profile) {
        if (profile.repels().isEmpty() && profile.ignoredBy().isEmpty() && profile.huntedBy().isEmpty()) {
            return;
        }
        AABB scan = player.getBoundingBox().inflate(12.0);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, scan, Mob::isAlive)) {
            if (mob.isNoAi()) {
                continue;
            }
            String mobPath = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
            if (profile.repelsSpecies(mobPath)) {
                if (mob.getTarget() == player) {
                    mob.setTarget(null);
                }
                Vec3 away = mob.position().subtract(player.position());
                double distSqr = away.lengthSqr();
                if (distSqr < 100.0) {
                    Vec3 dir = distSqr > 0.01 ? away.normalize() : new Vec3(1.0, 0.0, 0.0);
                    double fx = mob.getX() + dir.x * 7.5;
                    double fz = mob.getZ() + dir.z * 7.5;
                    mob.getNavigation().moveTo(fx, mob.getY(), fz, 1.35);
                    if (mob.isNoGravity() || "phantom".equals(mobPath)) {
                        mob.setDeltaMovement(dir.x * 0.35, Math.max(0.08, dir.y * 0.25), dir.z * 0.35);
                    }
                }
                continue;
            }
            if (profile.isIgnoredBy(mobPath) && mob.getTarget() == player && mob.getLastHurtByMob() != player) {
                mob.setTarget(null);
                continue;
            }
            if (profile.isHuntedBy(mobPath) && !player.isCreative() && !(mob.getTarget() instanceof LivingEntity)) {
                if (mob instanceof TamableAnimal tamable && tamable.isTame()) {
                    continue;
                }
                mob.setTarget(player);
            }
        }
    }

    private static void tickFrogPredation(ServerLevel level, ServerPlayer player, String mobPath) {
        if (player.isCreative() || !isSmallFrogPrey(mobPath, MorphManager.isActiveMorphBaby(player.getUUID()))) {
            return;
        }
        AABB scan = player.getBoundingBox().inflate(10.0);
        for (Frog frog : level.getEntitiesOfClass(Frog.class, scan, Frog::isAlive)) {
            if (!frog.isNoAi() && !(frog.getTarget() instanceof LivingEntity)) {
                frog.setTarget(player);
            }
        }
    }
}

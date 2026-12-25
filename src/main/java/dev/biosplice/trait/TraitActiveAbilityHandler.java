package dev.biosplice.trait;

import dev.biosplice.domain.trait.PlayerTraitProfile;
import dev.biosplice.domain.trait.RadialWheelMath;
import dev.biosplice.domain.trait.TraitBehavior;
import dev.biosplice.domain.trait.TraitDefinition;
import dev.biosplice.domain.trait.TraitRegistry;
import dev.biosplice.morph.MorphManager;
import dev.biosplice.network.TraitAbilityCooldownS2CPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball;
import net.minecraft.world.entity.projectile.hurtingprojectile.WitherSkull;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class TraitActiveAbilityHandler {
    private record CooldownKey(UUID playerId, String kind) {}

    private static final Map<CooldownKey, Long> COOLDOWNS = new HashMap<>();

    private TraitActiveAbilityHandler() {}

    public static void clearAll() {
        COOLDOWNS.clear();
    }

    public static void clearPlayer(UUID playerId) {
        COOLDOWNS.keySet().removeIf(k -> k.playerId().equals(playerId));
    }

    public static boolean triggerPrimaryActive(ServerPlayer player) {
        PlayerTraitProfile profile = TraitAttachments.get(player);
        boolean morphed = MorphManager.activeMorphDna(player.getUUID()).isPresent();
        Set<Identifier> active = profile.activeTraitsDuringMorph(morphed);
        TraitRegistry registry = TraitRegistry.instance();
        for (Identifier traitId : active) {
            Optional<TraitDefinition> defOpt = registry.getTrait(traitId);
            if (defOpt.isEmpty()) continue;
            for (TraitBehavior behavior : defOpt.get().behaviors()) {
                if (behavior instanceof TraitBehavior.ActiveAbilityBehavior act
                        && RadialWheelMath.isCastableActiveKind(act.kind())) {
                    if (execute(player, act.kind(), act.cooldownTicks())) {
                        ServerPlayNetworking.send(player, new TraitAbilityCooldownS2CPayload(traitId, Math.max(10, act.cooldownTicks())));
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static boolean triggerTraitActive(ServerPlayer player, Identifier traitId) {
        PlayerTraitProfile profile = TraitAttachments.get(player);
        boolean morphed = MorphManager.activeMorphDna(player.getUUID()).isPresent();
        Set<Identifier> active = profile.activeTraitsDuringMorph(morphed);
        if (!active.contains(traitId)) {
            return false;
        }
        Optional<TraitDefinition> defOpt = TraitRegistry.instance().getTrait(traitId);
        if (defOpt.isEmpty()) {
            return false;
        }
        for (TraitBehavior behavior : defOpt.get().behaviors()) {
            if (behavior instanceof TraitBehavior.ActiveAbilityBehavior act
                    && RadialWheelMath.isCastableActiveKind(act.kind())) {
                if (execute(player, act.kind(), act.cooldownTicks())) {
                    ServerPlayNetworking.send(player, new TraitAbilityCooldownS2CPayload(traitId, Math.max(10, act.cooldownTicks())));
                    return true;
                }
                return false;
            }
        }
        return false;
    }

    public static boolean execute(ServerPlayer player, String kind, int cooldownTicks) {
        if ("evoker_wololo".equals(kind)) {
            return false;
        }
        long now = player.level().getGameTime();
        CooldownKey key = new CooldownKey(player.getUUID(), kind);
        long readyAt = COOLDOWNS.getOrDefault(key, 0L);
        if (now < readyAt && now >= readyAt - Math.max(20, cooldownTicks)) {
            return false;
        }
        ServerLevel level = (ServerLevel) player.level();
        boolean triggered = switch (kind) {
            case "llama_spit" -> triggerLlamaSpit(player, level);
            case "creeper_detonate" -> triggerCreeperDetonate(player, level);
            case "evoker_vex_summon" -> triggerVexSummon(player, level);
            case "short_blink" -> triggerShortBlink(player, level);
            case "wind_burst_leap" -> triggerWindBurst(player, level);
            case "levitation_shot" -> triggerLevitationShot(player, level);
            case "fireball_spit" -> triggerFireballSpit(player, level);
            case "sonic_boom" -> triggerSonicBoom(player, level);
            case "ram_charge" -> triggerRamCharge(player, level);
            case "ink_cloud" -> triggerInkCloud(player, level);
            case "mining_fatigue_pulse" -> triggerMiningFatiguePulse(player, level);
            case "pack_inventory" -> PackInventoryHandler.openPack(player);
            case "copper_inventory_sort" -> PackInventoryHandler.sortMainAndPackInventory(player);
            case "wool_graze" -> TraitEcologyRuntime.handleWoolGraze(player);
            case "underwater_dash" -> triggerUnderwaterDash(player, level);
            case "camel_dash" -> triggerCamelDash(player, level);
            case "ice_ball_throw" -> triggerIceBallThrow(player, level);
            case "guardian_laser_beam" -> triggerGuardianLaserBeam(player, level);
            case "evoker_fang_wave" -> triggerEvokerFangWave(player, level);
            case "witch_splash_alchemy" -> triggerWitchSplashAlchemy(player, level);
            case "witch_self_brew" -> triggerWitchSelfBrew(player, level);
            case "ravager_roar" -> triggerRavagerRoar(player, level);
            case "wooden_door_breach" -> triggerWoodenDoorBreach(player, level);
            case "closed_shell_guard" -> triggerClosedShellGuard(player, level);
            case "vex_phase_dash" -> triggerVexPhaseDash(player, level);
            case "darkness_pulse_aura" -> triggerDarknessPulseAura(player, level);
            case "sniff_stealth_tracking" -> triggerSniffStealthTracking(player, level);
            case "dragon_breath_cloud" -> triggerDragonBreathCloud(player, level);
            case "wing_knockback_gust" -> triggerWingKnockbackGust(player, level);
            case "wither_skull_barrage" -> triggerWitherSkullBarrage(player, level);
            case "fireball_burst_volley" -> triggerFireballBurstVolley(player, level);
            case "ghast_fireball_blast" -> triggerGhastFireballBlast(player, level);
            case "phantom_swoop" -> triggerPhantomSwoop(player, level);
            case "illusioner_mirror_blink" -> triggerIllusionerMirrorBlink(player, level);
            case "trident_riptide_surge" -> triggerTridentRiptideSurge(player, level);
            case "frog_tongue_pull" -> triggerFrogTonguePull(player, level);
            case "armadillo_shell_roll" -> triggerArmadilloShellRoll(player, level);
            case "pufferfish_inflate" -> triggerPufferfishInflate(player, level);
            case "sniffer_seed_forage" -> triggerSnifferSeedForage(player, level);
            case "panda_sneeze" -> triggerPandaSneeze(player, level);
            case "dolphin_treasure_sense" -> triggerDolphinTreasureSense(player, level);
            default -> false;
        };
        if (triggered) {
            COOLDOWNS.put(key, now + Math.max(10, cooldownTicks));
        }
        return triggered;
    }

    private static boolean triggerLlamaSpit(ServerPlayer player, ServerLevel level) {
        Vec3 look = player.getLookAngle().normalize();
        Vec3 eye = player.getEyePosition();
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(eye.add(look.scale(4.5)), 9.0, 4.0, 9.0))) {
            if (target.equals(player) || !target.isAlive()) continue;
            Vec3 toTarget = target.getEyePosition().subtract(eye);
            if (toTarget.lengthSqr() <= 64.0 && toTarget.normalize().dot(look) > 0.85) {
                target.hurtServer(level, level.damageSources().playerAttack(player), 2.0f);
                target.push(look.x * 0.6, 0.25, look.z * 0.6);
                break;
            }
        }
        level.sendParticles(ParticleTypes.SPIT, eye.x + look.x, eye.y + look.y, eye.z + look.z, 8, 0.15, 0.15, 0.15, 0.2);
        level.playSound(null, player.blockPosition(), SoundEvents.LLAMA_SPIT, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerCreeperDetonate(ServerPlayer player, ServerLevel level) {
        boolean charged = TraitRuntimeHandler.consumeChargedOverdrive(player.getUUID(), level.getGameTime());
        float power = charged ? 5.0f : 2.5f;
        level.explode(player, player.getX(), player.getY() + 0.5, player.getZ(), power, false, Level.ExplosionInteraction.NONE);
        if (charged && !player.getActiveEffects().isEmpty()) {
            AreaEffectCloud cloud = new AreaEffectCloud(level, player.getX(), player.getY() + 0.2, player.getZ());
            cloud.setOwner(player);
            cloud.setRadius(3.0f);
            cloud.setDuration(120);
            for (MobEffectInstance inst : player.getActiveEffects()) {
                if (!inst.isInfiniteDuration()) {
                    cloud.addEffect(new MobEffectInstance(inst.getEffect(), Math.min(200, inst.getDuration()), inst.getAmplifier()));
                }
            }
            level.addFreshEntity(cloud);
        }
        return true;
    }

    private static boolean triggerVexSummon(ServerPlayer player, ServerLevel level) {
        String summonTag = "biosplice_summon:" + player.getUUID();
        LivingEntity preferredTarget = findLookTarget(player, level, 24.0, summonTag);
        if (preferredTarget == null || !preferredTarget.isAlive() || preferredTarget == player || preferredTarget.entityTags().contains(summonTag)) {
            preferredTarget = player.getLastHurtMob();
        }
        if (preferredTarget == null || !preferredTarget.isAlive() || preferredTarget == player || preferredTarget.entityTags().contains(summonTag)) {
            preferredTarget = player.getLastHurtByMob();
        }
        if (preferredTarget == null || !preferredTarget.isAlive() || preferredTarget == player || preferredTarget.entityTags().contains(summonTag)) {
            preferredTarget = level.getEntitiesOfClass(
                    LivingEntity.class,
                    AABB.ofSize(player.position(), 16.0, 8.0, 16.0),
                    e -> e != player && e.isAlive() && !e.entityTags().contains(summonTag) && e instanceof net.minecraft.world.entity.monster.Enemy
            ).stream().min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(player))).orElse(null);
        }
        if (preferredTarget != null) {
            TraitEcologyRuntime.commandSummonedVexes(player, preferredTarget);
        }
        for (int i = 0; i < 2; i++) {
            var vexType = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace("vex"));
            if (vexType != null && vexType.create(level, EntitySpawnReason.MOB_SUMMONED) instanceof Vex vex) {
                vex.setPos(player.getX() + (i == 0 ? 1.0 : -1.0), player.getY() + 1.2, player.getZ());
                vex.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
                vex.setDropChance(EquipmentSlot.MAINHAND, 0.0f);
                vex.setBoundOrigin(preferredTarget != null ? preferredTarget.blockPosition() : player.blockPosition());
                vex.setLimitedLife(400);
                vex.addTag(summonTag);
                if (preferredTarget != null) {
                    vex.setTarget(preferredTarget);
                }
                level.addFreshEntity(vex);
            }
        }
        level.playSound(null, player.blockPosition(), SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static @org.jspecify.annotations.Nullable LivingEntity findLookTarget(ServerPlayer player, ServerLevel level, double range, String ignoreTag) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        double rangeSqr = range * range;
        LivingEntity best = null;
        double bestDot = 0.85;
        for (LivingEntity candidate : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(eye.add(look.scale(range * 0.5)), range, range * 0.6, range))) {
            if (candidate == player || !candidate.isAlive() || candidate.entityTags().contains(ignoreTag) || !player.hasLineOfSight(candidate)) {
                continue;
            }
            Vec3 to = candidate.getEyePosition().subtract(eye);
            double distSqr = to.lengthSqr();
            if (distSqr < 0.25 || distSqr > rangeSqr) {
                continue;
            }
            double dot = to.normalize().dot(look);
            if (dot > bestDot) {
                bestDot = dot;
                best = candidate;
            }
        }
        return best;
    }

    private static boolean triggerShortBlink(ServerPlayer player, ServerLevel level) {
        Vec3 start = player.getEyePosition();
        Vec3 end = start.add(player.getLookAngle().normalize().scale(8.0));
        HitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 dest = hit.getLocation().subtract(player.getLookAngle().normalize().scale(0.6));
        player.teleportTo(dest.x, dest.y, dest.z);
        level.sendParticles(ParticleTypes.PORTAL, dest.x, dest.y + 0.8, dest.z, 18, 0.3, 0.5, 0.3, 0.1);
        level.playSound(null, player.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerWindBurst(ServerPlayer player, ServerLevel level) {
        Vec3 vel = player.getDeltaMovement();
        player.setDeltaMovement(vel.x, 1.05, vel.z);
        player.needsSync = true;
        level.sendParticles(ParticleTypes.GUST, player.getX(), player.getY() + 0.2, player.getZ(), 6, 0.4, 0.1, 0.4, 0.1);
        level.playSound(null, player.blockPosition(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerLevitationShot(ServerPlayer player, ServerLevel level) {
        Vec3 look = player.getLookAngle().normalize();
        Vec3 eye = player.getEyePosition();
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(eye.add(look.scale(8.0)), 16.0, 6.0, 16.0))) {
            if (target.equals(player) || !target.isAlive()) continue;
            Vec3 to = target.getEyePosition().subtract(eye);
            if (to.lengthSqr() <= 256.0 && to.normalize().dot(look) > 0.88) {
                target.addEffect(new MobEffectInstance(MobEffects.LEVITATION, 100, 0));
                level.sendParticles(ParticleTypes.END_ROD, target.getX(), target.getY() + 1.0, target.getZ(), 10, 0.3, 0.3, 0.3, 0.05);
                level.playSound(null, player.blockPosition(), SoundEvents.SHULKER_SHOOT, SoundSource.PLAYERS, 1.0f, 1.0f);
                return true;
            }
        }
        return false;
    }

    private static boolean triggerFireballSpit(ServerPlayer player, ServerLevel level) {
        Vec3 look = player.getLookAngle().normalize();
        Vec3 spawn = player.getEyePosition().add(look.scale(0.8));
        SmallFireball fireball = new SmallFireball(level, player, look);
        fireball.setPos(spawn.x, spawn.y, spawn.z);
        level.addFreshEntity(fireball);
        level.playSound(null, player.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerSonicBoom(ServerPlayer player, ServerLevel level) {
        Vec3 look = player.getLookAngle().normalize();
        Vec3 eye = player.getEyePosition();
        for (int i = 1; i <= 12; i++) {
            Vec3 pt = eye.add(look.scale(i));
            level.sendParticles(ParticleTypes.SONIC_BOOM, pt.x, pt.y, pt.z, 1, 0.0, 0.0, 0.0, 0.0);
        }
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(eye.add(look.scale(6.0)), 14.0, 6.0, 14.0))) {
            if (target.equals(player) || !target.isAlive()) continue;
            Vec3 to = target.getEyePosition().subtract(eye);
            if (to.lengthSqr() <= 144.0 && to.normalize().dot(look) > 0.85) {
                target.hurtServer(level, level.damageSources().sonicBoom(player), 8.0f);
                target.push(look.x * 1.4, 0.45, look.z * 1.4);
            }
        }
        level.playSound(null, player.blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerRamCharge(ServerPlayer player, ServerLevel level) {
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0, look.z);
        if (flat.lengthSqr() > 1e-4) {
            flat = flat.normalize();
            player.setDeltaMovement(flat.x * 1.35, Math.max(0.2, player.getDeltaMovement().y), flat.z * 1.35);
            player.needsSync = true;
            TraitEcologyRuntime.markRamCharge(player.getUUID(), level.getGameTime() + 20L);
            for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(player.position().add(flat.scale(1.5)), 3.2, 2.5, 3.2))) {
                if (target.equals(player) || !target.isAlive()) continue;
                target.hurtServer(level, level.damageSources().playerAttack(player), 5.0f);
                target.push(flat.x * 1.6, 0.45, flat.z * 1.6);
            }
            level.playSound(null, player.blockPosition(), SoundEvents.GOAT_RAM_IMPACT, SoundSource.PLAYERS, 1.0f, 1.0f);
            return true;
        }
        return false;
    }

    private static boolean triggerInkCloud(ServerPlayer player, ServerLevel level) {
        level.sendParticles(ParticleTypes.SQUID_INK, player.getX(), player.getY() + 1.0, player.getZ(), 32, 1.2, 0.8, 1.2, 0.08);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(player.position(), 8.0, 5.0, 8.0))) {
            if (target.equals(player) || !target.isAlive()) continue;
            target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 100, 0));
        }
        level.playSound(null, player.blockPosition(), SoundEvents.SQUID_SQUIRT, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerMiningFatiguePulse(ServerPlayer player, ServerLevel level) {
        int amp = 1 + TraitAttachments.get(player).levelOrOne(dev.biosplice.domain.trait.BuiltInTraits.MINING_FATIGUE_PULSE).amplifier();
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(player.position(), 12.0, 8.0, 12.0))) {
            if (target.equals(player) || !target.isAlive()) continue;
            target.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, 200, amp));
        }
        level.playSound(null, player.blockPosition(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.PLAYERS, 0.9f, 1.0f);
        return true;
    }

    private static boolean triggerUnderwaterDash(ServerPlayer player, ServerLevel level) {
        if (!player.isInWaterOrRain()) {
            return false;
        }
        Vec3 look = player.getLookAngle().normalize();
        player.setDeltaMovement(look.scale(1.55));
        player.needsSync = true;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(player.position().add(look.scale(2.0)), 3.6, 2.8, 3.6))) {
            if (target.equals(player) || !target.isAlive()) continue;
            target.hurtServer(level, level.damageSources().playerAttack(player), 4.0f);
            target.push(look.x * 1.1, 0.25, look.z * 1.1);
        }
        level.sendParticles(ParticleTypes.BUBBLE, player.getX(), player.getY() + 0.8, player.getZ(), 18, 0.4, 0.4, 0.4, 0.12);
        level.playSound(null, player.blockPosition(), SoundEvents.DOLPHIN_SWIM, SoundSource.PLAYERS, 1.0f, 1.1f);
        return true;
    }

    private static boolean triggerCamelDash(ServerPlayer player, ServerLevel level) {
        if (!player.onGround()) {
            return false;
        }
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0, look.z);
        if (flat.lengthSqr() <= 1e-4) {
            return false;
        }
        flat = flat.normalize();
        player.setDeltaMovement(flat.x * 1.55, 0.36, flat.z * 1.55);
        player.needsSync = true;
        level.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.1, player.getZ(), 10, 0.3, 0.1, 0.3, 0.05);
        level.playSound(null, player.blockPosition(), SoundEvents.CAMEL_DASH, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerIceBallThrow(ServerPlayer player, ServerLevel level) {
        Snowball ball = new Snowball(level, player, new ItemStack(Items.SNOWBALL));
        ball.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0f, 1.6f, 0.4f);
        ball.addTag("biosplice_ice_ball");
        level.addFreshEntity(ball);
        level.sendParticles(ParticleTypes.SNOWFLAKE, player.getX(), player.getEyeY() - 0.1, player.getZ(), 6, 0.15, 0.15, 0.15, 0.05);
        level.playSound(null, player.blockPosition(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 1.0f, 0.85f);
        return true;
    }

    private static boolean triggerGuardianLaserBeam(ServerPlayer player, ServerLevel level) {
        LivingEntity target = findLookTarget(player, level, 14.0, "");
        if (target == null) {
            return false;
        }
        Vec3 start = player.getEyePosition();
        Vec3 end = target.getEyePosition();
        Vec3 delta = end.subtract(start);
        int steps = Math.max(4, (int) Math.ceil(delta.length() * 2.0));
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            Vec3 pt = start.add(delta.scale(t));
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, pt.x, pt.y, pt.z, 1, 0.03, 0.03, 0.03, 0.0);
        }
        int lvl = TraitAttachments.get(player).levelOrOne(dev.biosplice.domain.trait.BuiltInTraits.GUARDIAN_LASER_BEAM).value();
        target.hurtServer(level, level.damageSources().indirectMagic(player, player), 5.0f + lvl * 1.5f);
        level.playSound(null, player.blockPosition(), SoundEvents.GUARDIAN_ATTACK, SoundSource.PLAYERS, 1.0f, 1.1f);
        return true;
    }

    private static boolean triggerEvokerFangWave(ServerPlayer player, ServerLevel level) {
        if (player.isShiftKeyDown()) {
            for (int i = 0; i < 6; i++) {
                double angle = (Math.PI * 2.0 * i) / 6.0;
                double fx = player.getX() + Math.cos(angle) * 2.2;
                double fz = player.getZ() + Math.sin(angle) * 2.2;
                level.addFreshEntity(new EvokerFangs(level, fx, player.getY(), fz, (float) angle, i * 2, player));
            }
        } else {
            Vec3 look = player.getLookAngle();
            Vec3 flat = new Vec3(look.x, 0.0, look.z);
            if (flat.lengthSqr() <= 1e-4) {
                return false;
            }
            flat = flat.normalize();
            float yaw = (float) Math.atan2(flat.z, flat.x);
            for (int i = 1; i <= 6; i++) {
                double fx = player.getX() + flat.x * (i * 1.35);
                double fz = player.getZ() + flat.z * (i * 1.35);
                level.addFreshEntity(new EvokerFangs(level, fx, player.getY(), fz, yaw, i * 2, player));
            }
        }
        level.playSound(null, player.blockPosition(), SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerWitchSplashAlchemy(ServerPlayer player, ServerLevel level) {
        LivingEntity target = findLookTarget(player, level, 12.0, "");
        if (target == null) {
            return false;
        }
        double distSqr = target.distanceToSqr(player);
        if (distSqr > 36.0 && !target.hasEffect(MobEffects.SLOWNESS)) {
            target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 140, 1));
        } else if (!target.hasEffect(MobEffects.POISON) && !target.isInvertedHealAndHarm()) {
            target.addEffect(new MobEffectInstance(MobEffects.POISON, 120, 0));
        } else if (!target.hasEffect(MobEffects.WEAKNESS)) {
            target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 140, 0));
        } else {
            target.hurtServer(level, level.damageSources().indirectMagic(player, player), 6.0f);
        }
        level.sendParticles(ParticleTypes.WITCH, target.getX(), target.getY() + 1.0, target.getZ(), 18, 0.5, 0.5, 0.5, 0.08);
        level.playSound(null, target.blockPosition(), SoundEvents.SPLASH_POTION_BREAK, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerWitchSelfBrew(ServerPlayer player, ServerLevel level) {
        if (player.isOnFire() && !player.hasEffect(MobEffects.FIRE_RESISTANCE)) {
            player.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 400, 0));
        } else if (player.isUnderWater() && player.getAirSupply() < player.getMaxAirSupply() && !player.hasEffect(MobEffects.WATER_BREATHING)) {
            player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 400, 0));
        } else if (player.getHealth() < player.getMaxHealth()) {
            player.heal(5.0f);
            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 0));
        } else {
            player.addEffect(new MobEffectInstance(MobEffects.SPEED, 160, 1));
        }
        level.sendParticles(ParticleTypes.WITCH, player.getX(), player.getY() + 1.1, player.getZ(), 12, 0.3, 0.4, 0.3, 0.05);
        level.playSound(null, player.blockPosition(), SoundEvents.WITCH_DRINK, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerRavagerRoar(ServerPlayer player, ServerLevel level) {
        int lvl = TraitAttachments.get(player).levelOrOne(dev.biosplice.domain.trait.BuiltInTraits.RAVAGER_ROAR).value();
        float dmg = 4.5f + lvl * 1.5f;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(player.position(), 14.0, 6.0, 14.0))) {
            if (target.equals(player) || !target.isAlive() || target.distanceToSqr(player) > 49.0) continue;
            Vec3 away = target.position().subtract(player.position());
            Vec3 dir = away.lengthSqr() > 1e-4 ? away.normalize() : new Vec3(1.0, 0.0, 0.0);
            target.hurtServer(level, level.damageSources().playerAttack(player), dmg);
            target.push(dir.x * 1.8, 0.55, dir.z * 1.8);
        }
        level.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 1.0, player.getZ(), 28, 1.6, 0.6, 1.6, 0.14);
        level.playSound(null, player.blockPosition(), SoundEvents.RAVAGER_ROAR, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerWoodenDoorBreach(ServerPlayer player, ServerLevel level) {
        Vec3 start = player.getEyePosition();
        Vec3 end = start.add(player.getLookAngle().normalize().scale(4.5));
        BlockHitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return false;
        }
        BlockPos pos = hit.getBlockPos();
        BlockState state = level.getBlockState(pos);
        if (!state.is(BlockTags.WOODEN_DOORS) || !level.mayInteract(player, pos)) {
            return false;
        }
        if (player.isShiftKeyDown()) {
            level.destroyBlock(pos, true, player);
        } else if (state.getBlock() instanceof DoorBlock door) {
            door.setOpen(player, level, state, pos, !door.isOpen(state));
        }
        level.playSound(null, pos, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.PLAYERS, 0.9f, 1.0f);
        return true;
    }

    private static boolean triggerClosedShellGuard(ServerPlayer player, ServerLevel level) {
        player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 100, 2));
        player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 100, 3));
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 100, 0));
        TraitRuntimeHandler.markShellGuard(player.getUUID(), level.getGameTime() + 100L);
        level.playSound(null, player.blockPosition(), SoundEvents.SHULKER_CLOSE, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerVexPhaseDash(ServerPlayer player, ServerLevel level) {
        Vec3 look = player.getLookAngle().normalize();
        Vec3 base = player.position();
        for (double dist = 2.0; dist <= 5.0; dist += 0.5) {
            Vec3 candidate = base.add(look.scale(dist));
            BlockPos feet = BlockPos.containing(candidate.x, candidate.y, candidate.z);
            BlockPos head = feet.above();
            if (level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                    && level.getBlockState(head).getCollisionShape(level, head).isEmpty()) {
                player.teleportTo(candidate.x, candidate.y, candidate.z);
                player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 40, 0));
                level.sendParticles(ParticleTypes.SOUL, candidate.x, candidate.y + 0.9, candidate.z, 14, 0.3, 0.4, 0.3, 0.04);
                level.playSound(null, player.blockPosition(), SoundEvents.VEX_CHARGE, SoundSource.PLAYERS, 1.0f, 1.15f);
                return true;
            }
        }
        return false;
    }

    private static boolean triggerDarknessPulseAura(ServerPlayer player, ServerLevel level) {
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(player.position(), 40.0, 16.0, 40.0))) {
            if (target.equals(player) || !target.isAlive() || target.distanceToSqr(player) > 400.0) continue;
            target.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 240, 0));
        }
        level.sendParticles(ParticleTypes.SCULK_SOUL, player.getX(), player.getY() + 1.0, player.getZ(), 20, 1.2, 0.6, 1.2, 0.06);
        level.playSound(null, player.blockPosition(), SoundEvents.WARDEN_NEARBY_CLOSEST, SoundSource.PLAYERS, 1.0f, 0.9f);
        return true;
    }

    private static boolean triggerSniffStealthTracking(ServerPlayer player, ServerLevel level) {
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(player.position(), 56.0, 24.0, 56.0))) {
            if (target.equals(player) || !target.isAlive() || target.distanceToSqr(player) > 784.0) continue;
            target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 120, 0, true, false, false));
        }
        level.playSound(null, player.blockPosition(), SoundEvents.WARDEN_SNIFF, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerDragonBreathCloud(ServerPlayer player, ServerLevel level) {
        Vec3 start = player.getEyePosition();
        Vec3 end = start.add(player.getLookAngle().normalize().scale(16.0));
        HitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 loc = hit.getLocation();
        AreaEffectCloud cloud = new AreaEffectCloud(level, loc.x, loc.y + 0.1, loc.z);
        cloud.setOwner(player);
        cloud.setRadius(3.0f);
        cloud.setDuration(140);
        cloud.setWaitTime(10);
        cloud.addEffect(new MobEffectInstance(MobEffects.INSTANT_DAMAGE, 1, 0));
        level.addFreshEntity(cloud);
        level.playSound(null, BlockPos.containing(loc), SoundEvents.ENDER_DRAGON_SHOOT, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerWingKnockbackGust(ServerPlayer player, ServerLevel level) {
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(player.position(), 13.0, 6.0, 13.0))) {
            if (target.equals(player) || !target.isAlive() || target.distanceToSqr(player) > 42.25) continue;
            Vec3 away = target.position().subtract(player.position());
            Vec3 dir = away.lengthSqr() > 1e-4 ? away.normalize() : new Vec3(1.0, 0.0, 0.0);
            target.hurtServer(level, level.damageSources().playerAttack(player), 5.0f);
            target.push(dir.x * 1.4, 0.78, dir.z * 1.4);
        }
        level.sendParticles(ParticleTypes.GUST, player.getX(), player.getY() + 1.0, player.getZ(), 12, 1.4, 0.4, 1.4, 0.1);
        level.playSound(null, player.blockPosition(), SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerWitherSkullBarrage(ServerPlayer player, ServerLevel level) {
        Vec3 look = player.getLookAngle().normalize();
        Vec3 spawn = player.getEyePosition().add(look.scale(0.9));
        WitherSkull skull = new WitherSkull(level, player, look);
        skull.setPos(spawn.x, spawn.y, spawn.z);
        if (player.getRandom().nextInt(4) == 0) {
            skull.setDangerous(true);
        }
        level.addFreshEntity(skull);
        level.playSound(null, player.blockPosition(), SoundEvents.WITHER_SHOOT, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerFireballBurstVolley(ServerPlayer player, ServerLevel level) {
        Vec3 look = player.getLookAngle().normalize();
        Vec3 spawn = player.getEyePosition().add(look.scale(0.8));
        double[] angles = {-0.14, 0.0, 0.14};
        for (double rad : angles) {
            double cos = Math.cos(rad);
            double sin = Math.sin(rad);
            Vec3 dir = new Vec3(look.x * cos - look.z * sin, look.y, look.x * sin + look.z * cos).normalize();
            SmallFireball fb = new SmallFireball(level, player, dir);
            fb.setPos(spawn.x, spawn.y, spawn.z);
            level.addFreshEntity(fb);
        }
        level.playSound(null, player.blockPosition(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerGhastFireballBlast(ServerPlayer player, ServerLevel level) {
        Vec3 look = player.getLookAngle().normalize();
        Vec3 spawn = player.getEyePosition().add(look.scale(1.2));
        LargeFireball fb = new LargeFireball(level, player, look, 1);
        fb.setPos(spawn.x, spawn.y, spawn.z);
        level.addFreshEntity(fb);
        level.playSound(null, player.blockPosition(), SoundEvents.GHAST_SHOOT, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerPhantomSwoop(ServerPlayer player, ServerLevel level) {
        Vec3 look = player.getLookAngle().normalize();
        player.setDeltaMovement(look.scale(1.5));
        player.needsSync = true;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(player.position().add(look.scale(2.0)), 3.6, 2.8, 3.6))) {
            if (target.equals(player) || !target.isAlive()) continue;
            target.hurtServer(level, level.damageSources().playerAttack(player), 5.0f);
            target.push(look.x * 0.8, 0.25, look.z * 0.8);
        }
        level.playSound(null, player.blockPosition(), SoundEvents.PHANTOM_SWOOP, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerIllusionerMirrorBlink(ServerPlayer player, ServerLevel level) {
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(player.position(), 20.0, 8.0, 20.0))) {
            if (target.equals(player) || !target.isAlive() || target.distanceToSqr(player) > 100.0) continue;
            target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 100, 0));
        }
        player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 120, 0));
        Vec3 look = player.getLookAngle();
        Vec3 side = new Vec3(-look.z, 0.0, look.x);
        if (side.lengthSqr() > 1e-4) {
            side = side.normalize().scale(player.getRandom().nextBoolean() ? 3.5 : -3.5);
            Vec3 dest = player.position().add(side);
            BlockPos bp = BlockPos.containing(dest.x, dest.y, dest.z);
            if (level.getBlockState(bp).getCollisionShape(level, bp).isEmpty()
                    && level.getBlockState(bp.above()).getCollisionShape(level, bp.above()).isEmpty()) {
                player.teleportTo(dest.x, dest.y, dest.z);
            }
        }
        level.sendParticles(ParticleTypes.WITCH, player.getX(), player.getY() + 1.0, player.getZ(), 18, 0.4, 0.6, 0.4, 0.06);
        level.playSound(null, player.blockPosition(), SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerTridentRiptideSurge(ServerPlayer player, ServerLevel level) {
        if (!player.isInWaterOrRain()) {
            return false;
        }
        Vec3 look = player.getLookAngle().normalize();
        player.setDeltaMovement(look.scale(1.65));
        player.needsSync = true;
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(player.position().add(look.scale(2.2)), 4.0, 3.0, 4.0))) {
            if (target.equals(player) || !target.isAlive()) continue;
            target.hurtServer(level, level.damageSources().playerAttack(player), 5.0f);
            target.push(look.x * 1.2, 0.35, look.z * 1.2);
        }
        level.sendParticles(ParticleTypes.SPLASH, player.getX(), player.getY() + 0.8, player.getZ(), 20, 0.5, 0.4, 0.5, 0.15);
        level.playSound(null, player.blockPosition(), SoundEvents.TRIDENT_RIPTIDE_2.value(), SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerFrogTonguePull(ServerPlayer player, ServerLevel level) {
        LivingEntity livingTarget = findLookTarget(player, level, 8.5, "");
        if (livingTarget != null) {
            Vec3 pull = player.position().subtract(livingTarget.position()).normalize();
            livingTarget.hurtServer(level, level.damageSources().playerAttack(player), 3.0f);
            livingTarget.push(pull.x * 1.25, 0.35, pull.z * 1.25);
            level.playSound(null, player.blockPosition(), SoundEvents.FROG_TONGUE, SoundSource.PLAYERS, 1.0f, 1.0f);
            return true;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, AABB.ofSize(eye.add(look.scale(4.5)), 9.0, 4.0, 9.0))) {
            if (!item.isAlive()) continue;
            Vec3 to = item.position().subtract(eye);
            if (to.lengthSqr() <= 72.25 && to.normalize().dot(look) > 0.85) {
                item.teleportTo(player.getX(), player.getY() + 0.5, player.getZ());
                level.playSound(null, player.blockPosition(), SoundEvents.FROG_TONGUE, SoundSource.PLAYERS, 1.0f, 1.0f);
                return true;
            }
        }
        return false;
    }

    private static boolean triggerArmadilloShellRoll(ServerPlayer player, ServerLevel level) {
        player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 80, 2));
        player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 80, 3));
        level.playSound(null, player.blockPosition(), SoundEvents.ARMADILLO_ROLL, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerPufferfishInflate(ServerPlayer player, ServerLevel level) {
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(player.position(), 9.0, 5.0, 9.0))) {
            if (target.equals(player) || !target.isAlive() || target.distanceToSqr(player) > 20.25) continue;
            Vec3 away = target.position().subtract(player.position());
            Vec3 dir = away.lengthSqr() > 1e-4 ? away.normalize() : new Vec3(1.0, 0.0, 0.0);
            target.hurtServer(level, level.damageSources().thorns(player), 4.0f);
            target.addEffect(new MobEffectInstance(MobEffects.POISON, 140, 0));
            target.push(dir.x * 0.9, 0.28, dir.z * 0.9);
        }
        level.sendParticles(ParticleTypes.BUBBLE, player.getX(), player.getY() + 0.8, player.getZ(), 18, 0.9, 0.5, 0.9, 0.08);
        level.playSound(null, player.blockPosition(), SoundEvents.PUFFER_FISH_BLOW_UP, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerSnifferSeedForage(ServerPlayer player, ServerLevel level) {
        BlockState below = level.getBlockState(player.blockPosition().below());
        if (!below.is(BlockTags.DIRT) && !below.is(Blocks.MOSS_BLOCK) && !below.is(Blocks.MUD)) {
            return false;
        }
        ItemStack seed = player.getRandom().nextBoolean()
                ? new ItemStack(Items.TORCHFLOWER_SEEDS)
                : new ItemStack(Items.PITCHER_POD);
        player.spawnAtLocation(level, seed);
        level.playSound(null, player.blockPosition(), SoundEvents.SNIFFER_DIGGING, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerPandaSneeze(ServerPlayer player, ServerLevel level) {
        player.spawnAtLocation(level, new ItemStack(Items.SLIME_BALL));
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(player.position(), 10.0, 4.0, 10.0))) {
            if (target.equals(player) || !target.isAlive() || target.distanceToSqr(player) > 25.0) continue;
            Vec3 away = target.position().subtract(player.position());
            Vec3 dir = away.lengthSqr() > 1e-4 ? away.normalize() : new Vec3(1.0, 0.0, 0.0);
            target.push(dir.x * 0.65, 0.25, dir.z * 0.65);
        }
        level.sendParticles(ParticleTypes.SNEEZE, player.getX(), player.getEyeY() - 0.1, player.getZ(), 10, 0.3, 0.2, 0.3, 0.08);
        level.playSound(null, player.blockPosition(), SoundEvents.PANDA_SNEEZE, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }

    private static boolean triggerDolphinTreasureSense(ServerPlayer player, ServerLevel level) {
        if (!player.isInWater()) {
            return false;
        }
        player.addEffect(new MobEffectInstance(MobEffects.CONDUIT_POWER, 160, 0));
        level.sendParticles(ParticleTypes.NAUTILUS, player.getX(), player.getY() + 1.0, player.getZ(), 20, 1.0, 0.6, 1.0, 0.08);
        level.playSound(null, player.blockPosition(), SoundEvents.DOLPHIN_PLAY, SoundSource.PLAYERS, 1.0f, 1.0f);
        return true;
    }
}

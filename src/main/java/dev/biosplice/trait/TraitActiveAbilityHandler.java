package dev.biosplice.trait;

import dev.biosplice.domain.trait.PlayerTraitProfile;
import dev.biosplice.domain.trait.RadialWheelMath;
import dev.biosplice.domain.trait.TraitBehavior;
import dev.biosplice.domain.trait.TraitDefinition;
import dev.biosplice.domain.trait.TraitRegistry;
import dev.biosplice.morph.MorphManager;
import dev.biosplice.network.TraitAbilityCooldownS2CPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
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
        level.explode(player, player.getX(), player.getY() + 0.5, player.getZ(), 2.5f, false, Level.ExplosionInteraction.NONE);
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
}

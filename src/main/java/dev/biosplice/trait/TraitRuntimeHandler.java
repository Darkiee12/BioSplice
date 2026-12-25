package dev.biosplice.trait;

import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.domain.trait.BuiltInTraits;
import dev.biosplice.domain.trait.MilkFilterRules;
import dev.biosplice.domain.trait.PlayerTraitProfile;
import dev.biosplice.domain.trait.TraitBehavior;
import dev.biosplice.domain.trait.TraitDefinition;
import dev.biosplice.domain.trait.TraitEcologyRules;
import dev.biosplice.domain.trait.TraitRegistry;
import dev.biosplice.morph.MorphManager;
import dev.tocraft.walkers.api.PlayerShape;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ConversionParams;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.armadillo.Armadillo;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class TraitRuntimeHandler {
    private static final int INFINITE_DURATION = -1;
    private static final long PACK_AGGRO_COOLDOWN_TICKS = 600L;
    private static final double DOLPHIN_AURA_RANGE_SQR = 144.0;
    private static final Identifier BODY_SCALE_MODIFIER_ID = Identifier.fromNamespaceAndPath("biosplice", "trait_body_scale");

    private sealed interface ManagedEffectsCache permits ManagedEffectsCache.Uninitialized, ManagedEffectsCache.Loaded {
        enum Uninitialized implements ManagedEffectsCache { INSTANCE }
        record Loaded(Set<Holder<MobEffect>> effects) implements ManagedEffectsCache {}
    }

    private static ManagedEffectsCache managedEffectsCache = ManagedEffectsCache.Uninitialized.INSTANCE;

    public enum MilkRemovalResult {
        NOT_HANDLED,
        HANDLED_NOOP,
        HANDLED_CHANGED
    }

    private record PlayerTraitKey(UUID playerId, Identifier traitId) {}

    private static final Map<PlayerTraitKey, Long> ON_HIT_COOLDOWNS = new HashMap<>();
    private static final Map<PlayerTraitKey, Long> PACK_AGGRO_COOLDOWNS = new HashMap<>();
    private static final Map<UUID, Integer> LAND_DRY_TICKS = new HashMap<>();
    private static final Map<UUID, Long> SCALE_TRANSITION_UNTIL_TICK = new HashMap<>();

    private TraitRuntimeHandler() {}

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(TraitRuntimeHandler::onServerTick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            ON_HIT_COOLDOWNS.clear();
            PACK_AGGRO_COOLDOWNS.clear();
            LAND_DRY_TICKS.clear();
            SCALE_TRANSITION_UNTIL_TICK.clear();
            TraitActiveAbilityHandler.clearAll();
            TraitEcologyRuntime.clearAll();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayer player = handler.getPlayer();
            UUID playerId = player.getUUID();
            TraitAttachments.getLastAppliedPostEffect(player).ifPresent(player::removePostEffect);
            TraitAttachments.setLastAppliedPostEffect(player, Optional.empty());
            ON_HIT_COOLDOWNS.keySet().removeIf(k -> k.playerId().equals(playerId));
            PACK_AGGRO_COOLDOWNS.keySet().removeIf(k -> k.playerId().equals(playerId));
            LAND_DRY_TICKS.remove(playerId);
            SCALE_TRANSITION_UNTIL_TICK.remove(playerId);
            TraitActiveAbilityHandler.clearPlayer(playerId);
            TraitEcologyRuntime.clearPlayer(playerId);
        });

        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.PASS;
            }
            return TraitEcologyRuntime.handleSelfItemUse(serverPlayer, hand);
        });

        UseEntityCallback.EVENT.register((player, level, hand, entity, hitResult) -> {
            if (level.isClientSide() || !(player instanceof ServerPlayer actor)) return InteractionResult.PASS;
            if (entity instanceof ServerPlayer target) {
                boolean targetMorphed = MorphManager.activeMorphDna(target.getUUID()).isPresent();
                PlayerTraitProfile targetProfile = TraitAttachments.get(target);
                if (!targetMorphed) {
                    InteractionResult eco = TraitEcologyRuntime.handlePlayerEntityInteract(actor, target, hand);
                    if (eco != InteractionResult.PASS) {
                        return eco;
                    }
                }
                if (!targetMorphed
                        && targetProfile.isSaddleMountable()
                        && actor.getItemInHand(hand).isEmpty()
                        && target.getPassengers().isEmpty()) {
                    return actor.startRiding(target) ? InteractionResult.SUCCESS : InteractionResult.PASS;
                }
            }
            if (entity instanceof Sheep sheep && sheep.isAlive() && sheep.getColor() == DyeColor.BLUE) {
                if (hasActiveAbilityKind(actor, "evoker_wololo")) {
                    sheep.setColor(DyeColor.RED);
                    if (level instanceof ServerLevel serverLevel) {
                        serverLevel.playSound(null, sheep.blockPosition(), SoundEvents.EVOKER_PREPARE_WOLOLO, SoundSource.PLAYERS, 1.0f, 1.0f);
                    }
                    return InteractionResult.SUCCESS;
                }
            }
            return InteractionResult.PASS;
        });

        AttackEntityCallback.EVENT.register((player, level, hand, entity, hitResult) -> {
            if (level.isClientSide() || !(player instanceof ServerPlayer attacker) || !(entity instanceof LivingEntity target)) {
                return InteractionResult.PASS;
            }
            if (!target.isAlive() || target.isInvulnerable()) return InteractionResult.PASS;
            if (target instanceof Player tp && (tp.isCreative() || tp.isSpectator())) return InteractionResult.PASS;
            handleOnHit(attacker, target, level.getGameTime(), false);
            TraitEcologyRuntime.handlePredatorAndRivalryHit(attacker, target, activeSocialKinds(attacker), level.getGameTime());
            TraitEcologyRuntime.commandSummonedVexes(attacker, target);
            return InteractionResult.PASS;
        });

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (!(entity instanceof ServerPlayer victim)) return true;
            if ("sweetBerryBush".equals(source.getMsgId()) && hasPassiveBehaviorKind(victim, "sweet_berry_immunity")) {
                return false;
            }
            List<TraitBehavior.DamageModifierBehavior> damageMods = activeDamageModifiers(victim);
            for (TraitBehavior.DamageModifierBehavior mod : damageMods) {
                if (mod.multiplier() <= 0.0f) {
                    boolean blocked = switch (mod.kind()) {
                        case "no_fall_damage" -> source.is(DamageTypeTags.IS_FALL);
                        case "freeze_immune" -> source.is(DamageTypeTags.IS_FREEZING);
                        case "fire_immune" -> source.is(DamageTypeTags.IS_FIRE);
                        default -> false;
                    };
                    if (blocked) {
                        return false;
                    }
                }
            }
            return true;
        });

        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
            if (blocked) return;
            if (damageTaken > 0.0f
                    && source.is(DamageTypes.ARROW)
                    && entity instanceof LivingEntity target
                    && target.isAlive()
                    && !target.isInvulnerable()
                    && !(target instanceof Player tp && (tp.isCreative() || tp.isSpectator()))
                    && source.getEntity() instanceof ServerPlayer shooter
                    && !target.equals(shooter)) {
                handleOnHit(shooter, target, target.level().getGameTime(), true);
                TraitEcologyRuntime.commandSummonedVexes(shooter, target);
            }
            if (!(entity instanceof ServerPlayer victim)) return;
            if (damageTaken > 0.0f && source.getEntity() instanceof LivingEntity attacker && !attacker.equals(victim)) {
                TraitEcologyRuntime.commandSummonedVexes(victim, attacker);
            }
            ServerLevel level = (ServerLevel) victim.level();
            List<TraitBehavior.DamageModifierBehavior> damageMods = activeDamageModifiers(victim);

            if (source.getDirectEntity() instanceof Snowball && !victim.isCreative() && !victim.isSpectator()) {
                for (TraitBehavior.DamageModifierBehavior mod : damageMods) {
                    if ("snowball_vulnerability".equals(mod.kind())) {
                        float bonus = mod.flatBonus() > 0.0f ? mod.flatBonus() : 3.0f;
                        victim.hurtServer(level, level.damageSources().freeze(), bonus);
                    }
                }
            }

            if (damageTaken <= 0.0f) return;

            for (TraitBehavior.DamageModifierBehavior mod : damageMods) {
                switch (mod.kind()) {
                    case "magic_resist" -> {
                        if (source.is(DamageTypeTags.WITCH_RESISTANT_TO) && mod.multiplier() < 1.0f) {
                            float healRatio = Math.max(0.0f, Math.min(1.0f, 1.0f - mod.multiplier()));
                            victim.heal(damageTaken * healRatio);
                        }
                    }
                    case "thorns" -> {
                        if (!source.is(DamageTypes.THORNS)
                                && source.getEntity() instanceof LivingEntity attacker
                                && !victim.equals(attacker)
                                && !attacker.isInvulnerable()
                                && !(attacker instanceof Player ap && (ap.isCreative() || ap.isSpectator()))) {
                            float dmg = mod.flatBonus() > 0.0f ? mod.flatBonus() : 2.0f;
                            int levelScale = TraitAttachments.get(victim).levelOrOne(BuiltInTraits.THORNS_SPINES).value();
                            attacker.hurtServer(level, level.damageSources().thorns(victim), dmg * levelScale);
                        }
                    }
                    default -> {}
                }
            }

            if (source.getEntity() instanceof LivingEntity attacker && !victim.equals(attacker) && !attacker.isInvulnerable()) {
                if (!(attacker instanceof Player ap && (ap.isCreative() || ap.isSpectator()))) {
                    handlePackAggro(victim, attacker, activeSocialKinds(victim), level.getGameTime());
                }
            }
        });
    }

    public static boolean hasPassiveBehaviorKind(Player player, String kind) {
        return activePassiveKinds(player).contains(kind);
    }

    public static boolean hasDamageBehaviorKind(Player player, String kind) {
        for (TraitBehavior.DamageModifierBehavior mod : activeDamageModifiers(player)) {
            if (mod.kind().equals(kind)) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasSocialBehaviorKind(Player player, String kind) {
        return activeSocialKinds(player).contains(kind);
    }

    static Set<String> activeSocialKindsFor(Player player) {
        return activeSocialKinds(player);
    }

    public static void handleFoodConsumed(ServerPlayer player, ItemStack stack, FoodProperties food) {
        Set<String> social = activeSocialKinds(player);
        boolean herbivore = social.contains("herbivore_diet");
        boolean carnivore = social.contains("carnivore_diet");
        if (!herbivore && !carnivore) {
            return;
        }
        boolean meat = stack.is(ItemTags.MEAT);
        if (herbivore) {
            if (meat) {
                player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 140, 0, true, true, true));
                player.addEffect(new MobEffectInstance(MobEffects.HUNGER, 160, 0, true, true, true));
            } else {
                player.getFoodData().eat(2, 0.4f);
            }
        } else if (carnivore) {
            if (meat) {
                player.getFoodData().eat(2, 0.4f);
            } else {
                player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 140, 0, true, true, true));
                player.addEffect(new MobEffectInstance(MobEffects.HUNGER, 160, 0, true, true, true));
            }
        }
    }

    private static Set<Identifier> activeTraitsFor(Player player) {
        PlayerTraitProfile profile = TraitAttachments.get(player);
        boolean morphed = player.level().isClientSide()
                ? PlayerShape.getCurrentShape(player) instanceof LivingEntity
                : MorphManager.activeMorphDna(player.getUUID()).isPresent();
        return profile.activeTraitsDuringMorph(morphed);
    }

    private static List<TraitBehavior.DamageModifierBehavior> activeDamageModifiers(Player player) {
        TraitRegistry registry = TraitRegistry.instance();
        List<TraitBehavior.DamageModifierBehavior> out = new ArrayList<>();
        for (Identifier traitId : activeTraitsFor(player)) {
            Optional<TraitDefinition> defOpt = registry.getTrait(traitId);
            if (defOpt.isEmpty()) continue;
            for (TraitBehavior behavior : defOpt.get().behaviors()) {
                if (behavior instanceof TraitBehavior.DamageModifierBehavior mod) {
                    out.add(mod);
                }
            }
        }
        return out;
    }

    private static Set<String> activePassiveKinds(Player player) {
        TraitRegistry registry = TraitRegistry.instance();
        Set<String> kinds = new HashSet<>();
        for (Identifier traitId : activeTraitsFor(player)) {
            Optional<TraitDefinition> defOpt = registry.getTrait(traitId);
            if (defOpt.isEmpty()) continue;
            for (TraitBehavior behavior : defOpt.get().behaviors()) {
                if (behavior instanceof TraitBehavior.PassiveTickBehavior passive) {
                    kinds.add(passive.kind());
                }
            }
        }
        return kinds;
    }

    private static Set<String> activeSocialKinds(Player player) {
        TraitRegistry registry = TraitRegistry.instance();
        Set<String> kinds = new HashSet<>();
        for (Identifier traitId : activeTraitsFor(player)) {
            Optional<TraitDefinition> defOpt = registry.getTrait(traitId);
            if (defOpt.isEmpty()) continue;
            for (TraitBehavior behavior : defOpt.get().behaviors()) {
                if (behavior instanceof TraitBehavior.SocialReactionBehavior social) {
                    kinds.add(social.kind());
                }
            }
        }
        return kinds;
    }

    private static boolean hasActiveAbilityKind(Player player, String kind) {
        TraitRegistry registry = TraitRegistry.instance();
        for (Identifier traitId : activeTraitsFor(player)) {
            Optional<TraitDefinition> defOpt = registry.getTrait(traitId);
            if (defOpt.isEmpty()) continue;
            for (TraitBehavior behavior : defOpt.get().behaviors()) {
                if (behavior instanceof TraitBehavior.ActiveAbilityBehavior act && act.kind().equals(kind)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void handleOnHit(ServerPlayer attacker, LivingEntity target, long now, boolean arrowHit) {
        PlayerTraitProfile profile = TraitAttachments.get(attacker);
        Set<Identifier> active = activeTraitsFor(attacker);
        TraitRegistry registry = TraitRegistry.instance();
        for (Identifier traitId : active) {
            Optional<TraitDefinition> defOpt = registry.getTrait(traitId);
            if (defOpt.isEmpty()) continue;
            for (TraitBehavior behavior : defOpt.get().behaviors()) {
                if (!(behavior instanceof TraitBehavior.OnHitBehavior onHit)) continue;
                if (arrowHit && !TraitEcologyRules.isArrowInfusableStrike(onHit.kind())) continue;
                PlayerTraitKey key = new PlayerTraitKey(attacker.getUUID(), traitId);
                long readyAt = ON_HIT_COOLDOWNS.getOrDefault(key, 0L);
                if (now < readyAt && now >= readyAt - onHit.cooldownTicks()) continue;
                TraitDefinition traitDef = defOpt.get();
                int bonusAmp = traitDef.levelCap().isUpgradeable() ? profile.levelOrOne(traitId).amplifier() : 0;
                boolean applied = switch (onHit.kind()) {
                    case "wither_strike" -> target.addEffect(new MobEffectInstance(MobEffects.WITHER, onHit.durationTicks(), onHit.amplifier() + bonusAmp));
                    case "poison_strike" -> target.addEffect(new MobEffectInstance(MobEffects.POISON, onHit.durationTicks(), onHit.amplifier() + bonusAmp));
                    case "frostbite_strike" -> {
                        target.setTicksFrozen(Math.min(target.getTicksRequiredToFreeze() + 80, target.getTicksFrozen() + 100));
                        yield target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, onHit.durationTicks(), onHit.amplifier() + bonusAmp));
                    }
                    case "weakness_strike" -> target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, onHit.durationTicks(), onHit.amplifier() + bonusAmp));
                    case "hunger_strike" -> target.addEffect(new MobEffectInstance(MobEffects.HUNGER, onHit.durationTicks(), onHit.amplifier()));
                    case "stinger_backlash" -> {
                        target.addEffect(new MobEffectInstance(MobEffects.POISON, onHit.durationTicks(), onHit.amplifier()));
                        if (attacker.level() instanceof ServerLevel sl) {
                            attacker.hurtServer(sl, sl.damageSources().sting(attacker), 1.5f);
                        }
                        yield true;
                    }
                    case "villager_infection" -> {
                        if (target instanceof Villager villager && !villager.isBaby() && attacker.level() instanceof ServerLevel sl) {
                            var zvType = BuiltInRegistries.ENTITY_TYPE.get(Identifier.withDefaultNamespace("zombie_villager"));
                            if (zvType.isPresent()) {
                                @SuppressWarnings("unchecked")
                                EntityType<ZombieVillager> typed = (EntityType<ZombieVillager>) zvType.get().value();
                                ZombieVillager converted = villager.convertTo(
                                        typed,
                                        ConversionParams.single(villager, false, true),
                                        zv -> {
                                            zv.setVillagerData(villager.getVillagerData());
                                            zv.setGossips(villager.getGossips().copy());
                                            zv.setTradeOffers(villager.getOffers().copy());
                                            zv.setVillagerXp(villager.getVillagerXp());
                                        }
                                );
                                if (converted != null) {
                                    sl.playSound(null, villager.blockPosition(), SoundEvents.ZOMBIE_INFECT, SoundSource.HOSTILE, 1.0f, 1.0f);
                                    yield true;
                                }
                            }
                        }
                        yield false;
                    }
                    default -> false;
                };
                if (applied) {
                    ON_HIT_COOLDOWNS.put(key, now + onHit.cooldownTicks());
                }
            }
        }
    }

    private static void handlePackAggro(ServerPlayer victim, LivingEntity attacker, Set<String> socialKinds, long now) {
        UUID victimId = victim.getUUID();
        if (socialKinds.contains("pack_aggro_wolf") && isPackAggroReady(victimId, BuiltInTraits.PACK_AGGRO_WOLF, now)) {
            boolean triggered = false;
            for (Wolf wolf : victim.level().getEntitiesOfClass(Wolf.class, AABB.ofSize(victim.position(), 32.0, 16.0, 32.0))) {
                if (wolf.isAlive() && !wolf.isTame() && !wolf.isBaby()) {
                    wolf.setTarget(attacker);
                    triggered = true;
                }
            }
            if (triggered) recordPackAggro(victimId, BuiltInTraits.PACK_AGGRO_WOLF, now);
        }
        if (socialKinds.contains("pack_aggro_bee") && isPackAggroReady(victimId, BuiltInTraits.PACK_AGGRO_BEE, now)) {
            boolean triggered = false;
            for (Bee bee : victim.level().getEntitiesOfClass(Bee.class, AABB.ofSize(victim.position(), 24.0, 16.0, 24.0))) {
                if (bee.isAlive() && !bee.isBaby()) {
                    bee.setTarget(attacker);
                    triggered = true;
                }
            }
            if (triggered) recordPackAggro(victimId, BuiltInTraits.PACK_AGGRO_BEE, now);
        }
        if (socialKinds.contains("pack_aggro_piglin") && isPackAggroReady(victimId, BuiltInTraits.PACK_AGGRO_PIGLIN, now)) {
            boolean triggered = false;
            for (ZombifiedPiglin piglin : victim.level().getEntitiesOfClass(ZombifiedPiglin.class, AABB.ofSize(victim.position(), 40.0, 16.0, 40.0))) {
                if (piglin.isAlive() && !piglin.isBaby()) {
                    piglin.setTarget(attacker);
                    triggered = true;
                }
            }
            if (triggered) recordPackAggro(victimId, BuiltInTraits.PACK_AGGRO_PIGLIN, now);
        }
    }

    private static boolean isPackAggroReady(UUID victimId, Identifier traitId, long now) {
        long readyAt = PACK_AGGRO_COOLDOWNS.getOrDefault(new PlayerTraitKey(victimId, traitId), 0L);
        return now >= readyAt || now < readyAt - PACK_AGGRO_COOLDOWN_TICKS;
    }

    private static void recordPackAggro(UUID victimId, Identifier traitId, long now) {
        PACK_AGGRO_COOLDOWNS.put(new PlayerTraitKey(victimId, traitId), now + PACK_AGGRO_COOLDOWN_TICKS);
    }

    public static Map<String, Integer> protectedMilkEffects(LivingEntity entity) {
        if (!(entity instanceof ServerPlayer player)) return Map.of();
        PlayerTraitProfile profile = TraitAttachments.get(player);
        boolean morphed = MorphManager.activeMorphDna(player.getUUID()).isPresent();
        return profile.protectedMilkEffects(morphed);
    }

    public static MilkRemovalResult handleRemoveAllEffects(LivingEntity entity) {
        Map<String, Integer> protectedEffects = protectedMilkEffects(entity);
        if (protectedEffects.isEmpty()) return MilkRemovalResult.NOT_HANDLED;
        Collection<MobEffectInstance> activeEffects = entity.getActiveEffects();
        if (activeEffects.isEmpty()) return MilkRemovalResult.HANDLED_NOOP;
        List<MobEffectInstance> snapshot = new ArrayList<>(activeEffects);
        boolean changed = false;
        for (MobEffectInstance instance : snapshot) {
            Holder<MobEffect> holder = instance.getEffect();
            String id = BuiltInRegistries.MOB_EFFECT.getKey(holder.value()) instanceof Identifier key ? key.toString() : "";
            MilkFilterRules.EffectAction action = MilkFilterRules.resolveForMilk(id, instance.getAmplifier(), protectedEffects);
            switch (action) {
                case MilkFilterRules.EffectAction.Remove _ -> {
                    if (entity.removeEffect(holder)) changed = true;
                }
                case MilkFilterRules.EffectAction.Keep _ -> {}
                case MilkFilterRules.EffectAction.DowngradeTo(int amplifier) -> {
                    entity.forceAddEffect(new MobEffectInstance(holder, INFINITE_DURATION, amplifier, true, false, true), null);
                    changed = true;
                }
            }
        }
        return changed ? MilkRemovalResult.HANDLED_CHANGED : MilkRemovalResult.HANDLED_NOOP;
    }

    private static void onServerTick(MinecraftServer server) {
        long tick = server.getTickCount();
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        TraitRegistry registry = TraitRegistry.instance();

        for (ServerPlayer player : players) {
            PlayerTraitProfile profile = TraitAttachments.get(player);
            boolean morphed = MorphManager.activeMorphDna(player.getUUID()).isPresent();
            Set<Identifier> active = profile.activeTraitsDuringMorph(morphed);
            Set<String> passiveKinds = activePassiveKinds(player);

            if (passiveKinds.contains("wall_climb") && player.horizontalCollision && !player.onGround()) {
                Vec3 v = player.getDeltaMovement();
                player.setDeltaMovement(v.x, Math.max(v.y, 0.2), v.z);
                player.needsSync = true;
            }
            if ((passiveKinds.contains("heavy_sink") || hasDamageBehaviorKind(player, "heavy_sink")) && player.isInWater() && !player.isCreative() && !player.isSpectator()) {
                Vec3 v = player.getDeltaMovement();
                player.setDeltaMovement(v.x, v.y - 0.035, v.z);
                player.needsSync = true;
            }
            if (passiveKinds.contains("lava_walker") && player.isInLava()) {
                Vec3 v = player.getDeltaMovement();
                player.setDeltaMovement(v.x, Math.max(v.y, 0.08), v.z);
                player.needsSync = true;
            }
            if (passiveKinds.contains("projectile_deflection")) {
                for (Projectile proj : player.level().getEntitiesOfClass(Projectile.class, AABB.ofSize(player.position().add(0, 1.0, 0), 3.2, 3.2, 3.2))) {
                    if (proj.getOwner() != player && proj.getDeltaMovement().lengthSqr() > 0.02) {
                        proj.setDeltaMovement(proj.getDeltaMovement().scale(-1.0));
                    }
                }
            }
            TraitEcologyRuntime.tickContinuous(player, profile, activeSocialKinds(player), morphed, tick);

            if (tick % 20L != 0L) {
                continue;
            }

            syncAttributes(player, profile, active, registry);
            syncVisionPostEffect(player, profile, registry);
            applyPeriodicBehaviors(player, players, profile, active, passiveKinds, morphed, registry, tick);
        }
    }

    public static void syncTrainingScale(ServerPlayer player, Identifier candidateTraitId, float progress01, boolean committed) {
        if (MorphManager.activeMorphDna(player.getUUID()).isPresent()) {
            return;
        }
        TraitRegistry registry = TraitRegistry.instance();
        PlayerTraitProfile current = TraitAttachments.get(player);
        if (committed) {
            SCALE_TRANSITION_UNTIL_TICK.remove(player.getUUID());
            double finalDelta = resolveBodyScaleDelta(current.activeTraitsDuringMorph(false), registry);
            applyBodyScaleModifier(player, Math.abs(finalDelta) > 1.0e-6, finalDelta);
            return;
        }
        PlayerTraitProfile target = current.withTrainedTrait(candidateTraitId, registry);
        double startDelta = resolveBodyScaleDelta(current.activeTraitsDuringMorph(false), registry);
        double targetDelta = resolveBodyScaleDelta(target.activeTraitsDuringMorph(false), registry);
        if (Math.abs(targetDelta - startDelta) <= 1.0e-5) {
            return;
        }
        float u = Math.clamp((progress01 - 0.18f) / 0.67f, 0.0f, 1.0f);
        float smooth = u * u * (3.0f - 2.0f * u);
        double currentDelta = startDelta + (targetDelta - startDelta) * smooth;
        SCALE_TRANSITION_UNTIL_TICK.put(player.getUUID(), player.level().getGameTime() + 4L);
        applyBodyScaleModifier(player, Math.abs(currentDelta) > 1.0e-6, currentDelta);
    }

    private static double resolveBodyScaleDelta(Set<Identifier> active, TraitRegistry registry) {
        double delta = 0.0;
        for (Identifier traitId : active) {
            Optional<TraitDefinition> defOpt = registry.getTrait(traitId);
            if (defOpt.isEmpty()) continue;
            for (TraitBehavior behavior : defOpt.get().behaviors()) {
                if (behavior instanceof TraitBehavior.BodyScaleBehavior scale) {
                    delta = scale.scaleDelta();
                }
            }
        }
        return delta;
    }

    private static void applyBodyScaleModifier(ServerPlayer player, boolean hasBodyScale, double desiredScaleDelta) {
        AttributeInstance scaleInst = player.getAttribute(Attributes.SCALE);
        if (scaleInst == null) {
            return;
        }
        AttributeModifier existing = scaleInst.getModifier(BODY_SCALE_MODIFIER_ID);
        if (hasBodyScale) {
            if (existing == null || Math.abs(existing.amount() - desiredScaleDelta) > 1.0e-6) {
                if (existing != null) {
                    scaleInst.removeModifier(BODY_SCALE_MODIFIER_ID);
                }
                scaleInst.addTransientModifier(new AttributeModifier(
                        BODY_SCALE_MODIFIER_ID, desiredScaleDelta, AttributeModifier.Operation.ADD_MULTIPLIED_BASE
                ));
                player.refreshDimensions();
            }
        } else if (existing != null) {
            scaleInst.removeModifier(BODY_SCALE_MODIFIER_ID);
            player.refreshDimensions();
        }
    }

    private static void syncAttributes(ServerPlayer player, PlayerTraitProfile profile, Set<Identifier> active, TraitRegistry registry) {
        Set<Identifier> desiredModifiers = new HashSet<>();
        double desiredScaleDelta = 0.0;
        boolean hasBodyScale = false;

        for (Identifier traitId : active) {
            Optional<TraitDefinition> defOpt = registry.getTrait(traitId);
            if (defOpt.isEmpty()) continue;
            TraitDefinition def = defOpt.get();
            int levelScale = def.levelCap().isUpgradeable() ? profile.levelOrOne(traitId).value() : 1;
            for (TraitBehavior behavior : def.behaviors()) {
                if (behavior instanceof TraitBehavior.AttributeBehavior attr) {
                    desiredModifiers.add(attr.modifierId());
                    double rawScaled = attr.amount() * levelScale;
                    double scaledAmount = attr.attributeId().getPath().contains("knockback_resistance")
                            ? Math.min(1.0, rawScaled)
                            : rawScaled;
                    BuiltInRegistries.ATTRIBUTE.get(attr.attributeId()).ifPresent(holder -> {
                        AttributeInstance inst = player.getAttribute(holder);
                        if (inst != null) {
                            AttributeModifier existing = inst.getModifier(attr.modifierId());
                            if (existing == null || Math.abs(existing.amount() - scaledAmount) > 1.0e-6) {
                                if (existing != null) {
                                    inst.removeModifier(attr.modifierId());
                                }
                                AttributeModifier.Operation op = switch (attr.operation().toLowerCase()) {
                                    case "add_multiplied_base" -> AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
                                    case "add_multiplied_total" -> AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
                                    default -> AttributeModifier.Operation.ADD_VALUE;
                                };
                                inst.addTransientModifier(new AttributeModifier(attr.modifierId(), scaledAmount, op));
                            }
                        }
                    });
                } else if (behavior instanceof TraitBehavior.BodyScaleBehavior scale) {
                    desiredScaleDelta = scale.scaleDelta();
                    hasBodyScale = true;
                }
            }
        }

        Long transitionUntil = SCALE_TRANSITION_UNTIL_TICK.get(player.getUUID());
        boolean animatingScale = transitionUntil != null && player.level().getGameTime() <= transitionUntil;
        if (!animatingScale) {
            if (transitionUntil != null) {
                SCALE_TRANSITION_UNTIL_TICK.remove(player.getUUID());
            }
            applyBodyScaleModifier(player, hasBodyScale, desiredScaleDelta);
        }

        for (TraitDefinition def : registry.allTraits()) {
            for (TraitBehavior behavior : def.behaviors()) {
                if (behavior instanceof TraitBehavior.AttributeBehavior attr && !desiredModifiers.contains(attr.modifierId())) {
                    BuiltInRegistries.ATTRIBUTE.get(attr.attributeId()).ifPresent(holder -> {
                        AttributeInstance inst = player.getAttribute(holder);
                        if (inst != null && inst.hasModifier(attr.modifierId())) {
                            inst.removeModifier(attr.modifierId());
                        }
                    });
                }
            }
        }
    }

    private static void syncVisionPostEffect(ServerPlayer player, PlayerTraitProfile profile, TraitRegistry registry) {
        Optional<Identifier> desired = profile.activeVisionBehavior(registry).map(TraitBehavior.VisionPostEffectBehavior::postEffectId);
        Optional<Identifier> current = TraitAttachments.getLastAppliedPostEffect(player);
        if (desired.equals(current)) {
            return;
        }
        current.ifPresent(player::removePostEffect);
        desired.ifPresent(player::addPostEffect);
        TraitAttachments.setLastAppliedPostEffect(player, desired);
    }

    private static void applyPeriodicBehaviors(
            ServerPlayer player,
            List<ServerPlayer> allPlayers,
            PlayerTraitProfile profile,
            Set<Identifier> active,
            Set<String> passiveKinds,
            boolean morphed,
            TraitRegistry registry,
            long tick
    ) {
        Set<String> damageKinds = new HashSet<>();
        Set<String> socialKinds = new HashSet<>();
        Map<Holder<MobEffect>, Integer> desiredEffects = new HashMap<>();

        for (Identifier traitId : active) {
            Optional<TraitDefinition> defOpt = registry.getTrait(traitId);
            if (defOpt.isEmpty()) continue;
            TraitDefinition def = defOpt.get();
            int bonusAmp = def.levelCap().isUpgradeable() ? profile.levelOrOne(traitId).amplifier() : 0;
            for (TraitBehavior behavior : def.behaviors()) {
                if (behavior instanceof TraitBehavior.MobEffectBehavior eff) {
                    BuiltInRegistries.MOB_EFFECT.get(eff.effectId()).ifPresent(holder ->
                            desiredEffects.merge(holder, eff.amplifier() + bonusAmp, Math::max)
                    );
                } else if (behavior instanceof TraitBehavior.DamageModifierBehavior mod) {
                    damageKinds.add(mod.kind());
                } else if (behavior instanceof TraitBehavior.SocialReactionBehavior social) {
                    socialKinds.add(social.kind());
                }
            }
        }

        for (Map.Entry<Holder<MobEffect>, Integer> entry : desiredEffects.entrySet()) {
            ensureInfiniteEffect(player, entry.getKey(), entry.getValue());
        }
        reconcileRemovedTraitEffects(player, desiredEffects, registry);

        if (damageKinds.contains("fire_immune") && player.isOnFire()) {
            player.clearFire();
        }
        if (damageKinds.contains("wither_immune") && player.hasEffect(MobEffects.WITHER)) {
            player.removeEffect(MobEffects.WITHER);
        }
        if (damageKinds.contains("poison_immune") && player.hasEffect(MobEffects.POISON)) {
            player.removeEffect(MobEffects.POISON);
        }
        if (damageKinds.contains("freeze_immune") && player.getTicksFrozen() > 0) {
            player.setTicksFrozen(0);
        }
        if (passiveKinds.contains("passive_regen") && tick % 60L == 0L && player.getHealth() < player.getMaxHealth()) {
            player.heal(profile.levelOrOne(BuiltInTraits.PASSIVE_REGEN).value());
        }
        if (passiveKinds.contains("dolphins_grace_aura") && tick % 40L == 0L && player.isUnderWater()) {
            int dolphinAmp = profile.levelOrOne(BuiltInTraits.DOLPHINS_GRACE_AURA).amplifier();
            for (ServerPlayer ally : allPlayers) {
                if (!ally.equals(player)
                        && ally.level() == player.level()
                        && ally.isUnderWater()
                        && ally.distanceToSqr(player) <= DOLPHIN_AURA_RANGE_SQR) {
                    ally.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, 100, dolphinAmp, true, false, true));
                }
            }
        }
        if (passiveKinds.contains("item_magnet")) {
            for (ItemEntity item : player.level().getEntitiesOfClass(ItemEntity.class, AABB.ofSize(player.position(), 10.0, 6.0, 10.0))) {
                if (item.isAlive() && !item.hasPickUpDelay()) {
                    Vec3 pull = player.position().add(0, 0.6, 0).subtract(item.position()).normalize().scale(0.32);
                    item.setDeltaMovement(item.getDeltaMovement().add(pull));
                }
            }
        }
        if (passiveKinds.contains("vibration_sense") && tick % 40L == 0L) {
            for (LivingEntity mob : player.level().getEntitiesOfClass(LivingEntity.class, AABB.ofSize(player.position(), 24.0, 14.0, 24.0))) {
                if (!mob.equals(player) && mob.getDeltaMovement().lengthSqr() > 0.002) {
                    mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, 35, 0, true, false, false));
                }
            }
        }
        if (passiveKinds.contains("snow_trail") && player.onGround()) {
            BlockPos pos = player.blockPosition();
            if (player.level().getBlockState(pos).isAir() && Blocks.SNOW.defaultBlockState().canSurvive(player.level(), pos)) {
                player.level().setBlockAndUpdate(pos, Blocks.SNOW.defaultBlockState());
            }
        }
        if (damageKinds.contains("sunburn")
                && !player.isCreative()
                && !player.isSpectator()
                && !player.isInWaterOrRain()
                && player.level().isBrightOutside()
                && player.level().canSeeSky(BlockPos.containing(player.getX(), player.getEyeY(), player.getZ()))
                && player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
            player.igniteForSeconds(3.0f);
        }
        if (damageKinds.contains("water_sensitivity") && !player.isCreative() && !player.isSpectator() && player.isInWaterOrRain()) {
            player.hurtServer((ServerLevel) player.level(), player.level().damageSources().drown(), 1.0f);
        }
        if (damageKinds.contains("heat_melt")
                && !player.isCreative()
                && !player.isSpectator()
                && player.level().getBiome(player.blockPosition()).value().getBaseTemperature() >= 1.5f) {
            player.hurtServer((ServerLevel) player.level(), player.level().damageSources().onFire(), 1.0f);
        }
        if ((passiveKinds.contains("land_dehydration") || damageKinds.contains("land_dehydration")) && !player.isCreative() && !player.isSpectator()) {
            if (player.isInWaterOrRain()) {
                LAND_DRY_TICKS.remove(player.getUUID());
            } else {
                int dry = LAND_DRY_TICKS.merge(player.getUUID(), 20, Integer::sum);
                if (dry >= 600) {
                    player.hurtServer((ServerLevel) player.level(), player.level().damageSources().dryOut(), 1.0f);
                }
            }
        } else {
            LAND_DRY_TICKS.remove(player.getUUID());
        }
        if (damageKinds.contains("daylight_crumble")
                && player.level().isBrightOutside()
                && player.level().canSeeSky(BlockPos.containing(player.getX(), player.getEyeY(), player.getZ()))) {
            player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 40, 0, true, false, true));
        }
        boolean survival = !player.isCreative() && !player.isSpectator();
        boolean ironGolemHostility = survival && socialKinds.contains("iron_golem_hostility");
        boolean villagerFear = socialKinds.contains("villager_fear");
        boolean armadilloSpook = socialKinds.contains("armadillo_spook");
        boolean undeadNeutrality = socialKinds.contains("undead_neutrality");
        boolean needsNearbyMobs = ironGolemHostility
                || villagerFear
                || armadilloSpook
                || undeadNeutrality
                || TraitEcologyRuntime.needsNearbyMobs(survival, socialKinds);

        List<Mob> nearbyMobs = needsNearbyMobs
                ? player.level().getEntitiesOfClass(Mob.class, AABB.ofSize(player.position(), 16.0, 8.0, 16.0), Mob::isAlive)
                : List.of();

        if (!nearbyMobs.isEmpty() && (ironGolemHostility || villagerFear || armadilloSpook || undeadNeutrality)) {
            AABB nearBox = (villagerFear || armadilloSpook)
                    ? AABB.ofSize(player.position(), 10.0, 6.0, 10.0)
                    : AABB.ofSize(player.position(), 0.0, 0.0, 0.0);
            for (Mob mob : nearbyMobs) {
                if (ironGolemHostility && mob instanceof IronGolem golem && golem.getTarget() == null) {
                    golem.setTarget(player);
                }
                if (villagerFear && mob instanceof Villager villager && villager.getBoundingBox().intersects(nearBox)) {
                    Vec3 away = villager.position().subtract(player.position());
                    Vec3 dir = away.lengthSqr() > 0.01 ? away.normalize() : new Vec3(1.0, 0.0, 0.0);
                    villager.setDeltaMovement(dir.x * 0.28, villager.getDeltaMovement().y, dir.z * 0.28);
                }
                if (armadilloSpook && mob instanceof Armadillo armadillo && armadillo.getBoundingBox().intersects(nearBox)) {
                    armadillo.rollUp();
                }
                if (undeadNeutrality && mob.isInvertedHealAndHarm() && mob.getTarget() == player && mob.getLastHurtByMob() != player) {
                    mob.setTarget(null);
                }
            }
        }
        TraitEcologyRuntime.tickPeriodic(player, passiveKinds, socialKinds, nearbyMobs);
        if (!player.getPassengers().isEmpty()
                && profile.hasTrait(BuiltInTraits.SADDLEABLE_BACK)
                && (!profile.isSaddleMountable() || morphed)) {
            player.ejectPassengers();
        }
    }

    private static Set<Holder<MobEffect>> managedEffects(TraitRegistry registry) {
        if (managedEffectsCache instanceof ManagedEffectsCache.Loaded(Set<Holder<MobEffect>> cached)) {
            return cached;
        }
        Set<Holder<MobEffect>> managed = new HashSet<>();
        for (TraitDefinition def : registry.allTraits()) {
            for (TraitBehavior behavior : def.behaviors()) {
                if (behavior instanceof TraitBehavior.MobEffectBehavior eff) {
                    BuiltInRegistries.MOB_EFFECT.get(eff.effectId()).ifPresent(managed::add);
                }
            }
        }
        Set<Holder<MobEffect>> frozen = Set.copyOf(managed);
        managedEffectsCache = new ManagedEffectsCache.Loaded(frozen);
        return frozen;
    }

    private static void reconcileRemovedTraitEffects(
            ServerPlayer player,
            Map<Holder<MobEffect>, Integer> desiredEffects,
            TraitRegistry registry
    ) {
        if (player.getActiveEffects().isEmpty()) {
            return;
        }
        Set<Holder<MobEffect>> managedEffects = managedEffects(registry);
        for (MobEffectInstance inst : List.copyOf(player.getActiveEffects())) {
            Holder<MobEffect> holder = inst.getEffect();
            if (inst.isInfiniteDuration()
                    && inst.isAmbient()
                    && managedEffects.contains(holder)
                    && !desiredEffects.containsKey(holder)) {
                player.removeEffect(holder);
            }
        }
    }

    private static void ensureInfiniteEffect(ServerPlayer player, Holder<MobEffect> effect, int amplifier) {
        MobEffectInstance existing = player.getEffect(effect);
        if (!(existing instanceof MobEffectInstance inst)) {
            player.addEffect(new MobEffectInstance(effect, INFINITE_DURATION, amplifier, true, false, true));
            return;
        }
        if (inst.isInfiniteDuration() && inst.isAmbient() && inst.getAmplifier() != amplifier) {
            player.removeEffect(effect);
            player.addEffect(new MobEffectInstance(effect, INFINITE_DURATION, amplifier, true, false, true));
        } else if (!inst.isInfiniteDuration() && inst.getAmplifier() <= amplifier) {
            player.addEffect(new MobEffectInstance(effect, INFINITE_DURATION, amplifier, true, false, true));
        }
    }
}

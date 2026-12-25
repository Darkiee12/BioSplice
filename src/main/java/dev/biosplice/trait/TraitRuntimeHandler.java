package dev.biosplice.trait;

import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.domain.trait.BuiltInTraits;
import dev.biosplice.domain.trait.MilkFilterRules;
import dev.biosplice.domain.trait.MorphTraitInheritance;
import dev.biosplice.domain.trait.PlayerCooldownTable;
import dev.biosplice.domain.trait.PlayerTraitProfile;
import dev.biosplice.domain.trait.TraitBehavior;
import dev.biosplice.domain.trait.TraitBehaviorIndex;
import dev.biosplice.domain.trait.TraitDefinition;
import dev.biosplice.domain.trait.TraitEcologyRules;
import dev.biosplice.domain.trait.TraitRegistry;
import dev.biosplice.morph.MorphManager;
import dev.biosplice.morph.MorphSpeciesTraits;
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
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.entity.EntitySpawnReason;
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
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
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

    private sealed interface AttributeBehaviorsCache permits AttributeBehaviorsCache.Uninitialized, AttributeBehaviorsCache.Loaded {
        enum Uninitialized implements AttributeBehaviorsCache { INSTANCE }
        record Loaded(List<TraitBehavior.AttributeBehavior> attributes) implements AttributeBehaviorsCache {}
    }

    private enum TimedWindow {
        SCALE_TRANSITION,
        SHELL_GUARD,
        CHARGED_OVERDRIVE
    }

    private record CachedBehaviorIndex(PlayerTraitProfile profile, MorphTraitInheritance.MorphContext morph, TraitBehaviorIndex index) {}

    private static ManagedEffectsCache managedEffectsCache = ManagedEffectsCache.Uninitialized.INSTANCE;
    private static AttributeBehaviorsCache attributeBehaviorsCache = AttributeBehaviorsCache.Uninitialized.INSTANCE;

    public enum MilkRemovalResult {
        NOT_HANDLED,
        HANDLED_NOOP,
        HANDLED_CHANGED
    }

    private record PlayerTraitKey(UUID playerId, Identifier traitId) {}

    private static final Map<PlayerTraitKey, Long> ON_HIT_COOLDOWNS = new HashMap<>();
    private static final Map<PlayerTraitKey, Long> PACK_AGGRO_COOLDOWNS = new HashMap<>();
    private static final Map<PlayerTraitKey, Long> REACTIVE_COOLDOWNS = new HashMap<>();
    private static final PlayerCooldownTable<TimedWindow> WINDOWS = new PlayerCooldownTable<>(TimedWindow.class);
    private static final Map<UUID, CachedBehaviorIndex> BEHAVIOR_INDEX_CACHE = new HashMap<>();
    private static final Map<UUID, Integer> LAND_DRY_TICKS = new HashMap<>();
    private static final Map<UUID, Integer> OXIDATION_TICKS = new HashMap<>();
    private static final Set<UUID> WAXED_OXIDATION = new HashSet<>();
    private static final Map<UUID, Double> PREV_FALL_SPEED = new HashMap<>();

    public static void markShellGuard(UUID playerId, long untilTick) {
        WINDOWS.setUntil(playerId, TimedWindow.SHELL_GUARD, untilTick);
    }

    public static boolean consumeChargedOverdrive(UUID playerId, long now) {
        return WINDOWS.consumeActiveWindow(playerId, TimedWindow.CHARGED_OVERDRIVE, now);
    }

    public static boolean scrapeOrWaxOxidation(UUID playerId, boolean wax) {
        if (wax) {
            return WAXED_OXIDATION.add(playerId);
        }
        WAXED_OXIDATION.remove(playerId);
        int cur = OXIDATION_TICKS.getOrDefault(playerId, 0);
        if (cur <= 0) {
            return false;
        }
        OXIDATION_TICKS.put(playerId, Math.max(0, cur - 600));
        return true;
    }

    private TraitRuntimeHandler() {}

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(TraitRuntimeHandler::onServerTick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            ON_HIT_COOLDOWNS.clear();
            PACK_AGGRO_COOLDOWNS.clear();
            REACTIVE_COOLDOWNS.clear();
            WINDOWS.clearAll();
            BEHAVIOR_INDEX_CACHE.clear();
            LAND_DRY_TICKS.clear();
            OXIDATION_TICKS.clear();
            WAXED_OXIDATION.clear();
            PREV_FALL_SPEED.clear();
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
            REACTIVE_COOLDOWNS.keySet().removeIf(k -> k.playerId().equals(playerId));
            WINDOWS.clearPlayer(playerId);
            BEHAVIOR_INDEX_CACHE.remove(playerId);
            LAND_DRY_TICKS.remove(playerId);
            OXIDATION_TICKS.remove(playerId);
            WAXED_OXIDATION.remove(playerId);
            PREV_FALL_SPEED.remove(playerId);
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
            long now = victim.level().getGameTime();
            if (WINDOWS.isActiveWindow(victim.getUUID(), TimedWindow.SHELL_GUARD, now) && source.is(DamageTypeTags.IS_PROJECTILE)) {
                return false;
            }
            List<TraitBehavior.DamageModifierBehavior> damageMods = activeDamageModifiers(victim);
            for (TraitBehavior.DamageModifierBehavior mod : damageMods) {
                if ("wither_armor_phase".equals(mod.kind())
                        && victim.getHealth() <= victim.getMaxHealth() * 0.5f
                        && source.is(DamageTypeTags.IS_PROJECTILE)) {
                    return false;
                }
                if ("projectile_dodge_blink".equals(mod.kind())
                        && source.is(DamageTypeTags.IS_PROJECTILE)
                        && isReactiveReady(victim.getUUID(), BuiltInTraits.PROJECTILE_DODGE_BLINK, now, 60L)) {
                    if (tryRandomBlink(victim, (ServerLevel) victim.level(), 5)) {
                        recordReactive(victim.getUUID(), BuiltInTraits.PROJECTILE_DODGE_BLINK, now + 60L);
                        return false;
                    }
                }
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
            if (source.getDirectEntity() instanceof Snowball iceBall
                    && iceBall.entityTags().contains("biosplice_ice_ball")
                    && entity instanceof LivingEntity iceTarget
                    && iceTarget.isAlive()
                    && !iceTarget.isInvulnerable()
                    && iceTarget.level() instanceof ServerLevel iceLevel) {
                iceTarget.setTicksFrozen(Math.min(iceTarget.getTicksRequiredToFreeze() + 100, iceTarget.getTicksFrozen() + 120));
                iceTarget.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 0));
                iceTarget.hurtServer(iceLevel, iceLevel.damageSources().freeze(), 2.5f);
            }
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
            long now = level.getGameTime();
            List<TraitBehavior.DamageModifierBehavior> damageMods = activeDamageModifiers(victim);
            MorphSpeciesTraits.SpeciesProfile morphProfile = morphSpeciesProfileFor(morphContextFor(victim));

            if (source.getDirectEntity() instanceof Snowball
                    && !victim.isCreative()
                    && !victim.isSpectator()
                    && !morphProfile.hasWeakness(MorphSpeciesTraits.Weakness.SNOWBALL_VULNERABLE)) {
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
                    case "powder_snow_vulnerability" -> {
                        if (source.is(DamageTypeTags.IS_FREEZING) && !victim.isCreative() && !victim.isSpectator()) {
                            float bonus = mod.flatBonus() > 0.0f ? mod.flatBonus() : 3.0f;
                            victim.hurtServer(level, level.damageSources().generic(), bonus);
                        }
                    }
                    case "charged_overdrive" -> {
                        if (source.is(DamageTypeTags.IS_LIGHTNING)) {
                            WINDOWS.setUntil(victim.getUUID(), TimedWindow.CHARGED_OVERDRIVE, now + 600L);
                            victim.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 600, 1));
                            victim.heal(damageTaken * 0.75f);
                        }
                    }
                    case "resin_on_hit" -> {
                        if (source.getEntity() instanceof LivingEntity
                                && isReactiveReady(victim.getUUID(), BuiltInTraits.RESIN_ON_HIT, now, 120L)) {
                            recordReactive(victim.getUUID(), BuiltInTraits.RESIN_ON_HIT, now + 120L);
                            var resin = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("resin_clump"));
                            if (resin != Items.AIR) {
                                victim.spawnAtLocation(level, new ItemStack(resin));
                            }
                        }
                    }
                    case "damage_teleport_escape" -> {
                        if (victim.getHealth() <= victim.getMaxHealth() * 0.5f
                                && victim.getRandom().nextInt(4) == 0
                                && isReactiveReady(victim.getUUID(), BuiltInTraits.DAMAGE_TELEPORT_ESCAPE, now, 100L)) {
                            if (tryRandomBlink(victim, level, 8)) {
                                recordReactive(victim.getUUID(), BuiltInTraits.DAMAGE_TELEPORT_ESCAPE, now + 100L);
                            }
                        }
                    }
                    case "silverfish_swarm_call" -> {
                        if (source.getEntity() instanceof LivingEntity attacker
                                && !attacker.equals(victim)
                                && isReactiveReady(victim.getUUID(), BuiltInTraits.SILVERFISH_SWARM_CALL, now, 200L)) {
                            recordReactive(victim.getUUID(), BuiltInTraits.SILVERFISH_SWARM_CALL, now + 200L);
                            spawnAlliedSilverfish(victim, attacker, level);
                        }
                    }
                    case "play_dead_regen" -> {
                        if (victim.isInWater()
                                && victim.getHealth() <= victim.getMaxHealth() * 0.5f
                                && isReactiveReady(victim.getUUID(), BuiltInTraits.PLAY_DEAD_REGEN, now, 240L)) {
                            recordReactive(victim.getUUID(), BuiltInTraits.PLAY_DEAD_REGEN, now + 240L);
                            victim.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 120, 1));
                            victim.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 80, 0));
                            for (Mob mob : level.getEntitiesOfClass(Mob.class, AABB.ofSize(victim.position(), 16.0, 8.0, 16.0), Mob::isAlive)) {
                                if (mob.getTarget() == victim) {
                                    mob.setTarget(null);
                                }
                            }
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
        return behaviorIndexFor(player).passiveKinds().contains(kind);
    }

    public static boolean hasDamageBehaviorKind(Player player, String kind) {
        return behaviorIndexFor(player).damageKinds().contains(kind);
    }

    public static boolean hasSocialBehaviorKind(Player player, String kind) {
        return behaviorIndexFor(player).socialKinds().contains(kind);
    }

    static Set<String> activeSocialKindsFor(Player player) {
        return behaviorIndexFor(player).socialKinds();
    }

    public static void handleFoodConsumed(ServerPlayer player, ItemStack stack, FoodProperties food) {
        Set<String> social = activeSocialKinds(player);
        if (social.contains("cookie_lethality") && stack.is(Items.COOKIE)) {
            player.addEffect(new MobEffectInstance(MobEffects.POISON, 200, 3, true, true, true));
        }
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

    private static MorphTraitInheritance.MorphContext morphContextFor(Player player) {
        if (player.level().isClientSide()) {
            if (PlayerShape.getCurrentShape(player) instanceof LivingEntity entity) {
                Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
                return new MorphTraitInheritance.MorphContext.Morphed(id.toString(), entity.isBaby());
            }
            return MorphTraitInheritance.MorphContext.Unmorphed.INSTANCE;
        }
        if (MorphManager.activeMorph(player.getUUID()) instanceof MorphManager.ActiveMorph.Morphed(Identifier mobId, boolean baby)) {
            return new MorphTraitInheritance.MorphContext.Morphed(mobId.toString(), baby);
        }
        return MorphTraitInheritance.MorphContext.Unmorphed.INSTANCE;
    }

    private static MorphSpeciesTraits.SpeciesProfile morphSpeciesProfileFor(MorphTraitInheritance.MorphContext morph) {
        return morph instanceof MorphTraitInheritance.MorphContext.Morphed m
                ? MorphSpeciesTraits.forSpecies(m.mobPath())
                : MorphSpeciesTraits.SpeciesProfile.EMPTY;
    }

    public static TraitBehaviorIndex behaviorIndexFor(Player player) {
        PlayerTraitProfile profile = TraitAttachments.get(player);
        return behaviorIndexFor(player.getUUID(), profile, morphContextFor(player), TraitRegistry.instance());
    }

    private static TraitBehaviorIndex behaviorIndexFor(
            UUID playerId,
            PlayerTraitProfile profile,
            MorphTraitInheritance.MorphContext morph,
            TraitRegistry registry
    ) {
        CachedBehaviorIndex cached = BEHAVIOR_INDEX_CACHE.get(playerId);
        if (cached != null && cached.morph().equals(morph) && cached.profile().equals(profile)) {
            return cached.index();
        }
        TraitBehaviorIndex built = TraitBehaviorIndex.build(profile, morph, registry);
        BEHAVIOR_INDEX_CACHE.put(playerId, new CachedBehaviorIndex(profile, morph, built));
        return built;
    }

    public static Set<Identifier> activeTraitsFor(Player player) {
        return behaviorIndexFor(player).activeTraits();
    }

    private static List<TraitBehavior.DamageModifierBehavior> activeDamageModifiers(Player player) {
        return behaviorIndexFor(player).damageModifiers();
    }

    private static Set<String> activeSocialKinds(Player player) {
        return behaviorIndexFor(player).socialKinds();
    }

    private static boolean hasActiveAbilityKind(Player player, String kind) {
        return behaviorIndexFor(player).activeAbilityKinds().contains(kind);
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
                    case "axe_shield_cleave" -> {
                        if (attacker.level() instanceof ServerLevel sl) {
                            target.hurtServer(sl, sl.damageSources().playerAttack(attacker), 3.0f);
                        }
                        if (target instanceof Player tp && tp.isBlocking()) {
                            tp.getCooldowns().addCooldown(tp.getUseItem(), onHit.durationTicks());
                            tp.stopUsingItem();
                        }
                        yield true;
                    }
                    case "upward_fling_strike" -> {
                        target.push(0.0, 0.55, 0.0);
                        yield true;
                    }
                    case "burning_touch" -> {
                        if (attacker.isOnFire()) {
                            target.igniteForSeconds(4.0f);
                            yield true;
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
            MorphTraitInheritance.MorphContext morph = morphContextFor(player);
            boolean morphed = morph instanceof MorphTraitInheritance.MorphContext.Morphed;
            MorphSpeciesTraits.SpeciesProfile morphProfile = morphSpeciesProfileFor(morph);
            TraitBehaviorIndex index = behaviorIndexFor(player.getUUID(), profile, morph, registry);

            if (index.wallClimb() && player.horizontalCollision && !player.onGround()) {
                Vec3 v = player.getDeltaMovement();
                player.setDeltaMovement(v.x, Math.max(v.y, 0.2), v.z);
                player.needsSync = true;
            }
            if (index.heavySink()
                    && !morphProfile.hasWeakness(MorphSpeciesTraits.Weakness.HEAVY_SINK)
                    && player.isInWater()
                    && !player.isCreative()
                    && !player.isSpectator()) {
                Vec3 v = player.getDeltaMovement();
                player.setDeltaMovement(v.x, v.y - 0.035, v.z);
                player.needsSync = true;
            }
            if (index.lavaWalker() && player.isInLava()) {
                Vec3 v = player.getDeltaMovement();
                player.setDeltaMovement(v.x, Math.max(v.y, 0.08), v.z);
                player.needsSync = true;
            }
            if (index.lavaSwimSpeed() && player.isInLava()) {
                Vec3 look = player.getLookAngle().normalize();
                Vec3 v = player.getDeltaMovement();
                player.setDeltaMovement(v.x * 0.6 + look.x * 0.24, Math.max(v.y, 0.12), v.z * 0.6 + look.z * 0.24);
                player.needsSync = true;
            }
            if (index.ghastHoverGlide() && !player.onGround() && !player.isInWater() && player.isShiftKeyDown()) {
                Vec3 v = player.getDeltaMovement();
                player.setDeltaMovement(v.x * 1.03, Math.max(v.y, 0.02), v.z * 1.03);
                player.resetFallDistance();
                player.needsSync = true;
            }
            if (index.slimeBounce()) {
                if (!player.onGround()) {
                    PREV_FALL_SPEED.put(player.getUUID(), player.getDeltaMovement().y);
                } else {
                    Double prevVy = PREV_FALL_SPEED.remove(player.getUUID());
                    if (prevVy != null && prevVy < -0.45 && !player.isShiftKeyDown()) {
                        Vec3 v = player.getDeltaMovement();
                        player.setDeltaMovement(v.x, Math.min(1.05, -prevVy * 0.82), v.z);
                        player.resetFallDistance();
                        player.needsSync = true;
                        player.level().playSound(null, player.blockPosition(), SoundEvents.SLIME_JUMP, SoundSource.PLAYERS, 0.8f, 1.0f);
                    }
                }
            } else {
                PREV_FALL_SPEED.remove(player.getUUID());
            }
            boolean shellActive = WINDOWS.isActiveWindow(player.getUUID(), TimedWindow.SHELL_GUARD, player.level().getGameTime());
            if (index.projectileDeflection() || shellActive) {
                for (Projectile proj : player.level().getEntitiesOfClass(Projectile.class, AABB.ofSize(player.position().add(0, 1.0, 0), 3.2, 3.2, 3.2))) {
                    if (proj.getOwner() != player && proj.getDeltaMovement().lengthSqr() > 0.02) {
                        proj.setDeltaMovement(proj.getDeltaMovement().scale(-1.0));
                    }
                }
            }
            TraitEcologyRuntime.tickContinuous(player, profile, index, morphed, tick);

            if (tick % 20L != 0L) {
                continue;
            }

            syncAttributes(player, profile, index.activeTraits(), morphed, registry);
            syncVisionPostEffect(player, profile, registry);
            applyPeriodicBehaviors(player, players, profile, index, morphed, morphProfile, registry, tick);
        }
    }

    public static void syncTrainingScale(ServerPlayer player, Identifier candidateTraitId, float progress01, boolean committed) {
        if (MorphManager.activeMorphDna(player.getUUID()).isPresent()) {
            return;
        }
        TraitRegistry registry = TraitRegistry.instance();
        PlayerTraitProfile current = TraitAttachments.get(player);
        if (committed) {
            WINDOWS.clear(player.getUUID(), TimedWindow.SCALE_TRANSITION);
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
        WINDOWS.setUntil(player.getUUID(), TimedWindow.SCALE_TRANSITION, player.level().getGameTime() + 4L);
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

    private static void syncAttributes(ServerPlayer player, PlayerTraitProfile profile, Set<Identifier> active, boolean morphed, TraitRegistry registry) {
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
                } else if (!morphed && behavior instanceof TraitBehavior.BodyScaleBehavior scale) {
                    desiredScaleDelta = scale.scaleDelta();
                    hasBodyScale = true;
                }
            }
        }

        boolean animatingScale = WINDOWS.isActiveWindow(player.getUUID(), TimedWindow.SCALE_TRANSITION, player.level().getGameTime());
        if (!animatingScale) {
            WINDOWS.clear(player.getUUID(), TimedWindow.SCALE_TRANSITION);
            applyBodyScaleModifier(player, hasBodyScale, desiredScaleDelta);
        }

        for (TraitBehavior.AttributeBehavior attr : allAttributeBehaviors(registry)) {
            if (!desiredModifiers.contains(attr.modifierId())) {
                BuiltInRegistries.ATTRIBUTE.get(attr.attributeId()).ifPresent(holder -> {
                    AttributeInstance inst = player.getAttribute(holder);
                    if (inst != null && inst.hasModifier(attr.modifierId())) {
                        inst.removeModifier(attr.modifierId());
                    }
                });
            }
        }
    }

    private static List<TraitBehavior.AttributeBehavior> allAttributeBehaviors(TraitRegistry registry) {
        if (attributeBehaviorsCache instanceof AttributeBehaviorsCache.Loaded(var attrs)) {
            return attrs;
        }
        List<TraitBehavior.AttributeBehavior> collected = new ArrayList<>();
        for (TraitDefinition def : registry.allTraits()) {
            for (TraitBehavior behavior : def.behaviors()) {
                if (behavior instanceof TraitBehavior.AttributeBehavior attr) {
                    collected.add(attr);
                }
            }
        }
        List<TraitBehavior.AttributeBehavior> frozen = List.copyOf(collected);
        attributeBehaviorsCache = new AttributeBehaviorsCache.Loaded(frozen);
        return frozen;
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
            TraitBehaviorIndex index,
            boolean morphed,
            MorphSpeciesTraits.SpeciesProfile morphProfile,
            TraitRegistry registry,
            long tick
    ) {
        Set<Identifier> active = index.activeTraits();
        Set<String> passiveKinds = index.passiveKinds();
        Set<String> damageKinds = index.damageKinds();
        Set<String> socialKinds = index.socialKinds();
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
        if (passiveKinds.contains("weather_altitude_regen")
                && tick % 40L == 0L
                && player.getHealth() < player.getMaxHealth()
                && (player.isInWaterOrRain() || player.getY() >= 128.0)) {
            player.heal(1.0f);
        }
        if (passiveKinds.contains("weeping_angel_freeze") && !player.isCreative() && !player.isSpectator()) {
            boolean observed = isObservedByOtherPlayer(player, allPlayers);
            if (observed) {
                player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 35, 2, true, false, true));
                player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 35, 4, true, false, true));
                Vec3 v = player.getDeltaMovement();
                player.setDeltaMovement(0.0, v.y, 0.0);
                player.needsSync = true;
            } else {
                player.addEffect(new MobEffectInstance(MobEffects.SPEED, 35, 0, true, false, true));
            }
        }
        if (passiveKinds.contains("copper_oxidation_shell") && !player.isCreative() && !player.isSpectator()) {
            int ox = WAXED_OXIDATION.contains(player.getUUID())
                    ? OXIDATION_TICKS.getOrDefault(player.getUUID(), 0)
                    : OXIDATION_TICKS.merge(player.getUUID(), player.isInWaterOrRain() ? 40 : 20, (a, b) -> Math.min(2400, a + b));
            if (ox >= 1800) {
                player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 35, 1, true, false, true));
                player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 35, 1, true, false, true));
            } else if (ox >= 900) {
                player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 35, 0, true, false, true));
            }
        } else {
            OXIDATION_TICKS.remove(player.getUUID());
            WAXED_OXIDATION.remove(player.getUUID());
        }
        if (passiveKinds.contains("breath_of_nautilus_aura") && player.isUnderWater()) {
            player.setAirSupply(player.getMaxAirSupply());
            for (ServerPlayer ally : allPlayers) {
                if (!ally.equals(player)
                        && ally.level() == player.level()
                        && ally.isUnderWater()
                        && ally.distanceToSqr(player) <= 100.0) {
                    ally.setAirSupply(ally.getMaxAirSupply());
                }
            }
        }
        if (passiveKinds.contains("status_effect_immunity") && !player.getActiveEffects().isEmpty()) {
            for (MobEffectInstance inst : List.copyOf(player.getActiveEffects())) {
                if (!inst.isInfiniteDuration() && !inst.getEffect().value().isBeneficial()) {
                    player.removeEffect(inst.getEffect());
                }
            }
        }
        if (passiveKinds.contains("warped_fungus_phobia") && !player.isCreative() && !player.isSpectator()) {
            if (hasBlockNearby(player, 4, state -> state.is(Blocks.WARPED_FUNGUS) || state.is(Blocks.POTTED_WARPED_FUNGUS))) {
                player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 40, 0, true, false, true));
            }
        }
        if (passiveKinds.contains("soul_fire_phobia") && !player.isCreative() && !player.isSpectator()) {
            if (hasBlockNearby(player, 5, state -> state.is(Blocks.SOUL_FIRE)
                    || state.is(Blocks.SOUL_TORCH)
                    || state.is(Blocks.SOUL_WALL_TORCH)
                    || state.is(Blocks.SOUL_LANTERN)
                    || state.is(Blocks.SOUL_CAMPFIRE))) {
                player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 40, 0, true, false, true));
                player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 0, true, false, true));
            }
        }
        if (passiveKinds.contains("bee_pollination_aura") && tick % 40L == 0L && player.level() instanceof ServerLevel sl) {
            pollinateNearbyCrops(player, sl);
        }
        if (passiveKinds.contains("mob_radar_mimic") && tick % 80L == 0L) {
            LivingEntity nearestHostile = player.level().getEntitiesOfClass(
                    LivingEntity.class,
                    AABB.ofSize(player.position(), 40.0, 16.0, 40.0),
                    e -> e != player && e.isAlive() && e instanceof Enemy
            ).stream().min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(player))).orElse(null);
            if (nearestHostile != null) {
                nearestHostile.addEffect(new MobEffectInstance(MobEffects.GLOWING, 40, 0, true, false, false));
                player.level().playSound(null, player.blockPosition(), SoundEvents.PARROT_AMBIENT, SoundSource.PLAYERS, 0.5f, 1.25f);
            }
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
                && !morphProfile.hasWeakness(MorphSpeciesTraits.Weakness.SUNBURN)
                && !player.isCreative()
                && !player.isSpectator()
                && !player.isInWaterOrRain()
                && player.level().isBrightOutside()
                && player.level().canSeeSky(BlockPos.containing(player.getX(), player.getEyeY(), player.getZ()))
                && player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
            player.igniteForSeconds(3.0f);
        }
        if (damageKinds.contains("water_sensitivity")
                && !morphProfile.hasWeakness(MorphSpeciesTraits.Weakness.WATER_SENSITIVE)
                && !player.isCreative()
                && !player.isSpectator()
                && player.isInWaterOrRain()) {
            player.hurtServer((ServerLevel) player.level(), player.level().damageSources().drown(), 1.0f);
        }
        if (damageKinds.contains("heat_melt")
                && !morphProfile.hasWeakness(MorphSpeciesTraits.Weakness.HEAT_MELT)
                && !player.isCreative()
                && !player.isSpectator()
                && player.level().getBiome(player.blockPosition()).value().getBaseTemperature() >= 1.5f) {
            player.hurtServer((ServerLevel) player.level(), player.level().damageSources().onFire(), 1.0f);
        }
        boolean morphOwnsDehydration = morphProfile.hasWeakness(MorphSpeciesTraits.Weakness.LAND_DEHYDRATION_SHORT)
                || morphProfile.hasWeakness(MorphSpeciesTraits.Weakness.LAND_DEHYDRATION_LONG);
        if ((passiveKinds.contains("land_dehydration") || damageKinds.contains("land_dehydration"))
                && !morphOwnsDehydration
                && !player.isCreative()
                && !player.isSpectator()) {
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

    private static boolean isReactiveReady(UUID playerId, Identifier traitId, long now, long cooldownTicks) {
        long readyAt = REACTIVE_COOLDOWNS.getOrDefault(new PlayerTraitKey(playerId, traitId), 0L);
        return now >= readyAt || now < readyAt - cooldownTicks;
    }

    private static void recordReactive(UUID playerId, Identifier traitId, long readyAt) {
        REACTIVE_COOLDOWNS.put(new PlayerTraitKey(playerId, traitId), readyAt);
    }

    private static boolean tryRandomBlink(ServerPlayer player, ServerLevel level, int radius) {
        for (int attempt = 0; attempt < 8; attempt++) {
            double dx = (player.getRandom().nextDouble() * 2.0 - 1.0) * radius;
            double dz = (player.getRandom().nextDouble() * 2.0 - 1.0) * radius;
            BlockPos dest = BlockPos.containing(player.getX() + dx, player.getY(), player.getZ() + dz);
            if (level.getBlockState(dest).getCollisionShape(level, dest).isEmpty()
                    && level.getBlockState(dest.above()).getCollisionShape(level, dest.above()).isEmpty()) {
                player.teleportTo(dest.getX() + 0.5, dest.getY(), dest.getZ() + 0.5);
                level.sendParticles(ParticleTypes.PORTAL, dest.getX() + 0.5, dest.getY() + 0.8, dest.getZ() + 0.5, 14, 0.3, 0.4, 0.3, 0.08);
                level.playSound(null, dest, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.9f, 1.1f);
                return true;
            }
        }
        return false;
    }

    private static void spawnAlliedSilverfish(ServerPlayer victim, LivingEntity attacker, ServerLevel level) {
        String summonTag = "biosplice_summon:" + victim.getUUID();
        var sfType = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace("silverfish"));
        for (int i = 0; i < 2; i++) {
            if (sfType != null && sfType.create(level, EntitySpawnReason.MOB_SUMMONED) instanceof Silverfish sf) {
                sf.setPos(victim.getX() + (i == 0 ? 0.8 : -0.8), victim.getY() + 0.2, victim.getZ());
                sf.addTag(summonTag);
                sf.setTarget(attacker);
                level.addFreshEntity(sf);
            }
        }
        level.playSound(null, victim.blockPosition(), SoundEvents.SILVERFISH_AMBIENT, SoundSource.PLAYERS, 1.0f, 1.0f);
    }

    private static boolean isObservedByOtherPlayer(ServerPlayer subject, List<ServerPlayer> allPlayers) {
        Vec3 subjectEye = subject.getEyePosition();
        for (ServerPlayer other : allPlayers) {
            if (other == subject || other.level() != subject.level() || other.isSpectator()) {
                continue;
            }
            if (other.distanceToSqr(subject) > 576.0) {
                continue;
            }
            Vec3 toSubject = subjectEye.subtract(other.getEyePosition());
            if (toSubject.lengthSqr() < 1e-4) {
                continue;
            }
            if (other.getLookAngle().normalize().dot(toSubject.normalize()) > 0.92 && other.hasLineOfSight(subject)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasBlockNearby(ServerPlayer player, int radius, java.util.function.Predicate<BlockState> predicate) {
        BlockPos center = player.blockPosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -2; dy <= 2; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (predicate.test(player.level().getBlockState(cursor))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void pollinateNearbyCrops(ServerPlayer player, ServerLevel level) {
        BlockPos center = player.blockPosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    BlockState state = level.getBlockState(cursor);
                    if (state.getBlock() instanceof CropBlock crop && !crop.isMaxAge(state)) {
                        level.setBlock(cursor, crop.getStateForAge(crop.getAge(state) + 1), 2);
                        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, cursor.getX() + 0.5, cursor.getY() + 0.6, cursor.getZ() + 0.5, 3, 0.25, 0.2, 0.25, 0.02);
                        return;
                    }
                }
            }
        }
    }
}

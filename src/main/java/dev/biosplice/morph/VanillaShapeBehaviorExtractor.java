package dev.biosplice.morph;

import org.jspecify.annotations.Nullable;
import com.google.common.collect.ImmutableMap;
import dev.biosplice.mixin.AvoidEntityGoalAccessor;
import dev.biosplice.mixin.BrainAccessor;
import dev.biosplice.mixin.TemptGoalAccessor;
import dev.biosplice.mixin.TemptingSensorAccessor;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.sensing.Sensor;
import net.minecraft.world.entity.ai.sensing.TemptingSensor;
import dev.biosplice.mixin.VillagerHostilesSensorAccessor;
import dev.tocraft.walkers.api.PlayerShape;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ItemSteerable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.entity.monster.Zoglin;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

public final class VanillaShapeBehaviorExtractor {
    private static final double PIGLIN_AVOID_DISTANCE = 8.0;

    private VanillaShapeBehaviorExtractor() {}

    @org.jspecify.annotations.NullMarked
    public sealed interface SteerLure permits SteerLure.None, SteerLure.Required {
        enum None implements SteerLure {
            INSTANCE
        }

        record Required(Item item) implements SteerLure {
            public int boostDurabilityCost() {
                return item == Items.WARPED_FUNGUS_ON_A_STICK ? 1 : 7;
            }

            public SoundEvent boostSound() {
                return item == Items.WARPED_FUNGUS_ON_A_STICK ? SoundEvents.STRIDER_HAPPY : SoundEvents.PIG_SADDLE.value();
            }
        }
    }

    public sealed interface ShapePresence {
        enum None implements ShapePresence { INSTANCE }

        record Active(LivingEntity entity) implements ShapePresence {}
    }

    public static SteerLure requiredSteerLure(ShapePresence shape, String mobPath) {
        if (shape instanceof ShapePresence.Active(LivingEntity entity)) {
            if (entity instanceof Pig || "pig".equals(mobPath)) {
                return new SteerLure.Required(Items.CARROT_ON_A_STICK);
            }
            if (entity instanceof Strider || "strider".equals(mobPath)) {
                return new SteerLure.Required(Items.WARPED_FUNGUS_ON_A_STICK);
            }
            if (entity instanceof ItemSteerable) {
                return new SteerLure.Required(Items.CARROT_ON_A_STICK);
            }
            return SteerLure.None.INSTANCE;
        }
        if ("pig".equals(mobPath)) {
            return new SteerLure.Required(Items.CARROT_ON_A_STICK);
        }
        if ("strider".equals(mobPath)) {
            return new SteerLure.Required(Items.WARPED_FUNGUS_ON_A_STICK);
        }
        return SteerLure.None.INSTANCE;
    }

    public static List<PhobiaRule.ThreatPoint> collectAvoidThreats(
            Level level,
            Player subject,
            ShapePresence shape,
            String mobPath
    ) {
        List<PhobiaRule.ThreatPoint> threats = new ArrayList<>();
        List<AvoidClassSpec> avoidSpecs = new ArrayList<>();
        double maxRadius = 0.0;

        if (shape instanceof ShapePresence.Active(LivingEntity entity) && entity instanceof Mob mob) {
            for (WrappedGoal wrapped : mob.getGoalSelector().getAvailableGoals()) {
                if (wrapped.getGoal() instanceof AvoidEntityGoal<?> avoid) {
                    AvoidEntityGoalAccessor accessor = (AvoidEntityGoalAccessor) avoid;
                    float dist = accessor.biosplice$getMaxDist();
                    if (accessor.biosplice$getAvoidClass() instanceof Class<?> avoidClass
                            && !Player.class.isAssignableFrom(avoidClass)
                            && dist > 0.0f) {
                        avoidSpecs.add(new AvoidClassSpec(avoidClass, dist));
                        maxRadius = Math.max(maxRadius, dist);
                    }
                }
            }
        }

        ImmutableMap<EntityType<?>, Float> villagerHostiles = ImmutableMap.of();
        if (shape instanceof ShapePresence.Active(LivingEntity entity) && entity instanceof Villager) {
            villagerHostiles = VillagerHostilesSensorAccessor.biosplice$getAcceptableDistances();
            for (Float d : villagerHostiles.values()) {
                if (d instanceof Float dist) {
                    maxRadius = Math.max(maxRadius, dist);
                }
            }
        }

        boolean isPiglin = shape instanceof ShapePresence.Active(LivingEntity entity) && entity instanceof AbstractPiglin;
        if (isPiglin) {
            maxRadius = Math.max(maxRadius, PIGLIN_AVOID_DISTANCE);
        }

        PhobiaRule fallback = MorphSpeciesTraits.forSpecies(mobPath).phobia();
        if (fallback.isActive()) {
            maxRadius = Math.max(maxRadius, fallback.keepDistance());
        }

        if (maxRadius <= 0.0) {
            return threats;
        }

        AABB scan = subject.getBoundingBox().inflate(maxRadius);
        for (Mob candidate : level.getEntitiesOfClass(Mob.class, scan, Mob::isAlive)) {
            double dist = matchThreatDistance(candidate, avoidSpecs, villagerHostiles, isPiglin, fallback);
            if (dist > 0.0) {
                threats.add(new PhobiaRule.ThreatPoint(candidate.position(), dist));
            }
        }
        for (Player other : level.getEntitiesOfClass(Player.class, scan, p -> p != subject && p.isAlive() && !p.isSpectator())) {
            if (!(PlayerShape.getCurrentShape(other) instanceof LivingEntity otherShape)) {
                continue;
            }
            double dist = matchThreatDistance(otherShape, avoidSpecs, villagerHostiles, isPiglin, fallback);
            if (dist > 0.0) {
                threats.add(new PhobiaRule.ThreatPoint(other.position(), dist));
            }
        }
        return threats;
    }

    private static double matchThreatDistance(
            LivingEntity candidate,
            List<AvoidClassSpec> avoidSpecs,
            ImmutableMap<EntityType<?>, Float> villagerHostiles,
            boolean isPiglin,
            PhobiaRule fallback
    ) {
        double matched = 0.0;
        for (AvoidClassSpec spec : avoidSpecs) {
            if (spec.avoidClass().isInstance(candidate)) {
                matched = Math.max(matched, spec.maxDist());
            }
        }
        if (!villagerHostiles.isEmpty() && villagerHostiles.get(candidate.getType()) instanceof Float d && d > 0.0f) {
            matched = Math.max(matched, d);
        }
        if (isPiglin && (candidate instanceof ZombifiedPiglin || candidate instanceof Zoglin)) {
            matched = Math.max(matched, PIGLIN_AVOID_DISTANCE);
        }
        if (fallback.isActive()) {
            String candidatePath = BuiltInRegistries.ENTITY_TYPE.getKey(candidate.getType()).getPath();
            if (fallback.fears(candidatePath)) {
                matched = Math.max(matched, fallback.keepDistance());
            }
        }
        return matched;
    }

    public static List<Vec3> collectTemptLures(Level level, Player subject, ShapePresence shape) {
        List<Vec3> lures = new ArrayList<>();
        if (!(shape instanceof ShapePresence.Active(LivingEntity activeShape))) {
            return lures;
        }
        List<Predicate<ItemStack>> itemPredicates = new ArrayList<>();
        if (activeShape instanceof Mob mob) {
            for (WrappedGoal wrapped : mob.getGoalSelector().getAvailableGoals()) {
                if (wrapped.getGoal() instanceof TemptGoal tempt
                        && ((TemptGoalAccessor) tempt).biosplice$getItems() instanceof Predicate<ItemStack> pred) {
                    itemPredicates.add(pred);
                }
            }
            if (activeShape instanceof PathfinderMob pathfinder) {
                for (Sensor<?> sensor : ((BrainAccessor) mob.getBrain()).biosplice$getSensors().values()) {
                    if (sensor instanceof TemptingSensor temptingSensor
                            && ((TemptingSensorAccessor) temptingSensor).biosplice$getTemptations() instanceof java.util.function.BiPredicate<PathfinderMob, ItemStack> pred) {
                        itemPredicates.add(stack -> pred.test(pathfinder, stack));
                    }
                }
            }
        }
        if (itemPredicates.isEmpty() && activeShape instanceof Animal animal) {
            itemPredicates.add(animal::isFood);
        }
        if (itemPredicates.isEmpty()) {
            return lures;
        }
        AABB scan = subject.getBoundingBox().inflate(TemptRule.DEFAULT.pullDistance());
        for (Player other : level.getEntitiesOfClass(Player.class, scan, p -> p != subject && p.isAlive() && !p.isSpectator())) {
            if (matchesAny(itemPredicates, other.getMainHandItem()) || matchesAny(itemPredicates, other.getOffhandItem())) {
                lures.add(other.position());
            }
        }
        return lures;
    }

    private static boolean matchesAny(List<Predicate<ItemStack>> predicates, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        for (Predicate<ItemStack> pred : predicates) {
            if (pred.test(stack)) {
                return true;
            }
        }
        return false;
    }

    private record AvoidClassSpec(Class<?> avoidClass, double maxDist) {}
}

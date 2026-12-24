package dev.biosplice.domain.trait;

import dev.biosplice.morph.PhobiaRule;

import java.util.HashSet;
import java.util.Set;

public final class TraitEcologyRules {
    public static final double DEFAULT_PHOBIA_KEEP_DISTANCE = 6.5;
    public static final float PREDATOR_BONUS_DAMAGE = 3.0f;
    public static final float RIVALRY_BONUS_DAMAGE = 3.0f;
    public static final int EGG_LAY_INTERVAL_TICKS = 2400;
    public static final long MILK_COOLDOWN_TICKS = 600L;

    private static final Set<String> FOX_PREY = Set.of(
            "chicken", "rabbit", "cod", "salmon", "tropical_fish"
    );

    private static final Set<String> WOLF_PREY = Set.of(
            "sheep", "rabbit", "fox", "skeleton", "stray", "bogged", "wither_skeleton"
    );

    private static final Set<String> PIGLIN_RIVALS = Set.of(
            "piglin", "piglin_brute"
    );

    private static final Set<String> BOSS_MOBS = Set.of(
            "wither", "ender_dragon", "warden", "elder_guardian"
    );

    private TraitEcologyRules() {}

    public static PhobiaRule phobiaRuleFor(Set<String> socialKinds) {
        Set<String> feared = new HashSet<>();
        if (socialKinds.contains("wolf_phobia")) {
            feared.add("wolf");
        }
        if (socialKinds.contains("feline_phobia")) {
            feared.add("cat");
            feared.add("ocelot");
        }
        if (socialKinds.contains("armadillo_phobia")) {
            feared.add("armadillo");
        }
        if (socialKinds.contains("zombified_piglin_phobia")) {
            feared.add("zombified_piglin");
        }
        if (feared.isEmpty()) {
            return PhobiaRule.NONE;
        }
        return new PhobiaRule(feared, DEFAULT_PHOBIA_KEEP_DISTANCE, PhobiaRule.DEFAULT_MAX_PUSH_SPEED);
    }

    public static boolean isFoxPrey(String mobPath, boolean baby, boolean inWater) {
        if (FOX_PREY.contains(mobPath)) {
            return true;
        }
        return baby && "turtle".equals(mobPath) && !inWater;
    }

    public static boolean isWolfPrey(String mobPath, boolean baby) {
        if (WOLF_PREY.contains(mobPath)) {
            return true;
        }
        return baby && "turtle".equals(mobPath);
    }

    public static boolean isPiglinRival(String mobPath) {
        return PIGLIN_RIVALS.contains(mobPath);
    }

    public static boolean isWitherRival(String mobPath) {
        return "wither_skeleton".equals(mobPath);
    }

    public static boolean isBossMob(String mobPath) {
        return BOSS_MOBS.contains(mobPath);
    }

    public static float bonusDamageAgainst(
            Set<String> socialKinds,
            String targetMobPath,
            boolean targetBaby,
            boolean targetInWater
    ) {
        float bonus = 0.0f;
        if (socialKinds.contains("fox_predator") && isFoxPrey(targetMobPath, targetBaby, targetInWater)) {
            bonus += PREDATOR_BONUS_DAMAGE;
        }
        if (socialKinds.contains("wolf_predator") && isWolfPrey(targetMobPath, targetBaby)) {
            bonus += PREDATOR_BONUS_DAMAGE;
        }
        if (socialKinds.contains("piglin_rivalry") && isPiglinRival(targetMobPath)) {
            bonus += RIVALRY_BONUS_DAMAGE;
        }
        if (socialKinds.contains("wither_rivalry") && isWitherRival(targetMobPath)) {
            bonus += RIVALRY_BONUS_DAMAGE;
        }
        return bonus;
    }

    public static boolean shouldFlopOnLand(SpinePosture posture, boolean inWaterOrRain, boolean onGround) {
        return posture == SpinePosture.LATERAL && !inWaterOrRain && onGround;
    }

    public static boolean shouldTrampleFoliage(boolean hasTrampleTrait, boolean sprinting, boolean ramCharging) {
        return hasTrampleTrait && (sprinting || ramCharging);
    }

    public static int packSlotsForLevel(TraitLevel level) {
        return switch (level.value()) {
            case 1 -> 15;
            case 2 -> 21;
            default -> 27;
        };
    }

    public static boolean isArrowInfusableStrike(String kind) {
        return switch (kind) {
            case "poison_strike", "frostbite_strike", "wither_strike", "weakness_strike" -> true;
            default -> false;
        };
    }
}

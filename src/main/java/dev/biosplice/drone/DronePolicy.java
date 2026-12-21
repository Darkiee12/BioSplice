package dev.biosplice.drone;

import java.util.Locale;
import java.util.Set;

public final class DronePolicy {
    public static final float MAX_DOORWAY_CARRY_WIDTH = 0.85f;
    public static final float MAX_DOORWAY_CARRY_HEIGHT = 1.75f;
    public static final float MAX_SHRINK_THRESHOLD = 2.0f;
    public static final float MIN_TRANSIT_SCALE = 0.25f;

    private static final Set<String> HEADLESS_MOBS = Set.of(
            "slime",
            "magma_cube",
            "bee",
            "silverfish",
            "endermite",
            "guardian",
            "elder_guardian",
            "ghast",
            "shulker",
            "squid",
            "glow_squid",
            "pufferfish",
            "cod",
            "salmon",
            "tropical_fish",
            "tadpole",
            "blaze",
            "breeze"
    );

    private static final Set<String> BOSS_MOBS = Set.of(
            "warden",
            "wither",
            "ender_dragon",
            "elder_guardian"
    );

    private DronePolicy() {
    }

    public enum TargetRejectionReason {
        BOSS_ENTITY,
        NAMETAGGED,
        TAMED,
        DNA_MISMATCH,
        OWNER_PROTECTED,
        CHAMBER_TOO_SMALL,
        NO_SLOWNESS_POTION
    }

    public sealed interface TargetEligibility permits TargetEligibility.Allowed, TargetEligibility.Rejected {
        record Allowed() implements TargetEligibility {
        }

        record Rejected(TargetRejectionReason reason) implements TargetEligibility {
        }
    }

    public static TargetEligibility evaluateTargetEligibility(
            boolean isBoss,
            boolean hasCustomName,
            boolean isTamed,
            boolean dnaMatches,
            boolean isOwnerProtected,
            boolean chamberFits,
            boolean hasSlownessPotion
    ) {
        if (!hasSlownessPotion) {
            return new TargetEligibility.Rejected(TargetRejectionReason.NO_SLOWNESS_POTION);
        }
        if (isBoss) {
            return new TargetEligibility.Rejected(TargetRejectionReason.BOSS_ENTITY);
        }
        if (hasCustomName) {
            return new TargetEligibility.Rejected(TargetRejectionReason.NAMETAGGED);
        }
        if (isTamed) {
            return new TargetEligibility.Rejected(TargetRejectionReason.TAMED);
        }
        if (isOwnerProtected) {
            return new TargetEligibility.Rejected(TargetRejectionReason.OWNER_PROTECTED);
        }
        if (!dnaMatches) {
            return new TargetEligibility.Rejected(TargetRejectionReason.DNA_MISMATCH);
        }
        if (!chamberFits) {
            return new TargetEligibility.Rejected(TargetRejectionReason.CHAMBER_TOO_SMALL);
        }
        return new TargetEligibility.Allowed();
    }

    public static boolean isBossSpecies(String mobPath) {
        if (mobPath == null) {
            return false;
        }
        return BOSS_MOBS.contains(mobPath.toLowerCase(Locale.ROOT));
    }

    public static DroneMissionState.GripMode resolveGripMode(String mobPath) {
        if (mobPath == null || mobPath.isBlank()) {
            return DroneMissionState.GripMode.STASIS_HELMET;
        }
        String norm = mobPath.toLowerCase(Locale.ROOT);
        if (HEADLESS_MOBS.contains(norm)) {
            return DroneMissionState.GripMode.CENTER_ROBOTIC_ARM;
        }
        return DroneMissionState.GripMode.STASIS_HELMET;
    }

    public static float computeTransitScale(float entityWidth, float entityHeight) {
        if (!Float.isFinite(entityWidth) || !Float.isFinite(entityHeight) || entityWidth <= 0.0f || entityHeight <= 0.0f) {
            return 1.0f;
        }
        if (entityWidth <= MAX_DOORWAY_CARRY_WIDTH && entityHeight <= MAX_DOORWAY_CARRY_HEIGHT) {
            return 1.0f;
        }
        float scaleW = entityWidth > MAX_DOORWAY_CARRY_WIDTH ? (MAX_DOORWAY_CARRY_WIDTH / entityWidth) : 1.0f;
        float scaleH = entityHeight > MAX_DOORWAY_CARRY_HEIGHT ? (MAX_DOORWAY_CARRY_HEIGHT / entityHeight) : 1.0f;
        return Math.clamp(Math.min(scaleW, scaleH), MIN_TRANSIT_SCALE, 1.0f);
    }

    public static boolean requiresTransitShrink(float entityWidth, float entityHeight) {
        return computeTransitScale(entityWidth, entityHeight) < 0.99f;
    }

    public static boolean isSlownessEffectPath(String effectPath) {
        return effectPath != null && "slowness".equals(effectPath.toLowerCase(Locale.ROOT));
    }

    public static boolean hasSlownessEffect(Iterable<String> effectPaths) {
        if (effectPaths == null) {
            return false;
        }
        for (String path : effectPaths) {
            if (isSlownessEffectPath(path)) {
                return true;
            }
        }
        return false;
    }
}

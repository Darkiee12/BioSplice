package dev.biosplice.compat.cobblemon;

import java.util.function.Predicate;

public enum CobblemonMotionPose {
    STAND,
    WALK,
    SWIM,
    FLOAT,
    FLY,
    HOVER,
    GLIDE,
    SLEEP;

    public record MotionSnapshot(
            boolean sleeping,
            boolean inWater,
            boolean fallFlying,
            boolean creativeAirborne,
            double displacementHorizontalSq,
            double velocityHorizontalSq,
            float walkAnimationSpeed
    ) {
        public boolean isMoving() {
            return displacementHorizontalSq > 0.0001
                    || velocityHorizontalSq > 0.0002
                    || walkAnimationSpeed > 0.03f;
        }
    }

    public record Resolution(CobblemonMotionPose pose, boolean moving, boolean flying) {}

    public static Resolution resolve(MotionSnapshot snapshot) {
        boolean moving = snapshot.isMoving();
        if (snapshot.sleeping()) {
            return new Resolution(SLEEP, false, false);
        }
        if (snapshot.inWater()) {
            return new Resolution(moving ? SWIM : FLOAT, moving, false);
        }
        if (snapshot.fallFlying()) {
            return new Resolution(GLIDE, moving, true);
        }
        if (snapshot.creativeAirborne()) {
            return new Resolution(moving ? FLY : HOVER, moving, true);
        }
        return new Resolution(moving ? WALK : STAND, moving, false);
    }

    public static CobblemonMotionPose resolveSupported(CobblemonMotionPose desired, Predicate<CobblemonMotionPose> supported) {
        if (desired == null) {
            throw new IllegalArgumentException("desired pose must not be null");
        }
        if (supported == null) {
            throw new IllegalArgumentException("supported predicate must not be null");
        }
        if (supported.test(desired)) {
            return desired;
        }
        return switch (desired) {
            case GLIDE -> firstSupported(supported, FLY, WALK, STAND);
            case FLY -> firstSupported(supported, WALK, STAND);
            case HOVER -> firstSupported(supported, FLOAT, STAND);
            case SWIM -> firstSupported(supported, WALK, STAND);
            case FLOAT, WALK, SLEEP -> firstSupported(supported, STAND);
            case STAND -> STAND;
        };
    }

    private static CobblemonMotionPose firstSupported(Predicate<CobblemonMotionPose> supported, CobblemonMotionPose... candidates) {
        for (CobblemonMotionPose candidate : candidates) {
            if (supported.test(candidate)) {
                return candidate;
            }
        }
        return STAND;
    }

    public static float resolveEffectiveWalkSpeed(float walkAnimSpeed, double displacementHorizontalSq) {
        float clamped = Math.max(0.0f, Math.min(1.0f, walkAnimSpeed));
        if (clamped >= 0.02f || displacementHorizontalSq <= 0.0001) {
            return clamped;
        }
        float fromDisplacement = (float) Math.sqrt(displacementHorizontalSq) * 4.0f;
        return Math.max(clamped, Math.min(1.0f, fromDisplacement));
    }
}

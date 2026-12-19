package dev.biosplice.morph;

import dev.biosplice.block.BioFusionControllerBlockEntity;

public final class RestraintRigKinematics {
    public enum ClampArchetype {
        HUMANOID_ARM,
        QUADRUPED_FORELEG,
        TORSO_CLAMP
    }

    public record ArmRigState(
            float preScanProgress,
            float scanYNormalized,
            boolean stripClothes,
            float boxExtend,
            float boxLatch,
            float tubeSlide,
            float pinDepth
    ) {
        public static final ArmRigState IDLE = new ArmRigState(0.0f, 0.0f, false, 0.0f, 0.0f, 0.0f, 0.0f);
    }

    public record BoxDimensions(float halfX, float halfY, float halfZ) {}

    private RestraintRigKinematics() {}

    public static ArmRigState evaluatePodRig(MorphPhase phase, TransformStage stage, int elapsedTicks, float stabilizeProgress) {
        if (phase == null || phase == MorphPhase.IDLE || phase == MorphPhase.MORPHED || phase == MorphPhase.FAILED) {
            return ArmRigState.IDLE;
        }
        if (phase == MorphPhase.LOCKING && stage == TransformStage.LOCKING) {
            float lockFrac = clamp01(elapsedTicks / TransformProgressEngine.LOCK_BASE_TICKS);
            return evaluateLockFraction(lockFrac);
        }
        if (phase == MorphPhase.STABILIZING) {
            float s = clamp01(stabilizeProgress);
            float pin = 1.0f - range01(s, 0.00f, 0.24f);
            float tube = 1.0f - easeInOut(range01(s, 0.24f, 0.50f));
            float latch = 1.0f - range01(s, 0.50f, 0.62f);
            float box = 1.0f - easeInOut(range01(s, 0.56f, 0.86f));
            boolean strip = s < 0.88f;
            return new ArmRigState(0.0f, 0.0f, strip, box, latch, tube, pin);
        }
        return new ArmRigState(0.0f, 0.0f, true, 1.0f, 1.0f, 1.0f, 1.0f);
    }

    public static ArmRigState evaluateFusionRig(int stage, float stageTicks, int lockEnd, int totalTicks) {
        if (stage == BioFusionControllerBlockEntity.STAGE_IDLE) {
            return ArmRigState.IDLE;
        }
        if (stage == BioFusionControllerBlockEntity.STAGE_DUAL_LOCK) {
            float lockFrac = clamp01(stageTicks / Math.max(1.0f, lockEnd));
            return evaluateLockFraction(lockFrac);
        }
        if (stage == BioFusionControllerBlockEntity.STAGE_LIVE_GRAFTING) {
            float retractWindow = 36.0f;
            float retractStart = Math.max(0.0f, totalTicks - retractWindow);
            if (stageTicks >= retractStart) {
                float s = clamp01((stageTicks - retractStart) / retractWindow);
                float pin = 1.0f - range01(s, 0.00f, 0.28f);
                float tube = 1.0f - easeInOut(range01(s, 0.28f, 0.56f));
                float latch = 1.0f - range01(s, 0.56f, 0.68f);
                float box = 1.0f - easeInOut(range01(s, 0.60f, 0.96f));
                return new ArmRigState(0.0f, 0.0f, s < 0.92f, box, latch, tube, pin);
            }
        }
        return new ArmRigState(0.0f, 0.0f, true, 1.0f, 1.0f, 1.0f, 1.0f);
    }

    public static ClampArchetype classifyArchetype(boolean isHumanoid, boolean isQuadruped, boolean isLimbless) {
        if (isLimbless) {
            return ClampArchetype.TORSO_CLAMP;
        }
        if (isQuadruped) {
            return ClampArchetype.QUADRUPED_FORELEG;
        }
        if (isHumanoid) {
            return ClampArchetype.HUMANOID_ARM;
        }
        return ClampArchetype.TORSO_CLAMP;
    }

    public static BoxDimensions computeBoxDimensions(ClampArchetype archetype, float bbWidth, float bbHeight, boolean slimArm) {
        float safeW = Math.max(0.25f, Math.min(3.5f, Float.isFinite(bbWidth) ? bbWidth : 0.6f));
        float safeH = Math.max(0.25f, Math.min(4.5f, Float.isFinite(bbHeight) ? bbHeight : 1.8f));
        ClampArchetype resolved = archetype != null ? archetype : ClampArchetype.HUMANOID_ARM;
        return switch (resolved) {
            case HUMANOID_ARM -> {
                float scale = Math.max(0.65f, Math.min(1.85f, safeW / 0.6f));
                float hx = (slimArm ? 0.145f : 0.175f) * scale;
                float hy = 0.175f * Math.max(0.75f, Math.min(1.65f, safeH / 1.8f));
                float hz = 0.175f * scale;
                yield new BoxDimensions(hx, hy, hz);
            }
            case QUADRUPED_FORELEG -> {
                float scale = Math.max(0.55f, Math.min(1.70f, safeW / 0.85f));
                yield new BoxDimensions(0.115f * scale, 0.105f * scale, 0.125f * scale);
            }
            case TORSO_CLAMP -> {
                float halfFlank = Math.max(0.14f, Math.min(0.42f, safeW * 0.36f));
                float halfTall = Math.max(0.10f, Math.min(0.28f, safeH * 0.16f));
                yield new BoxDimensions(halfFlank, halfTall, halfFlank * 0.78f);
            }
        };
    }

    public static BoxDimensions computeHumanoidLegCuffDimensions(float bbWidth, float bbHeight) {
        float safeW = Math.max(0.25f, Math.min(3.5f, Float.isFinite(bbWidth) ? bbWidth : 0.6f));
        float safeH = Math.max(0.25f, Math.min(4.5f, Float.isFinite(bbHeight) ? bbHeight : 1.8f));
        float scale = Math.max(0.65f, Math.min(1.85f, safeW / 0.6f));
        float hScale = Math.max(0.70f, Math.min(1.65f, safeH / 1.8f));
        return new BoxDimensions(0.128f * scale, 0.068f * hScale, 0.128f * scale);
    }

    private static ArmRigState evaluateLockFraction(float lockFrac) {
        float preScan = range01(lockFrac, 0.00f, 0.42f);
        boolean strip = lockFrac >= 0.14f;
        float boxExtend = easeOutCubic(range01(lockFrac, 0.34f, 0.72f));
        float boxLatch = range01(lockFrac, 0.66f, 0.78f);
        float tubeSlide = easeInOut(range01(lockFrac, 0.74f, 0.90f));
        float pinDepth = range01(lockFrac, 0.88f, 1.00f);
        return new ArmRigState(preScan, preScan, strip, boxExtend, boxLatch, tubeSlide, pinDepth);
    }

    private static float clamp01(float v) {
        if (!Float.isFinite(v)) {
            return 0.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, v));
    }

    private static float range01(float v, float start, float end) {
        if (end <= start) {
            return v >= end ? 1.0f : 0.0f;
        }
        return clamp01((v - start) / (end - start));
    }

    private static float easeOutCubic(float t) {
        float inv = 1.0f - t;
        return 1.0f - inv * inv * inv;
    }

    private static float easeInOut(float t) {
        return t * t * (3.0f - 2.0f * t);
    }
}

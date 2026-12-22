package dev.biosplice.morph;

import org.jspecify.annotations.NullMarked;

@NullMarked
public final class PodCameraCinematics {
    private PodCameraCinematics() {
    }

    public record CameraSample(
            float fovOffsetDeg,
            float eyeHeightOffsetBlocks,
            float dutchRollDeg,
            float wobbleX,
            float wobbleY,
            float wobbleZ
    ) {
        public static final CameraSample NEUTRAL = new CameraSample(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);

        public CameraSample {
            fovOffsetDeg = sanitize(fovOffsetDeg, -12.0f, 12.0f);
            eyeHeightOffsetBlocks = sanitize(eyeHeightOffsetBlocks, -0.85f, 0.85f);
            dutchRollDeg = sanitize(dutchRollDeg, -6.5f, 6.5f);
            wobbleX = sanitize(wobbleX, -0.18f, 0.18f);
            wobbleY = sanitize(wobbleY, -0.18f, 0.18f);
            wobbleZ = sanitize(wobbleZ, -0.18f, 0.18f);
        }

        public boolean isNeutral() {
            return Math.abs(fovOffsetDeg) <= 1e-4f
                    && Math.abs(eyeHeightOffsetBlocks) <= 1e-4f
                    && Math.abs(dutchRollDeg) <= 1e-4f
                    && Math.abs(wobbleX) <= 1e-4f
                    && Math.abs(wobbleY) <= 1e-4f
                    && Math.abs(wobbleZ) <= 1e-4f;
        }
    }

    public static CameraSample evaluateTransformCamera(
            MorphPhase phase,
            TransformStage stage,
            float scaleProgress,
            float spineProgress,
            float helmetProgress,
            float anatomyProgress,
            float targetScaleRatio,
            boolean quadrupedTarget,
            float timeTicks,
            float intensityScale,
            boolean comfortMode
    ) {
        if (comfortMode || phase == MorphPhase.IDLE || phase == MorphPhase.MORPHED || phase == MorphPhase.FAILED) {
            return CameraSample.NEUTRAL;
        }
        float intensity = clamp01(intensityScale);
        if (intensity <= 0.001f) {
            return CameraSample.NEUTRAL;
        }
        float safeScaleP = clamp01(scaleProgress);
        float safeSpineP = clamp01(spineProgress);
        float safeHelmetP = clamp01(helmetProgress);
        float safeAnatomyP = clamp01(anatomyProgress);
        float safeRatio = Float.isFinite(targetScaleRatio) ? Math.max(0.22f, Math.min(3.5f, targetScaleRatio)) : 1.0f;
        float t = Float.isFinite(timeTicks) ? timeTicks : 0.0f;

        float helmetEase = smoothstep(safeHelmetP);
        float scaleEase = smoothstep(safeScaleP);
        float spineEase = smoothstep(safeSpineP);

        float fovOffset = 0.0f;
        float eyeOffset = 0.0f;
        float stageWeight = 0.0f;

        if (phase == MorphPhase.LOCKING) {
            fovOffset = -5.2f * helmetEase;
            eyeOffset = -0.06f * helmetEase;
            stageWeight = 0.18f * helmetEase;
        } else if (phase == MorphPhase.INJECTING || phase == MorphPhase.PARTIAL_MORPH) {
            float logRatio = (float) Math.log(safeRatio);
            float dollyFov = clamp(-logRatio * 5.8f, -6.5f, 7.5f) * scaleEase;
            float helmetRelease = (1.0f - scaleEase) * (-4.2f * helmetEase);
            float spinePulse = (float) Math.sin(spineEase * Math.PI) * 2.2f;
            fovOffset = helmetRelease + dollyFov + spinePulse;

            float statureEyeDelta = clamp((safeRatio - 1.0f) * 0.28f, -0.42f, 0.36f) * scaleEase;
            float spineDrop = quadrupedTarget ? (-0.34f * spineEase) : (-0.08f * spineEase);
            eyeOffset = statureEyeDelta + spineDrop;

            TransformStage activeStage = stage;
            float baseWeight = switch (activeStage) {
                case IDLE -> 0.0f;
                case LOCKING -> 0.20f;
                case SCALE -> 0.42f;
                case LIMBS -> 0.62f;
                case TORSO, BODY_FEATURES -> 0.80f;
                case HEAD, HEAD_FEATURES -> 0.96f;
                case FINALIZE -> 0.35f;
            };
            boolean surge = (safeAnatomyP > 0.22f && safeAnatomyP < 0.28f)
                    || (safeAnatomyP > 0.47f && safeAnatomyP < 0.53f)
                    || (safeAnatomyP > 0.72f && safeAnatomyP < 0.78f);
            stageWeight = surge ? Math.min(1.25f, baseWeight * 1.28f) : baseWeight;
        } else if (phase == MorphPhase.NEURAL_LOCK) {
            float logRatio = (float) Math.log(safeRatio);
            fovOffset = clamp(-logRatio * 4.0f, -5.0f, 5.5f);
            eyeOffset = quadrupedTarget ? -0.26f : 0.0f;
            stageWeight = 0.28f;
        } else if (phase == MorphPhase.STABILIZING) {
            fovOffset = 1.4f;
            stageWeight = 0.12f;
        }

        float rollNoise = fbmNoise(t * 0.085f + 13.7f);
        float wobbleNoiseX = fbmNoise(t * 0.16f + 3.1f);
        float wobbleNoiseY = fbmNoise(t * 0.19f + 27.4f);
        float wobbleNoiseZ = fbmNoise(t * 0.14f + 51.9f);

        float dutchRoll = rollNoise * 3.6f * stageWeight * intensity;
        float wobbleAmp = 0.055f * stageWeight * intensity;

        return new CameraSample(
                fovOffset * intensity,
                eyeOffset,
                dutchRoll,
                wobbleNoiseX * wobbleAmp,
                wobbleNoiseY * wobbleAmp * 0.78f,
                wobbleNoiseZ * wobbleAmp * 0.65f
        );
    }

    public static float fbmNoise(float x) {
        return smoothNoise(x) * 0.68f + smoothNoise(x * 2.17f + 19.3f) * 0.32f;
    }

    public static float smoothNoise(float x) {
        if (!Float.isFinite(x)) {
            return 0.0f;
        }
        int i0 = (int) Math.floor(x);
        float f = x - i0;
        float u = f * f * f * (f * (f * 6.0f - 15.0f) + 10.0f);
        float v0 = hashSigned(i0);
        float v1 = hashSigned(i0 + 1);
        return v0 + (v1 - v0) * u;
    }

    private static float hashSigned(int n) {
        int h = n * 0x27d4eb2d;
        h = (h ^ (h >>> 15)) * 0x85ebca6b;
        h = h ^ (h >>> 13);
        return ((h & 0xFFFF) / 32767.5f) - 1.0f;
    }

    private static float smoothstep(float x) {
        float c = clamp01(x);
        return c * c * (3.0f - 2.0f * c);
    }

    private static float clamp01(float v) {
        if (!Float.isFinite(v)) {
            return 0.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, v));
    }

    private static float clamp(float v, float min, float max) {
        if (!Float.isFinite(v)) {
            return 0.0f;
        }
        return Math.max(min, Math.min(max, v));
    }

    private static float sanitize(float v, float min, float max) {
        return clamp(v, min, max);
    }
}

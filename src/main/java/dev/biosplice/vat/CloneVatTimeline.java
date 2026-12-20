package dev.biosplice.vat;

public final class CloneVatTimeline {
    public static final float SKELETON_END_RATIO = 10.0f / 60.0f;
    public static final float FLESH_END_RATIO = 35.0f / 60.0f;

    public record Frame(
            CloneVatStage stage,
            float totalProgress,
            float stageProgress,
            float skeletonVisibility,
            float bloodPulseIntensity,
            float fleshWrapProgress,
            float uvFlashIntensity,
            float limbsSkinProgress,
            float torsoSkinProgress,
            float headSkinProgress,
            float printerRingHeight
    ) {}

    private CloneVatTimeline() {}

    public static Frame evaluate(int elapsedTicks, int totalTicks, boolean hasSkeleton, boolean complete) {
        if (complete) {
            return new Frame(
                    CloneVatStage.COMPLETE,
                    1.0f,
                    1.0f,
                    1.0f,
                    0.0f,
                    1.0f,
                    0.0f,
                    1.0f,
                    1.0f,
                    1.0f,
                    1.0f
            );
        }
        if (elapsedTicks <= 0 || totalTicks <= 0) {
            return new Frame(
                    CloneVatStage.IDLE,
                    0.0f,
                    0.0f,
                    hasSkeleton ? 1.0f : 0.0f,
                    0.0f,
                    0.0f,
                    0.0f,
                    0.0f,
                    0.0f,
                    0.0f,
                    0.0f
            );
        }
        float p = clamp01(elapsedTicks / (float) totalTicks);
        if (p < SKELETON_END_RATIO) {
            float sp = clamp01(p / SKELETON_END_RATIO);
            return new Frame(
                    CloneVatStage.SKELETON,
                    p,
                    sp,
                    1.0f,
                    0.15f * sp,
                    0.0f,
                    0.0f,
                    0.0f,
                    0.0f,
                    0.0f,
                    sp * 0.25f
            );
        }
        if (p < FLESH_END_RATIO) {
            float sp = clamp01((p - SKELETON_END_RATIO) / (FLESH_END_RATIO - SKELETON_END_RATIO));
            float smoothFlesh = smoothstep(sp);
            float pulse = 0.65f + 0.35f * (float) Math.sin(sp * Math.PI * 10.0);
            float uv = sp > 0.92f ? clamp01((sp - 0.92f) / 0.08f) : 0.0f;
            return new Frame(
                    CloneVatStage.FLESH_GROWTH,
                    p,
                    sp,
                    1.0f,
                    pulse,
                    smoothFlesh,
                    uv,
                    0.0f,
                    0.0f,
                    0.0f,
                    0.15f + 0.75f * smoothFlesh
            );
        }
        float sp = clamp01((p - FLESH_END_RATIO) / (1.0f - FLESH_END_RATIO));
        float uv = sp < 0.12f ? clamp01(1.0f - (sp / 0.12f)) : 0.0f;
        float limbs = clamp01(sp / 0.45f);
        float torso = clamp01((sp - 0.35f) / 0.40f);
        float head = clamp01((sp - 0.70f) / 0.30f);
        return new Frame(
                CloneVatStage.SKIN_SPREAD,
                p,
                sp,
                1.0f,
                Math.max(0.0f, 0.35f * (1.0f - sp)),
                1.0f,
                uv,
                smoothstep(limbs),
                smoothstep(torso),
                smoothstep(head),
                0.2f + 0.8f * sp
        );
    }

    private static float clamp01(float v) {
        return Math.max(0.0f, Math.min(1.0f, v));
    }

    private static float smoothstep(float t) {
        float c = clamp01(t);
        return c * c * (3.0f - 2.0f * c);
    }
}

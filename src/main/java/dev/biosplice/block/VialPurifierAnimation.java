package dev.biosplice.block;

public final class VialPurifierAnimation {
    public static final int DIRTY_RESIDUE_RGB = 0x7A6348;
    public static final int RINSE_WATER_RGB = 0x38BDF8;
    public static final int STAINED_GLASS_ARGB = 0x58B8A896;
    public static final int CLEAN_GLASS_ARGB = 0x5AE0F2FE;

    public enum PurifyPhase {
        FLUSH,
        STERILIZE,
        POLISH
    }

    public sealed interface VisualState permits VisualState.Empty, VisualState.WaitingDirty, VisualState.Purifying, VisualState.CleanReady {
        Empty EMPTY = new Empty();
        WaitingDirty WAITING_DIRTY = new WaitingDirty();
        CleanReady CLEAN_READY = new CleanReady();

        record Empty() implements VisualState {}
        record WaitingDirty() implements VisualState {}
        record Purifying(PurifyPhase phase, float progress) implements VisualState {
            public Purifying {
                if (phase == null) {
                    throw new IllegalArgumentException("phase must not be null");
                }
                requireUnit("progress", progress);
            }
        }
        record CleanReady() implements VisualState {}
    }

    public record Frame(
            VisualState state,
            float waterFill,
            float liquidFill,
            int liquidArgb,
            int glassArgb,
            float capLift,
            float waterJetAlpha,
            float scanRingY,
            float scanRingAlpha,
            float polishGleamAlpha,
            float wobbleAngleDeg
    ) {
        public Frame {
            if (state == null) {
                throw new IllegalArgumentException("state must not be null");
            }
            requireUnit("waterFill", waterFill);
            requireUnit("liquidFill", liquidFill);
            requireFinite("capLift", capLift);
            requireUnit("waterJetAlpha", waterJetAlpha);
            requireFinite("scanRingY", scanRingY);
            requireUnit("scanRingAlpha", scanRingAlpha);
            requireUnit("polishGleamAlpha", polishGleamAlpha);
            requireFinite("wobbleAngleDeg", wobbleAngleDeg);
        }

        public boolean hasVial() {
            return !(state instanceof VisualState.Empty);
        }
    }

    private VialPurifierAnimation() {}

    public static Frame evaluate(
            boolean purifying,
            float progress01,
            boolean hasDirty,
            boolean hasClean,
            int waterLevel,
            int dirtyRgb,
            float timeSeconds
    ) {
        float waterFill = clamp01(waterLevel / 100.0f);
        float safeTime = Float.isFinite(timeSeconds) ? timeSeconds : 0.0f;
        int baseRgb = dirtyRgb & 0x00FFFFFF;

        if (!purifying) {
            if (hasDirty) {
                return new Frame(
                        VisualState.WAITING_DIRTY,
                        waterFill,
                        0.86f,
                        baseRgb | 0xEC000000,
                        STAINED_GLASS_ARGB,
                        0.0f,
                        0.0f,
                        0.42f,
                        0.0f,
                        0.0f,
                        0.0f
                );
            }
            if (hasClean) {
                float idleGleam = 0.22f + 0.14f * (float) Math.sin(safeTime * 2.6f);
                return new Frame(
                        VisualState.CLEAN_READY,
                        waterFill,
                        0.0f,
                        0x00000000,
                        CLEAN_GLASS_ARGB,
                        0.0f,
                        0.0f,
                        0.42f,
                        0.0f,
                        clamp01(idleGleam),
                        0.0f
                );
            }
            return new Frame(
                    VisualState.EMPTY,
                    waterFill,
                    0.0f,
                    0x00000000,
                    CLEAN_GLASS_ARGB,
                    0.0f,
                    0.0f,
                    0.42f,
                    0.0f,
                    0.0f,
                    0.0f
            );
        }

        float p = clamp01(progress01);
        PurifyPhase phase = classifyPhase(p);

        float flushU = smoothRange(p, 0.00f, 0.48f);
        float drainTailU = smoothRange(p, 0.48f, 0.68f);
        float liquidFill = p <= 0.48f
                ? lerp(0.86f, 0.18f, flushU)
                : lerp(0.18f, 0.0f, drainTailU);

        int blendedLiquidRgb = lerpRgb(baseRgb, RINSE_WATER_RGB, smoothRange(p, 0.08f, 0.52f));
        int liquidAlpha = Math.round(lerp(236.0f, 185.0f, flushU));
        int liquidArgb = (clampByte(liquidAlpha) << 24) | blendedLiquidRgb;

        int glassArgb = lerpArgb(STAINED_GLASS_ARGB, CLEAN_GLASS_ARGB, smoothRange(p, 0.15f, 0.82f));

        float capOpen = smoothRange(p, 0.00f, 0.12f);
        float capClose = 1.0f - smoothRange(p, 0.74f, 0.84f);
        float capLift = 0.062f * Math.min(capOpen, capClose);

        float waterJetAlpha = smoothRange(p, 0.05f, 0.14f) * (1.0f - smoothRange(p, 0.40f, 0.48f));

        float sterilizeU = smoothRange(p, 0.48f, 0.84f);
        float scanWave = 0.5f - 0.5f * (float) Math.cos(sterilizeU * Math.PI * 2.0);
        float scanRingY = lerp(0.415f, 0.765f, scanWave);
        float scanRingAlpha = smoothRange(p, 0.48f, 0.54f) * (1.0f - smoothRange(p, 0.78f, 0.84f));

        float polishU = smoothRange(p, 0.84f, 1.00f);
        float polishGleamAlpha = p >= 0.84f ? clamp01((float) Math.sin(polishU * Math.PI)) : 0.0f;

        float agitateAmp = (1.0f - smoothRange(p, 0.36f, 0.52f)) * 4.2f;
        float wobbleAngleDeg = (float) Math.sin(safeTime * 26.0) * agitateAmp;

        return new Frame(
                new VisualState.Purifying(phase, p),
                waterFill,
                clamp01(liquidFill),
                liquidArgb,
                glassArgb,
                capLift,
                clamp01(waterJetAlpha),
                scanRingY,
                clamp01(scanRingAlpha),
                clamp01(polishGleamAlpha),
                wobbleAngleDeg
        );
    }

    public static PurifyPhase classifyPhase(float progress01) {
        float p = clamp01(progress01);
        if (p < 0.48f) {
            return PurifyPhase.FLUSH;
        }
        if (p < 0.84f) {
            return PurifyPhase.STERILIZE;
        }
        return PurifyPhase.POLISH;
    }

    public static int lerpRgb(int rgbA, int rgbB, float t) {
        float u = clamp01(t);
        int r = Math.round(lerp((rgbA >> 16) & 0xFF, (rgbB >> 16) & 0xFF, u));
        int g = Math.round(lerp((rgbA >> 8) & 0xFF, (rgbB >> 8) & 0xFF, u));
        int b = Math.round(lerp(rgbA & 0xFF, rgbB & 0xFF, u));
        return (clampByte(r) << 16) | (clampByte(g) << 8) | clampByte(b);
    }

    public static int lerpArgb(int argbA, int argbB, float t) {
        float u = clamp01(t);
        int a = Math.round(lerp((argbA >>> 24) & 0xFF, (argbB >>> 24) & 0xFF, u));
        return (clampByte(a) << 24) | lerpRgb(argbA & 0x00FFFFFF, argbB & 0x00FFFFFF, u);
    }

    private static int clampByte(int v) {
        return Math.max(0, Math.min(255, v));
    }

    private static float clamp01(float v) {
        if (!Float.isFinite(v)) {
            return 0.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, v));
    }

    private static float smoothRange(float value, float start, float end) {
        float u = clamp01((value - start) / Math.max(1e-4f, end - start));
        return u * u * (3.0f - 2.0f * u);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static void requireUnit(String name, float v) {
        if (!Float.isFinite(v) || v < 0.0f || v > 1.0f) {
            throw new IllegalArgumentException(name + " must be in [0, 1]: " + v);
        }
    }

    private static void requireFinite(String name, float v) {
        if (!Float.isFinite(v)) {
            throw new IllegalArgumentException(name + " must be finite: " + v);
        }
    }
}

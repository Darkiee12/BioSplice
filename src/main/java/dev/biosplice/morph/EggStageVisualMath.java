package dev.biosplice.morph;

import org.jspecify.annotations.NullMarked;

import java.util.Locale;

@NullMarked
public final class EggStageVisualMath {
    private EggStageVisualMath() {
    }

    public enum EggVisualPhase {
        SEALING,
        LIQUEFYING,
        MATERIALIZING,
        INCUBATING,
        ITEMIZED,
        HATCHING;

        public static EggVisualPhase fromOrdinal(int ordinal) {
            EggVisualPhase[] values = values();
            if (ordinal < 0 || ordinal >= values.length) {
                return INCUBATING;
            }
            return values[ordinal];
        }

        public boolean isTransforming() {
            return this == SEALING || this == LIQUEFYING || this == MATERIALIZING;
        }
    }

    public record SpeciesPalette(int shellRgb, int fluidRgb, int coreRgb, int crackRgb) {
    }

    public record CameraFraming(
            double firstPersonEyeY,
            double thirdPersonTargetY,
            double thirdPersonDistance,
            float joltRollDeg,
            float joltPitchDeg,
            double joltOffsetX,
            double joltOffsetY,
            double joltOffsetZ
    ) {
    }

    public record CocoonSample(
            boolean visible,
            float outerRadiusXZ,
            float outerHeight,
            float outerAlpha,
            float coreRadius,
            float coreAlpha,
            float ringY,
            float ringAlpha,
            float tiltDeg,
            float burstSpread
    ) {
    }

    public static float clamp01(float v) {
        return Math.max(0.0f, Math.min(1.0f, v));
    }

    public static float smoothstep(float t) {
        float c = clamp01(t);
        return c * c * (3.0f - 2.0f * c);
    }

    public static float lerp(float a, float b, float t) {
        return a + (b - a) * clamp01(t);
    }

    public static double lerp(double a, double b, double t) {
        double c = Math.max(0.0, Math.min(1.0, t));
        return a + (b - a) * c;
    }

    public static float liquefyEntityScale(float phaseProgress) {
        float eased = smoothstep(phaseProgress);
        return Math.max(0.12f, lerp(1.0f, 0.12f, eased));
    }

    public static SpeciesPalette paletteFor(String speciesId) {
        String lower = speciesId.toLowerCase(Locale.ROOT);
        if (lower.contains("sniffer")) {
            return new SpeciesPalette(0xC25A38, 0x2F9E7E, 0xF59E0B, 0xFCA5A5);
        }
        if (lower.contains("frog")) {
            return new SpeciesPalette(0x65A30D, 0x10B981, 0xBEF264, 0xD9F99D);
        }
        if (lower.contains("ghast")) {
            return new SpeciesPalette(0xCBD5E1, 0x64748B, 0xF8FAFC, 0xFDE68A);
        }
        return new SpeciesPalette(0x86EFAC, 0x0EA5E9, 0xECFDF5, 0xA7F3D0);
    }

    public static CameraFraming evaluateCamera(
            EggVisualPhase phase,
            float phaseProgress,
            float exertionImpulse,
            float timeTicks,
            boolean overheated,
            int crackStage,
            float shakeScale
    ) {
        float p = clamp01(phaseProgress);
        float impulse = clamp01(exertionImpulse);
        float scale = clamp01(shakeScale);

        double fpEyeY = 0.62;
        double tpTargetY = 0.36;
        double tpDist = 2.10;

        switch (phase) {
            case SEALING -> {
                float e = smoothstep(p);
                fpEyeY = lerp(1.62, 1.48, e);
                tpTargetY = lerp(1.05, 0.96, e);
                tpDist = lerp(3.30, 3.05, e);
            }
            case LIQUEFYING -> {
                float e = smoothstep(p);
                fpEyeY = lerp(1.48, 0.72, e);
                tpTargetY = lerp(0.96, 0.42, e);
                tpDist = lerp(3.05, 2.30, e);
            }
            case MATERIALIZING -> {
                float e = smoothstep(p);
                fpEyeY = lerp(0.72, 0.62, e);
                tpTargetY = lerp(0.42, 0.36, e);
                tpDist = lerp(2.30, 2.10, e);
            }
            case INCUBATING -> {
                fpEyeY = 0.62;
                tpTargetY = 0.36;
                tpDist = 2.10 - crackStage * 0.06;
            }
            case ITEMIZED -> {
                fpEyeY = 0.95;
                tpTargetY = 0.75;
                tpDist = 2.60;
            }
            case HATCHING -> {
                float e = smoothstep(p);
                fpEyeY = lerp(0.62, 0.78, e);
                tpTargetY = lerp(0.36, 0.44, e);
                tpDist = p < 0.7f
                        ? lerp(2.00, 1.85, p / 0.7f)
                        : lerp(1.85, 2.55, (p - 0.7f) / 0.3f);
            }
        }

        float rollDeg = 0.0f;
        float pitchDeg = 0.0f;
        double offX = 0.0;
        double offY = 0.0;
        double offZ = 0.0;

        if (impulse > 0.005f) {
            float wave = (float) Math.sin(timeTicks * 2.35f);
            float amp = impulse * impulse * scale;
            rollDeg += wave * 6.5f * amp;
            pitchDeg += (float) Math.cos(timeTicks * 1.9f) * 3.2f * amp;
            offX += wave * 0.045 * amp;
            offY += Math.abs(wave) * 0.035 * amp;
            offZ += Math.cos(timeTicks * 2.1f) * 0.03 * amp;
        }

        if (phase == EggVisualPhase.HATCHING) {
            float build = p < 0.85f ? p / 0.85f : (1.0f - (p - 0.85f) / 0.15f);
            float tremor = build * scale;
            rollDeg += (float) Math.sin(timeTicks * 2.9f) * 5.2f * tremor;
            pitchDeg += (float) Math.cos(timeTicks * 3.3f) * 2.8f * tremor;
            offX += Math.sin(timeTicks * 3.7f) * 0.038 * tremor;
            offY += Math.sin(timeTicks * 4.1f) * 0.025 * tremor;
            offZ += Math.cos(timeTicks * 3.1f) * 0.038 * tremor;
        } else if (phase == EggVisualPhase.LIQUEFYING) {
            float hum = (0.35f + 0.65f * p) * scale;
            offY += Math.sin(timeTicks * 0.45f) * 0.015 * hum;
            rollDeg += (float) Math.sin(timeTicks * 0.32f) * 1.1f * hum;
        } else if (overheated && phase == EggVisualPhase.INCUBATING) {
            float pulse = (float) Math.sin(timeTicks * 1.2f) * scale;
            rollDeg += pulse * 1.2f;
        }

        return new CameraFraming(fpEyeY, tpTargetY, tpDist, rollDeg, pitchDeg, offX, offY, offZ);
    }

    public static CocoonSample evaluateCocoon(
            EggVisualPhase phase,
            float phaseProgress,
            float exertionImpulse,
            float timeTicks,
            int crackStage
    ) {
        float p = clamp01(phaseProgress);
        float impulse = clamp01(exertionImpulse);
        float breathe = 0.5f + 0.5f * (float) Math.sin(timeTicks * 0.22f);

        return switch (phase) {
            case SEALING -> {
                float e = smoothstep(p);
                yield new CocoonSample(
                        true,
                        lerp(0.62f, 0.48f, e),
                        lerp(1.92f, 1.78f, e),
                        lerp(0.08f, 0.22f, e),
                        0.0f,
                        0.0f,
                        lerp(1.85f, 0.15f, e),
                        0.55f,
                        0.0f,
                        0.0f
                );
            }
            case LIQUEFYING -> {
                float e = smoothstep(p);
                yield new CocoonSample(
                        true,
                        lerp(0.48f, 0.34f, e),
                        lerp(1.78f, 0.68f, e),
                        lerp(0.24f, 0.52f, e),
                        lerp(0.18f, 0.22f, e),
                        lerp(0.15f, 0.55f, e),
                        lerp(0.15f, 0.52f, e),
                        0.45f * (1.0f - e * 0.5f),
                        (float) Math.sin(timeTicks * 0.35f) * 2.0f * e,
                        0.0f
                );
            }
            case MATERIALIZING -> {
                float e = smoothstep(p);
                float fadeOut = p > 0.65f ? 1.0f - (p - 0.65f) / 0.35f : 1.0f;
                yield new CocoonSample(
                        true,
                        lerp(0.36f, 0.27f, e),
                        lerp(0.70f, 0.46f, e),
                        lerp(0.56f, 0.20f, e) * fadeOut,
                        lerp(0.22f, 0.16f, e),
                        0.62f * fadeOut,
                        lerp(0.52f, 0.24f, e),
                        0.50f * fadeOut,
                        0.0f,
                        0.0f
                );
            }
            case INCUBATING -> {
                float glow = 0.08f + crackStage * 0.05f + impulse * 0.38f + breathe * 0.04f;
                float tilt = (float) Math.sin(timeTicks * 2.2f) * 14.0f * impulse * impulse;
                yield new CocoonSample(
                        impulse > 0.02f || crackStage > 0,
                        0.28f + impulse * 0.045f,
                        0.46f + impulse * 0.04f,
                        clamp01(glow),
                        0.15f + impulse * 0.03f,
                        clamp01(0.10f + impulse * 0.32f),
                        0.0f,
                        0.0f,
                        tilt,
                        0.0f
                );
            }
            case HATCHING -> {
                float e = smoothstep(p);
                float fade = p > 0.78f ? 1.0f - (p - 0.78f) / 0.22f : 1.0f;
                yield new CocoonSample(
                        true,
                        0.28f + e * 0.24f,
                        0.46f + e * 0.26f,
                        0.42f * fade,
                        0.18f + e * 0.14f,
                        0.58f * fade,
                        0.0f,
                        0.0f,
                        (float) Math.sin(timeTicks * 3.1f) * 18.0f * (1.0f - e * 0.4f),
                        e * 0.55f
                );
            }
            case ITEMIZED -> new CocoonSample(false, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
        };
    }
}

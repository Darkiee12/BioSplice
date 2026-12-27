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
        SIPHONING,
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
            return this == SEALING || this == LIQUEFYING || this == SIPHONING || this == MATERIALIZING;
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

    public record CinematicShot(
            double targetX,
            double targetY,
            double targetZ,
            double distance,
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

    public record SleeveSample(
            boolean visible,
            float dropProgress,
            float fluidFill,
            float dissolveAmount,
            float babyMorphMix,
            float playerScale
    ) {
    }

    public record SiphonSample(
            boolean visible,
            float pipeAlpha,
            float slug0,
            float slug1,
            float slug2,
            float armExtend,
            float streamActive,
            float eggBuildFraction
    ) {
    }

    public record BabyEggSample(
            boolean visible,
            float scale,
            float breatheOffsetY,
            float wobbleDeg,
            float cradleRingAlpha,
            boolean heatAccent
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
        float p = clamp01(phaseProgress);
        if (p < 0.70f) {
            float e = smoothstep(p / 0.70f);
            return lerp(1.0f, 0.42f, e);
        }
        float dissolveE = smoothstep((p - 0.70f) / 0.30f);
        return Math.max(0.14f, lerp(0.42f, 0.14f, dissolveE));
    }

    public static SpeciesPalette paletteFor(String speciesId) {
        String lower = speciesId.toLowerCase(Locale.ROOT);
        if (lower.contains("sniffer")) {
            return new SpeciesPalette(0xB85A3A, 0x2D8C78, 0xD9A441, 0xC98562);
        }
        if (lower.contains("frog")) {
            return new SpeciesPalette(0x6D8C42, 0x2F9474, 0xA3C968, 0xB8D485);
        }
        if (lower.contains("ghast")) {
            return new SpeciesPalette(0xCBD5E1, 0x5C768D, 0xE2E8F0, 0xD8C79B);
        }
        return new SpeciesPalette(0xECE0C6, 0x3B8E94, 0x89D6CF, 0xD9CFA8);
    }

    public static SleeveSample evaluateSleeve(EggVisualPhase phase, float phaseProgress) {
        float p = clamp01(phaseProgress);
        return switch (phase) {
            case SEALING -> new SleeveSample(true, smoothstep(p), 0.0f, 0.0f, 0.0f, 1.0f);
            case LIQUEFYING -> {
                float fluid = smoothstep(p / 0.72f);
                float babyMix = p < 0.72f
                        ? smoothstep((p - 0.12f) / 0.52f)
                        : (1.0f - smoothstep((p - 0.72f) / 0.28f));
                float dissolve = smoothstep((p - 0.68f) / 0.32f);
                float scale = liquefyEntityScale(p);
                yield new SleeveSample(true, 1.0f, fluid, dissolve, babyMix, scale);
            }
            case SIPHONING -> {
                float drain = 1.0f - smoothstep(p / 0.72f);
                float drop = p < 0.74f ? 1.0f : 1.0f - smoothstep((p - 0.74f) / 0.26f);
                yield new SleeveSample(drop > 0.02f, drop, drain, 1.0f, 0.0f, 0.14f);
            }
            case MATERIALIZING, INCUBATING, ITEMIZED, HATCHING -> new SleeveSample(false, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f);
        };
    }

    public static SiphonSample evaluateSiphon(EggVisualPhase phase, float phaseProgress) {
        float p = clamp01(phaseProgress);
        return switch (phase) {
            case LIQUEFYING -> {
                if (p < 0.72f) {
                    yield new SiphonSample(false, 0.0f, -1.0f, -1.0f, -1.0f, 0.0f, 0.0f, 0.0f);
                }
                float sub = (p - 0.72f) / 0.28f;
                yield new SiphonSample(
                        true,
                        smoothstep(sub),
                        lerp(0.0f, 0.22f, sub),
                        -1.0f,
                        -1.0f,
                        smoothstep(sub) * 0.35f,
                        0.0f,
                        0.0f
                );
            }
            case SIPHONING -> {
                float armExt = lerp(0.35f, 1.0f, smoothstep(p / 0.80f));
                float s0 = clamp01(0.22f + p * 0.92f);
                float s1 = p > 0.16f ? clamp01((p - 0.16f) * 1.05f) : -1.0f;
                float s2 = p > 0.36f ? clamp01((p - 0.36f) * 1.15f) : -1.0f;
                float streamPre = p > 0.86f ? smoothstep((p - 0.86f) / 0.14f) * 0.35f : 0.0f;
                yield new SiphonSample(true, 1.0f, s0, s1, s2, armExt, streamPre, 0.0f);
            }
            case MATERIALIZING -> {
                float pipeAlpha = p < 0.70f ? 1.0f : 1.0f - smoothstep((p - 0.70f) / 0.30f);
                float armExt = p < 0.75f ? 1.0f : 1.0f - smoothstep((p - 0.75f) / 0.25f);
                float stream = p < 0.06f
                        ? lerp(0.35f, 1.0f, p / 0.06f)
                        : (p < 0.68f ? 1.0f : 1.0f - smoothstep((p - 0.68f) / 0.14f));
                float build = smoothstep((p - 0.06f) / 0.72f);
                yield new SiphonSample(armExt > 0.02f || stream > 0.02f, pipeAlpha, -1.0f, -1.0f, -1.0f, armExt, stream, build);
            }
            case SEALING, INCUBATING, ITEMIZED, HATCHING -> new SiphonSample(false, 0.0f, -1.0f, -1.0f, -1.0f, 0.0f, 0.0f, 0.0f);
        };
    }

    public static BabyEggSample evaluateBabyInEgg(
            EggVisualPhase phase,
            float phaseProgress,
            float exertionImpulse,
            float timeTicks,
            boolean overheated,
            int crackStage
    ) {
        float p = clamp01(phaseProgress);
        float impulse = clamp01(exertionImpulse);
        float breathe = (float) Math.sin(timeTicks * 0.18f);
        return switch (phase) {
            case INCUBATING -> {
                float scale = 0.31f + Math.max(0, Math.min(2, crackStage)) * 0.03f + impulse * 0.035f + breathe * 0.008f;
                float wobble = (float) Math.sin(timeTicks * 2.4f) * 16.0f * impulse * impulse;
                float ringAlpha = overheated
                        ? 0.48f + 0.28f * (0.5f + 0.5f * (float) Math.sin(timeTicks * 0.55f))
                        : 0.20f + impulse * 0.24f;
                yield new BabyEggSample(true, scale, 0.04f + breathe * 0.012f + impulse * 0.03f, wobble, ringAlpha, overheated);
            }
            case HATCHING -> {
                float e = smoothstep(p);
                float scale = lerp(0.37f, 0.56f, e);
                float wobble = (float) Math.sin(timeTicks * 3.2f) * 20.0f * (1.0f - e * 0.45f);
                yield new BabyEggSample(true, scale, 0.05f + e * 0.08f, wobble, 0.35f * (1.0f - e), false);
            }
            case SEALING, LIQUEFYING, SIPHONING, MATERIALIZING, ITEMIZED ->
                    new BabyEggSample(false, 0.0f, 0.0f, 0.0f, 0.0f, false);
        };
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
                tpTargetY = lerp(1.08, 0.98, e);
                tpDist = lerp(3.45, 3.15, e);
            }
            case LIQUEFYING -> {
                float e = smoothstep(p);
                fpEyeY = lerp(1.48, 0.72, e);
                tpTargetY = lerp(0.98, 0.74, e);
                tpDist = lerp(3.15, 2.85, e);
            }
            case SIPHONING -> {
                float e = smoothstep(p);
                fpEyeY = lerp(0.72, 0.90, e);
                tpTargetY = lerp(1.25, 0.82, e);
                tpDist = lerp(3.10, 2.70, e);
            }
            case MATERIALIZING -> {
                float e = smoothstep(p);
                fpEyeY = lerp(0.72, 0.62, e);
                tpTargetY = lerp(0.60, 0.38, e);
                tpDist = lerp(2.55, 2.15, e);
            }
            case INCUBATING -> {
                fpEyeY = 0.62;
                tpTargetY = 0.36;
                tpDist = 2.15 - crackStage * 0.06;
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
                        ? lerp(2.05, 1.88, p / 0.7f)
                        : lerp(1.88, 2.55, (p - 0.7f) / 0.3f);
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
            rollDeg += wave * 6.0f * amp;
            pitchDeg += (float) Math.cos(timeTicks * 1.9f) * 3.0f * amp;
            offX += wave * 0.042 * amp;
            offY += Math.abs(wave) * 0.032 * amp;
            offZ += Math.cos(timeTicks * 2.1f) * 0.028 * amp;
        }

        if (phase == EggVisualPhase.HATCHING) {
            float build = p < 0.85f ? p / 0.85f : (1.0f - (p - 0.85f) / 0.15f);
            float tremor = build * scale;
            rollDeg += (float) Math.sin(timeTicks * 2.9f) * 5.0f * tremor;
            pitchDeg += (float) Math.cos(timeTicks * 3.3f) * 2.6f * tremor;
            offX += Math.sin(timeTicks * 3.7f) * 0.035 * tremor;
            offY += Math.sin(timeTicks * 4.1f) * 0.024 * tremor;
            offZ += Math.cos(timeTicks * 3.1f) * 0.035 * tremor;
        } else if (phase == EggVisualPhase.LIQUEFYING) {
            float hum = (0.30f + 0.70f * p) * scale;
            offY += Math.sin(timeTicks * 0.45f) * 0.012 * hum;
            rollDeg += (float) Math.sin(timeTicks * 0.32f) * 0.9f * hum;
        } else if (overheated && phase == EggVisualPhase.INCUBATING) {
            float pulse = (float) Math.sin(timeTicks * 1.1f) * scale;
            rollDeg += pulse * 0.85f;
        }

        return new CameraFraming(fpEyeY, tpTargetY, tpDist, rollDeg, pitchDeg, offX, offY, offZ);
    }

    public static CinematicShot evaluateCinematicShot(
            EggVisualPhase phase,
            float phaseProgress,
            float exertionImpulse,
            float timeTicks,
            boolean overheated,
            int crackStage,
            float shakeScale,
            double subjectX,
            double subjectY,
            double subjectZ,
            double helmetY,
            double eggX,
            double eggY,
            double eggZ
    ) {
        CameraFraming base = evaluateCamera(phase, phaseProgress, exertionImpulse, timeTicks, overheated, crackStage, shakeScale);
        float p = clamp01(phaseProgress);
        double tx = eggX;
        double ty = eggY + base.thirdPersonTargetY();
        double tz = eggZ;
        switch (phase) {
            case SEALING, LIQUEFYING -> {
                tx = subjectX;
                ty = subjectY + base.thirdPersonTargetY();
                tz = subjectZ;
            }
            case SIPHONING -> {
                float pan = smoothstep(p);
                double arcLift = Math.sin(pan * Math.PI) * Math.max(0.45, Math.min(1.4, (helmetY - subjectY) * 0.42));
                tx = lerp(subjectX, eggX, pan);
                ty = lerp(subjectY + 0.85, eggY + 0.65, pan) + arcLift;
                tz = lerp(subjectZ, eggZ, pan);
            }
            case MATERIALIZING, INCUBATING, ITEMIZED, HATCHING -> {}
        }
        return new CinematicShot(
                tx,
                ty,
                tz,
                base.thirdPersonDistance(),
                base.joltRollDeg(),
                base.joltPitchDeg(),
                base.joltOffsetX(),
                base.joltOffsetY(),
                base.joltOffsetZ()
        );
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
            case SEALING -> new CocoonSample(false, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
            case LIQUEFYING, SIPHONING -> new CocoonSample(false, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
            case MATERIALIZING -> {
                float e = smoothstep((p - 0.08f) / 0.72f);
                float fadeOut = p > 0.72f ? 1.0f - (p - 0.72f) / 0.28f : 1.0f;
                yield new CocoonSample(
                        e > 0.02f && fadeOut > 0.02f,
                        lerp(0.20f, 0.28f, e),
                        lerp(0.10f, 0.46f, e),
                        lerp(0.50f, 0.26f, e) * fadeOut,
                        lerp(0.10f, 0.16f, e),
                        0.45f * fadeOut,
                        lerp(0.06f, 0.44f, e),
                        0.48f * fadeOut,
                        0.0f,
                        0.0f
                );
            }
            case INCUBATING -> {
                float tilt = (float) Math.sin(timeTicks * 2.2f) * 12.0f * impulse * impulse;
                yield new CocoonSample(
                        false,
                        0.28f,
                        0.46f,
                        0.0f,
                        0.15f,
                        0.0f,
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
                        0.38f * fade,
                        0.16f + e * 0.12f,
                        0.42f * fade,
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

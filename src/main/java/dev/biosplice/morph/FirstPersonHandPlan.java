package dev.biosplice.morph;

import java.util.Locale;

public final class FirstPersonHandPlan {
    private FirstPersonHandPlan() {
    }

    public sealed interface HandMorphStyle permits
            HandMorphStyle.StandardLimb,
            HandMorphStyle.SproutClaws,
            HandMorphStyle.SproutFin,
            HandMorphStyle.SproutWing,
            HandMorphStyle.DissolveLimbless {
        record StandardLimb() implements HandMorphStyle {}
        record SproutClaws(int clawCount) implements HandMorphStyle {}
        record SproutFin() implements HandMorphStyle {}
        record SproutWing() implements HandMorphStyle {}
        record DissolveLimbless() implements HandMorphStyle {}
    }

    public record HandPreviewState(
            HandMorphStyle style,
            float scaleX,
            float scaleY,
            float scaleZ,
            float pitchDeg,
            float rollDeg,
            float spreadProgress,
            float featureGrowth,
            float visibleFraction
    ) {
        public static final HandPreviewState HUMAN = new HandPreviewState(
                new HandMorphStyle.StandardLimb(),
                1.0f, 1.0f, 1.0f,
                0.0f, 0.0f,
                0.0f, 0.0f, 1.0f
        );

        public HandPreviewState {
            style = style != null ? style : new HandMorphStyle.StandardLimb();
            scaleX = clamp(scaleX, 0.18f, 2.2f);
            scaleY = clamp(scaleY, 0.18f, 2.2f);
            scaleZ = clamp(scaleZ, 0.18f, 2.2f);
            pitchDeg = clamp(pitchDeg, -45.0f, 45.0f);
            rollDeg = clamp(rollDeg, -45.0f, 45.0f);
            spreadProgress = clamp01(spreadProgress);
            featureGrowth = clamp01(featureGrowth);
            visibleFraction = clamp01(visibleFraction);
        }

        public boolean isCompletelyHidden() {
            return visibleFraction <= 0.02f;
        }
    }

    public static HandPreviewState evaluate(
            MorphPhase phase,
            float limbsProgress,
            float dissolveProgress,
            float anatomyProgress,
            MorphProportionMath.TargetProportions props,
            RigAnatomy anatomy,
            String mobPath,
            boolean isBaby,
            int elapsedTicks
    ) {
        if (phase == null || phase == MorphPhase.IDLE || phase == MorphPhase.FAILED) {
            return HandPreviewState.HUMAN;
        }
        float lp = clamp01(limbsProgress);
        float dp = clamp01(dissolveProgress);
        float ap = clamp01(anatomyProgress);
        float blend = Math.max(lp, Math.max(dp * 0.75f, ap * 0.85f));
        String low = mobPath == null ? "" : mobPath.toLowerCase(Locale.ROOT);

        boolean limbless = (anatomy != null && anatomy.isLimbless())
                || MorphProportionMath.isLimblessSpecies(low);
        if (limbless) {
            float dissolve = smoothstep(clamp01((lp - 0.10f) / 0.72f));
            float visible = phase == MorphPhase.MORPHED ? 0.0f : (1.0f - dissolve);
            float shrink = 1.0f - 0.55f * dissolve;
            return new HandPreviewState(
                    new HandMorphStyle.DissolveLimbless(),
                    shrink,
                    Math.max(0.25f, 1.0f - 0.65f * dissolve),
                    shrink,
                    0.0f,
                    0.0f,
                    clamp01(lp * 1.4f),
                    0.0f,
                    visible
            );
        }

        HandMorphStyle style = classifyStyle(props, anatomy, low);
        float babyMul = isBaby ? 0.76f : 1.0f;
        float targetX = (props != null && props.valid()) ? clamp(props.armX() * babyMul, 0.35f, 1.65f) : 0.90f * babyMul;
        float targetY = (props != null && props.valid()) ? clamp(props.armY() * babyMul, 0.42f, 1.75f) : 0.92f * babyMul;
        float targetZ = (props != null && props.valid()) ? clamp(props.armZ() * babyMul, 0.35f, 1.65f) : 0.90f * babyMul;

        float sx = lerp(1.0f, targetX, blend);
        float sy = lerp(1.0f, targetY, blend);
        float sz = lerp(1.0f, targetZ, blend);
        float pitch = 0.0f;
        float roll = 0.0f;
        float feature = smoothstep(clamp01((lp - 0.25f) / 0.68f));

        if (style instanceof HandMorphStyle.SproutWing) {
            sx = lerp(1.0f, Math.max(1.25f, targetX * 1.25f), blend);
            sy = lerp(1.0f, Math.min(0.65f, targetY * 0.72f), blend);
            sz = lerp(1.0f, Math.max(1.18f, targetZ * 1.15f), blend);
            roll = (float) Math.sin(elapsedTicks * 0.42) * 11.0f * feature;
        } else if (style instanceof HandMorphStyle.SproutFin) {
            sx = lerp(1.0f, 0.68f, blend);
            sy = lerp(1.0f, 1.18f, blend);
            sz = lerp(1.0f, 0.42f, blend);
            roll = (float) Math.sin(elapsedTicks * 0.30) * 8.0f * feature;
        } else if (style instanceof HandMorphStyle.SproutClaws) {
            pitch = -12.0f * feature;
        }

        return new HandPreviewState(
                style,
                sx, sy, sz,
                pitch, roll,
                clamp01(lp * 1.15f),
                feature,
                1.0f
        );
    }

    public static HandMorphStyle classifyStyle(
            MorphProportionMath.TargetProportions props,
            RigAnatomy anatomy,
            String mobPath
    ) {
        String low = mobPath == null ? "" : mobPath.toLowerCase(Locale.ROOT);
        if ((anatomy != null && anatomy.isLimbless()) || MorphProportionMath.isLimblessSpecies(low)) {
            return new HandMorphStyle.DissolveLimbless();
        }
        if ((props != null && props.valid() && props.hasWingParts())
                || containsAny(low, "parrot", "chicken", "bat", "phantom", "bee", "allay", "vex", "ender_dragon", "ghast")) {
            return new HandMorphStyle.SproutWing();
        }
        if (containsAny(low, "dolphin", "turtle", "axolotl", "guardian", "frog", "vaporeon", "lapras")) {
            return new HandMorphStyle.SproutFin();
        }
        if ((anatomy != null && anatomy.isQuadruped())
                || (props != null && props.valid() && props.quadrupedModel())
                || containsAny(low, "wolf", "cat", "ocelot", "fox", "polar_bear", "panda", "spider", "cave_spider", "warden", "ravager", "flareon", "eevee", "jolteon", "umbreon", "espeon")) {
            return new HandMorphStyle.SproutClaws(3);
        }
        return new HandMorphStyle.StandardLimb();
    }

    private static boolean containsAny(String value, String... tokens) {
        for (String token : tokens) {
            if (value.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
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
            return min;
        }
        return Math.max(min, Math.min(max, v));
    }
}

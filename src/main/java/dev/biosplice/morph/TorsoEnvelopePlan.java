package dev.biosplice.morph;

import dev.biosplice.type.UnitInterval;
public final class TorsoEnvelopePlan {
    public static final float PAINT_COMPLETE = 0.36f;
    public static final float GROW_COMPLETE = 0.76f;
    public static final float CROSSFADE_START = 0.78f;
    public static final float CROSSFADE_END = 0.96f;
    public static final float REPLACED_THRESHOLD = 0.98f;
    public static final float MIN_ENVELOPE_SCALE = 0.25f;
    public static final float MAX_ENVELOPE_SCALE = 14.0f;

    private TorsoEnvelopePlan() {}

    public record EnvelopeScaleTarget(float xScale, float yScale, float zScale) {
        public static final EnvelopeScaleTarget IDENTITY = new EnvelopeScaleTarget(1.0f, 1.0f, 1.0f);

        public EnvelopeScaleTarget {
            xScale = clampEnvelope(xScale);
            yScale = clampEnvelope(yScale);
            zScale = clampEnvelope(zScale);
        }

        public static EnvelopeScaleTarget matchMobTorso(
                MorphProportionMath.PartBounds effectiveTorso,
                float normScale,
                boolean horizontalOrientation
        ) {
            if (!effectiveTorso.isValid() || !Float.isFinite(normScale) || normScale <= 0.0f) {
                return IDENTITY;
            }
            float tx = (effectiveTorso.sizeX() * normScale) / MorphProportionMath.PLAYER_TORSO_W;
            float ty;
            float tz;
            if (horizontalOrientation) {
                ty = (effectiveTorso.sizeZ() * normScale) / MorphProportionMath.PLAYER_TORSO_H;
                tz = (effectiveTorso.sizeY() * normScale) / MorphProportionMath.PLAYER_TORSO_D;
            } else {
                ty = (effectiveTorso.sizeY() * normScale) / MorphProportionMath.PLAYER_TORSO_H;
                tz = (effectiveTorso.sizeZ() * normScale) / MorphProportionMath.PLAYER_TORSO_D;
            }
            return new EnvelopeScaleTarget(tx, ty, tz);
        }

        private static float clampEnvelope(float value) {
            if (!Float.isFinite(value)) {
                return 1.0f;
            }
            return Math.max(MIN_ENVELOPE_SCALE, Math.min(MAX_ENVELOPE_SCALE, value));
        }
    }

    public sealed interface InfusionPhase permits
            InfusionPhase.Intact,
            InfusionPhase.PaintingOrigin,
            InfusionPhase.GrowingOutward,
            InfusionPhase.CrossfadingMatched,
            InfusionPhase.Replaced {

        Intact INTACT = new Intact();
        Replaced REPLACED = new Replaced();

        record Intact() implements InfusionPhase {}

        record PaintingOrigin(UnitInterval paintProgress) implements InfusionPhase {}

        record GrowingOutward(UnitInterval scaleProgress, UnitInterval alignProgress) implements InfusionPhase {}

        record CrossfadingMatched(UnitInterval mobAlpha, float mobShellScale) implements InfusionPhase {
            public CrossfadingMatched {
                mobShellScale = Float.isFinite(mobShellScale) ? Math.max(0.90f, Math.min(1.0f, mobShellScale)) : 1.0f;
            }
        }

        record Replaced() implements InfusionPhase {}

        default float playerPaintProgress() {
            return switch (this) {
                case Intact _ -> 0.0f;
                case PaintingOrigin(UnitInterval paintP) -> paintP.value();
                case GrowingOutward _, CrossfadingMatched _, Replaced _ -> 1.0f;
            };
        }

        default float playerScaleProgress() {
            return switch (this) {
                case Intact _, PaintingOrigin _ -> 0.0f;
                case GrowingOutward(UnitInterval scaleP, _) -> scaleP.value();
                case CrossfadingMatched _, Replaced _ -> 1.0f;
            };
        }

        default float playerAlignProgress() {
            return switch (this) {
                case Intact _, PaintingOrigin _ -> 0.0f;
                case GrowingOutward(_, UnitInterval alignP) -> alignP.value();
                case CrossfadingMatched _, Replaced _ -> 1.0f;
            };
        }

        default float mobTorsoAlpha() {
            return switch (this) {
                case Intact _, PaintingOrigin _, GrowingOutward _ -> 0.0f;
                case CrossfadingMatched(UnitInterval alpha, _) -> alpha.value();
                case Replaced _ -> 1.0f;
            };
        }

        default float mobTorsoShellScale() {
            return switch (this) {
                case Intact _, PaintingOrigin _, GrowingOutward _, Replaced _ -> 1.0f;
                case CrossfadingMatched(_, float shellScale) -> shellScale;
            };
        }

        default float playerEnvelopeShrink() {
            return switch (this) {
                case Intact _, PaintingOrigin _, GrowingOutward _ -> 1.0f;
                case CrossfadingMatched(UnitInterval alpha, _) -> 1.0f - 0.14f * alpha.value();
                case Replaced _ -> 0.86f;
            };
        }
    }

    public static InfusionPhase evaluate(
            float torsoProgress,
            boolean hasSwappableTorso,
            boolean hasCoreTorso,
            boolean allowsPreHeadBlend
    ) {
        if (!hasSwappableTorso || !hasCoreTorso || !Float.isFinite(torsoProgress) || torsoProgress <= 0.01f) {
            return InfusionPhase.INTACT;
        }
        if (torsoProgress >= REPLACED_THRESHOLD) {
            return InfusionPhase.REPLACED;
        }
        if (torsoProgress < PAINT_COMPLETE) {
            float paintP = MorphProportionMath.smoothRange(torsoProgress, 0.01f, PAINT_COMPLETE);
            return new InfusionPhase.PaintingOrigin(UnitInterval.ofClamped(paintP));
        }
        if (torsoProgress < CROSSFADE_START || !allowsPreHeadBlend) {
            float scaleP = MorphProportionMath.smoothRange(torsoProgress, PAINT_COMPLETE, GROW_COMPLETE);
            float alignP = MorphProportionMath.smoothRange(torsoProgress, PAINT_COMPLETE, GROW_COMPLETE);
            return new InfusionPhase.GrowingOutward(
                    UnitInterval.ofClamped(scaleP),
                    UnitInterval.ofClamped(alignP)
            );
        }
        float alpha = MorphProportionMath.smoothRange(torsoProgress, CROSSFADE_START, CROSSFADE_END);
        float shellScale = 0.96f + 0.04f * MorphProportionMath.smoothRange(torsoProgress, CROSSFADE_START, REPLACED_THRESHOLD);
        return new InfusionPhase.CrossfadingMatched(UnitInterval.ofClamped(alpha), shellScale);
    }
}

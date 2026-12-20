package dev.biosplice.morph;

import dev.biosplice.type.RenderOpacity;
import dev.biosplice.type.UnitInterval;

public record BodySwapPlan(
        RigAnatomy anatomy,
        LimbState arms,
        LimbState legs,
        RegionState torso,
        RegionState head,
        UnitInterval effectiveLimbSwap,
        UnitInterval headScaleProgress,
        FeatureGrowth features
) {
    public BodySwapPlan {
        features = features == null ? FeatureGrowth.NONE : features;
    }

    public BodySwapPlan(
            RigAnatomy anatomy,
            LimbState arms,
            LimbState legs,
            RegionState torso,
            RegionState head,
            UnitInterval effectiveLimbSwap,
            UnitInterval headScaleProgress,
            UnitInterval tailGrowth,
            UnitInterval headAppendageGrowth
    ) {
        this(anatomy, arms, legs, torso, head, effectiveLimbSwap, headScaleProgress,
                new FeatureGrowth(tailGrowth, tailGrowth, headAppendageGrowth));
    }

    public UnitInterval wingGrowth() { return features.wings(); }
    public UnitInterval tailGrowth() { return features.tail(); }
    public UnitInterval headAppendageGrowth() { return features.headAppendages(); }

    public static final float ABSORB_START_THRESHOLD = 0.08f;

    public static final BodySwapPlan INTACT = new BodySwapPlan(
            RigAnatomy.STANDARD_BIPED,
            LimbState.PLAYER_INTACT,
            LimbState.PLAYER_INTACT,
            RegionState.PLAYER_INTACT,
            RegionState.PLAYER_INTACT,
            UnitInterval.ZERO,
            UnitInterval.ZERO,
            FeatureGrowth.NONE
    );

    public sealed interface LimbState permits
            LimbState.PlayerIntact,
            LimbState.Absorbing,
            LimbState.Swapping,
            LimbState.Replaced {

        PlayerIntact PLAYER_INTACT = new PlayerIntact();
        Replaced REPLACED = new Replaced();

        record PlayerIntact() implements LimbState {}
        record Absorbing(UnitInterval visibleFraction, UnitInterval cuffRetract) implements LimbState {}
        record Swapping(UnitInterval swapFactor, boolean hidePlayerPart) implements LimbState {}
        record Replaced() implements LimbState {}

        default boolean hidePlayerPart() {
            return switch (this) {
                case PlayerIntact p -> false;
                case Absorbing a -> true;
                case Swapping s -> s.hidePlayerPart();
                case Replaced r -> true;
            };
        }

        default boolean isAbsorbing() {
            return this instanceof Absorbing;
        }

        default float absorbVisibleFraction() {
            return switch (this) {
                case Absorbing a -> a.visibleFraction().value();
                case PlayerIntact _, Swapping _, Replaced _ -> 1.0f;
            };
        }

        default float cuffRetractFactor() {
            return switch (this) {
                case Absorbing a -> a.cuffRetract().value();
                case PlayerIntact _, Swapping _, Replaced _ -> 1.0f;
            };
        }

        default float targetSwapFactor() {
            return switch (this) {
                case PlayerIntact _, Absorbing _ -> 0.0f;
                case Swapping s -> s.swapFactor().value();
                case Replaced _ -> 1.0f;
            };
        }
    }

    public sealed interface RegionState permits
            RegionState.PlayerIntact,
            RegionState.Swapping,
            RegionState.Replaced {

        PlayerIntact PLAYER_INTACT = new PlayerIntact();
        Replaced REPLACED = new Replaced();

        record PlayerIntact() implements RegionState {}
        record Swapping(UnitInterval swapFactor, boolean hidePlayerPart) implements RegionState {}
        record Replaced() implements RegionState {}

        default boolean hidePlayerPart() {
            return switch (this) {
                case PlayerIntact p -> false;
                case Swapping s -> s.hidePlayerPart();
                case Replaced r -> true;
            };
        }

        default float targetSwapFactor() {
            return switch (this) {
                case PlayerIntact p -> 0.0f;
                case Swapping s -> s.swapFactor().value();
                case Replaced r -> 1.0f;
            };
        }
    }

    public boolean hidePlayerArms() {
        return arms.hidePlayerPart();
    }

    public boolean hidePlayerLegs() {
        return legs.hidePlayerPart();
    }

    public boolean hidePlayerTorso() {
        return torso.hidePlayerPart();
    }

    public boolean hidePlayerHead() {
        return head.hidePlayerPart();
    }

    public float targetLimbsSwapFactor() {
        return Math.max(arms.targetSwapFactor(), legs.targetSwapFactor());
    }

    public boolean hasAnyTargetSwap() {
        return targetLimbsSwapFactor() > RenderOpacity.HIDDEN_THRESHOLD
                || torso.targetSwapFactor() > RenderOpacity.HIDDEN_THRESHOLD
                || head.targetSwapFactor() > RenderOpacity.HIDDEN_THRESHOLD
                || features.wings().value() > RenderOpacity.HIDDEN_THRESHOLD
                || features.tail().value() > RenderOpacity.HIDDEN_THRESHOLD
                || features.headAppendages().value() > RenderOpacity.HIDDEN_THRESHOLD;
    }

    public static BodySwapPlan evaluate(
            MorphProportionMath.TargetProportions props,
            RigAnatomy anatomy,
            StageProgresses progresses
    ) {
        if (anatomy == null || progresses == null) {
            return INTACT;
        }
        MorphProportionMath.TargetProportions safeProps = props != null
                ? props
                : MorphProportionMath.TargetProportions.IDENTITY;
        float limbsP = progresses.limbs().value();
        float torsoP = progresses.torso().value();
        float headP = progresses.head().value();

        float effLimbP = MorphProportionMath.effectiveLimbSwapProgress(limbsP, torsoP, anatomy.isQuadruped());
        boolean swappableLimbs = safeProps.hasSwappableLimbs();

        LimbState armState = evaluateLimb(anatomy.isArmless(), limbsP, effLimbP, swappableLimbs);
        LimbState legState = evaluateLimb(anatomy.isLegless(), limbsP, effLimbP, swappableLimbs);
        RegionState torsoState = evaluateRegion(torsoP, safeProps.hasSwappableTorso());
        RegionState headState = evaluateRegion(headP, safeProps.hasSwappableHead());

        float headScaleP = MorphProportionMath.headScaleProgress(torsoP, headP, safeProps.hasSwappableTorso());
        float bodyFeatP = progresses.bodyFeatures().value();
        float headFeatP = progresses.headFeatures().value();
        UnitInterval wingG = UnitInterval.ofClamped(MorphProportionMath.featureStageGrowthVisibleFrac(bodyFeatP));
        UnitInterval tailG = UnitInterval.ofClamped(MorphProportionMath.featureStageGrowthVisibleFrac(bodyFeatP));
        UnitInterval headAppG = UnitInterval.ofClamped(MorphProportionMath.featureStageGrowthVisibleFrac(headFeatP));

        return new BodySwapPlan(
                anatomy,
                armState,
                legState,
                torsoState,
                headState,
                UnitInterval.ofClamped(effLimbP),
                UnitInterval.ofClamped(headScaleP),
                new FeatureGrowth(wingG, tailG, headAppG)
        );
    }

    private static LimbState evaluateLimb(boolean absentInTarget, float rawLimbsP, float effLimbP, boolean swappableLimbs) {
        if (absentInTarget) {
            if (rawLimbsP > ABSORB_START_THRESHOLD) {
                return new LimbState.Absorbing(
                        UnitInterval.ofClamped(MorphProportionMath.limbAbsorbVisibleFrac(rawLimbsP)),
                        UnitInterval.ofClamped(MorphProportionMath.limbAbsorbCuffRetract(rawLimbsP))
                );
            }
            return LimbState.PLAYER_INTACT;
        }
        if (!swappableLimbs) {
            return LimbState.PLAYER_INTACT;
        }
        float swap = MorphProportionMath.swapFactor(effLimbP);
        if (swap <= RenderOpacity.HIDDEN_THRESHOLD) {
            return LimbState.PLAYER_INTACT;
        }
        if (swap >= RenderOpacity.OPAQUE_THRESHOLD) {
            return LimbState.REPLACED;
        }
        boolean hide = MorphProportionMath.shouldHidePlayerRegion(effLimbP, true);
        return new LimbState.Swapping(UnitInterval.ofClamped(swap), hide);
    }

    private static RegionState evaluateRegion(float stageProgress, boolean swappable) {
        if (!swappable) {
            return RegionState.PLAYER_INTACT;
        }
        float swap = MorphProportionMath.swapFactor(stageProgress);
        if (swap <= RenderOpacity.HIDDEN_THRESHOLD) {
            return RegionState.PLAYER_INTACT;
        }
        if (swap >= RenderOpacity.OPAQUE_THRESHOLD) {
            return RegionState.REPLACED;
        }
        boolean hide = MorphProportionMath.shouldHidePlayerRegion(stageProgress, true);
        return new RegionState.Swapping(UnitInterval.ofClamped(swap), hide);
    }
}

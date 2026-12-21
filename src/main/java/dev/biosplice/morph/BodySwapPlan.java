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
        FeatureGrowth features,
        BodyFusionMode fusionMode
) {
    public enum BodyFusionMode {
        SEPARATE_HEAD,
        FUSED_BODY
    }

    public BodySwapPlan {
        features = features == null ? FeatureGrowth.NONE : features;
        fusionMode = fusionMode == null ? BodyFusionMode.SEPARATE_HEAD : fusionMode;
    }

    public BodySwapPlan(
            RigAnatomy anatomy,
            LimbState arms,
            LimbState legs,
            RegionState torso,
            RegionState head,
            UnitInterval effectiveLimbSwap,
            UnitInterval headScaleProgress,
            FeatureGrowth features
    ) {
        this(anatomy, arms, legs, torso, head, effectiveLimbSwap, headScaleProgress, features, BodyFusionMode.SEPARATE_HEAD);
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
                new FeatureGrowth(tailGrowth, tailGrowth, headAppendageGrowth), BodyFusionMode.SEPARATE_HEAD);
    }

    public boolean isFusedBody() {
        return fusionMode == BodyFusionMode.FUSED_BODY;
    }

    public boolean allowsPreHeadTorsoBlend() {
        return fusionMode == BodyFusionMode.SEPARATE_HEAD;
    }

    public UnitInterval wingGrowth() { return features.wings(); }
    public UnitInterval tailGrowth() { return features.tail(); }
    public UnitInterval headAppendageGrowth() { return features.headAppendages(); }
    public UnitInterval extraLimbsGrowth() { return features.extraLimbs(); }

    public ExtraLimbGrowthPlan.GrowthStage extraLimbGrowthStage(boolean hasExtraLimbs) {
        return ExtraLimbGrowthPlan.GrowthStage.evaluate(features.extraLimbs(), hasExtraLimbs);
    }

    public static final float ABSORB_START_THRESHOLD = 0.48f;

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
            LimbState.Absorbed,
            LimbState.Swapping,
            LimbState.Replaced {

        PlayerIntact PLAYER_INTACT = new PlayerIntact();
        Absorbed ABSORBED = new Absorbed();
        Replaced REPLACED = new Replaced();

        record PlayerIntact() implements LimbState {}
        record Absorbing(UnitInterval visibleFraction, UnitInterval cuffRetract) implements LimbState {}
        record Absorbed() implements LimbState {}
        record Swapping(UnitInterval swapFactor, boolean hidePlayerPart) implements LimbState {}
        record Replaced() implements LimbState {}

        default boolean hidePlayerPart() {
            return switch (this) {
                case PlayerIntact p -> false;
                case Absorbing a -> true;
                case Absorbed a -> true;
                case Swapping s -> s.hidePlayerPart();
                case Replaced r -> true;
            };
        }

        default boolean isAbsorbing() {
            return this instanceof Absorbing;
        }

        default boolean isAbsorbed() {
            return this instanceof Absorbed;
        }

        default float absorbVisibleFraction() {
            return switch (this) {
                case Absorbing a -> a.visibleFraction().value();
                case Absorbed a -> 0.0f;
                case PlayerIntact _, Swapping _, Replaced _ -> 1.0f;
            };
        }

        default float cuffRetractFactor() {
            return switch (this) {
                case Absorbing a -> a.cuffRetract().value();
                case Absorbed a -> 0.0f;
                case PlayerIntact _, Swapping _, Replaced _ -> 1.0f;
            };
        }

        default float targetSwapFactor() {
            return switch (this) {
                case PlayerIntact _, Absorbing _, Absorbed _ -> 0.0f;
                case Swapping s -> s.swapFactor().value();
                case Replaced _ -> 1.0f;
            };
        }
    }

    public sealed interface RegionState permits
            RegionState.PlayerIntact,
            RegionState.MergingIntoCore,
            RegionState.Merged,
            RegionState.DissolvingToOrbit,
            RegionState.Swapping,
            RegionState.Replaced {

        PlayerIntact PLAYER_INTACT = new PlayerIntact();
        Merged MERGED = new Merged();
        Replaced REPLACED = new Replaced();

        record PlayerIntact() implements RegionState {}
        record MergingIntoCore(UnitInterval visibleFraction) implements RegionState {}
        record Merged() implements RegionState {}
        record DissolvingToOrbit(UnitInterval visibleFraction, UnitInterval orbitProgress, UnitInterval cuffRetract) implements RegionState {}
        record Swapping(UnitInterval swapFactor, boolean hidePlayerPart) implements RegionState {}
        record Replaced() implements RegionState {}

        default boolean hidePlayerPart() {
            return switch (this) {
                case PlayerIntact _ -> false;
                case MergingIntoCore _ -> true;
                case Merged _ -> true;
                case DissolvingToOrbit _ -> true;
                case Swapping s -> s.hidePlayerPart();
                case Replaced _ -> true;
            };
        }

        default float targetSwapFactor() {
            return switch (this) {
                case PlayerIntact _, MergingIntoCore _, Merged _ -> 0.0f;
                case DissolvingToOrbit(_, UnitInterval orbitProgress, _) -> orbitProgress.value();
                case Swapping s -> s.swapFactor().value();
                case Replaced _ -> 1.0f;
            };
        }

        default float mergeScaleFactor() {
            return switch (this) {
                case MergingIntoCore m -> m.visibleFraction().value();
                case Merged _ -> 0.0f;
                case DissolvingToOrbit(UnitInterval visibleFraction, _, _) -> visibleFraction.value();
                case PlayerIntact _, Swapping _, Replaced _ -> 1.0f;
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
                || features.headAppendages().value() > RenderOpacity.HIDDEN_THRESHOLD
                || features.extraLimbs().value() > RenderOpacity.HIDDEN_THRESHOLD;
    }

    public static BodySwapPlan evaluate(
            MorphProportionMath.TargetProportions props,
            RigAnatomy anatomy,
            StageProgresses progresses
    ) {
        return evaluate(props, anatomy, progresses, false);
    }

    public static BodySwapPlan evaluate(
            MorphProportionMath.TargetProportions props,
            RigAnatomy anatomy,
            StageProgresses progresses,
            boolean fusedBody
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
        RegionState torsoState;
        RegionState headState;
        if (fusedBody) {
            if (headP <= MorphProportionMath.FUSED_HEAD_DISSOLVE_START) {
                headState = RegionState.PLAYER_INTACT;
                torsoState = RegionState.PLAYER_INTACT;
            } else if (headP < MorphProportionMath.FUSED_HEAD_DISSOLVE_END) {
                float visible = MorphProportionMath.fusedHeadDissolveVisibleFrac(headP);
                headState = new RegionState.MergingIntoCore(UnitInterval.ofClamped(visible));
                torsoState = RegionState.PLAYER_INTACT;
            } else {
                headState = RegionState.MERGED;
                if (!safeProps.hasSwappableTorso()) {
                    torsoState = RegionState.PLAYER_INTACT;
                } else {
                    float swap = MorphProportionMath.smoothRange(headP, MorphProportionMath.FUSED_HEAD_DISSOLVE_END, 0.98f);
                    if (swap <= RenderOpacity.HIDDEN_THRESHOLD) {
                        torsoState = RegionState.PLAYER_INTACT;
                    } else if (swap >= RenderOpacity.OPAQUE_THRESHOLD) {
                        torsoState = RegionState.REPLACED;
                    } else {
                        boolean hide = swap >= MorphProportionMath.HIDE_PLAYER_PART_THRESHOLD;
                        torsoState = new RegionState.Swapping(UnitInterval.ofClamped(swap), hide);
                    }
                }
            }
        } else {
            torsoState = safeProps.isOrbitingOnlyTorso()
                    ? evaluateOrbitingOnlyTorso(torsoP)
                    : evaluateRegion(torsoP, safeProps.hasSwappableTorso());
            headState = evaluateRegion(headP, safeProps.hasSwappableHead());
        }

        float headScaleP = fusedBody
                ? 0.0f
                : MorphProportionMath.headScaleProgress(
                        torsoP,
                        headP,
                        safeProps.hasSwappableTorso(),
                        MorphProportionMath.needsHeadOutwardGrowth(safeProps)
                );
        float bodyFeatP = progresses.bodyFeatures().value();
        float headFeatP = progresses.headFeatures().value();
        UnitInterval wingG = UnitInterval.ofClamped(MorphProportionMath.featureStageGrowthVisibleFrac(bodyFeatP));
        UnitInterval tailG = UnitInterval.ofClamped(MorphProportionMath.featureStageGrowthVisibleFrac(bodyFeatP));
        UnitInterval headAppG = UnitInterval.ofClamped(MorphProportionMath.featureStageGrowthVisibleFrac(headFeatP));
        UnitInterval extraLimbsG = UnitInterval.ofClamped(MorphProportionMath.featureStageGrowthVisibleFrac(bodyFeatP));

        return new BodySwapPlan(
                anatomy,
                armState,
                legState,
                torsoState,
                headState,
                UnitInterval.ofClamped(effLimbP),
                UnitInterval.ofClamped(headScaleP),
                new FeatureGrowth(wingG, tailG, headAppG, extraLimbsG),
                fusedBody ? BodyFusionMode.FUSED_BODY : BodyFusionMode.SEPARATE_HEAD
        );
    }

    private static LimbState evaluateLimb(boolean absentInTarget, float rawLimbsP, float effLimbP, boolean swappableLimbs) {
        if (absentInTarget) {
            if (rawLimbsP >= 0.98f) {
                return LimbState.ABSORBED;
            }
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

    private static RegionState evaluateOrbitingOnlyTorso(float torsoP) {
        if (torsoP <= MorphProportionMath.ORBITING_TORSO_DISSOLVE_START) {
            return RegionState.PLAYER_INTACT;
        }
        if (torsoP >= MorphProportionMath.ORBITING_ROD_EMERGE_END) {
            return RegionState.REPLACED;
        }
        float visible = MorphProportionMath.orbitingTorsoDissolveVisibleFrac(torsoP);
        float orbitP = MorphProportionMath.smoothRange(
                torsoP,
                MorphProportionMath.ORBITING_ROD_EMERGE_START,
                MorphProportionMath.ORBITING_ROD_EMERGE_END
        );
        float cuffRetract = MorphProportionMath.orbitingTorsoCuffRetract(torsoP);
        return new RegionState.DissolvingToOrbit(
                UnitInterval.ofClamped(visible),
                UnitInterval.ofClamped(orbitP),
                UnitInterval.ofClamped(cuffRetract)
        );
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

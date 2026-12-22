package dev.biosplice.domain.rig;

import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.morph.BodySwapPlan;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.morph.StageProgresses;
import dev.biosplice.morph.TorsoEnvelopePlan;
import dev.biosplice.type.RenderOpacity;
import dev.biosplice.type.UnitInterval;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class FiguraStagedAnimationPlan {
    private static final float FEATURE_MIN_SCALE = 0.06f;
    private static final float FEATURE_MIN_ALPHA = 0.18f;
    private static final float CORE_EMERGE_START_SCALE = 0.88f;

    private FiguraStagedAnimationPlan() {}

    public record ChainPosition(int depth, int maxDepth) {
        public static final ChainPosition ROOT = new ChainPosition(0, 0);

        public ChainPosition {
            if (depth < 0) {
                throw new IllegalArgumentException("depth cannot be negative");
            }
            if (maxDepth < depth) {
                throw new IllegalArgumentException("maxDepth cannot be less than depth");
            }
        }

        public float segmentProgress(float stageProgress) {
            if (maxDepth <= 0) {
                return Math.max(0.0f, Math.min(1.0f, stageProgress));
            }
            float span = 1.0f / (maxDepth + 1);
            float start = depth * span * 0.65f;
            float end = Math.min(1.0f, start + span + 0.35f);
            return MorphProportionMath.smoothRange(stageProgress, start, end);
        }
    }

    public sealed interface PartVisualState permits
            PartVisualState.Unchanged,
            PartVisualState.Hidden,
            PartVisualState.Emerging,
            PartVisualState.FullVisible {
        enum Unchanged implements PartVisualState { INSTANCE }

        enum Hidden implements PartVisualState { INSTANCE }

        record Emerging(UnitInterval alpha, float scaleFactor) implements PartVisualState {}

        enum FullVisible implements PartVisualState { INSTANCE }
    }

    public static PartVisualState evaluatePart(
            FiguraNodeRole role,
            ChainPosition chain,
            MorphPhase phase,
            RigExecutionPolicy.RenderHandoffMode handoffMode,
            StageProgresses progresses,
            boolean atomicRevealed,
            boolean hasSwappableTorso,
            boolean hasCoreTorso
    ) {
        return evaluatePart(
                role,
                false,
                chain,
                phase,
                handoffMode,
                progresses,
                atomicRevealed,
                hasSwappableTorso,
                hasCoreTorso
        );
    }

    public static PartVisualState evaluatePart(
            FiguraNodeRole role,
            boolean inheritsSameCoreParent,
            ChainPosition chain,
            MorphPhase phase,
            RigExecutionPolicy.RenderHandoffMode handoffMode,
            StageProgresses progresses,
            boolean atomicRevealed,
            boolean hasSwappableTorso,
            boolean hasCoreTorso
    ) {
        if (role instanceof FiguraNodeRole.CosmeticExcluded) {
            return PartVisualState.Unchanged.INSTANCE;
        }
        if (role instanceof FiguraNodeRole.CoreRegion && inheritsSameCoreParent) {
            return PartVisualState.Unchanged.INSTANCE;
        }
        if (phase == MorphPhase.MORPHED || atomicRevealed) {
            return PartVisualState.FullVisible.INSTANCE;
        }
        if (handoffMode == RigExecutionPolicy.RenderHandoffMode.VANILLA_ONLY_FALLBACK) {
            return PartVisualState.Hidden.INSTANCE;
        }
        if (handoffMode == RigExecutionPolicy.RenderHandoffMode.ATOMIC_WHOLE_BODY_DISSOLVE) {
            return PartVisualState.Hidden.INSTANCE;
        }
        if (!phase.isActivelyMorphing()) {
            return PartVisualState.Hidden.INSTANCE;
        }
        return switch (role) {
            case FiguraNodeRole.CosmeticExcluded _ -> PartVisualState.Unchanged.INSTANCE;
            case FiguraNodeRole.Container _ -> PartVisualState.FullVisible.INSTANCE;
            case FiguraNodeRole.CoreRegion(BodyRegion region) -> evaluateCoreRegion(
                    region,
                    progresses,
                    hasSwappableTorso,
                    hasCoreTorso
            );
            case FiguraNodeRole.BodyFeature _ -> evaluateFeatureGrowth(
                    progresses.bodyFeatures().value(),
                    chain
            );
            case FiguraNodeRole.HeadFeature _ -> evaluateFeatureGrowth(
                    progresses.headFeatures().value(),
                    chain
            );
        };
    }

    private static PartVisualState evaluateCoreRegion(
            BodyRegion region,
            StageProgresses progresses,
            boolean hasSwappableTorso,
            boolean hasCoreTorso
    ) {
        return switch (region) {
            case LEFT_ARM, RIGHT_ARM, LEFT_LEG, RIGHT_LEG -> {
                float limbSwap = MorphProportionMath.swapFactor(progresses.limbs().value());
                yield evaluateCrossfade(limbSwap);
            }
            case TORSO, CAPE, ELYTRA -> {
                TorsoEnvelopePlan.InfusionPhase torsoPhase = TorsoEnvelopePlan.evaluate(
                        progresses.torso().value(),
                        hasSwappableTorso,
                        hasCoreTorso,
                        true
                );
                yield switch (torsoPhase) {
                    case TorsoEnvelopePlan.InfusionPhase.Intact _,
                         TorsoEnvelopePlan.InfusionPhase.GrowingOutward _ -> PartVisualState.Hidden.INSTANCE;
                    case TorsoEnvelopePlan.InfusionPhase.CrossfadingMatched(UnitInterval alpha, float shellScale) ->
                            alpha.value() <= RenderOpacity.HIDDEN_THRESHOLD
                                    ? PartVisualState.Hidden.INSTANCE
                                    : new PartVisualState.Emerging(alpha, shellScale);
                    case TorsoEnvelopePlan.InfusionPhase.Replaced _ -> PartVisualState.FullVisible.INSTANCE;
                };
            }
            case HEAD -> {
                float headSwap = MorphProportionMath.swapFactor(progresses.head().value());
                yield evaluateCrossfade(headSwap);
            }
        };
    }

    private static PartVisualState evaluateCrossfade(float swapFactor) {
        if (swapFactor < MorphProportionMath.HIDE_PLAYER_PART_THRESHOLD) {
            return PartVisualState.Hidden.INSTANCE;
        }
        float remapped = (swapFactor - MorphProportionMath.HIDE_PLAYER_PART_THRESHOLD)
                / Math.max(0.01f, 1.0f - MorphProportionMath.HIDE_PLAYER_PART_THRESHOLD);
        if (remapped >= RenderOpacity.OPAQUE_THRESHOLD) {
            return PartVisualState.FullVisible.INSTANCE;
        }
        float alpha = MorphProportionMath.swapVisualAlpha(remapped);
        float scale = CORE_EMERGE_START_SCALE + (1.0f - CORE_EMERGE_START_SCALE) * remapped;
        return new PartVisualState.Emerging(UnitInterval.ofClamped(alpha), scale);
    }

    private static PartVisualState evaluateFeatureGrowth(float stageProgress, ChainPosition chain) {
        float growth = MorphProportionMath.featureStageGrowthVisibleFrac(stageProgress);
        if (growth <= RenderOpacity.HIDDEN_THRESHOLD) {
            return PartVisualState.Hidden.INSTANCE;
        }
        float seg = chain.segmentProgress(growth);
        if (seg <= RenderOpacity.HIDDEN_THRESHOLD) {
            return PartVisualState.Hidden.INSTANCE;
        }
        if (seg >= RenderOpacity.OPAQUE_THRESHOLD) {
            return PartVisualState.FullVisible.INSTANCE;
        }
        float scale = FEATURE_MIN_SCALE + (1.0f - FEATURE_MIN_SCALE) * seg;
        float alpha = FEATURE_MIN_ALPHA + (1.0f - FEATURE_MIN_ALPHA) * seg;
        return new PartVisualState.Emerging(UnitInterval.ofClamped(alpha), scale);
    }

    public static PartRegionMask evaluateVanillaHiddenMask(
            MorphPhase phase,
            RigExecutionPolicy.RenderHandoffMode handoffMode,
            PartRegionMask mappedRegions,
            StageProgresses progresses,
            boolean atomicRevealed
    ) {
        if (phase == MorphPhase.MORPHED || atomicRevealed) {
            return PartRegionMask.ALL_CORE;
        }
        if (handoffMode == RigExecutionPolicy.RenderHandoffMode.ATOMIC_WHOLE_BODY_DISSOLVE
                || handoffMode == RigExecutionPolicy.RenderHandoffMode.VANILLA_ONLY_FALLBACK
                || !phase.isActivelyMorphing()) {
            return PartRegionMask.EMPTY;
        }
        PartRegionMask hidden = PartRegionMask.EMPTY;
        if (MorphProportionMath.shouldHidePlayerRegion(progresses.limbs().value(), true)) {
            hidden = hidden.with(BodyRegion.LEFT_ARM)
                    .with(BodyRegion.RIGHT_ARM)
                    .with(BodyRegion.LEFT_LEG)
                    .with(BodyRegion.RIGHT_LEG);
        }
        TorsoEnvelopePlan.InfusionPhase torsoPhase = TorsoEnvelopePlan.evaluate(
                progresses.torso().value(),
                true,
                true,
                true
        );
        if (torsoPhase instanceof TorsoEnvelopePlan.InfusionPhase.Replaced
                || (torsoPhase instanceof TorsoEnvelopePlan.InfusionPhase.CrossfadingMatched(UnitInterval alpha, _)
                && alpha.value() >= MorphProportionMath.HIDE_PLAYER_PART_THRESHOLD)) {
            hidden = hidden.with(BodyRegion.TORSO)
                    .with(BodyRegion.CAPE)
                    .with(BodyRegion.ELYTRA);
        }
        if (MorphProportionMath.shouldHidePlayerRegion(progresses.head().value(), true)) {
            hidden = hidden.with(BodyRegion.HEAD);
        }
        return new PartRegionMask(hidden.bits() & mappedRegions.bits());
    }

    public static boolean requiresOutwardTorsoGrowth(BodySwapPlan swapPlan, float torsoProgress) {
        return TorsoEnvelopePlan.evaluate(torsoProgress, true, true, swapPlan.allowsPreHeadTorsoBlend())
                instanceof TorsoEnvelopePlan.InfusionPhase.GrowingOutward;
    }
}

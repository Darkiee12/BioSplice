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
    private static final float LIMB_ADAPT_END = 0.74f;
    private static final float LIMB_MORPH_START = 0.76f;
    private static final float HEAD_ADAPT_END = 0.74f;
    private static final float HEAD_MORPH_START = 0.76f;
    private static final float COMPLETE_THRESHOLD = 0.98f;
    private static final float MORPH_ALPHA_FULL = 0.72f;
    private static final float MIN_MORPH_START_SCALE = 0.72f;
    private static final float MAX_MORPH_START_SCALE = 1.32f;
    private static final float MIN_HIP_DROP = -0.45f;
    private static final float MAX_HIP_DROP = 0.75f;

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

    public sealed interface RegionVisualEnvelope permits
            RegionVisualEnvelope.Unmeasured,
            RegionVisualEnvelope.Measured {
        enum Unmeasured implements RegionVisualEnvelope { INSTANCE }

        record Measured(
                float widthRatio,
                float heightRatio,
                float depthRatio,
                float minY,
                float centerY,
                float maxY
        ) implements RegionVisualEnvelope {
            public Measured {
                widthRatio = clampRatio(widthRatio);
                heightRatio = clampRatio(heightRatio);
                depthRatio = clampRatio(depthRatio);
                minY = Float.isFinite(minY) ? minY : 0.0f;
                centerY = Float.isFinite(centerY) ? centerY : minY;
                maxY = Float.isFinite(maxY) ? Math.max(minY, maxY) : minY;
            }

            public float uniformScaleRatio() {
                double volumeRatio = (double) widthRatio * (double) heightRatio * (double) depthRatio;
                return clampRatio((float) Math.cbrt(volumeRatio));
            }

            public float startingMorphScale() {
                float uniform = uniformScaleRatio();
                float inv = 1.0f / Math.max(0.25f, uniform);
                float blended = 1.0f + (inv - 1.0f) * 0.35f;
                return Math.max(MIN_MORPH_START_SCALE, Math.min(MAX_MORPH_START_SCALE, blended));
            }
        }

        static RegionVisualEnvelope fromBounds(
                MorphProportionMath.PartBounds bounds,
                float referenceW,
                float referenceH,
                float referenceD
        ) {
            if (!bounds.isValid() || referenceW <= 0.0f || referenceH <= 0.0f || referenceD <= 0.0f) {
                return Unmeasured.INSTANCE;
            }
            return new Measured(
                    bounds.sizeX() / referenceW,
                    bounds.sizeY() / referenceH,
                    bounds.sizeZ() / referenceD,
                    bounds.minY(),
                    bounds.centerY(),
                    bounds.maxY()
            );
        }

        default float startingMorphScale() {
            return switch (this) {
                case Unmeasured _ -> 0.90f;
                case Measured m -> m.startingMorphScale();
            };
        }

        private static float clampRatio(float v) {
            if (!Float.isFinite(v) || v <= 0.0f) {
                return 1.0f;
            }
            return Math.max(0.22f, Math.min(3.20f, v));
        }
    }

    public record AvatarVisualGeometry(
            RegionVisualEnvelope legs,
            RegionVisualEnvelope arms,
            RegionVisualEnvelope torso,
            RegionVisualEnvelope head
    ) {
        public static final AvatarVisualGeometry UNMEASURED = new AvatarVisualGeometry(
                RegionVisualEnvelope.Unmeasured.INSTANCE,
                RegionVisualEnvelope.Unmeasured.INSTANCE,
                RegionVisualEnvelope.Unmeasured.INSTANCE,
                RegionVisualEnvelope.Unmeasured.INSTANCE
        );

        public static AvatarVisualGeometry fromBounds(
                MorphProportionMath.PartBounds repLeg,
                MorphProportionMath.PartBounds repArm,
                MorphProportionMath.PartBounds torsoBounds,
                MorphProportionMath.PartBounds headBounds
        ) {
            return new AvatarVisualGeometry(
                    RegionVisualEnvelope.fromBounds(
                            repLeg,
                            MorphProportionMath.PLAYER_LIMB_W,
                            MorphProportionMath.PLAYER_LIMB_H,
                            MorphProportionMath.PLAYER_LIMB_D
                    ),
                    RegionVisualEnvelope.fromBounds(
                            repArm,
                            MorphProportionMath.PLAYER_LIMB_W,
                            MorphProportionMath.PLAYER_LIMB_H,
                            MorphProportionMath.PLAYER_LIMB_D
                    ),
                    RegionVisualEnvelope.fromBounds(
                            torsoBounds,
                            MorphProportionMath.PLAYER_TORSO_W,
                            MorphProportionMath.PLAYER_TORSO_H,
                            MorphProportionMath.PLAYER_TORSO_D
                    ),
                    RegionVisualEnvelope.fromBounds(
                            headBounds,
                            MorphProportionMath.PLAYER_HEAD_W,
                            MorphProportionMath.PLAYER_HEAD_H,
                            MorphProportionMath.PLAYER_HEAD_D
                    )
            );
        }

        public RegionVisualEnvelope forRegion(BodyRegion region) {
            return switch (region) {
                case LEFT_LEG, RIGHT_LEG -> legs;
                case LEFT_ARM, RIGHT_ARM -> arms;
                case TORSO, CAPE, ELYTRA -> torso;
                case HEAD -> head;
            };
        }

        public float hipJunctionDropY() {
            if (legs instanceof RegionVisualEnvelope.Measured m) {
                float delta = m.minY() - MorphProportionMath.PLAYER_WAIST_Y;
                return Math.max(MIN_HIP_DROP, Math.min(MAX_HIP_DROP, delta));
            }
            return 0.0f;
        }
    }

    public sealed interface RegionMorphSubPhase permits
            RegionMorphSubPhase.Awaiting,
            RegionMorphSubPhase.AdaptingEnvelope,
            RegionMorphSubPhase.MorphingMesh,
            RegionMorphSubPhase.Completed {
        enum Awaiting implements RegionMorphSubPhase { INSTANCE }

        record AdaptingEnvelope(
                UnitInterval progress,
                UnitInterval junctionAlign
        ) implements RegionMorphSubPhase {}

        record MorphingMesh(
                UnitInterval progress,
                UnitInterval targetAlpha,
                float targetUniformScale,
                UnitInterval vanillaFade
        ) implements RegionMorphSubPhase {
            public MorphingMesh {
                targetUniformScale = Float.isFinite(targetUniformScale)
                        ? Math.max(0.35f, Math.min(1.85f, targetUniformScale))
                        : 1.0f;
            }
        }

        enum Completed implements RegionMorphSubPhase { INSTANCE }

        default boolean hidesVanillaRegion() {
            return switch (this) {
                case Awaiting _, AdaptingEnvelope _ -> false;
                case MorphingMesh m -> m.progress().value() >= MorphProportionMath.HIDE_PLAYER_PART_THRESHOLD;
                case Completed _ -> true;
            };
        }

        default float junctionAlignProgress() {
            return switch (this) {
                case Awaiting _ -> 0.0f;
                case AdaptingEnvelope(_, UnitInterval align) -> align.value();
                case MorphingMesh _, Completed _ -> 1.0f;
            };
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

    public static RegionMorphSubPhase evaluateCoreSubPhase(
            BodyRegion region,
            StageProgresses progresses,
            AvatarVisualGeometry geometry,
            boolean hasSwappableTorso,
            boolean hasCoreTorso
    ) {
        RegionVisualEnvelope envelope = geometry.forRegion(region);
        return switch (region) {
            case LEFT_ARM, RIGHT_ARM, LEFT_LEG, RIGHT_LEG ->
                    evaluateRegionSubPhase(progresses.limbs().value(), LIMB_ADAPT_END, LIMB_MORPH_START, envelope);
            case TORSO, CAPE, ELYTRA -> evaluateTorsoSubPhase(
                    progresses.torso().value(),
                    hasSwappableTorso,
                    hasCoreTorso,
                    envelope
            );
            case HEAD ->
                    evaluateRegionSubPhase(progresses.head().value(), HEAD_ADAPT_END, HEAD_MORPH_START, envelope);
        };
    }

    public static float evaluateLimbJunctionAlign(StageProgresses progresses, AvatarVisualGeometry geometry) {
        return evaluateCoreSubPhase(BodyRegion.LEFT_LEG, progresses, geometry, true, true).junctionAlignProgress();
    }

    private static RegionMorphSubPhase evaluateRegionSubPhase(
            float stageProgress,
            float adaptEnd,
            float morphStart,
            RegionVisualEnvelope envelope
    ) {
        if (!Float.isFinite(stageProgress) || stageProgress <= 0.01f) {
            return RegionMorphSubPhase.Awaiting.INSTANCE;
        }
        if (stageProgress >= COMPLETE_THRESHOLD) {
            return RegionMorphSubPhase.Completed.INSTANCE;
        }
        if (stageProgress < morphStart) {
            float adaptP = MorphProportionMath.smoothRange(stageProgress, 0.0f, adaptEnd);
            float alignP = MorphProportionMath.smoothRange(stageProgress, 0.04f, adaptEnd);
            return new RegionMorphSubPhase.AdaptingEnvelope(
                    UnitInterval.ofClamped(adaptP),
                    UnitInterval.ofClamped(alignP)
            );
        }
        float morphP = MorphProportionMath.smoothRange(stageProgress, morphStart, COMPLETE_THRESHOLD);
        float startScale = envelope.startingMorphScale();
        float uniformScale = startScale + (1.0f - startScale) * morphP;
        float alpha = MorphProportionMath.smoothRange(morphP, 0.0f, MORPH_ALPHA_FULL);
        float vanillaFade = 1.0f - MorphProportionMath.smoothRange(morphP, 0.0f, MorphProportionMath.HIDE_PLAYER_PART_THRESHOLD);
        return new RegionMorphSubPhase.MorphingMesh(
                UnitInterval.ofClamped(morphP),
                UnitInterval.ofClamped(alpha),
                uniformScale,
                UnitInterval.ofClamped(vanillaFade)
        );
    }

    private static RegionMorphSubPhase evaluateTorsoSubPhase(
            float torsoProgress,
            boolean hasSwappableTorso,
            boolean hasCoreTorso,
            RegionVisualEnvelope envelope
    ) {
        TorsoEnvelopePlan.InfusionPhase torsoPhase = TorsoEnvelopePlan.evaluate(
                torsoProgress,
                hasSwappableTorso,
                hasCoreTorso,
                true
        );
        return switch (torsoPhase) {
            case TorsoEnvelopePlan.InfusionPhase.Intact _ -> RegionMorphSubPhase.Awaiting.INSTANCE;
            case TorsoEnvelopePlan.InfusionPhase.GrowingOutward(UnitInterval scaleP, UnitInterval alignP) ->
                    new RegionMorphSubPhase.AdaptingEnvelope(scaleP, alignP);
            case TorsoEnvelopePlan.InfusionPhase.CrossfadingMatched(UnitInterval alpha, float shellScale) -> {
                float morphP = MorphProportionMath.smoothRange(
                        torsoProgress,
                        TorsoEnvelopePlan.CROSSFADE_START,
                        TorsoEnvelopePlan.REPLACED_THRESHOLD
                );
                float startScale = envelope instanceof RegionVisualEnvelope.Measured
                        ? envelope.startingMorphScale()
                        : shellScale;
                float uniformScale = startScale + (1.0f - startScale) * morphP;
                float vanillaFade = 1.0f - MorphProportionMath.smoothRange(
                        morphP,
                        0.0f,
                        MorphProportionMath.HIDE_PLAYER_PART_THRESHOLD
                );
                yield new RegionMorphSubPhase.MorphingMesh(
                        UnitInterval.ofClamped(morphP),
                        alpha,
                        uniformScale,
                        UnitInterval.ofClamped(vanillaFade)
                );
            }
            case TorsoEnvelopePlan.InfusionPhase.Replaced _ -> RegionMorphSubPhase.Completed.INSTANCE;
        };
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
                hasCoreTorso,
                AvatarVisualGeometry.UNMEASURED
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
        return evaluatePart(
                role,
                inheritsSameCoreParent,
                chain,
                phase,
                handoffMode,
                progresses,
                atomicRevealed,
                hasSwappableTorso,
                hasCoreTorso,
                AvatarVisualGeometry.UNMEASURED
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
            boolean hasCoreTorso,
            AvatarVisualGeometry geometry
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
                    geometry,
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
            AvatarVisualGeometry geometry,
            boolean hasSwappableTorso,
            boolean hasCoreTorso
    ) {
        RegionMorphSubPhase subPhase = evaluateCoreSubPhase(
                region,
                progresses,
                geometry,
                hasSwappableTorso,
                hasCoreTorso
        );
        return switch (subPhase) {
            case RegionMorphSubPhase.Awaiting _,
                 RegionMorphSubPhase.AdaptingEnvelope _ -> PartVisualState.Hidden.INSTANCE;
            case RegionMorphSubPhase.MorphingMesh m -> m.targetAlpha().value() <= RenderOpacity.HIDDEN_THRESHOLD
                    ? PartVisualState.Hidden.INSTANCE
                    : new PartVisualState.Emerging(m.targetAlpha(), m.targetUniformScale());
            case RegionMorphSubPhase.Completed _ -> PartVisualState.FullVisible.INSTANCE;
        };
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
        if (evaluateCoreSubPhase(BodyRegion.LEFT_LEG, progresses, AvatarVisualGeometry.UNMEASURED, true, true).hidesVanillaRegion()) {
            hidden = hidden.with(BodyRegion.LEFT_ARM)
                    .with(BodyRegion.RIGHT_ARM)
                    .with(BodyRegion.LEFT_LEG)
                    .with(BodyRegion.RIGHT_LEG);
        }
        if (evaluateCoreSubPhase(BodyRegion.TORSO, progresses, AvatarVisualGeometry.UNMEASURED, true, true).hidesVanillaRegion()) {
            hidden = hidden.with(BodyRegion.TORSO)
                    .with(BodyRegion.CAPE)
                    .with(BodyRegion.ELYTRA);
        }
        if (evaluateCoreSubPhase(BodyRegion.HEAD, progresses, AvatarVisualGeometry.UNMEASURED, true, true).hidesVanillaRegion()) {
            hidden = hidden.with(BodyRegion.HEAD);
        }
        return new PartRegionMask(hidden.bits() & mappedRegions.bits());
    }

    public static boolean requiresOutwardTorsoGrowth(BodySwapPlan swapPlan, float torsoProgress) {
        return TorsoEnvelopePlan.evaluate(torsoProgress, true, true, swapPlan.allowsPreHeadTorsoBlend())
                instanceof TorsoEnvelopePlan.InfusionPhase.GrowingOutward;
    }
}

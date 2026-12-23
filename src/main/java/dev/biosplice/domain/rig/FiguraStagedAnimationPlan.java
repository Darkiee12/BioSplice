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
    private static final float LIMB_PAINT_END = 0.34f;
    private static final float LIMB_RESIZE_END = 0.62f;
    private static final float LIMB_CARVE_START = 0.64f;
    private static final float TORSO_PAINT_END = 0.34f;
    private static final float TORSO_RESIZE_END = 0.62f;
    private static final float TORSO_CARVE_START = 0.64f;
    private static final float HEAD_PAINT_END = 0.34f;
    private static final float HEAD_RESIZE_END = 0.62f;
    private static final float HEAD_CARVE_START = 0.64f;
    private static final float COMPLETE_THRESHOLD = 0.94f;
    private static final float MIN_MORPH_START_SCALE = 0.72f;
    private static final float MAX_MORPH_START_SCALE = 1.32f;
    private static final float MIN_HIP_DROP = -0.45f;
    private static final float MAX_HIP_DROP = 0.75f;
    private static final float ARM_POSE_ROTATE_START = 0.10f;
    private static final float ARM_POSE_ROTATE_END = 0.72f;

    private FiguraStagedAnimationPlan() {}

    public sealed interface ParentRegionGate permits
            ParentRegionGate.Independent,
            ParentRegionGate.GatedByAncestor {
        enum Independent implements ParentRegionGate { INSTANCE }

        record GatedByAncestor(BodyRegion ancestor) implements ParentRegionGate {}
    }

    public record RegionHierarchyGates(
            ParentRegionGate leftArm,
            ParentRegionGate rightArm,
            ParentRegionGate leftLeg,
            ParentRegionGate rightLeg,
            ParentRegionGate torso,
            ParentRegionGate head
    ) {
        public static final RegionHierarchyGates ALL_INDEPENDENT = new RegionHierarchyGates(
                ParentRegionGate.Independent.INSTANCE,
                ParentRegionGate.Independent.INSTANCE,
                ParentRegionGate.Independent.INSTANCE,
                ParentRegionGate.Independent.INSTANCE,
                ParentRegionGate.Independent.INSTANCE,
                ParentRegionGate.Independent.INSTANCE
        );

        public ParentRegionGate gateFor(BodyRegion region) {
            return switch (region) {
                case LEFT_ARM -> leftArm;
                case RIGHT_ARM -> rightArm;
                case LEFT_LEG -> leftLeg;
                case RIGHT_LEG -> rightLeg;
                case TORSO, CAPE, ELYTRA -> torso;
                case HEAD -> head;
            };
        }
    }

    public sealed interface RegionRenderOwner permits
            RegionRenderOwner.VanillaUnpainted,
            RegionRenderOwner.VanillaWithOverlay,
            RegionRenderOwner.ResizeProxy,
            RegionRenderOwner.CarveProxyAndMesh,
            RegionRenderOwner.AvatarMeshOnly {
        enum VanillaUnpainted implements RegionRenderOwner { INSTANCE }

        enum VanillaWithOverlay implements RegionRenderOwner { INSTANCE }

        record ResizeProxy(
                UnitInterval resizeProgress,
                RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid grid
        ) implements RegionRenderOwner {}

        record CarveProxyAndMesh(
                UnitInterval carveProgress,
                RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid grid
        ) implements RegionRenderOwner {}

        enum AvatarMeshOnly implements RegionRenderOwner { INSTANCE }

        default boolean showsVanillaInner() {
            return this instanceof VanillaUnpainted || this instanceof VanillaWithOverlay;
        }

        default boolean showsVanillaOuterLayer() {
            return this instanceof VanillaUnpainted;
        }

        default boolean showsDirectionalOverlay() {
            return this instanceof VanillaWithOverlay;
        }

        default boolean hasProxyShell() {
            return this instanceof ResizeProxy || this instanceof CarveProxyAndMesh;
        }
    }

    public static RegionRenderOwner evaluateRegionRenderOwner(
            boolean mapped,
            RegionMorphSubPhase subPhase,
            RegionVoxelCarveGrid.RegionCarveVolume volume
    ) {
        if (!mapped) {
            return RegionRenderOwner.VanillaUnpainted.INSTANCE;
        }
        return switch (subPhase) {
            case RegionMorphSubPhase.Awaiting _ -> RegionRenderOwner.VanillaUnpainted.INSTANCE;
            case RegionMorphSubPhase.PaintingOrigin _ -> RegionRenderOwner.VanillaWithOverlay.INSTANCE;
            case RegionMorphSubPhase.ResizingToBounds(UnitInterval resizeP, _) ->
                    volume instanceof RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid grid
                            ? new RegionRenderOwner.ResizeProxy(resizeP, grid)
                            : RegionRenderOwner.VanillaWithOverlay.INSTANCE;
            case RegionMorphSubPhase.CarvingToMesh(UnitInterval carveP) ->
                    volume instanceof RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid grid
                            ? new RegionRenderOwner.CarveProxyAndMesh(carveP, grid)
                            : RegionRenderOwner.AvatarMeshOnly.INSTANCE;
            case RegionMorphSubPhase.Completed _ -> RegionRenderOwner.AvatarMeshOnly.INSTANCE;
        };
    }

    public record CoreRegionOwners(
            RegionRenderOwner leftLeg,
            RegionRenderOwner rightLeg,
            RegionRenderOwner leftArm,
            RegionRenderOwner rightArm,
            RegionRenderOwner torso,
            RegionRenderOwner head
    ) {
        public RegionRenderOwner forRegion(BodyRegion region) {
            return switch (region) {
                case LEFT_LEG -> leftLeg;
                case RIGHT_LEG -> rightLeg;
                case LEFT_ARM -> leftArm;
                case RIGHT_ARM -> rightArm;
                case TORSO -> torso;
                case HEAD -> head;
                default -> RegionRenderOwner.VanillaUnpainted.INSTANCE;
            };
        }
    }

    public record AvatarAlignmentOffset(float bodyDyBlocks, float headDyBlocks) {
        public static final AvatarAlignmentOffset ZERO = new AvatarAlignmentOffset(0.0f, 0.0f);
    }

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
            return Math.max(0.12f, Math.min(3.20f, v));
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
            RegionMorphSubPhase.PaintingOrigin,
            RegionMorphSubPhase.ResizingToBounds,
            RegionMorphSubPhase.CarvingToMesh,
            RegionMorphSubPhase.Completed {
        enum Awaiting implements RegionMorphSubPhase { INSTANCE }

        record PaintingOrigin(UnitInterval paintProgress) implements RegionMorphSubPhase {}

        record ResizingToBounds(
                UnitInterval resizeProgress,
                UnitInterval junctionAlign
        ) implements RegionMorphSubPhase {}

        record CarvingToMesh(UnitInterval carveProgress) implements RegionMorphSubPhase {}

        enum Completed implements RegionMorphSubPhase { INSTANCE }

        default boolean hidesVanillaRegion() {
            return switch (this) {
                case Awaiting _, PaintingOrigin _, ResizingToBounds _ -> false;
                case CarvingToMesh _, Completed _ -> true;
            };
        }

        default boolean revealsTargetMesh() {
            return switch (this) {
                case Awaiting _, PaintingOrigin _, ResizingToBounds _ -> false;
                case CarvingToMesh _, Completed _ -> true;
            };
        }

        default float junctionAlignProgress() {
            return switch (this) {
                case Awaiting _, PaintingOrigin _ -> 0.0f;
                case ResizingToBounds(_, UnitInterval align) -> align.value();
                case CarvingToMesh _, Completed _ -> 1.0f;
            };
        }

        default float envelopePaintProgress() {
            return switch (this) {
                case Awaiting _ -> 0.0f;
                case PaintingOrigin(UnitInterval paint) -> paint.value();
                case ResizingToBounds _, CarvingToMesh _, Completed _ -> 1.0f;
            };
        }

        default float envelopeScaleProgress() {
            return switch (this) {
                case Awaiting _, PaintingOrigin _ -> 0.0f;
                case ResizingToBounds(UnitInterval resize, _) -> resize.value();
                case CarvingToMesh _, Completed _ -> 1.0f;
            };
        }
    }

    public record PartEnvelopeFit(
            float dxBlocks,
            float dyBlocks,
            float dzBlocks,
            float xScale,
            float yScale,
            float zScale,
            float rotStraighten
    ) {
        public static final PartEnvelopeFit IDENTITY = new PartEnvelopeFit(0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f, 0.0f);
    }

    public static PartEnvelopeFit computeRegionEnvelopeFit(
            BodyRegion region,
            RegionMorphSubPhase subPhase,
            RegionVoxelCarveGrid.RegionCarveVolume volume,
            float basePivotXBlocks,
            float basePivotYBlocks,
            float basePivotZBlocks,
            float fallbackScaleX,
            float fallbackScaleY,
            float fallbackScaleZ
    ) {
        float scaleP = subPhase.envelopeScaleProgress();
        float alignP = subPhase.junctionAlignProgress();
        if (scaleP <= 0.005f && alignP <= 0.005f) {
            return PartEnvelopeFit.IDENTITY;
        }
        float refW = switch (region) {
            case LEFT_LEG, RIGHT_LEG, LEFT_ARM, RIGHT_ARM -> MorphProportionMath.PLAYER_LIMB_W;
            case TORSO, CAPE, ELYTRA -> MorphProportionMath.PLAYER_TORSO_W;
            case HEAD -> MorphProportionMath.PLAYER_HEAD_W;
        };
        float refH = switch (region) {
            case LEFT_LEG, RIGHT_LEG, LEFT_ARM, RIGHT_ARM -> MorphProportionMath.PLAYER_LIMB_H;
            case TORSO, CAPE, ELYTRA -> MorphProportionMath.PLAYER_TORSO_H;
            case HEAD -> MorphProportionMath.PLAYER_HEAD_H;
        };
        float refD = switch (region) {
            case LEFT_LEG, RIGHT_LEG, LEFT_ARM, RIGHT_ARM -> MorphProportionMath.PLAYER_LIMB_D;
            case TORSO, CAPE, ELYTRA -> MorphProportionMath.PLAYER_TORSO_D;
            case HEAD -> MorphProportionMath.PLAYER_HEAD_D;
        };
        if (volume instanceof RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid grid) {
            float targetSX = clampFitScale((grid.maxX() - grid.minX()) / refW);
            float targetSY = clampFitScale((grid.maxY() - grid.minY()) / refH);
            float targetSZ = clampFitScale((grid.maxZ() - grid.minZ()) / refD);
            float sx = MorphProportionMath.lerpScale(targetSX, scaleP);
            float sy = MorphProportionMath.lerpScale(targetSY, scaleP);
            float sz = MorphProportionMath.lerpScale(targetSZ, scaleP);
            float targetPivotX = (grid.minX() + grid.maxX()) * 0.5f;
            float targetPivotY = (region == BodyRegion.HEAD) ? grid.maxY() : grid.minY();
            float targetPivotZ = (grid.minZ() + grid.maxZ()) * 0.5f;
            float dx = (targetPivotX - basePivotXBlocks) * alignP;
            float dy = (targetPivotY - basePivotYBlocks) * alignP;
            float dz = (targetPivotZ - basePivotZBlocks) * alignP;
            float rotStraighten = (region == BodyRegion.LEFT_LEG || region == BodyRegion.RIGHT_LEG) ? alignP : 0.0f;
            return new PartEnvelopeFit(dx, dy, dz, sx, sy, sz, rotStraighten);
        }
        float sx = MorphProportionMath.lerpScale(fallbackScaleX, scaleP);
        float sy = MorphProportionMath.lerpScale(fallbackScaleY, scaleP);
        float sz = MorphProportionMath.lerpScale(fallbackScaleZ, scaleP);
        return new PartEnvelopeFit(0.0f, 0.0f, 0.0f, sx, sy, sz, 0.0f);
    }

    private static float clampFitScale(float value) {
        if (!Float.isFinite(value) || value <= 0.0f) {
            return 1.0f;
        }
        return Math.max(0.12f, Math.min(3.20f, value));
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
        return evaluateCoreSubPhase(
                region,
                progresses,
                geometry,
                hasSwappableTorso,
                hasCoreTorso,
                RegionHierarchyGates.ALL_INDEPENDENT
        );
    }

    public static RegionMorphSubPhase evaluateCoreSubPhase(
            BodyRegion region,
            StageProgresses progresses,
            AvatarVisualGeometry geometry,
            boolean hasSwappableTorso,
            boolean hasCoreTorso,
            RegionHierarchyGates gates
    ) {
        RegionMorphSubPhase raw = evaluateUngatedCoreSubPhase(
                region,
                progresses,
                geometry,
                hasSwappableTorso,
                hasCoreTorso
        );
        if (gates.gateFor(region) instanceof ParentRegionGate.GatedByAncestor(BodyRegion ancestor)
                && ancestor != region) {
            RegionMorphSubPhase ancestorPhase = evaluateUngatedCoreSubPhase(
                    ancestor,
                    progresses,
                    geometry,
                    hasSwappableTorso,
                    hasCoreTorso
            );
            if (!ancestorPhase.revealsTargetMesh() && raw.revealsTargetMesh()) {
                return new RegionMorphSubPhase.ResizingToBounds(UnitInterval.ONE, UnitInterval.ONE);
            }
            if (ancestorPhase instanceof RegionMorphSubPhase.CarvingToMesh(UnitInterval ancestorCarve)
                    && raw instanceof RegionMorphSubPhase.Completed) {
                return new RegionMorphSubPhase.CarvingToMesh(ancestorCarve);
            }
        }
        return raw;
    }

    private static RegionMorphSubPhase evaluateUngatedCoreSubPhase(
            BodyRegion region,
            StageProgresses progresses,
            AvatarVisualGeometry geometry,
            boolean hasSwappableTorso,
            boolean hasCoreTorso
    ) {
        return switch (region) {
            case LEFT_ARM, RIGHT_ARM, LEFT_LEG, RIGHT_LEG ->
                    evaluateRegionSubPhase(progresses.limbs().value(), LIMB_PAINT_END, LIMB_RESIZE_END, LIMB_CARVE_START);
            case TORSO, CAPE, ELYTRA -> evaluateTorsoSubPhase(
                    progresses.torso().value(),
                    hasSwappableTorso,
                    hasCoreTorso
            );
            case HEAD ->
                    evaluateRegionSubPhase(progresses.head().value(), HEAD_PAINT_END, HEAD_RESIZE_END, HEAD_CARVE_START);
        };
    }

    public static float evaluateLimbJunctionAlign(StageProgresses progresses, AvatarVisualGeometry geometry) {
        return evaluateCoreSubPhase(
                BodyRegion.LEFT_LEG,
                progresses,
                geometry,
                true,
                true,
                RegionHierarchyGates.ALL_INDEPENDENT
        ).junctionAlignProgress();
    }

    public static float evaluateAvatarArmPoseBlend(
            StageProgresses progresses,
            RegionHierarchyGates gates
    ) {
        float limbsP = progresses.limbs().value();
        float torsoP = progresses.torso().value();
        boolean armsGated = gates.leftArm() instanceof ParentRegionGate.GatedByAncestor
                || gates.rightArm() instanceof ParentRegionGate.GatedByAncestor;
        if (limbsP <= ARM_POSE_ROTATE_START && torsoP <= 0.01f) {
            return 0.0f;
        }
        float limbRotate = MorphProportionMath.smoothRange(limbsP, ARM_POSE_ROTATE_START, ARM_POSE_ROTATE_END);
        if (armsGated) {
            float torsoFinish = MorphProportionMath.smoothRange(torsoP, 0.0f, 0.35f);
            return Math.max(limbRotate, torsoFinish);
        }
        return limbRotate;
    }

    public static AvatarAlignmentOffset computeAvatarAlignmentOffset(
            StageProgresses progresses,
            AvatarVisualGeometry geometry,
            MorphProportionMath.TargetProportions targetProps,
            boolean allowsPreHeadTorsoBlend
    ) {
        if (!targetProps.valid()) {
            return AvatarAlignmentOffset.ZERO;
        }
        float limbAlign = evaluateLimbJunctionAlign(progresses, geometry);
        float hipDropY = geometry.hipJunctionDropY() * limbAlign;
        float bodyDy = hipDropY;
        float headDy = hipDropY;

        float torsoP = progresses.torso().value();
        float headP = progresses.head().value();
        if (targetProps.hasSwappableTorso() && targetProps.hasCoreTorso()) {
            RegionMorphSubPhase torsoPhase = evaluateTorsoSubPhase(torsoP, true, true);
            float torsoAlign = torsoPhase.junctionAlignProgress();
            if (torsoAlign > 0.005f) {
                float unshrunkBodyScaleY = MorphProportionMath.lerpScale(
                        targetProps.torsoY(),
                        torsoPhase.envelopeScaleProgress()
                );
                float desiredBodyTopY = targetProps.torsoCenterY() - 0.375f * unshrunkBodyScaleY;
                bodyDy += (desiredBodyTopY - bodyDy) * torsoAlign;
                headDy = bodyDy;
            }
        }
        if (targetProps.hasSwappableHead()) {
            RegionMorphSubPhase headPhase = evaluateRegionSubPhase(headP, HEAD_PAINT_END, HEAD_RESIZE_END, HEAD_CARVE_START);
            float headAlign = headPhase.junctionAlignProgress();
            if (headAlign > 0.005f) {
                float unshrunkHeadScaleY = MorphProportionMath.lerpScale(
                        targetProps.headY(),
                        headPhase.envelopeScaleProgress()
                );
                float desiredHeadPivotY = targetProps.headCenterY() + 0.25f * unshrunkHeadScaleY;
                headDy += (desiredHeadPivotY - headDy) * headAlign;
            }
        }
        return new AvatarAlignmentOffset(bodyDy, headDy);
    }

    private static RegionMorphSubPhase evaluateRegionSubPhase(
            float stageProgress,
            float paintEnd,
            float resizeEnd,
            float carveStart
    ) {
        if (!Float.isFinite(stageProgress) || stageProgress <= 0.01f) {
            return RegionMorphSubPhase.Awaiting.INSTANCE;
        }
        if (stageProgress >= COMPLETE_THRESHOLD) {
            return RegionMorphSubPhase.Completed.INSTANCE;
        }
        if (stageProgress < paintEnd) {
            float paintP = MorphProportionMath.smoothRange(stageProgress, 0.01f, paintEnd);
            return new RegionMorphSubPhase.PaintingOrigin(UnitInterval.ofClamped(paintP));
        }
        if (stageProgress < carveStart) {
            float resizeP = MorphProportionMath.smoothRange(stageProgress, paintEnd, resizeEnd);
            float alignP = MorphProportionMath.smoothRange(stageProgress, paintEnd, resizeEnd);
            return new RegionMorphSubPhase.ResizingToBounds(
                    UnitInterval.ofClamped(resizeP),
                    UnitInterval.ofClamped(alignP)
            );
        }
        float carveP = MorphProportionMath.smoothRange(stageProgress, carveStart, COMPLETE_THRESHOLD);
        return new RegionMorphSubPhase.CarvingToMesh(UnitInterval.ofClamped(carveP));
    }

    private static RegionMorphSubPhase evaluateTorsoSubPhase(
            float torsoProgress,
            boolean hasSwappableTorso,
            boolean hasCoreTorso
    ) {
        if (!hasSwappableTorso || !hasCoreTorso) {
            return RegionMorphSubPhase.Awaiting.INSTANCE;
        }
        return evaluateRegionSubPhase(torsoProgress, TORSO_PAINT_END, TORSO_RESIZE_END, TORSO_CARVE_START);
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
                AvatarVisualGeometry.UNMEASURED,
                RegionHierarchyGates.ALL_INDEPENDENT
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
                AvatarVisualGeometry.UNMEASURED,
                RegionHierarchyGates.ALL_INDEPENDENT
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
                geometry,
                RegionHierarchyGates.ALL_INDEPENDENT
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
            AvatarVisualGeometry geometry,
            RegionHierarchyGates gates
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
                    hasCoreTorso,
                    gates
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
            boolean hasCoreTorso,
            RegionHierarchyGates gates
    ) {
        RegionMorphSubPhase subPhase = evaluateCoreSubPhase(
                region,
                progresses,
                geometry,
                hasSwappableTorso,
                hasCoreTorso,
                gates
        );
        return switch (subPhase) {
            case RegionMorphSubPhase.Awaiting _,
                 RegionMorphSubPhase.PaintingOrigin _,
                 RegionMorphSubPhase.ResizingToBounds _ -> PartVisualState.Hidden.INSTANCE;
            case RegionMorphSubPhase.CarvingToMesh _,
                 RegionMorphSubPhase.Completed _ -> PartVisualState.FullVisible.INSTANCE;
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
        return evaluateVanillaHiddenMask(
                phase,
                handoffMode,
                mappedRegions,
                progresses,
                atomicRevealed,
                RegionHierarchyGates.ALL_INDEPENDENT
        );
    }

    public static PartRegionMask evaluateVanillaHiddenMask(
            MorphPhase phase,
            RigExecutionPolicy.RenderHandoffMode handoffMode,
            PartRegionMask mappedRegions,
            StageProgresses progresses,
            boolean atomicRevealed,
            RegionHierarchyGates gates
    ) {
        return evaluateVanillaHiddenMask(
                phase,
                handoffMode,
                mappedRegions,
                progresses,
                atomicRevealed,
                gates,
                RegionVoxelCarveGrid.AvatarCarveVolumes.EMPTY
        );
    }

    public static PartRegionMask evaluateVanillaHiddenMask(
            MorphPhase phase,
            RigExecutionPolicy.RenderHandoffMode handoffMode,
            PartRegionMask mappedRegions,
            StageProgresses progresses,
            boolean atomicRevealed,
            RegionHierarchyGates gates,
            RegionVoxelCarveGrid.AvatarCarveVolumes carveVolumes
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
        if (shouldHideVanillaCoreRegion(BodyRegion.LEFT_ARM, mappedRegions, progresses, gates, carveVolumes)) {
            hidden = hidden.with(BodyRegion.LEFT_ARM);
        }
        if (shouldHideVanillaCoreRegion(BodyRegion.RIGHT_ARM, mappedRegions, progresses, gates, carveVolumes)) {
            hidden = hidden.with(BodyRegion.RIGHT_ARM);
        }
        if (shouldHideVanillaCoreRegion(BodyRegion.LEFT_LEG, mappedRegions, progresses, gates, carveVolumes)) {
            hidden = hidden.with(BodyRegion.LEFT_LEG);
        }
        if (shouldHideVanillaCoreRegion(BodyRegion.RIGHT_LEG, mappedRegions, progresses, gates, carveVolumes)) {
            hidden = hidden.with(BodyRegion.RIGHT_LEG);
        }
        if (shouldHideVanillaCoreRegion(BodyRegion.TORSO, mappedRegions, progresses, gates, carveVolumes)) {
            hidden = hidden.with(BodyRegion.TORSO)
                    .with(BodyRegion.CAPE)
                    .with(BodyRegion.ELYTRA);
        }
        if (shouldHideVanillaCoreRegion(BodyRegion.HEAD, mappedRegions, progresses, gates, carveVolumes)) {
            hidden = hidden.with(BodyRegion.HEAD);
        }
        return hidden;
    }

    private static boolean shouldHideVanillaCoreRegion(
            BodyRegion region,
            PartRegionMask mappedRegions,
            StageProgresses progresses,
            RegionHierarchyGates gates,
            RegionVoxelCarveGrid.AvatarCarveVolumes carveVolumes
    ) {
        RegionMorphSubPhase subPhase = evaluateCoreSubPhase(
                region,
                progresses,
                AvatarVisualGeometry.UNMEASURED,
                true,
                true,
                gates
        );
        if (subPhase.hidesVanillaRegion()) {
            return true;
        }
        RegionRenderOwner owner = evaluateRegionRenderOwner(
                mappedRegions.contains(region),
                subPhase,
                carveVolumes.forRegion(region)
        );
        return !owner.showsVanillaInner();
    }

    public static boolean requiresOutwardTorsoGrowth(BodySwapPlan swapPlan, float torsoProgress) {
        return TorsoEnvelopePlan.evaluate(torsoProgress, true, true, swapPlan.allowsPreHeadTorsoBlend())
                instanceof TorsoEnvelopePlan.InfusionPhase.GrowingOutward;
    }
}

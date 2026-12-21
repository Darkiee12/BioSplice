package dev.biosplice.morph;

public record TopologyMorphPolicy(
        MorphTopology topology,
        NormalizationMode normalizationMode,
        HelmetPolicy helmetPolicy,
        boolean allowsPreHeadTorsoBlend,
        RestraintRigKinematics.CuffAxis torsoCuffAxis,
        LimbCuffStrategy limbCuffStrategy
) {
    public enum NormalizationMode {
        FLOOR_STANDING,
        WAIST_UPPER_BODY,
        PROCEDURAL_CUBE
    }

    public enum HelmetPolicy {
        TRACK_HEAD,
        RETRACT_ON_CRANIUM_MERGE,
        WRAP_CUBE_AT_HEAD
    }

    public enum LimbCuffStrategy {
        STANDARD_LIMBS,
        ARMS_ONLY,
        LEGS_ONLY,
        NONE_CORE_CAPTURE
    }

    public static final TopologyMorphPolicy DEFAULT = derive(MorphTopology.STANDARD_BIPED);

    public TopologyMorphPolicy {
        if (topology == null) {
            throw new IllegalArgumentException("topology must not be null");
        }
        if (normalizationMode == null) {
            throw new IllegalArgumentException("normalizationMode must not be null");
        }
        if (helmetPolicy == null) {
            throw new IllegalArgumentException("helmetPolicy must not be null");
        }
        if (torsoCuffAxis == null) {
            throw new IllegalArgumentException("torsoCuffAxis must not be null");
        }
        if (limbCuffStrategy == null) {
            throw new IllegalArgumentException("limbCuffStrategy must not be null");
        }
    }

    public static TopologyMorphPolicy derive(MorphTopology topology) {
        if (topology == null) {
            throw new IllegalArgumentException("topology must not be null");
        }
        NormalizationMode normMode = topology.isProceduralCube()
                ? NormalizationMode.PROCEDURAL_CUBE
                : (topology.isUpperBodyFloater() ? NormalizationMode.WAIST_UPPER_BODY : NormalizationMode.FLOOR_STANDING);
        HelmetPolicy helmet = topology.isProceduralCube()
                ? HelmetPolicy.WRAP_CUBE_AT_HEAD
                : (topology.isFusedHead() ? HelmetPolicy.RETRACT_ON_CRANIUM_MERGE : HelmetPolicy.TRACK_HEAD);
        boolean preHeadBlend = !topology.isFusedHead() && !topology.isProceduralCube();
        RestraintRigKinematics.CuffAxis axis = (!topology.isProceduralCube() && topology.isHorizontal())
                ? RestraintRigKinematics.CuffAxis.HORIZONTAL_Z
                : RestraintRigKinematics.CuffAxis.VERTICAL_Y;
        LimbCuffStrategy limbStrategy = switch (topology.limbLayout()) {
            case BIPED_LIMBS, QUADRUPED_LIMBS -> LimbCuffStrategy.STANDARD_LIMBS;
            case ARMS_ONLY -> LimbCuffStrategy.ARMS_ONLY;
            case LEGS_ONLY -> LimbCuffStrategy.LEGS_ONLY;
            case LIMBLESS -> LimbCuffStrategy.NONE_CORE_CAPTURE;
        };
        return new TopologyMorphPolicy(topology, normMode, helmet, preHeadBlend, axis, limbStrategy);
    }

    public MorphProportionMath.ModelNormalization normalization(float modelHeight, float babyMul) {
        return switch (normalizationMode) {
            case WAIST_UPPER_BODY -> MorphProportionMath.resolveNormalization(true, true, false, modelHeight, babyMul);
            case FLOOR_STANDING, PROCEDURAL_CUBE -> MorphProportionMath.ModelNormalization.forStanding(modelHeight, babyMul);
        };
    }

    public float resolveHelmetExtend(float baseHelmetProgress, BodySwapPlan swapPlan) {
        float safeBase = Float.isFinite(baseHelmetProgress) ? Math.max(0.0f, Math.min(1.0f, baseHelmetProgress)) : 0.0f;
        return switch (helmetPolicy) {
            case TRACK_HEAD, WRAP_CUBE_AT_HEAD -> safeBase;
            case RETRACT_ON_CRANIUM_MERGE -> RestraintRigKinematics.resolveHelmetExtend(safeBase, swapPlan, false);
        };
    }

    public DirectionalSkinMath.HeadSpreadOrigin headSpreadOrigin() {
        return switch (topology.headCoupling()) {
            case SEPARATE_HEAD -> switch (topology.bodyAxis()) {
                case VERTICAL_Y -> DirectionalSkinMath.HeadSpreadOrigin.NECK_UP;
                case HORIZONTAL_Z -> DirectionalSkinMath.HeadSpreadOrigin.BACK_TO_FACE;
            };
            case FUSED_INTO_TORSO -> switch (topology.bodyAxis()) {
                case VERTICAL_Y -> DirectionalSkinMath.HeadSpreadOrigin.CROWN_DOWN;
                case HORIZONTAL_Z -> DirectionalSkinMath.HeadSpreadOrigin.FACE_TO_BACK;
            };
        };
    }

    public MorphProportionMath.ClipDirection headDissolveClipDirection() {
        return switch (topology.bodyAxis()) {
            case VERTICAL_Y -> MorphProportionMath.ClipDirection.NEG_Y;
            case HORIZONTAL_Z -> MorphProportionMath.ClipDirection.NEG_Z;
        };
    }

    public RestraintRigKinematics.CuffAxis resolveTorsoCuffAxis(boolean hasSpineTilt, float spineProgress) {
        if (topology.isProceduralCube()) {
            return RestraintRigKinematics.CuffAxis.VERTICAL_Y;
        }
        if (torsoCuffAxis == RestraintRigKinematics.CuffAxis.HORIZONTAL_Z || (hasSpineTilt && spineProgress > 0.45f)) {
            return RestraintRigKinematics.CuffAxis.HORIZONTAL_Z;
        }
        return RestraintRigKinematics.CuffAxis.VERTICAL_Y;
    }
}

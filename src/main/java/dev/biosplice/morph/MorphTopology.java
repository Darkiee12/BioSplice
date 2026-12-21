package dev.biosplice.morph;

import java.util.Optional;

public record MorphTopology(
        LimbLayout limbLayout,
        BodyAxis bodyAxis,
        HeadCoupling headCoupling,
        CoreRenderMode coreRenderMode
) {
    public enum LimbLayout {
        BIPED_LIMBS,
        QUADRUPED_LIMBS,
        ARMS_ONLY,
        LEGS_ONLY,
        LIMBLESS
    }

    public enum BodyAxis {
        VERTICAL_Y,
        HORIZONTAL_Z
    }

    public enum HeadCoupling {
        SEPARATE_HEAD,
        FUSED_INTO_TORSO
    }

    public sealed interface CoreRenderMode permits CoreRenderMode.ModelParts, CoreRenderMode.ProceduralCube {
        ModelParts MODEL_PARTS = new ModelParts();

        record ModelParts() implements CoreRenderMode {}

        record ProceduralCube(CubeMobKind kind) implements CoreRenderMode {
            public ProceduralCube {
                if (kind == null) {
                    throw new IllegalArgumentException("kind must not be null");
                }
            }
        }
    }

    public static final MorphTopology STANDARD_BIPED = new MorphTopology(
            LimbLayout.BIPED_LIMBS,
            BodyAxis.VERTICAL_Y,
            HeadCoupling.SEPARATE_HEAD,
            CoreRenderMode.MODEL_PARTS
    );

    public MorphTopology {
        if (limbLayout == null) {
            throw new IllegalArgumentException("limbLayout must not be null");
        }
        if (bodyAxis == null) {
            throw new IllegalArgumentException("bodyAxis must not be null");
        }
        if (headCoupling == null) {
            throw new IllegalArgumentException("headCoupling must not be null");
        }
        if (coreRenderMode == null) {
            throw new IllegalArgumentException("coreRenderMode must not be null");
        }
    }

    public static MorphTopology classify(
            String mobPath,
            MorphProportionMath.TargetProportions props,
            boolean quadrupedHint,
            boolean forceLimbless,
            boolean forceFusedBody
    ) {
        Optional<CubeMobKind> cubeKind = CubeMobKind.fromMobPath(mobPath);
        if (cubeKind.isPresent()) {
            return new MorphTopology(
                    LimbLayout.LIMBLESS,
                    BodyAxis.VERTICAL_Y,
                    HeadCoupling.FUSED_INTO_TORSO,
                    new CoreRenderMode.ProceduralCube(cubeKind.get())
            );
        }
        boolean validProps = props != null && props.valid();
        boolean hasArms = validProps && props.hasArmOrWingParts();
        boolean hasLegs = validProps && props.hasLegParts();
        boolean isQuad = quadrupedHint || (validProps && props.quadrupedModel());

        LimbLayout limbLayout;
        if (forceLimbless) {
            limbLayout = LimbLayout.LIMBLESS;
        } else if (!validProps) {
            limbLayout = quadrupedHint ? LimbLayout.QUADRUPED_LIMBS : LimbLayout.BIPED_LIMBS;
        } else if (isQuad && hasLegs) {
            limbLayout = LimbLayout.QUADRUPED_LIMBS;
        } else if (hasArms && hasLegs) {
            limbLayout = LimbLayout.BIPED_LIMBS;
        } else if (!hasArms && hasLegs) {
            limbLayout = LimbLayout.LEGS_ONLY;
        } else if (hasArms) {
            limbLayout = LimbLayout.ARMS_ONLY;
        } else {
            limbLayout = LimbLayout.LIMBLESS;
        }

        boolean horizontal = (validProps && props.horizontalTorso())
                || (quadrupedHint && limbLayout != LimbLayout.ARMS_ONLY);
        BodyAxis axis = horizontal ? BodyAxis.HORIZONTAL_Z : BodyAxis.VERTICAL_Y;

        HeadCoupling coupling;
        if (forceFusedBody) {
            coupling = HeadCoupling.FUSED_INTO_TORSO;
        } else if (validProps && !props.hasHeadParts() && props.hasTorsoParts()) {
            coupling = HeadCoupling.FUSED_INTO_TORSO;
        } else {
            coupling = HeadCoupling.SEPARATE_HEAD;
        }

        return new MorphTopology(limbLayout, axis, coupling, CoreRenderMode.MODEL_PARTS);
    }

    public boolean isHorizontal() {
        return bodyAxis == BodyAxis.HORIZONTAL_Z;
    }

    public boolean isFusedHead() {
        return headCoupling == HeadCoupling.FUSED_INTO_TORSO;
    }

    public boolean isProceduralCube() {
        return coreRenderMode instanceof CoreRenderMode.ProceduralCube;
    }

    public Optional<CubeMobKind> proceduralCubeKind() {
        return switch (coreRenderMode) {
            case CoreRenderMode.ModelParts _ -> Optional.empty();
            case CoreRenderMode.ProceduralCube(CubeMobKind kind) -> Optional.of(kind);
        };
    }

    public boolean isLimbless() {
        return limbLayout == LimbLayout.LIMBLESS;
    }

    public boolean isUpperBodyFloater() {
        return limbLayout == LimbLayout.ARMS_ONLY && !isProceduralCube();
    }

    public RigAnatomy toRigAnatomy(boolean wingedHint) {
        return switch (limbLayout) {
            case BIPED_LIMBS -> wingedHint ? RigAnatomy.WINGED_BIPED : RigAnatomy.STANDARD_BIPED;
            case QUADRUPED_LIMBS -> RigAnatomy.QUADRUPED;
            case ARMS_ONLY -> RigAnatomy.LEGLESS;
            case LEGS_ONLY -> RigAnatomy.ARMLESS_BIPED;
            case LIMBLESS -> RigAnatomy.LIMBLESS;
        };
    }
}

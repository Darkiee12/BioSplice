package dev.biosplice.domain.eggchamber;

import java.util.Objects;

public record SpineAndLimbPose(
        PartTransform head,
        PartTransform body,
        PartTransform leftArm,
        PartTransform rightArm,
        PartTransform leftLeg,
        PartTransform rightLeg
) {
    public static final SpineAndLimbPose IDENTITY = new SpineAndLimbPose(
            PartTransform.IDENTITY,
            PartTransform.IDENTITY,
            PartTransform.IDENTITY,
            PartTransform.IDENTITY,
            PartTransform.IDENTITY,
            PartTransform.IDENTITY
    );

    public SpineAndLimbPose {
        Objects.requireNonNull(head, "head");
        Objects.requireNonNull(body, "body");
        Objects.requireNonNull(leftArm, "leftArm");
        Objects.requireNonNull(rightArm, "rightArm");
        Objects.requireNonNull(leftLeg, "leftLeg");
        Objects.requireNonNull(rightLeg, "rightLeg");
    }

    public SpineAndLimbPose sample(MorphFactor factor) {
        return new SpineAndLimbPose(
                head.lerpFromIdentity(factor),
                body.lerpFromIdentity(factor),
                leftArm.lerpFromIdentity(factor),
                rightArm.lerpFromIdentity(factor),
                leftLeg.lerpFromIdentity(factor),
                rightLeg.lerpFromIdentity(factor)
        );
    }
}

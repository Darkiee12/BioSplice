package dev.biosplice.domain.eggchamber;

import java.util.Objects;

public record MobMorphProfile(
        TargetMobId targetMobId,
        String skinOverlayTexture,
        SpineAndLimbPose pose,
        BabyScaleRange babyScaleRange,
        AttachedMobPart attachedPart,
        FluidPalette fluidPalette,
        EggDimensions eggDimensions
) {
    public MobMorphProfile {
        Objects.requireNonNull(targetMobId, "targetMobId");
        Objects.requireNonNull(skinOverlayTexture, "skinOverlayTexture");
        if (skinOverlayTexture.isBlank()) {
            throw new IllegalArgumentException("skinOverlayTexture must not be blank");
        }
        Objects.requireNonNull(pose, "pose");
        Objects.requireNonNull(babyScaleRange, "babyScaleRange");
        Objects.requireNonNull(attachedPart, "attachedPart");
        Objects.requireNonNull(fluidPalette, "fluidPalette");
        Objects.requireNonNull(eggDimensions, "eggDimensions");
    }
}

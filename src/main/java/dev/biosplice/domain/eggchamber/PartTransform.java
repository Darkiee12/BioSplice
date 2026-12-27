package dev.biosplice.domain.eggchamber;

public record PartTransform(float pitchRad, float rollRad, float scaleX, float scaleY, float scaleZ) {
    public static final PartTransform IDENTITY = new PartTransform(0.0f, 0.0f, 1.0f, 1.0f, 1.0f);

    public PartTransform {
        if (!Float.isFinite(pitchRad) || !Float.isFinite(rollRad)) {
            throw new IllegalArgumentException("Rotation must be finite");
        }
        if (!Float.isFinite(scaleX) || !Float.isFinite(scaleY) || !Float.isFinite(scaleZ)
                || scaleX <= 0.0f || scaleY <= 0.0f || scaleZ <= 0.0f) {
            throw new IllegalArgumentException("Scale components must be finite and > 0");
        }
    }

    public PartTransform lerpFromIdentity(MorphFactor factor) {
        float t = factor.value();
        return new PartTransform(
                pitchRad * t,
                rollRad * t,
                1.0f + (scaleX - 1.0f) * t,
                1.0f + (scaleY - 1.0f) * t,
                1.0f + (scaleZ - 1.0f) * t
        );
    }
}

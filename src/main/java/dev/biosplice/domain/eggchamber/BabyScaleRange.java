package dev.biosplice.domain.eggchamber;

public record BabyScaleRange(float startScale, float endScale) {
    public BabyScaleRange {
        if (!Float.isFinite(startScale) || !Float.isFinite(endScale) || startScale <= 0.0f || endScale <= 0.0f) {
            throw new IllegalArgumentException("Scale bounds must be finite and > 0");
        }
    }

    public float sample(NormalizedProgress progress) {
        return startScale + (endScale - startScale) * progress.value();
    }
}

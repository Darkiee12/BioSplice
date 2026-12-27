package dev.biosplice.domain.eggchamber;

public record EggDimensions(float halfWidth, float height) {
    public EggDimensions {
        if (!Float.isFinite(halfWidth) || halfWidth <= 0.0f) {
            throw new IllegalArgumentException("EggDimensions halfWidth must be positive finite: " + halfWidth);
        }
        if (!Float.isFinite(height) || height <= 0.0f) {
            throw new IllegalArgumentException("EggDimensions height must be positive finite: " + height);
        }
    }

    public float microPinRadius() {
        return Math.max(0.010f, Math.min(0.022f, halfWidth * 0.11f));
    }
}

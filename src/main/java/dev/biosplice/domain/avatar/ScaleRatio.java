package dev.biosplice.domain.avatar;

public record ScaleRatio(float value) {
    public static final float MIN_BOUND = 0.10f;
    public static final float MAX_BOUND = 10.0f;
    public static final ScaleRatio IDENTITY = new ScaleRatio(1.0f);

    public ScaleRatio {
        if (!Float.isFinite(value) || value < MIN_BOUND || value > MAX_BOUND) {
            throw new IllegalArgumentException("ScaleRatio out of bounds: " + value);
        }
    }

    public static ScaleRatio clamp(float raw) {
        if (!Float.isFinite(raw)) {
            return IDENTITY;
        }
        return new ScaleRatio(Math.max(MIN_BOUND, Math.min(MAX_BOUND, raw)));
    }

    public ScaleRatio clampMultiply(ScaleRatio factor) {
        float product = this.value * factor.value;
        float clamped = Math.max(MIN_BOUND, Math.min(MAX_BOUND, product));
        return new ScaleRatio(clamped);
    }
}

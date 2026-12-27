package dev.biosplice.domain.eggchamber;

public record NormalizedProgress(float value) {
    public static final NormalizedProgress ZERO = new NormalizedProgress(0.0f);
    public static final NormalizedProgress ONE = new NormalizedProgress(1.0f);

    public NormalizedProgress {
        if (!Float.isFinite(value) || value < 0.0f || value > 1.0f) {
            throw new IllegalArgumentException("NormalizedProgress must be finite in [0.0, 1.0]: " + value);
        }
    }

    public static NormalizedProgress fromTicks(TickCount elapsed, DurationTicks duration) {
        float raw = Math.min(1.0f, Math.max(0.0f, elapsed.value() / (float) duration.value()));
        return new NormalizedProgress(raw);
    }

    public static NormalizedProgress ofClamped(float raw) {
        if (!Float.isFinite(raw)) {
            throw new IllegalArgumentException("NormalizedProgress cannot clamp non-finite value: " + raw);
        }
        return new NormalizedProgress(Math.min(1.0f, Math.max(0.0f, raw)));
    }

    public float lerp(float start, float end) {
        return start + (end - start) * value;
    }

    public NormalizedProgress inverted() {
        return new NormalizedProgress(Math.min(1.0f, Math.max(0.0f, 1.0f - value)));
    }
}

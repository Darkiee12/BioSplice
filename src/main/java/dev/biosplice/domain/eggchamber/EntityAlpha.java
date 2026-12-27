package dev.biosplice.domain.eggchamber;

import java.util.Objects;

public record EntityAlpha(NormalizedProgress opacity) {
    public static final EntityAlpha OPAQUE = new EntityAlpha(NormalizedProgress.ONE);
    public static final EntityAlpha TRANSPARENT = new EntityAlpha(NormalizedProgress.ZERO);

    public EntityAlpha {
        Objects.requireNonNull(opacity, "opacity");
    }

    public static EntityAlpha of(float value) {
        return new EntityAlpha(new NormalizedProgress(value));
    }

    public float value() {
        return opacity.value();
    }

    public boolean isFullyHidden() {
        return opacity.value() <= 0.0f;
    }
}

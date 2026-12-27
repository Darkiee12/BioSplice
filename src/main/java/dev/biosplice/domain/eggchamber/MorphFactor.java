package dev.biosplice.domain.eggchamber;

import java.util.Objects;

public record MorphFactor(NormalizedProgress factor) {
    public static final MorphFactor ZERO = new MorphFactor(NormalizedProgress.ZERO);
    public static final MorphFactor ONE = new MorphFactor(NormalizedProgress.ONE);

    public MorphFactor {
        Objects.requireNonNull(factor, "factor");
    }

    public static MorphFactor of(float value) {
        return new MorphFactor(new NormalizedProgress(value));
    }

    public float value() {
        return factor.value();
    }
}

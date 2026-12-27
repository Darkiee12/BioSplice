package dev.biosplice.domain.eggchamber;

import java.util.Objects;

public record FluidLevel(NormalizedProgress level) {
    public static final FluidLevel EMPTY = new FluidLevel(NormalizedProgress.ZERO);
    public static final FluidLevel FULL = new FluidLevel(NormalizedProgress.ONE);

    public FluidLevel {
        Objects.requireNonNull(level, "level");
    }

    public static FluidLevel of(float value) {
        return new FluidLevel(new NormalizedProgress(value));
    }

    public float value() {
        return level.value();
    }
}

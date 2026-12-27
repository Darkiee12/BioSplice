package dev.biosplice.domain.eggchamber;

import java.util.Objects;

public record EggBuildProgress(NormalizedProgress progress) {
    public static final EggBuildProgress ZERO = new EggBuildProgress(NormalizedProgress.ZERO);
    public static final EggBuildProgress ENCAPSULATE_CAP = EggBuildProgress.of(0.35f);
    public static final EggBuildProgress COMPLETE = new EggBuildProgress(NormalizedProgress.ONE);

    public EggBuildProgress {
        Objects.requireNonNull(progress, "progress");
    }

    public static EggBuildProgress of(float value) {
        return new EggBuildProgress(new NormalizedProgress(value));
    }

    public float value() {
        return progress.value();
    }
}

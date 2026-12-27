package dev.biosplice.domain.eggchamber;

import java.util.Objects;

public record ArmDockProgress(NormalizedProgress progress) {
    public static final ArmDockProgress RETRACTED = new ArmDockProgress(NormalizedProgress.ZERO);
    public static final ArmDockProgress DOCKED = new ArmDockProgress(NormalizedProgress.ONE);

    public ArmDockProgress {
        Objects.requireNonNull(progress, "progress");
    }

    public static ArmDockProgress of(float value) {
        return new ArmDockProgress(new NormalizedProgress(value));
    }

    public float value() {
        return progress.value();
    }
}

package dev.biosplice.domain.eggchamber;

import java.util.Objects;

public record ConduitFlowProgress(NormalizedProgress progress) {
    public static final ConduitFlowProgress ZERO = new ConduitFlowProgress(NormalizedProgress.ZERO);
    public static final ConduitFlowProgress COMPLETE = new ConduitFlowProgress(NormalizedProgress.ONE);

    public ConduitFlowProgress {
        Objects.requireNonNull(progress, "progress");
    }

    public static ConduitFlowProgress of(float value) {
        return new ConduitFlowProgress(new NormalizedProgress(value));
    }

    public float value() {
        return progress.value();
    }
}

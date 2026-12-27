package dev.biosplice.domain.eggchamber;

import java.util.Objects;

public record StreamTipHeight(NormalizedProgress height) {
    public static final StreamTipHeight FLOOR = new StreamTipHeight(NormalizedProgress.ZERO);
    public static final StreamTipHeight NOZZLE = new StreamTipHeight(NormalizedProgress.ONE);

    public StreamTipHeight {
        Objects.requireNonNull(height, "height");
    }

    public static StreamTipHeight of(float value) {
        return new StreamTipHeight(new NormalizedProgress(value));
    }

    public float value() {
        return height.value();
    }
}

package dev.biosplice.domain.eggchamber;

public record DurationTicks(int value) {
    public static final DurationTicks ONE = new DurationTicks(1);

    public DurationTicks {
        if (value <= 0) {
            throw new IllegalArgumentException("DurationTicks must be > 0: " + value);
        }
    }

    public NormalizedProgress fraction(TickCount elapsed) {
        return NormalizedProgress.fromTicks(elapsed, this);
    }
}

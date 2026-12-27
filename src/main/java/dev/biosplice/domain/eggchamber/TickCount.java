package dev.biosplice.domain.eggchamber;

public record TickCount(int value) {
    public static final TickCount ZERO = new TickCount(0);

    public TickCount {
        if (value < 0) {
            throw new IllegalArgumentException("TickCount must be >= 0: " + value);
        }
    }

    public TickCount next() {
        return new TickCount(Math.addExact(value, 1));
    }

    public boolean isAtLeast(DurationTicks duration) {
        return value >= duration.value();
    }
}

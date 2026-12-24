package dev.biosplice.domain.containment;

public enum CopperStatuePose {
    STANDING(1),
    SITTING(2),
    RUNNING(3),
    STAR(4);

    private static final CopperStatuePose[] VALUES = values();
    private final int comparatorSignal;

    CopperStatuePose(int comparatorSignal) {
        this.comparatorSignal = comparatorSignal;
    }

    public int comparatorSignal() {
        return comparatorSignal;
    }

    public CopperStatuePose next() {
        return VALUES[(ordinal() + 1) % VALUES.length];
    }
}

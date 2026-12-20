package dev.biosplice.domain.avatar;

public enum BodyRegion {
    HEAD(1 << 0),
    TORSO(1 << 1),
    LEFT_ARM(1 << 2),
    RIGHT_ARM(1 << 3),
    LEFT_LEG(1 << 4),
    RIGHT_LEG(1 << 5),
    CAPE(1 << 6),
    ELYTRA(1 << 7);

    private final int bit;

    BodyRegion(int bit) {
        this.bit = bit;
    }

    public int bit() {
        return bit;
    }
}

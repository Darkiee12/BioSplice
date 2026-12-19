package dev.biosplice.block;

public final class ChamberRules {
    private ChamberRules() {}

    public static int validateHardwareCounts(int doorCount, int armCount, boolean hasHelmetRig) {
        if (doorCount <= 0) return 6;
        if (armCount < 4) return 15;
        if (!hasHelmetRig) return 16;
        return 0;
    }

    public static String resolveDoorPart(boolean hasLeft, boolean hasRight) {
        if (hasLeft && hasRight) return "middle";
        if (hasRight) return "left";
        if (hasLeft) return "right";
        return "single";
    }
}

package dev.biosplice.domain.trait;

public final class RadialWheelMath {
    private RadialWheelMath() {}

    public static int sliceIndexForCursor(double dx, double dy, int count, double deadzoneRadius) {
        if (count <= 0) {
            return -1;
        }
        if (dx * dx + dy * dy < deadzoneRadius * deadzoneRadius) {
            return -1;
        }
        double angleFromTop = Math.atan2(dy, dx) + (Math.PI * 0.5);
        double twoPi = Math.PI * 2.0;
        double sliceSpan = twoPi / count;
        double shifted = (angleFromTop + sliceSpan * 0.5) % twoPi;
        if (shifted < 0.0) {
            shifted += twoPi;
        }
        return ((int) Math.floor(shifted / sliceSpan)) % count;
    }

    public static double sliceCenterAngleRad(int index, int count) {
        if (count <= 0) {
            return -Math.PI * 0.5;
        }
        return -Math.PI * 0.5 + (Math.PI * 2.0 * index) / count;
    }

    public static boolean isCastableActiveKind(String kind) {
        return !kind.isEmpty() && !"evoker_wololo".equals(kind);
    }
}

package dev.biosplice.domain.trait;

public final class RadialWheelMath {
    public static final int MAX_SLOTS_PER_PAGE = 8;

    public record SlotCenter(int x, int y) {}

    private RadialWheelMath() {}

    public static int pageCount(int totalItems) {
        if (totalItems <= 0) {
            return 0;
        }
        return (totalItems + MAX_SLOTS_PER_PAGE - 1) / MAX_SLOTS_PER_PAGE;
    }

    public static int pageForIndex(int globalIndex) {
        if (globalIndex <= 0) {
            return 0;
        }
        return globalIndex / MAX_SLOTS_PER_PAGE;
    }

    public static int pageStartIndex(int page, int totalItems) {
        int pages = pageCount(totalItems);
        if (pages == 0) {
            return 0;
        }
        int clamped = Math.clamp(page, 0, pages - 1);
        return clamped * MAX_SLOTS_PER_PAGE;
    }

    public static int pageItemCount(int page, int totalItems) {
        int pages = pageCount(totalItems);
        if (pages == 0) {
            return 0;
        }
        int start = pageStartIndex(page, totalItems);
        return Math.min(MAX_SLOTS_PER_PAGE, totalItems - start);
    }

    public static double ringRadius(int visibleCount, int tileSize, int minGap, double minRadius) {
        if (visibleCount <= 1) {
            return minRadius;
        }
        double diagonal = tileSize * Math.sqrt(2.0);
        double requiredChord = diagonal + Math.max(0, minGap);
        double requiredRadius = requiredChord / (2.0 * Math.sin(Math.PI / visibleCount));
        return Math.max(minRadius, Math.ceil(requiredRadius));
    }

    public static SlotCenter slotCenter(int cx, int cy, int index, int count, double radius) {
        double angle = sliceCenterAngleRad(index, count);
        int sx = cx + (int) Math.round(Math.cos(angle) * radius);
        int sy = cy + (int) Math.round(Math.sin(angle) * radius);
        return new SlotCenter(sx, sy);
    }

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

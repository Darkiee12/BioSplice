package dev.biosplice.domain.trait;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class RadialWheelMathTest {
    @Test
    void deadzoneAndEmptyReturnNegativeOne() {
        assertEquals(-1, RadialWheelMath.sliceIndexForCursor(0, 0, 4, 16.0));
        assertEquals(-1, RadialWheelMath.sliceIndexForCursor(10, 10, 4, 16.0));
        assertEquals(-1, RadialWheelMath.sliceIndexForCursor(50, 0, 0, 16.0));
    }

    @Test
    void fourQuadrantsMapClockwiseFromTop() {
        assertEquals(0, RadialWheelMath.sliceIndexForCursor(0, -40, 4, 16.0));
        assertEquals(1, RadialWheelMath.sliceIndexForCursor(40, 0, 4, 16.0));
        assertEquals(2, RadialWheelMath.sliceIndexForCursor(0, 40, 4, 16.0));
        assertEquals(3, RadialWheelMath.sliceIndexForCursor(-40, 0, 4, 16.0));
    }

    @Test
    void centerAnglesMatchSliceLookup() {
        for (int count : new int[]{1, 2, 3, 5, 8}) {
            for (int i = 0; i < count; i++) {
                double angle = RadialWheelMath.sliceCenterAngleRad(i, count);
                double dx = Math.cos(angle) * 50.0;
                double dy = Math.sin(angle) * 50.0;
                assertEquals(i, RadialWheelMath.sliceIndexForCursor(dx, dy, count, 16.0));
            }
        }
    }

    @Test
    void wololoExcludedFromCastableActives() {
        assertFalse(RadialWheelMath.isCastableActiveKind("evoker_wololo"));
        assertFalse(RadialWheelMath.isCastableActiveKind(""));
        assertTrue(RadialWheelMath.isCastableActiveKind("llama_spit"));
        assertTrue(RadialWheelMath.isCastableActiveKind("sonic_boom"));
    }

    @Test
    void paginationSplitsLargeAbilitySetsIntoEightSlotPages() {
        assertEquals(0, RadialWheelMath.pageCount(0));
        assertEquals(0, RadialWheelMath.pageCount(-3));
        assertEquals(1, RadialWheelMath.pageCount(1));
        assertEquals(1, RadialWheelMath.pageCount(8));
        assertEquals(2, RadialWheelMath.pageCount(9));
        assertEquals(3, RadialWheelMath.pageCount(21));

        assertEquals(0, RadialWheelMath.pageForIndex(0));
        assertEquals(0, RadialWheelMath.pageForIndex(7));
        assertEquals(1, RadialWheelMath.pageForIndex(8));
        assertEquals(2, RadialWheelMath.pageForIndex(20));

        assertEquals(0, RadialWheelMath.pageStartIndex(0, 21));
        assertEquals(8, RadialWheelMath.pageItemCount(0, 21));
        assertEquals(16, RadialWheelMath.pageStartIndex(2, 21));
        assertEquals(5, RadialWheelMath.pageItemCount(2, 21));
        assertEquals(16, RadialWheelMath.pageStartIndex(99, 21));
    }

    @Test
    void tilesNeverOverlapForAnyValidPageSize() {
        int tileSize = 28;
        int minGap = 10;
        for (int count = 2; count <= RadialWheelMath.MAX_SLOTS_PER_PAGE; count++) {
            double radius = RadialWheelMath.ringRadius(count, tileSize, minGap, 56.0);
            for (int i = 0; i < count; i++) {
                RadialWheelMath.SlotCenter a = RadialWheelMath.slotCenter(200, 200, i, count, radius);
                for (int j = i + 1; j < count; j++) {
                    RadialWheelMath.SlotCenter b = RadialWheelMath.slotCenter(200, 200, j, count, radius);
                    boolean overlapX = Math.abs(a.x() - b.x()) < tileSize;
                    boolean overlapY = Math.abs(a.y() - b.y()) < tileSize;
                    assertFalse(overlapX && overlapY, "Overlap detected for count=" + count + " slots " + i + "," + j);
                }
            }
        }
    }
}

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
}

package dev.biosplice;

import dev.biosplice.block.BlueprintHologramMath;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlueprintHologramMathTest {
    @Test
    void rotateOffsetMapsFrontAcrossAllCardinals() {
        assertArrayEquals(new int[]{1, 2}, BlueprintHologramMath.rotateOffset(1, 2, Direction.NORTH));
        assertArrayEquals(new int[]{-1, -2}, BlueprintHologramMath.rotateOffset(1, 2, Direction.SOUTH));
        assertArrayEquals(new int[]{-2, 1}, BlueprintHologramMath.rotateOffset(1, 2, Direction.EAST));
        assertArrayEquals(new int[]{2, -1}, BlueprintHologramMath.rotateOffset(1, 2, Direction.WEST));
    }

    @Test
    void airGapMarksNonAirBlocksAsWrong() {
        assertFalse(BlueprintHologramMath.isWrongBlock(true, true));
        assertTrue(BlueprintHologramMath.isWrongBlock(false, false));
        assertFalse(BlueprintHologramMath.isWrongBlock(true, false));
        assertTrue(BlueprintHologramMath.isWrongBlock(false, false));
    }

    @Test
    void manualGridCellSizeNeverOverflowsBox() {
        int cell9x5 = BlueprintHologramMath.computeManualGridCellSize(9, 5, 116, 106);
        assertTrue(cell9x5 * 9 <= 116);
        assertTrue(cell9x5 * 5 <= 106);
        assertEquals(12, cell9x5);

        int cell5x5 = BlueprintHologramMath.computeManualGridCellSize(5, 5, 116, 106);
        assertTrue(cell5x5 * 5 <= 116);
        assertTrue(cell5x5 * 5 <= 106);
        assertEquals(21, cell5x5);

        int cell12x11 = BlueprintHologramMath.computeManualGridCellSize(12, 11, 116, 106);
        assertTrue(cell12x11 * 12 <= 116);
        assertTrue(cell12x11 * 11 <= 106);
        assertEquals(9, cell12x11);
    }
}

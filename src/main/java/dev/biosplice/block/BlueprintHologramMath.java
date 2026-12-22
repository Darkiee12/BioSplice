package dev.biosplice.block;

import net.minecraft.core.Direction;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class BlueprintHologramMath {
    private BlueprintHologramMath() {}

    public static int[] rotateOffset(int dx, int dz, Direction playerFacing) {
        if (playerFacing == null) {
            return new int[]{dx, dz};
        }
        return switch (playerFacing) {
            case NORTH -> new int[]{dx, dz};
            case SOUTH -> new int[]{-dx, -dz};
            case EAST -> new int[]{-dz, dx};
            case WEST -> new int[]{dz, -dx};
            default -> new int[]{dx, dz};
        };
    }

    public static boolean isWrongBlock(boolean actualIsAir, boolean matches) {
        if (matches) {
            return false;
        }
        return !actualIsAir;
    }

    public static int computeManualGridCellSize(int gridW, int gridH, int maxBoxW, int maxBoxH) {
        int safeW = Math.max(1, gridW);
        int safeH = Math.max(1, gridH);
        int fitW = maxBoxW / safeW;
        int fitH = maxBoxH / safeH;
        return Math.max(1, Math.min(26, Math.min(fitW, fitH)));
    }
}

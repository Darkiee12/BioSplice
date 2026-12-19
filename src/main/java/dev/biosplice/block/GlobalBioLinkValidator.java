package dev.biosplice.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;

public final class GlobalBioLinkValidator {
    public static final int STATUS_VALID = 0;
    public static final int STATUS_MISSING_ROUTER = 1;
    public static final int STATUS_MISSING_DISH = 2;
    public static final int STATUS_DISH_NO_SKY = 3;
    public static final int STATUS_MISSING_ANALYZER = 4;
    public static final int STATUS_MISSING_GRINDER = 5;

    private static final int LOCAL_RADIUS = 6;
    private static final int DISH_HORIZ_RADIUS = 12;
    private static final int DISH_MAX_UP = 32;
    private static final int DISH_MAX_DOWN = 4;

    private GlobalBioLinkValidator() {}

    public record ValidationResult(
            boolean valid,
            int statusCode,
            String statusText,
            BlockPos routerPos,
            BlockPos dishPos,
            BlockPos analyzerPos,
            BlockPos grinderPos
    ) {}

    public static ValidationResult evaluate(
            boolean hasRouter,
            boolean hasDish,
            boolean dishSeesSky,
            boolean hasAnalyzer,
            boolean hasGrinder
    ) {
        int code;
        if (!hasRouter) {
            code = STATUS_MISSING_ROUTER;
        } else if (!hasDish) {
            code = STATUS_MISSING_DISH;
        } else if (!dishSeesSky) {
            code = STATUS_DISH_NO_SKY;
        } else if (!hasAnalyzer) {
            code = STATUS_MISSING_ANALYZER;
        } else if (!hasGrinder) {
            code = STATUS_MISSING_GRINDER;
        } else {
            code = STATUS_VALID;
        }
        return new ValidationResult(code == STATUS_VALID, code, statusTextForCode(code), null, null, null, null);
    }

    public static String statusTextForCode(int code) {
        return switch (code) {
            case STATUS_VALID -> "Uplink Online";
            case STATUS_MISSING_ROUTER -> "Missing Bio-Link Router";
            case STATUS_MISSING_DISH -> "Missing Uplink Dish";
            case STATUS_DISH_NO_SKY -> "Uplink Dish Sky Blocked";
            case STATUS_MISSING_ANALYZER -> "Missing DNA Analyzer";
            case STATUS_MISSING_GRINDER -> "Missing Bio-Grinder Press";
            default -> "Assembly Incomplete";
        };
    }

    public static ValidationResult validate(Level level, BlockPos reconfigPos) {
        if (level == null || reconfigPos == null) {
            return evaluate(false, false, false, false, false);
        }

        BlockPos routerPos = null;
        BlockPos analyzerPos = null;
        BlockPos grinderPos = null;
        BlockPos dishPos = null;

        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(reconfigPos);
        visited.add(reconfigPos);
        int steps = 0;

        while (!queue.isEmpty() && steps < 128) {
            BlockPos cur = queue.poll();
            steps++;
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (!visited.add(next) || next.distManhattan(reconfigPos) > 24 || !level.isLoaded(next)) {
                    continue;
                }
                BlockState st = level.getBlockState(next);
                Block block = st.getBlock();
                if (block instanceof BioLinkRouterBlock && routerPos == null) {
                    routerPos = next.immutable();
                    queue.add(next);
                } else if (block instanceof DnaAnalyzerBlock && analyzerPos == null) {
                    analyzerPos = next.immutable();
                    queue.add(next);
                } else if (block instanceof BioIntakePortBlock && grinderPos == null) {
                    grinderPos = next.immutable();
                    queue.add(next);
                } else if (block instanceof UplinkDishBlock) {
                    if (dishPos == null || (!UplinkDishBlock.hasSkyAccess(level, dishPos) && UplinkDishBlock.hasSkyAccess(level, next))) {
                        dishPos = next.immutable();
                    }
                    queue.add(next);
                } else if (block instanceof BioPipeBlock || block instanceof LabMonitorBlock || block instanceof LabCasingBlock) {
                    queue.add(next);
                }
            }
        }

        if (routerPos == null || analyzerPos == null || grinderPos == null) {
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            for (int dx = -LOCAL_RADIUS; dx <= LOCAL_RADIUS; dx++) {
                for (int dy = -3; dy <= 4; dy++) {
                    for (int dz = -LOCAL_RADIUS; dz <= LOCAL_RADIUS; dz++) {
                        cursor.set(reconfigPos.getX() + dx, reconfigPos.getY() + dy, reconfigPos.getZ() + dz);
                        if (!level.isLoaded(cursor)) {
                            continue;
                        }
                        Block b = level.getBlockState(cursor).getBlock();
                        if (b instanceof BioLinkRouterBlock && routerPos == null) {
                            routerPos = cursor.immutable();
                        } else if (b instanceof DnaAnalyzerBlock && analyzerPos == null) {
                            analyzerPos = cursor.immutable();
                        } else if (b instanceof BioIntakePortBlock && grinderPos == null) {
                            grinderPos = cursor.immutable();
                        }
                    }
                }
            }
        }

        if (routerPos != null && (dishPos == null || !UplinkDishBlock.hasSkyAccess(level, dishPos))) {
            BlockPos rooftopDish = findSkyDishNear(level, routerPos);
            if (rooftopDish != null) {
                dishPos = rooftopDish;
            }
        }

        boolean dishSky = dishPos != null && UplinkDishBlock.hasSkyAccess(level, dishPos);
        if (dishPos != null) {
            BlockState dishState = level.getBlockState(dishPos);
            if (dishState.getBlock() instanceof UplinkDishBlock && dishState.getValue(UplinkDishBlock.SIGNAL) != dishSky) {
                level.setBlock(dishPos, dishState.setValue(UplinkDishBlock.SIGNAL, dishSky), 3);
            }
        }

        ValidationResult base = evaluate(routerPos != null, dishPos != null, dishSky, analyzerPos != null, grinderPos != null);
        return new ValidationResult(base.valid(), base.statusCode(), base.statusText(), routerPos, dishPos, analyzerPos, grinderPos);
    }

    private static BlockPos findSkyDishNear(Level level, BlockPos routerPos) {
        BlockPos fallback = null;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dy = -DISH_MAX_DOWN; dy <= DISH_MAX_UP; dy++) {
            int y = routerPos.getY() + dy;
            if (y < level.getMinY() || y > level.getMaxY()) {
                continue;
            }
            for (int dx = -DISH_HORIZ_RADIUS; dx <= DISH_HORIZ_RADIUS; dx++) {
                for (int dz = -DISH_HORIZ_RADIUS; dz <= DISH_HORIZ_RADIUS; dz++) {
                    cursor.set(routerPos.getX() + dx, y, routerPos.getZ() + dz);
                    if (!level.isLoaded(cursor)) {
                        continue;
                    }
                    if (level.getBlockState(cursor).getBlock() instanceof UplinkDishBlock) {
                        if (UplinkDishBlock.hasSkyAccess(level, cursor)) {
                            return cursor.immutable();
                        }
                        if (fallback == null) {
                            fallback = cursor.immutable();
                        }
                    }
                }
            }
        }
        return fallback;
    }
}

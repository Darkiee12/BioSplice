package dev.biosplice.block;

import org.jspecify.annotations.Nullable;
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
    private static final int LOCAL_RADIUS = 6;
    private static final int DISH_HORIZ_RADIUS = 12;
    private static final int DISH_MAX_UP = 32;
    private static final int DISH_MAX_DOWN = 4;

    private GlobalBioLinkValidator() {}

    public record ValidationResult(
            BioLinkStatus status,
            @Nullable BlockPos routerPos, @Nullable BlockPos dishPos, @Nullable BlockPos analyzerPos, @Nullable BlockPos grinderPos
    ) {
        public ValidationResult {
            status = status == null ? BioLinkStatus.MISSING_ROUTER : status;
        }

        public boolean valid() {
            return status.isValid();
        }

        public String statusText() {
            return status.displayText();
        }
    }

    public static ValidationResult evaluate(
            boolean hasRouter,
            boolean hasDish,
            boolean dishSeesSky,
            boolean hasAnalyzer,
            boolean hasGrinder
    ) {
        BioLinkStatus status;
        if (!hasRouter) {
            status = BioLinkStatus.MISSING_ROUTER;
        } else if (!hasDish) {
            status = BioLinkStatus.MISSING_DISH;
        } else if (!dishSeesSky) {
            status = BioLinkStatus.DISH_NO_SKY;
        } else if (!hasAnalyzer) {
            status = BioLinkStatus.MISSING_ANALYZER;
        } else if (!hasGrinder) {
            status = BioLinkStatus.MISSING_GRINDER;
        } else {
            status = BioLinkStatus.VALID;
        }
        return new ValidationResult(status, null, null, null, null);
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

        while (!queue.isEmpty() && steps < 256) {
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
                } else if (block instanceof BioPipeBlock
                        || block instanceof PerfusionTubingBlock
                        || block instanceof LabMonitorBlock
                        || block instanceof LabCasingBlock
                        || block instanceof CloneVatControllerBlock
                        || block instanceof CloneVatIntakeBlock
                        || block instanceof StasisHelmetRigBlock
                        || block instanceof RestraintArmBlock
                        || block instanceof CloneVatGlassProxyBlock
                        || block instanceof ContainmentGlassCubeBlock) {
                    queue.add(next);
                }
            }
        }

        if (routerPos == null || analyzerPos == null || grinderPos == null) {
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            for (int dx = -LOCAL_RADIUS; dx <= LOCAL_RADIUS; dx++) {
                for (int dy = -3; dy <= 7; dy++) {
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
        return new ValidationResult(base.status(), routerPos, dishPos, analyzerPos, grinderPos);
    }

    public static ValidationResult validateUplinkOnly(Level level, BlockPos originPos) {
        ValidationResult full = validate(level, originPos);
        boolean hasRouter = full.routerPos() != null;
        boolean hasDish = full.dishPos() != null;
        BlockPos dishPos = full.dishPos();
        boolean dishSky = dishPos != null && UplinkDishBlock.hasSkyAccess(level, dishPos);
        BioLinkStatus status;
        if (!hasRouter) {
            status = BioLinkStatus.MISSING_ROUTER;
        } else if (!hasDish) {
            status = BioLinkStatus.MISSING_DISH;
        } else if (!dishSky) {
            status = BioLinkStatus.DISH_NO_SKY;
        } else {
            status = BioLinkStatus.VALID;
        }
        return new ValidationResult(status, full.routerPos(), full.dishPos(), full.analyzerPos(), full.grinderPos());
    }

    private static @Nullable BlockPos findSkyDishNear(Level level, BlockPos routerPos) {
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

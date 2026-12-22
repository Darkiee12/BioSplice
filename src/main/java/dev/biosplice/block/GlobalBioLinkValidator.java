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

    private sealed interface NodeSlot permits NodeSlot.Missing, NodeSlot.Located {
        enum Missing implements NodeSlot { INSTANCE }
        record Located(BlockPos pos) implements NodeSlot {}

        default boolean isPresent() {
            return this instanceof Located;
        }

        default @Nullable BlockPos orNull() {
            return switch (this) {
                case Missing _ -> null;
                case Located(BlockPos pos) -> pos;
            };
        }
    }

    private GlobalBioLinkValidator() {}

    public record ValidationResult(
            BioLinkStatus status,
            @Nullable BlockPos routerPos,
            @Nullable BlockPos dishPos,
            @Nullable BlockPos analyzerPos,
            @Nullable BlockPos grinderPos
    ) {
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
        NodeSlot routerSlot = NodeSlot.Missing.INSTANCE;
        NodeSlot analyzerSlot = NodeSlot.Missing.INSTANCE;
        NodeSlot grinderSlot = NodeSlot.Missing.INSTANCE;
        NodeSlot dishSlot = NodeSlot.Missing.INSTANCE;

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
                if (block instanceof BioLinkRouterBlock && routerSlot instanceof NodeSlot.Missing) {
                    routerSlot = new NodeSlot.Located(next.immutable());
                    queue.add(next);
                } else if (block instanceof DnaAnalyzerBlock && analyzerSlot instanceof NodeSlot.Missing) {
                    analyzerSlot = new NodeSlot.Located(next.immutable());
                    queue.add(next);
                } else if (block instanceof BioIntakePortBlock && grinderSlot instanceof NodeSlot.Missing) {
                    grinderSlot = new NodeSlot.Located(next.immutable());
                    queue.add(next);
                } else if (block instanceof UplinkDishBlock) {
                    boolean upgradeDish = switch (dishSlot) {
                        case NodeSlot.Missing _ -> true;
                        case NodeSlot.Located(BlockPos existing) ->
                                !UplinkDishBlock.hasSkyAccess(level, existing) && UplinkDishBlock.hasSkyAccess(level, next);
                    };
                    if (upgradeDish) {
                        dishSlot = new NodeSlot.Located(next.immutable());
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

        if (!routerSlot.isPresent() || !analyzerSlot.isPresent() || !grinderSlot.isPresent()) {
            BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
            for (int dx = -LOCAL_RADIUS; dx <= LOCAL_RADIUS; dx++) {
                for (int dy = -3; dy <= 7; dy++) {
                    for (int dz = -LOCAL_RADIUS; dz <= LOCAL_RADIUS; dz++) {
                        cursor.set(reconfigPos.getX() + dx, reconfigPos.getY() + dy, reconfigPos.getZ() + dz);
                        if (!level.isLoaded(cursor)) {
                            continue;
                        }
                        Block b = level.getBlockState(cursor).getBlock();
                        if (b instanceof BioLinkRouterBlock && routerSlot instanceof NodeSlot.Missing) {
                            routerSlot = new NodeSlot.Located(cursor.immutable());
                        } else if (b instanceof DnaAnalyzerBlock && analyzerSlot instanceof NodeSlot.Missing) {
                            analyzerSlot = new NodeSlot.Located(cursor.immutable());
                        } else if (b instanceof BioIntakePortBlock && grinderSlot instanceof NodeSlot.Missing) {
                            grinderSlot = new NodeSlot.Located(cursor.immutable());
                        }
                    }
                }
            }
        }

        if (routerSlot instanceof NodeSlot.Located(BlockPos routerPos)) {
            boolean needsSkyDish = switch (dishSlot) {
                case NodeSlot.Missing _ -> true;
                case NodeSlot.Located(BlockPos existing) -> !UplinkDishBlock.hasSkyAccess(level, existing);
            };
            if (needsSkyDish && findSkyDishNear(level, routerPos) instanceof NodeSlot.Located rooftopDish) {
                dishSlot = rooftopDish;
            }
        }

        boolean dishSky = false;
        if (dishSlot instanceof NodeSlot.Located(BlockPos dishPos)) {
            dishSky = UplinkDishBlock.hasSkyAccess(level, dishPos);
            BlockState dishState = level.getBlockState(dishPos);
            if (dishState.getBlock() instanceof UplinkDishBlock && dishState.getValue(UplinkDishBlock.SIGNAL) != dishSky) {
                level.setBlock(dishPos, dishState.setValue(UplinkDishBlock.SIGNAL, dishSky), 3);
            }
        }

        ValidationResult base = evaluate(
                routerSlot.isPresent(),
                dishSlot.isPresent(),
                dishSky,
                analyzerSlot.isPresent(),
                grinderSlot.isPresent()
        );
        return new ValidationResult(
                base.status(),
                routerSlot.orNull(),
                dishSlot.orNull(),
                analyzerSlot.orNull(),
                grinderSlot.orNull()
        );
    }

    public static ValidationResult validateUplinkOnly(Level level, BlockPos originPos) {
        ValidationResult full = validate(level, originPos);
        boolean hasRouter = full.routerPos() != null;
        BlockPos dishPos = full.dishPos();
        boolean hasDish = dishPos != null;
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

    private static NodeSlot findSkyDishNear(Level level, BlockPos routerPos) {
        NodeSlot fallback = NodeSlot.Missing.INSTANCE;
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
                            return new NodeSlot.Located(cursor.immutable());
                        }
                        if (fallback instanceof NodeSlot.Missing) {
                            fallback = new NodeSlot.Located(cursor.immutable());
                        }
                    }
                }
            }
        }
        return fallback;
    }
}

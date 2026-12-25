package dev.biosplice.block;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.NullMarked;

import java.util.function.Predicate;

@NullMarked
public final class GlobalBioLinkValidator {
    private static final int LOCAL_RADIUS = 6;
    private static final int DISH_HORIZ_RADIUS = 12;
    private static final int DISH_MAX_UP = 32;
    private static final int DISH_MAX_DOWN = 4;
    private static final Direction[] DIRECTIONS = Direction.values();

    private static final Predicate<BlockState> DISH_FILTER =
            state -> state.getBlock() instanceof UplinkDishBlock;
    private static final Predicate<BlockState> ROUTER_FILTER =
            state -> state.getBlock() instanceof BioLinkRouterBlock;
    private static final Predicate<BlockState> LOCAL_NODE_FILTER = state -> {
        Block b = state.getBlock();
        return b instanceof BioLinkRouterBlock
                || b instanceof DnaAnalyzerBlock
                || b instanceof BioIntakePortBlock;
    };

    public sealed interface NodeSlot permits NodeSlot.Missing, NodeSlot.Located {
        enum Missing implements NodeSlot { INSTANCE }
        record Located(BlockPos pos) implements NodeSlot {}

        default boolean isPresent() {
            return this instanceof Located;
        }
    }

    public record ValidationResult(
            BioLinkStatus status,
            NodeSlot router,
            NodeSlot dish,
            NodeSlot analyzer,
            NodeSlot grinder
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
        return new ValidationResult(
                status,
                NodeSlot.Missing.INSTANCE,
                NodeSlot.Missing.INSTANCE,
                NodeSlot.Missing.INSTANCE,
                NodeSlot.Missing.INSTANCE
        );
    }

    public static ValidationResult validate(Level level, BlockPos reconfigPos) {
        return scan(level, reconfigPos, false);
    }

    public static ValidationResult validateUplinkOnly(Level level, BlockPos originPos) {
        return scan(level, originPos, true);
    }

    private static ValidationResult scan(Level level, BlockPos originPos, boolean uplinkOnly) {
        NodeSlot routerSlot = NodeSlot.Missing.INSTANCE;
        NodeSlot analyzerSlot = NodeSlot.Missing.INSTANCE;
        NodeSlot grinderSlot = NodeSlot.Missing.INSTANCE;
        NodeSlot dishSlot = NodeSlot.Missing.INSTANCE;
        boolean dishHasSky = false;

        ChunkSectionScanner.FastBlockReader reader = new ChunkSectionScanner.FastBlockReader(level);
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue(64);
        LongOpenHashSet visited = new LongOpenHashSet(128);
        int originX = originPos.getX();
        int originY = originPos.getY();
        int originZ = originPos.getZ();
        long originPacked = BlockPos.asLong(originX, originY, originZ);
        queue.enqueue(originPacked);
        visited.add(originPacked);
        BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
        int steps = 0;

        while (!queue.isEmpty() && steps < 256) {
            long curPacked = queue.dequeueLong();
            int cx = BlockPos.getX(curPacked);
            int cy = BlockPos.getY(curPacked);
            int cz = BlockPos.getZ(curPacked);
            steps++;
            for (Direction dir : DIRECTIONS) {
                int nx = cx + dir.getStepX();
                int ny = cy + dir.getStepY();
                int nz = cz + dir.getStepZ();
                if (Math.abs(nx - originX) + Math.abs(ny - originY) + Math.abs(nz - originZ) > 24) {
                    continue;
                }
                long nextPacked = BlockPos.asLong(nx, ny, nz);
                if (!visited.add(nextPacked) || !reader.isLoaded(nx, ny, nz)) {
                    continue;
                }
                Block block = reader.getBlockState(nx, ny, nz).getBlock();
                if (block instanceof BioLinkRouterBlock) {
                    if (routerSlot instanceof NodeSlot.Missing) {
                        routerSlot = new NodeSlot.Located(new BlockPos(nx, ny, nz));
                    }
                    queue.enqueue(nextPacked);
                } else if (block instanceof DnaAnalyzerBlock) {
                    if (!uplinkOnly && analyzerSlot instanceof NodeSlot.Missing) {
                        analyzerSlot = new NodeSlot.Located(new BlockPos(nx, ny, nz));
                    }
                    queue.enqueue(nextPacked);
                } else if (block instanceof BioIntakePortBlock) {
                    if (!uplinkOnly && grinderSlot instanceof NodeSlot.Missing) {
                        grinderSlot = new NodeSlot.Located(new BlockPos(nx, ny, nz));
                    }
                    queue.enqueue(nextPacked);
                } else if (block instanceof UplinkDishBlock) {
                    if (!dishHasSky) {
                        scratch.set(nx, ny, nz);
                        boolean sky = UplinkDishBlock.hasSkyAccess(level, scratch);
                        if (dishSlot instanceof NodeSlot.Missing || sky) {
                            dishSlot = new NodeSlot.Located(new BlockPos(nx, ny, nz));
                            dishHasSky = sky;
                        }
                    }
                    queue.enqueue(nextPacked);
                } else if (isLinkConduit(block)) {
                    queue.enqueue(nextPacked);
                }
            }
            if (routerSlot.isPresent() && dishHasSky && (uplinkOnly || (analyzerSlot.isPresent() && grinderSlot.isPresent()))) {
                break;
            }
        }

        boolean needLocalFallback = uplinkOnly
                ? !routerSlot.isPresent()
                : (!routerSlot.isPresent() || !analyzerSlot.isPresent() || !grinderSlot.isPresent());
        if (needLocalFallback) {
            LocalNodeAccumulator acc = new LocalNodeAccumulator(routerSlot, analyzerSlot, grinderSlot, uplinkOnly);
            Predicate<BlockState> filter = uplinkOnly ? ROUTER_FILTER : LOCAL_NODE_FILTER;
            ChunkSectionScanner.scanMatchingBlocks(
                    level,
                    originX - LOCAL_RADIUS,
                    originY - 3,
                    originZ - LOCAL_RADIUS,
                    originX + LOCAL_RADIUS,
                    originY + 7,
                    originZ + LOCAL_RADIUS,
                    filter,
                    (x, y, z, state) -> acc.record(state.getBlock(), x, y, z)
            );
            routerSlot = acc.router();
            analyzerSlot = acc.analyzer();
            grinderSlot = acc.grinder();
        }

        if (routerSlot instanceof NodeSlot.Located(BlockPos routerPos) && !dishHasSky) {
            DishSearchResult rooftop = findSkyDishNear(level, routerPos);
            if (rooftop.slot() instanceof NodeSlot.Located) {
                if (rooftop.hasSky() || dishSlot instanceof NodeSlot.Missing) {
                    dishSlot = rooftop.slot();
                    dishHasSky = rooftop.hasSky();
                }
            }
        }

        if (dishSlot instanceof NodeSlot.Located(BlockPos dishPos)) {
            BlockState dishState = reader.getBlockState(dishPos);
            if (dishState.getBlock() instanceof UplinkDishBlock && dishState.getValue(UplinkDishBlock.SIGNAL) != dishHasSky) {
                level.setBlock(dishPos, dishState.setValue(UplinkDishBlock.SIGNAL, dishHasSky), 3);
            }
        }

        BioLinkStatus status;
        if (uplinkOnly) {
            if (!routerSlot.isPresent()) {
                status = BioLinkStatus.MISSING_ROUTER;
            } else if (!dishSlot.isPresent()) {
                status = BioLinkStatus.MISSING_DISH;
            } else if (!dishHasSky) {
                status = BioLinkStatus.DISH_NO_SKY;
            } else {
                status = BioLinkStatus.VALID;
            }
        } else {
            status = evaluate(
                    routerSlot.isPresent(),
                    dishSlot.isPresent(),
                    dishHasSky,
                    analyzerSlot.isPresent(),
                    grinderSlot.isPresent()
            ).status();
        }
        return new ValidationResult(status, routerSlot, dishSlot, analyzerSlot, grinderSlot);
    }

    private static boolean isLinkConduit(Block block) {
        return block instanceof BioPipeBlock
                || block instanceof PerfusionTubingBlock
                || block instanceof LabMonitorBlock
                || block instanceof LabCasingBlock
                || block instanceof CloneVatControllerBlock
                || block instanceof CloneVatIntakeBlock
                || block instanceof StasisHelmetRigBlock
                || block instanceof RestraintArmBlock
                || block instanceof CloneVatGlassProxyBlock
                || block instanceof ContainmentGlassCubeBlock;
    }

    record DishSearchResult(NodeSlot slot, boolean hasSky) {}

    static final class LocalNodeAccumulator {
        private NodeSlot router;
        private NodeSlot analyzer;
        private NodeSlot grinder;
        private final boolean uplinkOnly;

        LocalNodeAccumulator(NodeSlot router, NodeSlot analyzer, NodeSlot grinder, boolean uplinkOnly) {
            this.router = router;
            this.analyzer = analyzer;
            this.grinder = grinder;
            this.uplinkOnly = uplinkOnly;
        }

        boolean record(Block block, int x, int y, int z) {
            if (block instanceof BioLinkRouterBlock && this.router instanceof NodeSlot.Missing) {
                this.router = new NodeSlot.Located(new BlockPos(x, y, z));
            } else if (!this.uplinkOnly && block instanceof DnaAnalyzerBlock && this.analyzer instanceof NodeSlot.Missing) {
                this.analyzer = new NodeSlot.Located(new BlockPos(x, y, z));
            } else if (!this.uplinkOnly && block instanceof BioIntakePortBlock && this.grinder instanceof NodeSlot.Missing) {
                this.grinder = new NodeSlot.Located(new BlockPos(x, y, z));
            }
            return !isComplete();
        }

        boolean isComplete() {
            return this.uplinkOnly
                    ? this.router.isPresent()
                    : (this.router.isPresent() && this.analyzer.isPresent() && this.grinder.isPresent());
        }

        NodeSlot router() {
            return this.router;
        }

        NodeSlot analyzer() {
            return this.analyzer;
        }

        NodeSlot grinder() {
            return this.grinder;
        }
    }

    static final class DishSearchAccumulator {
        private NodeSlot best = NodeSlot.Missing.INSTANCE;
        private boolean hasSky = false;

        boolean recordCandidate(BlockPos pos, boolean seesSky) {
            if (seesSky) {
                this.best = new NodeSlot.Located(pos.immutable());
                this.hasSky = true;
                return false;
            }
            if (this.best instanceof NodeSlot.Missing) {
                this.best = new NodeSlot.Located(pos.immutable());
            }
            return true;
        }

        DishSearchResult result() {
            return new DishSearchResult(this.best, this.hasSky);
        }
    }

    private static DishSearchResult findSkyDishNear(Level level, BlockPos routerPos) {
        DishSearchAccumulator acc = new DishSearchAccumulator();
        BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
        int rx = routerPos.getX();
        int ry = routerPos.getY();
        int rz = routerPos.getZ();
        ChunkSectionScanner.scanMatchingBlocks(
                level,
                rx - DISH_HORIZ_RADIUS,
                ry - DISH_MAX_DOWN,
                rz - DISH_HORIZ_RADIUS,
                rx + DISH_HORIZ_RADIUS,
                ry + DISH_MAX_UP,
                rz + DISH_HORIZ_RADIUS,
                DISH_FILTER,
                (x, y, z, state) -> {
                    scratch.set(x, y, z);
                    return acc.recordCandidate(scratch, UplinkDishBlock.hasSkyAccess(level, scratch));
                }
        );
        return acc.result();
    }
}

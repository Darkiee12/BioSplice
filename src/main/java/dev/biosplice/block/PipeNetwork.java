package dev.biosplice.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class PipeNetwork {
    private static final Map<ResourceKey<Level>, Map<BlockPos, EnumSet<Direction>>> BLOCKED_SIDES = new ConcurrentHashMap<>();

    static {
        dev.biosplice.util.ScopedCacheRegistry.register(dev.biosplice.util.CacheScope.SERVER_LIFECYCLE, BLOCKED_SIDES::clear);
    }

    private PipeNetwork() {}

    public static boolean isPipe(Block block) {
        return block instanceof PerfusionTubingBlock || block instanceof BioPipeBlock;
    }

    public static BooleanProperty propertyFor(Direction dir) {
        return switch (dir) {
            case NORTH -> BlockStateProperties.NORTH;
            case SOUTH -> BlockStateProperties.SOUTH;
            case EAST -> BlockStateProperties.EAST;
            case WEST -> BlockStateProperties.WEST;
            case UP -> BlockStateProperties.UP;
            case DOWN -> BlockStateProperties.DOWN;
        };
    }

    public static boolean isSideOpen(BlockState state, Direction dir) {
        if (!isPipe(state.getBlock())) {
            return true;
        }
        BooleanProperty prop = propertyFor(dir);
        return !state.hasProperty(prop) || state.getValue(prop);
    }

    public static boolean canTraverse(LevelReader level, BlockPos from, Direction dir) {
        BlockPos to = from.relative(dir);
        if (level instanceof Level l && (!l.isLoaded(from) || !l.isLoaded(to))) {
            return false;
        }
        return isSideOpen(level.getBlockState(from), dir)
                && isSideOpen(level.getBlockState(to), dir.getOpposite());
    }

    public static boolean isBlocked(LevelReader level, BlockPos pos, Direction dir) {
        if (!(level instanceof Level l)) {
            return false;
        }
        Map<BlockPos, EnumSet<Direction>> dimMap = BLOCKED_SIDES.get(l.dimension());
        if (dimMap == null) {
            return false;
        }
        EnumSet<Direction> set = dimMap.get(pos);
        return set != null && set.contains(dir);
    }

    public static void setBlocked(Level level, BlockPos pos, Direction dir, boolean blocked) {
        Map<BlockPos, EnumSet<Direction>> dimMap = BLOCKED_SIDES.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
        BlockPos key = pos.immutable();
        if (blocked) {
            dimMap.compute(key, (k, existing) -> {
                EnumSet<Direction> next = existing == null ? EnumSet.noneOf(Direction.class) : EnumSet.copyOf(existing);
                next.add(dir);
                return next;
            });
        } else {
            dimMap.computeIfPresent(key, (k, existing) -> {
                EnumSet<Direction> next = EnumSet.copyOf(existing);
                next.remove(dir);
                return next.isEmpty() ? null : next;
            });
        }
    }

    public static void clearLocks(Level level, BlockPos pos) {
        Map<BlockPos, EnumSet<Direction>> dimMap = BLOCKED_SIDES.get(level.dimension());
        if (dimMap != null) {
            dimMap.remove(pos);
        }
    }

    public static Direction resolveClickedSide(BlockPos pos, Vec3 clickLocation, Direction clickedFace) {
        double dx = clickLocation.x - (pos.getX() + 0.5);
        double dy = clickLocation.y - (pos.getY() + 0.5);
        double dz = clickLocation.z - (pos.getZ() + 0.5);
        double ax = Math.abs(dx);
        double ay = Math.abs(dy);
        double az = Math.abs(dz);
        double max = Math.max(ax, Math.max(ay, az));
        if (max > 0.22) {
            if (ax >= ay && ax >= az) {
                return dx > 0 ? Direction.EAST : Direction.WEST;
            }
            if (ay >= ax && ay >= az) {
                return dy > 0 ? Direction.UP : Direction.DOWN;
            }
            return dz > 0 ? Direction.SOUTH : Direction.NORTH;
        }
        return clickedFace;
    }

    public static boolean toggleSide(ServerLevel level, BlockPos pos, Direction dir) {
        BlockState state = level.getBlockState(pos);
        if (!isPipe(state.getBlock())) {
            return false;
        }
        BooleanProperty prop = propertyFor(dir);
        boolean currentlyOpen = state.getValue(prop);
        boolean nextOpen = !currentlyOpen;
        setBlocked(level, pos, dir, !nextOpen);

        BlockPos neighborPos = pos.relative(dir);
        BlockState neighborState = level.getBlockState(neighborPos);
        BlockState updated = state.setValue(prop, nextOpen);
        level.setBlock(pos, updated, 2);

        if (isPipe(neighborState.getBlock())) {
            Direction opp = dir.getOpposite();
            setBlocked(level, neighborPos, opp, !nextOpen);
            BlockState updatedNeighbor = neighborState.setValue(propertyFor(opp), nextOpen);
            level.setBlock(neighborPos, updatedNeighbor, 2);
            if (updatedNeighbor.getBlock() instanceof PerfusionTubingBlock) {
                PerfusionTubingBlock.FluidType nFluid = PerfusionTubingBlock.inferFluid(level, neighborPos);
                if (updatedNeighbor.getValue(PerfusionTubingBlock.FLUID) != nFluid) {
                    level.setBlock(neighborPos, updatedNeighbor.setValue(PerfusionTubingBlock.FLUID, nFluid), 2);
                }
            }
        }

        if (updated.getBlock() instanceof PerfusionTubingBlock) {
            PerfusionTubingBlock.FluidType pFluid = PerfusionTubingBlock.inferFluid(level, pos);
            if (updated.getValue(PerfusionTubingBlock.FLUID) != pFluid) {
                level.setBlock(pos, updated.setValue(PerfusionTubingBlock.FLUID, pFluid), 2);
            }
        }
        level.updateNeighborsAt(pos, updated.getBlock());
        if (isPipe(neighborState.getBlock())) {
            level.updateNeighborsAt(neighborPos, neighborState.getBlock());
        }
        return nextOpen;
    }
}

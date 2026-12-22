package dev.biosplice.block;

import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class ContainmentGlassBlock extends Block {
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;
    public static final BooleanProperty UP = BlockStateProperties.UP;
    public static final BooleanProperty DOWN = BlockStateProperties.DOWN;

    private static final VoxelShape POST = Block.box(6.0, 0.0, 6.0, 10.0, 16.0, 10.0);
    private static final VoxelShape ARM_N = Block.box(6.0, 0.0, 0.0, 10.0, 16.0, 6.0);
    private static final VoxelShape ARM_S = Block.box(6.0, 0.0, 10.0, 10.0, 16.0, 16.0);
    private static final VoxelShape ARM_W = Block.box(0.0, 0.0, 6.0, 6.0, 16.0, 10.0);
    private static final VoxelShape ARM_E = Block.box(10.0, 0.0, 6.0, 16.0, 16.0, 10.0);

    public ContainmentGlassBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(NORTH, false)
                .setValue(SOUTH, false)
                .setValue(EAST, false)
                .setValue(WEST, false)
                .setValue(UP, false)
                .setValue(DOWN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, SOUTH, EAST, WEST, UP, DOWN);
    }

    private boolean connectsHorizontal(LevelReader level, BlockPos neighborPos, Direction fromNeighbor) {
        BlockState neighbor = level.getBlockState(neighborPos);
        Block b = neighbor.getBlock();
        return b instanceof ContainmentGlassBlock
                || b instanceof ContainmentGlassCubeBlock
                || b instanceof LabCasingBlock
                || b instanceof AirlockDoorBlock
                || b instanceof TransformationPodBlock
                || b instanceof LabMonitorBlock
                || b instanceof LabCameraBlock
                || b instanceof RestraintArmBlock
                || neighbor.isFaceSturdy(level, neighborPos, fromNeighbor);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        LevelReader level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        return defaultBlockState()
                .setValue(NORTH, connectsHorizontal(level, pos.north(), Direction.SOUTH))
                .setValue(SOUTH, connectsHorizontal(level, pos.south(), Direction.NORTH))
                .setValue(EAST, connectsHorizontal(level, pos.east(), Direction.WEST))
                .setValue(WEST, connectsHorizontal(level, pos.west(), Direction.EAST))
                .setValue(UP, level.getBlockState(pos.above()).getBlock() instanceof ContainmentGlassBlock)
                .setValue(DOWN, level.getBlockState(pos.below()).getBlock() instanceof ContainmentGlassBlock);
    }

    @Override
    protected BlockState updateShape(
            BlockState state,
            LevelReader level,
            ScheduledTickAccess tickAccess,
            BlockPos pos,
            Direction direction,
            BlockPos neighborPos,
            BlockState neighborState,
            RandomSource random
    ) {
        return switch (direction) {
            case NORTH -> state.setValue(NORTH, connectsHorizontal(level, neighborPos, Direction.SOUTH));
            case SOUTH -> state.setValue(SOUTH, connectsHorizontal(level, neighborPos, Direction.NORTH));
            case EAST -> state.setValue(EAST, connectsHorizontal(level, neighborPos, Direction.WEST));
            case WEST -> state.setValue(WEST, connectsHorizontal(level, neighborPos, Direction.EAST));
            case UP -> state.setValue(UP, neighborState.getBlock() instanceof ContainmentGlassBlock);
            case DOWN -> state.setValue(DOWN, neighborState.getBlock() instanceof ContainmentGlassBlock);
        };
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = POST;
        if (state.getValue(NORTH)) shape = Shapes.or(shape, ARM_N);
        if (state.getValue(SOUTH)) shape = Shapes.or(shape, ARM_S);
        if (state.getValue(EAST)) shape = Shapes.or(shape, ARM_E);
        if (state.getValue(WEST)) shape = Shapes.or(shape, ARM_W);
        return shape;
    }

    @Override
    protected boolean skipRendering(BlockState state, BlockState adjacentState, Direction direction) {
        return adjacentState.getBlock() instanceof ContainmentGlassBlock || super.skipRendering(state, adjacentState, direction);
    }
}

package dev.biosplice.block;

import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class BioPipeBlock extends Block {
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;
    public static final BooleanProperty UP = BlockStateProperties.UP;
    public static final BooleanProperty DOWN = BlockStateProperties.DOWN;

    private static final VoxelShape CORE = Block.box(5, 5, 5, 11, 11, 11);

    public BioPipeBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(NORTH, false).setValue(SOUTH, false)
                .setValue(EAST, false).setValue(WEST, false)
                .setValue(UP, false).setValue(DOWN, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, SOUTH, EAST, WEST, UP, DOWN);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CORE;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        LevelReader level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        return defaultBlockState()
                .setValue(NORTH, connectsTo(level.getBlockState(pos.north())))
                .setValue(SOUTH, connectsTo(level.getBlockState(pos.south())))
                .setValue(EAST, connectsTo(level.getBlockState(pos.east())))
                .setValue(WEST, connectsTo(level.getBlockState(pos.west())))
                .setValue(UP, connectsTo(level.getBlockState(pos.above())))
                .setValue(DOWN, connectsDown(level, pos, level.getBlockState(pos.below())));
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
        boolean blocked = PipeNetwork.isBlocked(level, pos, direction)
                || PipeNetwork.isBlocked(level, neighborPos, direction.getOpposite());
        if (direction == Direction.DOWN) {
            return state.setValue(DOWN, !blocked && connectsDown(level, pos, neighborState));
        }
        return state.setValue(propertyFor(direction), !blocked && connectsTo(neighborState));
    }

    @Override
    public BlockState playerWillDestroy(net.minecraft.world.level.Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.player.Player player) {
        PipeNetwork.clearLocks(level, pos);
        return super.playerWillDestroy(level, pos, state, player);
    }

    private static boolean connectsDown(LevelReader level, BlockPos pos, BlockState belowState) {
        if (connectsTo(belowState)) {
            return true;
        }
        Block b = belowState.getBlock();
        if (b instanceof ContainmentGlassBlock || b instanceof ContainmentGlassCubeBlock) {
            return true;
        }
        return belowState.isAir() && level.getBlockState(pos.below(2)).getBlock() instanceof DnaAnalyzerBlock;
    }

    public static boolean connectsTo(BlockState neighbor) {
        if (neighbor.is(Blocks.WATER) || neighbor.getFluidState().is(FluidTags.WATER)) {
            return true;
        }
        Block b = neighbor.getBlock();
        return b instanceof BioPipeBlock
                || b instanceof PerfusionTubingBlock
                || b instanceof BioFluidPumpBlock
                || b instanceof TransformationPodBlock
                || b instanceof BioFusionControllerBlock
                || b instanceof DnaAnalyzerBlock
                || b instanceof DnaSplicerBlock
                || b instanceof VialPurifierBlock
                || b instanceof BioIntakePortBlock
                || b instanceof BloodExtractorBlock
                || b instanceof LabMonitorBlock
                || b instanceof LabCameraBlock
                || b instanceof CryoFreezerBlock
                || b instanceof LabCasingBlock
                || b instanceof RestraintArmBlock
                || b instanceof StasisHelmetRigBlock
                || b instanceof CloneVatControllerBlock
                || b instanceof CloneVatIntakeBlock
                || b instanceof TissueAutoclaveBlock
                || b instanceof WaterDeionizerBlock
                || b instanceof PerfusionReservoirBlock
                || b instanceof SampleExtractorBlock;
    }

    private static BooleanProperty propertyFor(Direction dir) {
        return switch (dir) {
            case NORTH -> NORTH;
            case SOUTH -> SOUTH;
            case EAST -> EAST;
            case WEST -> WEST;
            case UP -> UP;
            case DOWN -> DOWN;
        };
    }
}

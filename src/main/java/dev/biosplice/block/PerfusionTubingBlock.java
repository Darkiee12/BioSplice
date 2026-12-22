package dev.biosplice.block;

import org.jspecify.annotations.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;

public class PerfusionTubingBlock extends Block {
    public enum FluidType implements StringRepresentable {
        EMPTY("empty"),
        SALINE("saline"),
        BLOOD("blood"),
        LYSATE("lysate");

        private final String serializedName;

        FluidType(String serializedName) {
            this.serializedName = serializedName;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }
    }

    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;
    public static final BooleanProperty UP = BlockStateProperties.UP;
    public static final BooleanProperty DOWN = BlockStateProperties.DOWN;
    public static final EnumProperty<FluidType> FLUID = EnumProperty.create("fluid", FluidType.class);

    private static final int MAX_FLUID_BFS_STEPS = 64;
    private static final VoxelShape CORE = Block.box(6, 6, 6, 10, 10, 10);
    private static final VoxelShape ARM_NORTH = Block.box(6, 6, 0, 10, 10, 6);
    private static final VoxelShape ARM_SOUTH = Block.box(6, 6, 10, 10, 10, 16);
    private static final VoxelShape ARM_WEST = Block.box(0, 6, 6, 6, 10, 10);
    private static final VoxelShape ARM_EAST = Block.box(10, 6, 6, 16, 10, 10);
    private static final VoxelShape ARM_DOWN = Block.box(6, 0, 6, 10, 6, 10);
    private static final VoxelShape ARM_UP = Block.box(6, 10, 6, 10, 16, 10);

    public PerfusionTubingBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(NORTH, false)
                .setValue(SOUTH, false)
                .setValue(EAST, false)
                .setValue(WEST, false)
                .setValue(UP, false)
                .setValue(DOWN, false)
                .setValue(FLUID, FluidType.EMPTY));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, SOUTH, EAST, WEST, UP, DOWN, FLUID);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = CORE;
        if (state.getValue(NORTH)) shape = Shapes.or(shape, ARM_NORTH);
        if (state.getValue(SOUTH)) shape = Shapes.or(shape, ARM_SOUTH);
        if (state.getValue(WEST)) shape = Shapes.or(shape, ARM_WEST);
        if (state.getValue(EAST)) shape = Shapes.or(shape, ARM_EAST);
        if (state.getValue(DOWN)) shape = Shapes.or(shape, ARM_DOWN);
        if (state.getValue(UP)) shape = Shapes.or(shape, ARM_UP);
        return shape;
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
                .setValue(DOWN, connectsTo(level.getBlockState(pos.below())))
                .setValue(FLUID, inferFluid(level, pos));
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
        boolean connected = !blocked && connectsTo(neighborState);
        return state
                .setValue(propertyFor(direction), connected)
                .setValue(FLUID, inferFluid(level, pos));
    }

    @Override
    public BlockState playerWillDestroy(net.minecraft.world.level.Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.player.Player player) {
        PipeNetwork.clearLocks(level, pos);
        return super.playerWillDestroy(level, pos, state, player);
    }

    public static FluidType inferFluid(LevelReader level, BlockPos start) {
        Set<BlockPos> visited = new HashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        visited.add(start);
        queue.add(start);
        int steps = 0;
        while (!queue.isEmpty() && steps < MAX_FLUID_BFS_STEPS) {
            BlockPos cur = queue.poll();
            steps++;
            for (Direction dir : Direction.values()) {
                if (!PipeNetwork.canTraverse(level, cur, dir)) {
                    continue;
                }
                BlockPos next = cur.relative(dir);
                if (!visited.add(next)) {
                    continue;
                }
                if (level instanceof net.minecraft.world.level.Level l && !l.isLoaded(next)) {
                    continue;
                }
                FluidType direct = fluidFromBlock(level, next);
                if (direct != FluidType.EMPTY) {
                    return direct;
                }
                Block b = level.getBlockState(next).getBlock();
                if (b instanceof PerfusionTubingBlock || b instanceof BioPipeBlock) {
                    queue.add(next);
                }
            }
        }
        return FluidType.EMPTY;
    }

    public static void refreshConnectedNetwork(net.minecraft.world.level.Level level, BlockPos origin) {
        if (level == null || level.isClientSide()) {
            return;
        }
        Set<BlockPos> visited = new HashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        visited.add(origin);
        queue.add(origin);
        int steps = 0;
        while (!queue.isEmpty() && steps < MAX_FLUID_BFS_STEPS) {
            BlockPos cur = queue.poll();
            steps++;
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (!visited.add(next) || !level.isLoaded(next)) {
                    continue;
                }
                BlockState ns = level.getBlockState(next);
                Block nb = ns.getBlock();
                if (nb instanceof PerfusionTubingBlock) {
                    FluidType desired = inferFluid(level, next);
                    if (ns.getValue(FLUID) != desired) {
                        level.setBlock(next, ns.setValue(FLUID, desired), Block.UPDATE_CLIENTS);
                    }
                    queue.add(next);
                } else if (nb instanceof BioPipeBlock) {
                    queue.add(next);
                }
            }
        }
    }

    private static FluidType fluidFromBlock(LevelReader level, BlockPos pos) {
        Block b = level.getBlockState(pos).getBlock();
        if (b instanceof CloneVatControllerBlock) {
            if (level.getBlockEntity(pos) instanceof CloneVatControllerBlockEntity vat
                    && vat.stage() == dev.biosplice.vat.CloneVatStage.LYSING) {
                return FluidType.LYSATE;
            }
            return FluidType.EMPTY;
        }
        if (b instanceof TissueAutoclaveBlock) {
            if (level.getBlockEntity(pos) instanceof TissueAutoclaveBlockEntity autoclave && !autoclave.isEmpty()) {
                return FluidType.LYSATE;
            }
            return FluidType.EMPTY;
        }
        if (b instanceof BloodExtractorBlock) {
            if (level.getBlockEntity(pos) instanceof BloodExtractorBlockEntity extractor
                    && (extractor.isLocked() || (extractor.hasVial() && extractor.currentPurity() > 0))) {
                return FluidType.BLOOD;
            }
            return FluidType.EMPTY;
        }
        if (b instanceof PerfusionReservoirBlock) {
            if (level.getBlockEntity(pos) instanceof PerfusionReservoirBlockEntity reservoir && reservoir.units() > 0) {
                return switch (reservoir.fluid()) {
                    case SALINE -> FluidType.SALINE;
                    case BLOOD -> FluidType.BLOOD;
                    case EMPTY -> FluidType.EMPTY;
                };
            }
            return FluidType.EMPTY;
        }
        if (b instanceof WaterDeionizerBlock) {
            if (level.getBlockEntity(pos) instanceof WaterDeionizerBlockEntity deionizer && deionizer.salineUnits() > 0) {
                return FluidType.SALINE;
            }
            return FluidType.EMPTY;
        }
        if (b instanceof BioFluidPumpBlock) {
            for (Direction d : Direction.values()) {
                BlockState adj = level.getBlockState(pos.relative(d));
                if (adj.is(Blocks.WATER) || adj.getFluidState().is(FluidTags.WATER)) {
                    return FluidType.SALINE;
                }
            }
            return FluidType.EMPTY;
        }
        return FluidType.EMPTY;
    }

    public static boolean connectsTo(BlockState neighbor) {
        if (neighbor.is(Blocks.WATER) || neighbor.getFluidState().is(FluidTags.WATER)) {
            return true;
        }
        Block b = neighbor.getBlock();
        return b instanceof PerfusionTubingBlock
                || b instanceof BioPipeBlock
                || b instanceof BioFluidPumpBlock
                || b instanceof CloneVatControllerBlock
                || b instanceof CloneVatIntakeBlock
                || b instanceof TissueAutoclaveBlock
                || b instanceof WaterDeionizerBlock
                || b instanceof PerfusionReservoirBlock
                || b instanceof SampleExtractorBlock
                || b instanceof DnaReconfiguratorBlock
                || b instanceof BioLinkRouterBlock
                || b instanceof BloodExtractorBlock
                || b instanceof DnaAnalyzerBlock
                || b instanceof DnaSplicerBlock
                || b instanceof VialPurifierBlock
                || b instanceof LabCasingBlock
                || b instanceof RestraintArmBlock
                || b instanceof StasisHelmetRigBlock;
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

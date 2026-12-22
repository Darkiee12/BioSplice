package dev.biosplice.block;

import dev.biosplice.util.WorldAudio;
import org.jspecify.annotations.Nullable;
import dev.biosplice.config.BioSpliceParticles;

import dev.biosplice.morph.MorphManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;

public class AirlockDoorBlock extends Block {
    public enum DoorPart implements StringRepresentable {
        SINGLE("single"),
        LEFT("left"),
        RIGHT("right"),
        MIDDLE("middle");

        private final String name;
        DoorPart(String name) { this.name = name; }

        @Override
        public String getSerializedName() { return name; }
    }

    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    public static final BooleanProperty SEALED = BooleanProperty.create("sealed");
    public static final EnumProperty<DoorPart> PART = EnumProperty.create("part", DoorPart.class);

    private static final VoxelShape SHAPE_NS = Block.box(0, 0, 6, 16, 16, 10);
    private static final VoxelShape SHAPE_EW = Block.box(6, 0, 0, 10, 16, 16);

    public AirlockDoorBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.SOUTH)
                .setValue(OPEN, false)
                .setValue(SEALED, false)
                .setValue(PART, DoorPart.SINGLE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, OPEN, SEALED, PART);
    }

    public static DoorPart resolvePart(boolean hasLeft, boolean hasRight) {
        return switch (ChamberRules.resolveDoorPart(hasLeft, hasRight)) {
            case "left" -> DoorPart.LEFT;
            case "right" -> DoorPart.RIGHT;
            case "middle" -> DoorPart.MIDDLE;
            default -> DoorPart.SINGLE;
        };
    }

    private static DoorPart computePart(LevelReader level, BlockPos pos, Direction facing) {
        Direction leftDir = facing.getCounterClockWise();
        Direction rightDir = facing.getClockWise();
        BlockState leftSt = level.getBlockState(pos.relative(leftDir));
        BlockState rightSt = level.getBlockState(pos.relative(rightDir));
        boolean hasLeft = leftSt.getBlock() instanceof AirlockDoorBlock && leftSt.getValue(FACING).getAxis() == facing.getAxis();
        boolean hasRight = rightSt.getBlock() instanceof AirlockDoorBlock && rightSt.getValue(FACING).getAxis() == facing.getAxis();
        return resolvePart(hasLeft, hasRight);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        Direction facing = context.getHorizontalDirection().getOpposite();
        for (Direction d : Direction.values()) {
            BlockState adj = level.getBlockState(pos.relative(d));
            if (adj.getBlock() instanceof AirlockDoorBlock) {
                facing = adj.getValue(FACING);
                break;
            }
        }
        DoorPart part = computePart(level, pos, facing);
        return defaultBlockState()
                .setValue(FACING, facing)
                .setValue(PART, part);
    }

    @Override
    protected BlockState updateShape(
            BlockState state,
            LevelReader level,
            ScheduledTickAccess ticks,
            BlockPos pos,
            Direction direction,
            BlockPos neighborPos,
            BlockState neighborState,
            RandomSource random
    ) {
        DoorPart nextPart = computePart(level, pos, state.getValue(FACING));
        if (nextPart != state.getValue(PART)) {
            return state.setValue(PART, nextPart);
        }
        return state;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Direction dir = state.getValue(FACING);
        return (dir == Direction.NORTH || dir == Direction.SOUTH) ? SHAPE_NS : SHAPE_EW;
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (state.getValue(OPEN) && !state.getValue(SEALED)) {
            return Shapes.empty();
        }
        return getShape(state, level, pos, context);
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            BlockHitResult hitResult
    ) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (player.isShiftKeyDown()) {
            if (MorphManager.isDoorLockedBySequence(pos)) {
                WorldAudio.play(level, pos, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.9f, 0.55f);
                if (player instanceof ServerPlayer sp) {
                    sp.sendOverlayMessage(Component.literal("Airlock sealed by active sequence").withStyle(ChatFormatting.RED));
                }
                return InteractionResult.SUCCESS;
            }
            Direction facing = state.getValue(FACING);
            boolean fromOutside = hitResult.getDirection() == facing;
            if (!fromOutside) {
                WorldAudio.play(level, pos, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.9f, 0.55f);
                if (player instanceof ServerPlayer sp) {
                    sp.sendOverlayMessage(Component.literal("Airlock lock can only be toggled from outside").withStyle(ChatFormatting.GOLD));
                }
                return InteractionResult.SUCCESS;
            }
            boolean nextSealed = !state.getValue(SEALED);
            setDoorState(level, pos, false, nextSealed, false);
            WorldAudio.play(level, pos, nextSealed ? SoundEvents.IRON_DOOR_CLOSE : SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 0.95f, nextSealed ? 0.65f : 1.15f);
            if (player instanceof ServerPlayer sp) {
                sp.sendOverlayMessage(Component.literal(nextSealed ? "Airlock Locked (Outside)" : "Airlock Unlocked")
                        .withStyle(nextSealed ? ChatFormatting.RED : ChatFormatting.GREEN));
            }
            return InteractionResult.SUCCESS;
        }
        if (state.getValue(SEALED)) {
            WorldAudio.play(level, pos, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.9f, 0.55f);
            if (player instanceof ServerPlayer sp) {
                sp.sendOverlayMessage(Component.literal("Airlock locked from outside").withStyle(ChatFormatting.RED));
            }
            return InteractionResult.SUCCESS;
        }
        boolean nextOpen = !state.getValue(OPEN);
        setDoorState(level, pos, nextOpen, false, nextOpen);
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.getValue(SEALED) || !state.getValue(OPEN)) {
            return;
        }
        Set<BlockPos> group = collectDoorGroup(level, pos);
        if (group.isEmpty()) {
            return;
        }
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos p : group) {
            minX = Math.min(minX, p.getX());
            minY = Math.min(minY, p.getY());
            minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX());
            maxY = Math.max(maxY, p.getY());
            maxZ = Math.max(maxZ, p.getZ());
        }
        AABB box = new AABB(minX, minY, minZ, maxX + 1.0, maxY + 1.0, maxZ + 1.0).inflate(2.2, 1.0, 2.2);
        boolean playerNear = !level.getEntitiesOfClass(Player.class, box).isEmpty();
        if (playerNear) {
            level.scheduleTick(pos, this, 20);
        } else {
            setDoorState(level, pos, false, false, false);
        }
    }

    public static void tickProximitySensors(ServerLevel level) {
        if (level.getGameTime() % 8 != 0) {
            return;
        }
        Set<BlockPos> openedThisTick = new HashSet<>();
        for (Player player : level.players()) {
            BlockPos center = player.blockPosition();
            for (int dx = -2; dx <= 2; dx++) {
                for (int dy = -1; dy <= 2; dy++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        BlockPos p = center.offset(dx, dy, dz);
                        if (openedThisTick.contains(p)) continue;
                        BlockState st = level.getBlockState(p);
                        if (st.getBlock() instanceof AirlockDoorBlock door
                                && !st.getValue(SEALED)
                                && !st.getValue(OPEN)) {
                            if (p.distToCenterSqr(player.getX(), player.getY() + 0.5, player.getZ()) <= 6.0) {
                                Set<BlockPos> group = collectDoorGroup(level, p);
                                openedThisTick.addAll(group);
                                setDoorState(level, p, true, false, true);
                                level.scheduleTick(p, door, 30);
                            }
                        }
                    }
                }
            }
        }
    }

    private static Set<BlockPos> collectDoorGroup(Level level, BlockPos startPos) {
        BlockState startState = level.getBlockState(startPos);
        if (!(startState.getBlock() instanceof AirlockDoorBlock)) {
            return Set.of();
        }
        Direction.Axis planeAxis = startState.getValue(FACING).getAxis();
        Direction[] dirs = planeAxis == Direction.Axis.Z
                ? new Direction[]{Direction.EAST, Direction.WEST, Direction.UP, Direction.DOWN}
                : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.UP, Direction.DOWN};

        Set<BlockPos> visited = new HashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        visited.add(startPos);
        queue.add(startPos);
        while (!queue.isEmpty() && visited.size() < 64) {
            BlockPos cur = queue.poll();
            for (Direction d : dirs) {
                BlockPos next = cur.relative(d);
                if (visited.contains(next)) continue;
                BlockState nextState = level.getBlockState(next);
                if (nextState.getBlock() instanceof AirlockDoorBlock
                        && nextState.getValue(FACING).getAxis() == planeAxis) {
                    visited.add(next);
                    queue.add(next);
                }
            }
        }
        return visited;
    }

    public static void setDoorState(Level level, BlockPos anyPos, boolean open, boolean sealed, boolean ventGas) {
        Set<BlockPos> group = collectDoorGroup(level, anyPos);
        if (group.isEmpty()) {
            return;
        }
        int ventCount = 0;
        for (BlockPos p : group) {
            BlockState st = level.getBlockState(p);
            if (!(st.getBlock() instanceof AirlockDoorBlock)) continue;
            DoorPart part = computePart(level, p, st.getValue(FACING));
            level.setBlock(p, st.setValue(OPEN, open).setValue(SEALED, sealed).setValue(PART, part), 3);
            if (ventGas && ventCount < 4 && level instanceof ServerLevel sl) {
                ventCount++;
                double cx = p.getX() + 0.5;
                double cy = p.getY() + 0.5;
                double cz = p.getZ() + 0.5;
                BioSpliceParticles.send(sl, ParticleTypes.CLOUD, cx, cy, cz, 8, 0.35, 0.35, 0.35, 0.05);
            }
        }
        WorldAudio.play(level, anyPos, open ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.9f, open ? 1.15f : 0.75f);
        if (ventGas && level instanceof ServerLevel sl) {
            WorldAudio.play(sl, anyPos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.45f, 1.45f);
        }
    }
}

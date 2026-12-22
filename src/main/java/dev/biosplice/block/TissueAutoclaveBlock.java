package dev.biosplice.block;

import org.jspecify.annotations.Nullable;
import dev.biosplice.identity.RawProteinRegistry;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class TissueAutoclaveBlock extends Block implements EntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 15, 15);

    public TissueAutoclaveBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new TissueAutoclaveBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (!RawProteinRegistry.isRawProtein(stack)) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof TissueAutoclaveBlockEntity autoclave) {
            ItemStack source = player.getAbilities().instabuild ? stack.copyWithCount(1) : stack;
            if (autoclave.insertRawMeat(source)) {
                if (player instanceof ServerPlayer sp) {
                    sp.sendOverlayMessage(Component.literal("Sterilizing raw meat in Tissue Autoclave...").withStyle(ChatFormatting.AQUA));
                }
                return InteractionResult.SUCCESS;
            }
            if (player instanceof ServerPlayer sp) {
                sp.sendOverlayMessage(Component.literal("Tissue Autoclave input is full.").withStyle(ChatFormatting.YELLOW));
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (level.isClientSide() || !(player instanceof ServerPlayer sp)) {
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof TissueAutoclaveBlockEntity autoclave) {
            ItemStack extracted = autoclave.extractOutput();
            if (!extracted.isEmpty()) {
                if (!sp.getInventory().add(extracted)) {
                    Containers.dropItemStack(level, sp.getX(), sp.getY() + 0.5, sp.getZ(), extracted);
                }
                sp.sendOverlayMessage(Component.literal("Collected " + extracted.getCount() + "x Sterile Tissue Culture.").withStyle(ChatFormatting.GREEN));
            } else {
                int inCount = autoclave.getItem(0).getCount();
                int pct = autoclave.progressPercent();
                sp.sendOverlayMessage(Component.literal("Tissue Autoclave: " + inCount + " raw meat queued (" + pct + "%).").withStyle(ChatFormatting.AQUA));
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide() || type != BioSpliceRegistries.TISSUE_AUTOCLAVE_BE) {
            return null;
        }
        return (lvl, pos, st, be) -> ((TissueAutoclaveBlockEntity) be).serverTick();
    }
}

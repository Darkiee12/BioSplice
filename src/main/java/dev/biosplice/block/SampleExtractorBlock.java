package dev.biosplice.block;

import dev.biosplice.util.WorldAudio;
import org.jspecify.annotations.Nullable;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class SampleExtractorBlock extends Block implements EntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 15, 15);

    public SampleExtractorBlock(Properties properties) {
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
        return new SampleExtractorBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (!stack.is(BioSpliceRegistries.EMPTY_VIAL)) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof SampleExtractorBlockEntity extractor) {
            ItemStack source = player.getAbilities().instabuild ? stack.copyWithCount(Math.min(stack.getCount(), SampleExtractorBlockEntity.MAX_VIAL_CAPACITY)) : stack;
            if (extractor.insertEmptyVials(source)) {
                WorldAudio.play(level, pos, SoundEvents.GLASS_PLACE, SoundSource.BLOCKS, 0.45f, 1.25f);
                if (player instanceof ServerPlayer sp) {
                    sp.sendOverlayMessage(Component.literal("Sample Extractor: " + extractor.emptyVialCount() + "/" + SampleExtractorBlockEntity.MAX_VIAL_CAPACITY + " Empty Bio-Vials loaded.").withStyle(ChatFormatting.AQUA));
                }
                return InteractionResult.SUCCESS;
            }
            if (player instanceof ServerPlayer sp) {
                sp.sendOverlayMessage(Component.literal("Sample Extractor vial rack is full (" + SampleExtractorBlockEntity.MAX_VIAL_CAPACITY + ").").withStyle(ChatFormatting.YELLOW));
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
        if (level.getBlockEntity(pos) instanceof SampleExtractorBlockEntity extractor) {
            ItemStack extracted = extractor.extractFilledVials();
            if (!extracted.isEmpty()) {
                if (!sp.getInventory().add(extracted)) {
                    Containers.dropItemStack(level, sp.getX(), sp.getY() + 0.5, sp.getZ(), extracted);
                }
                WorldAudio.play(level, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.5f, 1.2f);
                sp.sendOverlayMessage(Component.literal("Collected " + extracted.getCount() + "x DNA Vials from Sample Extractor.").withStyle(ChatFormatting.GREEN));
            } else {
                sp.sendOverlayMessage(Component.literal("Sample Extractor: " + extractor.emptyVialCount() + "/" + SampleExtractorBlockEntity.MAX_VIAL_CAPACITY + " Empty Vials ready for lysis.").withStyle(ChatFormatting.AQUA));
            }
        }
        return InteractionResult.SUCCESS;
    }
}

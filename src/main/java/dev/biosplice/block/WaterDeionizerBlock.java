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
import net.minecraft.world.item.Items;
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

public class WaterDeionizerBlock extends Block implements EntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 15, 14);

    public WaterDeionizerBlock(Properties properties) {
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
        return new WaterDeionizerBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (!stack.is(Items.WATER_BUCKET)) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof WaterDeionizerBlockEntity deionizer) {
            if (deionizer.addRawWater(1)) {
                if (!player.getAbilities().instabuild) {
                    stack.shrink(1);
                    ItemStack emptyBucket = new ItemStack(Items.BUCKET);
                    if (stack.isEmpty()) {
                        player.setItemInHand(hand, emptyBucket);
                    } else if (!player.getInventory().add(emptyBucket)) {
                        Containers.dropItemStack(level, player.getX(), player.getY() + 0.5, player.getZ(), emptyBucket);
                    }
                }
                WorldAudio.play(level, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.55f, 1.15f);
                if (player instanceof ServerPlayer sp) {
                    sp.sendOverlayMessage(Component.literal("Deionized +1000 mL Lab-Grade Saline (" + (deionizer.salineUnits() * 1000) + "/" + (WaterDeionizerBlockEntity.MAX_SALINE_UNITS * 1000) + " mL).").withStyle(ChatFormatting.AQUA));
                }
                return InteractionResult.SUCCESS;
            }
            if (player instanceof ServerPlayer sp) {
                sp.sendOverlayMessage(Component.literal("Water Deionizer tank is full (" + (WaterDeionizerBlockEntity.MAX_SALINE_UNITS * 1000) + " mL).").withStyle(ChatFormatting.YELLOW));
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
        if (level.getBlockEntity(pos) instanceof WaterDeionizerBlockEntity deionizer) {
            if (deionizer.consumeSaline(1)) {
                ItemStack flask = new ItemStack(BioSpliceRegistries.SALINE_FLASK, 1);
                if (!sp.getInventory().add(flask)) {
                    Containers.dropItemStack(level, sp.getX(), sp.getY() + 0.5, sp.getZ(), flask);
                }
                WorldAudio.play(level, pos, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 0.5f, 1.2f);
                sp.sendOverlayMessage(Component.literal("Collected Lab-Grade Saline Flask (" + (deionizer.salineUnits() * 1000) + " mL remaining).").withStyle(ChatFormatting.GREEN));
            } else {
                sp.sendOverlayMessage(Component.literal("Water Deionizer: 0 mL saline. Pipe from a Bio-Fluid Pump, feed Water Buckets, or place next to water.").withStyle(ChatFormatting.AQUA));
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide() || type != BioSpliceRegistries.WATER_DEIONIZER_BE) {
            return null;
        }
        return (lvl, pos, st, be) -> ((WaterDeionizerBlockEntity) be).serverTick();
    }
}

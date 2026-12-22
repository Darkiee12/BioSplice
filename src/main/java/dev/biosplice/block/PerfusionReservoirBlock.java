package dev.biosplice.block;

import dev.biosplice.util.WorldAudio;
import org.jspecify.annotations.Nullable;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.vat.CloneVatResources;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public class PerfusionReservoirBlock extends Block implements EntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 16, 13);

    public PerfusionReservoirBlock(Properties properties) {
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
        return new PerfusionReservoirBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hitResult) {
        boolean isSalineFlask = stack.is(BioSpliceRegistries.SALINE_FLASK);
        boolean isWaterBucket = CloneVatResources.isWaterBucket(stack);
        boolean isBlood = stack.is(BioSpliceRegistries.BLOOD_SAMPLE);
        if (!isSalineFlask && !isWaterBucket && !isBlood) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof PerfusionReservoirBlockEntity reservoir) {
            boolean added = isBlood ? reservoir.addBlood(1) : reservoir.addSaline(1);
            if (added) {
                if (!player.getAbilities().instabuild) {
                    if (isWaterBucket) {
                        if (stack.getCount() == 1) {
                            player.setItemInHand(hand, new ItemStack(Items.BUCKET));
                        } else {
                            stack.shrink(1);
                            ItemStack empty = new ItemStack(Items.BUCKET);
                            if (!player.getInventory().add(empty)) {
                                Containers.dropItemStack(level, player.getX(), player.getY() + 0.5, player.getZ(), empty);
                            }
                        }
                    } else {
                        stack.shrink(1);
                    }
                }
                WorldAudio.play(level, pos, isWaterBucket ? SoundEvents.BUCKET_EMPTY : SoundEvents.BOTTLE_EMPTY, SoundSource.BLOCKS, 0.55f, 0.95f);
                if (player instanceof ServerPlayer sp) {
                    sendStatus(sp, reservoir);
                }
                return InteractionResult.SUCCESS;
            }
            if (player instanceof ServerPlayer sp) {
                String msg = reservoir.units() >= PerfusionReservoirBlockEntity.MAX_CAPACITY
                        ? "Perfusion Reservoir is full."
                        : "Reservoir already holds " + fluidLabel(reservoir.fluid()) + ".";
                sp.sendOverlayMessage(Component.literal(msg).withStyle(ChatFormatting.YELLOW));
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
        if (level.getBlockEntity(pos) instanceof PerfusionReservoirBlockEntity reservoir) {
            sendStatus(sp, reservoir);
        }
        return InteractionResult.SUCCESS;
    }

    private static void sendStatus(ServerPlayer sp, PerfusionReservoirBlockEntity reservoir) {
        PerfusionReservoirBlockEntity.ReservoirFluid f = reservoir.fluid();
        switch (f) {
            case EMPTY -> sp.sendOverlayMessage(Component.literal("Perfusion Reservoir: Empty (0/" + PerfusionReservoirBlockEntity.MAX_CAPACITY + ") — add Saline Flasks or Blood Samples.")
                    .withStyle(ChatFormatting.GRAY));
            case SALINE -> sp.sendOverlayMessage(Component.literal("Perfusion Reservoir: " + (reservoir.salineUnits() * 1000) + "/" + (PerfusionReservoirBlockEntity.MAX_CAPACITY * 1000) + " mL Saline.")
                    .withStyle(ChatFormatting.AQUA));
            case BLOOD -> sp.sendOverlayMessage(Component.literal("Perfusion Reservoir: " + reservoir.bloodSamples() + "/" + PerfusionReservoirBlockEntity.MAX_CAPACITY + " Blood Samples.")
                    .withStyle(ChatFormatting.RED));
        }
    }

    private static String fluidLabel(PerfusionReservoirBlockEntity.ReservoirFluid fluid) {
        return switch (fluid) {
            case EMPTY -> "Empty";
            case SALINE -> "Saline";
            case BLOOD -> "Blood";
        };
    }
}

package dev.biosplice.block;

import dev.biosplice.util.WorldAudio;
import org.jspecify.annotations.Nullable;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.vat.CloneVatResources;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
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

public class CloneVatControllerBlock extends Block implements EntityBlock {
    public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

    public CloneVatControllerBlock(Properties properties) {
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
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CloneVatControllerBlockEntity(pos, state);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (stack.is(BioSpliceRegistries.BIO_HAMMER)) {
            return InteractionResult.PASS;
        }
        if (stack.is(Items.GOLDEN_DANDELION)) {
            if (level.isClientSide()) {
                return InteractionResult.SUCCESS;
            }
            if (level.getBlockEntity(pos) instanceof CloneVatControllerBlockEntity vat) {
                ItemStack source = player.getAbilities().instabuild ? stack.copyWithCount(1) : stack;
                if (vat.insertGoldenDandelion(source)) {
                    if (player instanceof ServerPlayer serverPlayer) {
                        serverPlayer.sendOverlayMessage(net.minecraft.network.chat.Component.literal("Permanent Baby locked.").withStyle(net.minecraft.ChatFormatting.YELLOW));
                    }
                    return InteractionResult.SUCCESS;
                }
            }
        }
        if (CloneVatResources.isRawMeatItem(stack)) {
            if (!level.isClientSide() && player instanceof ServerPlayer serverPlayer) {
                serverPlayer.sendOverlayMessage(net.minecraft.network.chat.Component.literal("Raw meat rejected — sterilize in Tissue Autoclave first.").withStyle(net.minecraft.ChatFormatting.RED));
                WorldAudio.play(level, pos, net.minecraft.sounds.SoundEvents.VILLAGER_NO, net.minecraft.sounds.SoundSource.BLOCKS, 0.7f, 0.9f);
            }
            return InteractionResult.SUCCESS;
        }
        if (CloneVatResources.isAnyVatIngredient(stack)) {
            if (level.isClientSide()) {
                return InteractionResult.SUCCESS;
            }
            if (level.getBlockEntity(pos) instanceof CloneVatControllerBlockEntity vat) {
                boolean wasWater = CloneVatResources.isWaterBucket(stack);
                ItemStack source = player.getAbilities().instabuild ? stack.copyWithCount(1) : stack;
                if (vat.feedIngredient(source)) {
                    if (wasWater && !player.getAbilities().instabuild) {
                        ItemStack emptyBucket = new ItemStack(Items.BUCKET);
                        if (stack.isEmpty()) {
                            player.setItemInHand(hand, emptyBucket);
                        } else if (!player.getInventory().add(emptyBucket)) {
                            net.minecraft.world.Containers.dropItemStack(level, player.getX(), player.getY() + 0.5, player.getZ(), emptyBucket);
                        }
                    }
                    return InteractionResult.SUCCESS;
                }
            }
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (level.isClientSide() || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof CloneVatControllerBlockEntity vat) {
            vat.refreshStructure();
            serverPlayer.openMenu(vat);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide() || type != BioSpliceRegistries.CLONE_VAT_CONTROLLER_BE) {
            return null;
        }
        return (lvl, pos, st, be) -> ((CloneVatControllerBlockEntity) be).serverTick();
    }
}

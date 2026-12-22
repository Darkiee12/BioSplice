package dev.biosplice.block;

import org.jspecify.annotations.Nullable;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class BioIntakePortBlock extends Block implements EntityBlock {
    public BioIntakePortBlock(Properties properties) {
        super(properties);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BioIntakePortBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide() || type != BioSpliceRegistries.BIO_INTAKE_PORT_BE) {
            return null;
        }
        return (lvl, pos, st, be) -> ((BioIntakePortBlockEntity) be).serverTick();
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (!BioIntakePortBlockEntity.isGrindable(stack)) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof BioIntakePortBlockEntity be) {
            boolean accepted = be.acceptItem(stack, player.isShiftKeyDown());
            if (accepted) {
                ItemStack cur = be.getDisplayBuffer();
                player.sendOverlayMessage(Component.literal(
                        "Bio-Grinder Press: " + cur.getCount() + "x " + cur.getHoverName().getString()
                ).withStyle(ChatFormatting.AQUA));
            }
            return accepted ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof BioIntakePortBlockEntity be) {
            if (player.isShiftKeyDown()) {
                ItemStack extracted = be.extractBuffer();
                if (!extracted.isEmpty()) {
                    if (!player.getInventory().add(extracted) && level instanceof net.minecraft.server.level.ServerLevel sl) {
                        player.spawnAtLocation(sl, extracted);
                    }
                    player.sendOverlayMessage(Component.literal(
                            "Retrieved " + extracted.getCount() + "x " + extracted.getHoverName().getString()
                    ).withStyle(ChatFormatting.YELLOW));
                    return InteractionResult.SUCCESS;
                }
            }
            ItemStack cur = be.getDisplayBuffer();
            if (cur.isEmpty()) {
                player.sendOverlayMessage(Component.literal(
                        "Bio-Grinder Press: Empty (right-click or toss bio-samples on top)"
                ).withStyle(ChatFormatting.GRAY));
            } else {
                player.sendOverlayMessage(Component.literal(
                        "Bio-Grinder Press: " + cur.getCount() + "x " + cur.getHoverName().getString() + " (Shift+Right-Click to retrieve)"
                ).withStyle(ChatFormatting.AQUA));
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }
}

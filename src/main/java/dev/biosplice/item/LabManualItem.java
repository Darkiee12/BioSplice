package dev.biosplice.item;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Predicate;

public class LabManualItem extends Item {
    public static Runnable clientOpener = () -> {};
    public static BiPredicate<Player, BlockPos> clientBlockUseHandler = (player, pos) -> false;
    public static Predicate<Player> clientShiftAirUseHandler = player -> false;

    public LabManualItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player instanceof Player) {
            if (level.isClientSide()) {
                BlockPos targetPos = level.getBlockState(context.getClickedPos()).canBeReplaced()
                        ? context.getClickedPos()
                        : context.getClickedPos().relative(context.getClickedFace());
                if (clientBlockUseHandler.test(player, targetPos)) {
                    return InteractionResult.SUCCESS;
                }
                clientOpener.run();
            }
            return InteractionResult.SUCCESS;
        }
        return super.useOn(context);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide()) {
            if (player.isShiftKeyDown() && clientShiftAirUseHandler.test(player)) {
                return InteractionResult.SUCCESS;
            }
            clientOpener.run();
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            TooltipDisplay tooltipDisplay,
            Consumer<Component> tooltipAdder,
            TooltipFlag flag
    ) {
        tooltipAdder.accept(Component.literal("Right-click in air to open Lab Blueprints (Creative Instant Build)")
                .withStyle(ChatFormatting.AQUA));
        tooltipAdder.accept(Component.literal("With a blueprint selected: R-Click block to place/move, L-Click to rotate, Shift+R-Click for size, Alt+Scroll to nudge")
                .withStyle(ChatFormatting.GRAY));
    }
}

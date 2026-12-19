package dev.biosplice.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

public class LabManualItem extends Item {
    public static Runnable clientOpener;

    public LabManualItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide() && clientOpener != null) {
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
        tooltipAdder.accept(Component.literal("Right-click to view layer-by-layer lab blueprints")
                .withStyle(ChatFormatting.AQUA));
        tooltipAdder.accept(Component.literal("Covers DNA Extractor, Transformation Pod, Water Loop & Mob Samples")
                .withStyle(ChatFormatting.GRAY));
    }
}

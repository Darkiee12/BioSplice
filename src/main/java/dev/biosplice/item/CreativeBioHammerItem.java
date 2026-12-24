package dev.biosplice.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;
import java.util.function.Predicate;

public final class CreativeBioHammerItem extends BioHammerItem {
    public static Predicate<Player> clientHologramUseHandler = player -> false;
    public static Predicate<Player> clientShiftAirUseHandler = player -> false;

    public CreativeBioHammerItem(Properties properties) {
        super(properties);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (level.isClientSide() && player instanceof Player) {
            if (player.isShiftKeyDown() && clientShiftAirUseHandler.test(player)) {
                return InteractionResult.SUCCESS;
            }
            if (clientHologramUseHandler.test(player)) {
                return InteractionResult.SUCCESS;
            }
        }
        return super.useOn(context);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (level.isClientSide()) {
            if (player.isShiftKeyDown() && clientShiftAirUseHandler.test(player)) {
                return InteractionResult.SUCCESS;
            }
            if (clientHologramUseHandler.test(player)) {
                return InteractionResult.SUCCESS;
            }
        }
        return InteractionResult.PASS;
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            TooltipDisplay tooltipDisplay,
            Consumer<Component> tooltipAdder,
            TooltipFlag flag
    ) {
        tooltipAdder.accept(Component.literal("R-Click with a placed hologram to instant-build it (Creative Mode)")
                .withStyle(ChatFormatting.AQUA));
        tooltipAdder.accept(Component.literal("Shift+R-Click: Cycle hologram dimension | L-Click: Rotate")
                .withStyle(ChatFormatting.GRAY));
        tooltipAdder.accept(Component.literal("No hologram active: locks/unlocks chambers & toggles conduits")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}

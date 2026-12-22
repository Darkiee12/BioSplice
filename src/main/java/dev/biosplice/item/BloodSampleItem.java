package dev.biosplice.item;

import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

public class BloodSampleItem extends Item {
    public BloodSampleItem(Properties properties) {
        super(properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        DnaVialComponent comp = stack.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
        if (comp instanceof DnaVialComponent && !comp.ownerName().isEmpty()) {
            return Component.literal(comp.ownerName() + " Blood Sample");
        }
        return super.getName(stack);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            TooltipDisplay tooltipDisplay,
            Consumer<Component> tooltipAdder,
            TooltipFlag flag
    ) {
        tooltipAdder.accept(Component.literal("Insert into DNA Extractor to refine Player DNA purity")
                .withStyle(ChatFormatting.GRAY));
    }
}

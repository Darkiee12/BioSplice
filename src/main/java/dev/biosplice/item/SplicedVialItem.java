package dev.biosplice.item;

import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.PurityMath;
import dev.biosplice.dna.SplicedVialComponent;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.function.Consumer;

public class SplicedVialItem extends Item implements DecayableVial {
    public SplicedVialItem(Properties properties) {
        super(properties);
    }

    @Override
    public int basePurity(ItemStack stack) {
        SplicedVialComponent comp = stack.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT);
        return !(comp instanceof SplicedVialComponent) ? 0 : comp.basePurity();
    }

    @Override
    public int effectivePurity(ItemStack stack, long gameTime) {
        SplicedVialComponent comp = stack.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT);
        if (!(comp instanceof SplicedVialComponent)) {
            return 0;
        }
        return gameTime > 0L ? comp.combinedPurity(gameTime) : comp.basePurity();
    }

    @Override
    public boolean isPreserved(ItemStack stack) {
        SplicedVialComponent comp = stack.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT);
        if (!(comp instanceof SplicedVialComponent)) {
            return true;
        }
        return comp.splicedAtTick() <= 0L
                && (!comp.source().isHuman() || comp.source().extractedAtTick() <= 0L)
                && (!comp.target().isHuman() || comp.target().extractedAtTick() <= 0L);
    }

    @Override
    public boolean refreshCryo(ItemStack stack, long currentGameTime) {
        SplicedVialComponent comp = stack.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT);
        if (!(comp instanceof SplicedVialComponent)) {
            return false;
        }
        stack.set(BioSpliceRegistries.SPLICED_VIAL_COMPONENT, comp.refreshed(currentGameTime));
        return true;
    }

    public static ItemStack create(DnaVialComponent source, DnaVialComponent target) {
        return create(source, target, 0L);
    }

    public static ItemStack create(DnaVialComponent source, DnaVialComponent target, long splicedAtTick) {
        ItemStack stack = new ItemStack(BioSpliceRegistries.SPLICED_DNA_VIAL);
        stack.set(BioSpliceRegistries.SPLICED_VIAL_COMPONENT, new SplicedVialComponent(source, target, splicedAtTick));
        return stack;
    }

    @Override
    public Component getName(ItemStack stack) {
        SplicedVialComponent comp = stack.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT);
        if (!(comp instanceof SplicedVialComponent)) {
            return super.getName(stack);
        }
        return Component.literal("Spliced Vial: " + comp.source().displayLabel() + " -> " + comp.target().displayLabel());
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            TooltipDisplay tooltipDisplay,
            Consumer<Component> tooltipAdder,
            TooltipFlag flag
    ) {
        SplicedVialComponent comp = stack.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT);
        if (!(comp instanceof SplicedVialComponent)) {
            tooltipAdder.accept(Component.literal("Empty Spliced Vial").withStyle(ChatFormatting.GRAY));
            return;
        }
        long gameTime = DnaVialItem.clientGameTimeSupplier.getAsLong();
        int basePurity = comp.basePurity();
        int effective = gameTime > 0L ? comp.combinedPurity(gameTime) : basePurity;
        int decay = Math.max(0, basePurity - effective);
        ChatFormatting col = switch (PurityMath.riskTier(effective)) {
            case PURE -> ChatFormatting.AQUA;
            case LOW -> ChatFormatting.GREEN;
            case CAUTION, RISKY -> ChatFormatting.YELLOW;
            case CRITICAL -> ChatFormatting.RED;
        };
        ChatFormatting decayColor = decay == 0 ? ChatFormatting.GREEN : (decay <= 5 ? ChatFormatting.YELLOW : ChatFormatting.RED);
        tooltipAdder.accept(Component.literal("Origin: " + comp.source().displayLabel() + " (" + comp.source().purity() + "%)").withStyle(ChatFormatting.YELLOW));
        tooltipAdder.accept(Component.literal("Target: " + comp.target().displayLabel() + " (" + comp.target().purity() + "%)").withStyle(ChatFormatting.GREEN));
        if (comp.target().isCustomAvatar()) {
            float scale = comp.target().avatarTarget().map(t -> t.requestedScale().value()).orElse(1.0f);
            if (Math.abs(scale - 1.0f) > 0.005f) {
                tooltipAdder.accept(Component.literal(String.format(java.util.Locale.ROOT, "Scale: %.2fx", scale)).withStyle(ChatFormatting.GRAY));
            }
        }
        tooltipAdder.accept(Component.literal("Splice Purity: " + effective + "%").withStyle(col));
        boolean preserved = comp.splicedAtTick() <= 0L
                && (!comp.source().isHuman() || comp.source().extractedAtTick() <= 0L)
                && (!comp.target().isHuman() || comp.target().extractedAtTick() <= 0L);
        String decayLabel = preserved ? "Decay: 0% (Preserved)" : "Decay: " + decay + "%";
        tooltipAdder.accept(Component.literal(decayLabel).withStyle(decayColor));
    }
}

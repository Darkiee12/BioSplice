package dev.biosplice.item;

import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.MobDnaProfile;
import dev.biosplice.dna.PurityMath;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

public class DnaVialItem extends Item implements DecayableVial {
    public static LongSupplier clientGameTimeSupplier = () -> 0L;

    public DnaVialItem(Properties properties) {
        super(properties);
    }

    @Override
    public int basePurity(ItemStack stack) {
        DnaVialComponent comp = stack.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
        return !(comp instanceof DnaVialComponent) ? 0 : comp.purity();
    }

    @Override
    public int effectivePurity(ItemStack stack, long gameTime) {
        DnaVialComponent comp = stack.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
        if (!(comp instanceof DnaVialComponent)) {
            return 0;
        }
        return gameTime > 0L ? comp.effectivePurity(gameTime) : comp.purity();
    }

    @Override
    public boolean isPreserved(ItemStack stack) {
        DnaVialComponent comp = stack.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
        return !(comp instanceof DnaVialComponent) || !comp.isHuman() || comp.extractedAtTick() <= 0L;
    }

    @Override
    public boolean refreshCryo(ItemStack stack, long currentGameTime) {
        DnaVialComponent comp = stack.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
        if (!(comp instanceof DnaVialComponent)) {
            return false;
        }
        stack.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, comp.refreshed(currentGameTime));
        return true;
    }

    public static ItemStack createVial(MobDnaProfile profile, double units, String variant) {
        ItemStack stack = new ItemStack(BioSpliceRegistries.DNA_VIAL);
        stack.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, DnaVialComponent.fromProfile(profile, units, variant));
        return stack;
    }

    public static ItemStack createPlayerVial(String ownerUuid, String ownerName, double units, long gameTime) {
        ItemStack stack = new ItemStack(BioSpliceRegistries.DNA_VIAL);
        stack.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, DnaVialComponent.playerBlood(ownerUuid, ownerName, units, gameTime));
        return stack;
    }

    public static String formatStage(DnaLifeStage stage) {
        return switch (stage) {
            case BABY -> "Baby";
            case BABY_LOCKED -> "Baby (Permanent)";
            case HUMAN -> "Player";
            case ADULT -> "Adult";
        };
    }

    @Override
    public Component getName(ItemStack stack) {
        DnaVialComponent comp = stack.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
        if (!(comp instanceof DnaVialComponent)) {
            return super.getName(stack);
        }
        String stageSuffix = switch (comp.stage()) {
            case BABY -> " (Baby)";
            case BABY_LOCKED -> " (Baby - Permanent)";
            case HUMAN, ADULT -> "";
        };
        if (comp.isHuman()) {
            return Component.literal(comp.displayLabel() + " DNA Vial" + stageSuffix);
        }
        return Component.literal(comp.displayLabel() + " DNA Vial" + stageSuffix);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            TooltipDisplay tooltipDisplay,
            Consumer<Component> tooltipAdder,
            TooltipFlag flag
    ) {
        DnaVialComponent comp = stack.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
        if (!(comp instanceof DnaVialComponent)) {
            tooltipAdder.accept(Component.literal("Unsequenced Vial").withStyle(ChatFormatting.GRAY));
            return;
        }
        ChatFormatting tierColor = switch (PurityMath.riskTier(comp.purity())) {
            case PURE -> ChatFormatting.AQUA;
            case LOW -> ChatFormatting.GREEN;
            case CAUTION, RISKY -> ChatFormatting.YELLOW;
            case CRITICAL -> ChatFormatting.RED;
        };
        if (comp.isCustomAvatar()) {
            tooltipAdder.accept(Component.literal("Avatar: " + comp.displayLabel()).withStyle(ChatFormatting.AQUA));
            float scale = comp.avatarTarget().map(t -> t.requestedScale().value()).orElse(1.0f);
            if (Math.abs(scale - 1.0f) > 0.005f) {
                tooltipAdder.accept(Component.literal(String.format(Locale.ROOT, "Scale: %.2fx", scale)).withStyle(ChatFormatting.GRAY));
            }
            if (comp.isBaby()) {
                tooltipAdder.accept(Component.literal("Stage: " + formatStage(comp.stage())).withStyle(ChatFormatting.GOLD));
            }
            tooltipAdder.accept(Component.literal(String.format(Locale.ROOT, "Purity: %d%%", comp.purity())).withStyle(tierColor));
            return;
        }
        if (comp.isHuman()) {
            long gameTime = clientGameTimeSupplier.getAsLong();
            int effective = gameTime > 0L ? comp.effectivePurity(gameTime) : comp.purity();
            int decay = Math.max(0, comp.purity() - effective);
            ChatFormatting decayColor = decay == 0 ? ChatFormatting.GREEN : (decay <= 5 ? ChatFormatting.YELLOW : ChatFormatting.RED);
            tooltipAdder.accept(Component.literal("Subject: " + comp.displayLabel()).withStyle(ChatFormatting.AQUA));
            tooltipAdder.accept(Component.literal("Stage: " + formatStage(comp.stage())).withStyle(ChatFormatting.GOLD));
            tooltipAdder.accept(Component.literal("Purity: " + effective + "%").withStyle(tierColor));
            String decayLabel = comp.extractedAtTick() <= 0L ? "Decay: 0% (Preserved)" : "Decay: " + decay + "%";
            tooltipAdder.accept(Component.literal(decayLabel).withStyle(decayColor));
            return;
        }
        tooltipAdder.accept(Component.literal("Species: " + comp.displayLabel()).withStyle(ChatFormatting.WHITE));
        tooltipAdder.accept(Component.literal("Stage: " + formatStage(comp.stage())).withStyle(ChatFormatting.GOLD));
        tooltipAdder.accept(Component.literal(String.format(Locale.ROOT, "Purity: %d%%", comp.purity())).withStyle(tierColor));
        if (!comp.variant().isEmpty()) {
            tooltipAdder.accept(Component.literal("Variant: " + comp.variant()).withStyle(ChatFormatting.LIGHT_PURPLE));
        }
    }
}

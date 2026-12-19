package dev.biosplice.client.compat;

import dev.biosplice.block.DnaAnalyzerBlock;
import dev.biosplice.block.TransformationPodBlock;
import dev.biosplice.compat.BioSpliceJadePlugin;
import dev.biosplice.dna.PurityMath;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

import java.util.Locale;

@WailaPlugin
public class BioSpliceJadeClientPlugin implements IWailaPlugin {
    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(AnalyzerTooltipProvider.INSTANCE, DnaAnalyzerBlock.class);
        registration.registerBlockComponent(PodTooltipProvider.INSTANCE, TransformationPodBlock.class);
    }

    private enum AnalyzerTooltipProvider implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            CompoundTag data = accessor.getServerData();
            if (!data.getBooleanOr("has_vial", false)) {
                tooltip.add(Component.literal("Status: Empty (Insert Bio-Vial)").withStyle(ChatFormatting.GRAY));
                return;
            }
            String mob = data.getStringOr("mob", "None");
            int purity = data.getIntOr("purity", 0);
            int progress = data.getIntOr("progress", 0);
            tooltip.add(Component.literal("Target DNA: " + mob).withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.literal(String.format(
                    Locale.ROOT,
                    "Purity: %d%% | Fatal Risk: %.1f%%",
                    purity,
                    PurityMath.failChance(purity) * 100.0
            )).withStyle(purity >= 90 ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
            if (progress > 0) {
                tooltip.add(Component.literal("Sequencing: " + progress + "%").withStyle(ChatFormatting.GOLD));
            }
        }

        @Override
        public Identifier getUid() {
            return BioSpliceJadePlugin.ANALYZER_UID;
        }
    }

    private enum PodTooltipProvider implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            CompoundTag data = accessor.getServerData();
            String src = data.getStringOr("source", "EMPTY");
            String tgt = data.getStringOr("mob", "EMPTY");
            String status = data.getStringOr("status", "STANDBY");
            int purity = data.getIntOr("purity", 0);
            tooltip.add(Component.literal(src + " -> " + tgt).withStyle(ChatFormatting.AQUA));
            tooltip.add(Component.literal("Status: " + status + (purity > 0 ? " (" + purity + "%)" : ""))
                    .withStyle(ChatFormatting.YELLOW));
        }

        @Override
        public Identifier getUid() {
            return BioSpliceJadePlugin.POD_UID;
        }
    }
}

package dev.biosplice.client.compat;

import dev.biosplice.block.BioFluidPumpBlock;
import dev.biosplice.block.BioPipeBlock;
import dev.biosplice.block.BloodExtractorBlock;
import dev.biosplice.block.CryoFreezerBlock;
import dev.biosplice.block.DnaAnalyzerBlock;
import dev.biosplice.block.PerfusionReservoirBlock;
import dev.biosplice.block.PerfusionReservoirBlockEntity;
import dev.biosplice.block.PerfusionTubingBlock;
import dev.biosplice.block.SampleExtractorBlock;
import dev.biosplice.block.TissueAutoclaveBlock;
import dev.biosplice.block.TransformationPodBlock;
import dev.biosplice.block.WaterDeionizerBlock;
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
        registration.registerBlockComponent(FluidPumpTooltipProvider.INSTANCE, BioFluidPumpBlock.class);
        registration.registerBlockComponent(WaterDeionizerTooltipProvider.INSTANCE, WaterDeionizerBlock.class);
        registration.registerBlockComponent(PerfusionReservoirTooltipProvider.INSTANCE, PerfusionReservoirBlock.class);
        registration.registerBlockComponent(TissueAutoclaveTooltipProvider.INSTANCE, TissueAutoclaveBlock.class);
        registration.registerBlockComponent(SampleExtractorTooltipProvider.INSTANCE, SampleExtractorBlock.class);
        registration.registerBlockComponent(PipeFlowTooltipProvider.INSTANCE, PerfusionTubingBlock.class);
        registration.registerBlockComponent(PipeFlowTooltipProvider.INSTANCE, BioPipeBlock.class);
        registration.registerBlockComponent(BloodExtractorTooltipProvider.INSTANCE, BloodExtractorBlock.class);
        registration.registerBlockComponent(CryoFreezerTooltipProvider.INSTANCE, CryoFreezerBlock.class);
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

    private enum FluidPumpTooltipProvider implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            CompoundTag data = accessor.getServerData();
            int buckets = data.getIntOr("water_buckets", 0);
            int max = data.getIntOr("max_buckets", 4);
            tooltip.add(Component.literal("Water: " + (buckets * 1000) + " / " + (max * 1000) + " mL")
                    .withStyle(buckets > 0 ? ChatFormatting.AQUA : ChatFormatting.GRAY));
        }

        @Override
        public Identifier getUid() {
            return BioSpliceJadePlugin.FLUID_PUMP_UID;
        }
    }

    private enum WaterDeionizerTooltipProvider implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            CompoundTag data = accessor.getServerData();
            int units = data.getIntOr("saline_units", 0);
            int max = data.getIntOr("max_saline", 8);
            tooltip.add(Component.literal("Saline: " + (units * 1000) + " / " + (max * 1000) + " mL")
                    .withStyle(units > 0 ? ChatFormatting.AQUA : ChatFormatting.GRAY));
        }

        @Override
        public Identifier getUid() {
            return BioSpliceJadePlugin.WATER_DEIONIZER_UID;
        }
    }

    private enum PerfusionReservoirTooltipProvider implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            CompoundTag data = accessor.getServerData();
            String rawFluid = data.getStringOr("fluid", "EMPTY");
            int units = data.getIntOr("units", 0);
            int max = data.getIntOr("max_units", PerfusionReservoirBlockEntity.MAX_CAPACITY);
            PerfusionReservoirBlockEntity.ReservoirFluid fluid = PerfusionReservoirBlockEntity.ReservoirFluid.EMPTY;
            for (PerfusionReservoirBlockEntity.ReservoirFluid f : PerfusionReservoirBlockEntity.ReservoirFluid.values()) {
                if (f.name().equals(rawFluid)) {
                    fluid = f;
                    break;
                }
            }
            switch (fluid) {
                case SALINE -> tooltip.add(Component.literal("Saline: " + (units * 1000) + " / " + (max * 1000) + " mL")
                        .withStyle(ChatFormatting.AQUA));
                case BLOOD -> tooltip.add(Component.literal("Blood: " + units + " / " + max + " Samples")
                        .withStyle(ChatFormatting.RED));
                case EMPTY -> tooltip.add(Component.literal("Tank: Empty (0 / " + max + ")")
                        .withStyle(ChatFormatting.GRAY));
            }
        }

        @Override
        public Identifier getUid() {
            return BioSpliceJadePlugin.PERFUSION_RESERVOIR_UID;
        }
    }

    private enum TissueAutoclaveTooltipProvider implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            CompoundTag data = accessor.getServerData();
            int raw = data.getIntOr("raw_count", 0);
            int tissue = data.getIntOr("tissue_count", 0);
            int progress = data.getIntOr("progress", 0);
            tooltip.add(Component.literal("Raw Meat: " + raw + " | Sterile Tissue: " + tissue)
                    .withStyle(tissue > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY));
            if (progress > 0) {
                tooltip.add(Component.literal("Sterilizing: " + progress + "%").withStyle(ChatFormatting.GOLD));
            }
        }

        @Override
        public Identifier getUid() {
            return BioSpliceJadePlugin.TISSUE_AUTOCLAVE_UID;
        }
    }

    private enum SampleExtractorTooltipProvider implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            CompoundTag data = accessor.getServerData();
            int empty = data.getIntOr("empty_vials", 0);
            int filled = data.getIntOr("filled_vials", 0);
            int max = data.getIntOr("max_vials", 16);
            tooltip.add(Component.literal("Empty Vials: " + empty + " / " + max + " | Filled DNA: " + filled)
                    .withStyle(filled > 0 ? ChatFormatting.GREEN : ChatFormatting.AQUA));
        }

        @Override
        public Identifier getUid() {
            return BioSpliceJadePlugin.SAMPLE_EXTRACTOR_UID;
        }
    }

    private enum PipeFlowTooltipProvider implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            CompoundTag data = accessor.getServerData();
            String rawFluid = data.getStringOr("fluid", "EMPTY");
            String dir = data.getStringOr("direction", "");
            String source = data.getStringOr("source", "");
            String sink = data.getStringOr("sink", "");

            PerfusionTubingBlock.FluidType fluid = PerfusionTubingBlock.FluidType.EMPTY;
            for (PerfusionTubingBlock.FluidType f : PerfusionTubingBlock.FluidType.values()) {
                if (f.name().equals(rawFluid)) {
                    fluid = f;
                    break;
                }
            }

            switch (fluid) {
                case SALINE -> tooltip.add(Component.literal("Fluid: Saline / Water").withStyle(ChatFormatting.AQUA));
                case BLOOD -> tooltip.add(Component.literal("Fluid: Blood").withStyle(ChatFormatting.RED));
                case LYSATE -> tooltip.add(Component.literal("Fluid: Cell Lysate").withStyle(ChatFormatting.LIGHT_PURPLE));
                case EMPTY -> tooltip.add(Component.literal("Fluid: Empty (No Active Source)").withStyle(ChatFormatting.GRAY));
            }

            if (!dir.isEmpty()) {
                String dirLabel = dir.substring(0, 1).toUpperCase(Locale.ROOT) + dir.substring(1);
                tooltip.add(Component.literal("Flow: -> " + dirLabel).withStyle(ChatFormatting.GREEN));
            }
            if (!source.isEmpty() && !sink.isEmpty()) {
                tooltip.add(Component.literal(source + " -> " + sink).withStyle(ChatFormatting.YELLOW));
            } else if (!source.isEmpty()) {
                tooltip.add(Component.literal("From: " + source).withStyle(ChatFormatting.GRAY));
            } else if (!sink.isEmpty()) {
                tooltip.add(Component.literal("Connected: " + sink).withStyle(ChatFormatting.GRAY));
            }
        }

        @Override
        public Identifier getUid() {
            return BioSpliceJadePlugin.PIPE_FLOW_UID;
        }
    }

    private enum BloodExtractorTooltipProvider implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            CompoundTag data = accessor.getServerData();
            boolean hasVial = data.getBooleanOr("has_vial", false);
            int purity = data.getIntOr("purity", 0);
            String targetKind = data.getStringOr("target_kind", "");
            if (hasVial) {
                if (purity > 0) {
                    tooltip.add(Component.literal("Vial: Human DNA (" + purity + "% Purity)")
                            .withStyle(purity >= 90 ? ChatFormatting.GREEN : ChatFormatting.RED));
                } else {
                    tooltip.add(Component.literal("Vial: Empty (Shift+RMB to draw)").withStyle(ChatFormatting.AQUA));
                }
                if (!targetKind.isEmpty()) {
                    tooltip.add(Component.literal("Remove vial to pump into " + targetKind).withStyle(ChatFormatting.GRAY));
                }
            } else if (!targetKind.isEmpty()) {
                int blood = data.getIntOr("target_blood", 0);
                int max = data.getIntOr("target_max", 4);
                tooltip.add(Component.literal("Piped " + targetKind + ": " + blood + " / " + max + " Blood")
                        .withStyle(ChatFormatting.RED));
                tooltip.add(Component.literal("Shift+RMB to pump Blood directly").withStyle(ChatFormatting.GRAY));
            } else {
                tooltip.add(Component.literal("Empty: Insert Bio-Vial or pipe to Replicator/Reservoir").withStyle(ChatFormatting.GRAY));
            }
        }

        @Override
        public Identifier getUid() {
            return BioSpliceJadePlugin.BLOOD_EXTRACTOR_UID;
        }
    }

    private enum CryoFreezerTooltipProvider implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            CompoundTag data = accessor.getServerData();
            int count = Math.min(9, data.getIntOr("spliced_count", 0));
            for (int i = 0; i < count; i++) {
                String line = data.getStringOr("spliced_" + i, "");
                if (!line.isEmpty()) {
                    tooltip.add(Component.literal("Splice: " + line).withStyle(ChatFormatting.AQUA));
                }
            }
        }

        @Override
        public Identifier getUid() {
            return BioSpliceJadePlugin.CRYO_FREEZER_UID;
        }
    }
}

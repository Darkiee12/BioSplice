package dev.biosplice.compat;

import dev.biosplice.block.BioFluidPumpBlockEntity;
import dev.biosplice.block.BioPipeBlock;
import dev.biosplice.block.BloodExtractorBlockEntity;
import dev.biosplice.block.CryoFreezerBlockEntity;
import dev.biosplice.block.DnaAnalyzerBlockEntity;
import dev.biosplice.block.PerfusionReservoirBlockEntity;
import dev.biosplice.block.PerfusionTubingBlock;
import dev.biosplice.block.PipeFlowAnalyzer;
import dev.biosplice.block.SampleExtractorBlockEntity;
import dev.biosplice.block.TissueAutoclaveBlockEntity;
import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.block.WaterDeionizerBlockEntity;
import dev.biosplice.dna.SplicedVialComponent;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.vat.CloneVatResources;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import java.util.LinkedHashMap;
import java.util.Map;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

@WailaPlugin
public class BioSpliceJadePlugin implements IWailaPlugin {
    public static final Identifier ANALYZER_UID = BioSpliceRegistries.id("jade_analyzer");
    public static final Identifier POD_UID = BioSpliceRegistries.id("jade_pod");
    public static final Identifier FLUID_PUMP_UID = BioSpliceRegistries.id("jade_fluid_pump");
    public static final Identifier WATER_DEIONIZER_UID = BioSpliceRegistries.id("jade_water_deionizer");
    public static final Identifier PERFUSION_RESERVOIR_UID = BioSpliceRegistries.id("jade_perfusion_reservoir");
    public static final Identifier TISSUE_AUTOCLAVE_UID = BioSpliceRegistries.id("jade_tissue_autoclave");
    public static final Identifier SAMPLE_EXTRACTOR_UID = BioSpliceRegistries.id("jade_sample_extractor");
    public static final Identifier PIPE_FLOW_UID = BioSpliceRegistries.id("jade_pipe_flow");
    public static final Identifier BLOOD_EXTRACTOR_UID = BioSpliceRegistries.id("jade_blood_extractor");
    public static final Identifier CRYO_FREEZER_UID = BioSpliceRegistries.id("jade_cryo_freezer");

    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(AnalyzerDataProvider.INSTANCE, DnaAnalyzerBlockEntity.class);
        registration.registerBlockDataProvider(PodDataProvider.INSTANCE, TransformationPodBlockEntity.class);
        registration.registerBlockDataProvider(FluidPumpDataProvider.INSTANCE, BioFluidPumpBlockEntity.class);
        registration.registerBlockDataProvider(WaterDeionizerDataProvider.INSTANCE, WaterDeionizerBlockEntity.class);
        registration.registerBlockDataProvider(PerfusionReservoirDataProvider.INSTANCE, PerfusionReservoirBlockEntity.class);
        registration.registerBlockDataProvider(TissueAutoclaveDataProvider.INSTANCE, TissueAutoclaveBlockEntity.class);
        registration.registerBlockDataProvider(SampleExtractorDataProvider.INSTANCE, SampleExtractorBlockEntity.class);
        registration.registerBlockDataProvider(PipeFlowDataProvider.INSTANCE, PerfusionTubingBlock.class);
        registration.registerBlockDataProvider(PipeFlowDataProvider.INSTANCE, BioPipeBlock.class);
        registration.registerBlockDataProvider(BloodExtractorDataProvider.INSTANCE, BloodExtractorBlockEntity.class);
        registration.registerBlockDataProvider(CryoFreezerDataProvider.INSTANCE, CryoFreezerBlockEntity.class);
    }

    private enum AnalyzerDataProvider implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            if (accessor.getBlockEntity() instanceof DnaAnalyzerBlockEntity analyzer) {
                data.putBoolean("has_vial", analyzer.hasVial());
                data.putString("mob", analyzer.targetMobName());
                data.putInt("purity", analyzer.currentPurity());
                data.putInt("progress", analyzer.progressPercent());
            }
        }

        @Override
        public Identifier getUid() {
            return ANALYZER_UID;
        }
    }

    private enum PodDataProvider implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            if (accessor.getBlockEntity() instanceof TransformationPodBlockEntity pod) {
                data.putBoolean("has_vial", pod.hasVial());
                data.putString("source", pod.sourceLabel());
                data.putString("mob", pod.targetLabel());
                data.putString("status", pod.statusText());
                data.putInt("purity", pod.loadedPurity());
            }
        }

        @Override
        public Identifier getUid() {
            return POD_UID;
        }
    }

    private enum FluidPumpDataProvider implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            if (accessor.getBlockEntity() instanceof BioFluidPumpBlockEntity pump) {
                data.putInt("water_buckets", pump.waterBuckets());
                data.putInt("max_buckets", BioFluidPumpBlockEntity.MAX_BUCKETS);
            }
        }

        @Override
        public Identifier getUid() {
            return FLUID_PUMP_UID;
        }
    }

    private enum WaterDeionizerDataProvider implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            if (accessor.getBlockEntity() instanceof WaterDeionizerBlockEntity deionizer) {
                data.putInt("saline_units", deionizer.salineUnits());
                data.putInt("max_saline", WaterDeionizerBlockEntity.MAX_SALINE_UNITS);
            }
        }

        @Override
        public Identifier getUid() {
            return WATER_DEIONIZER_UID;
        }
    }

    private enum PerfusionReservoirDataProvider implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            if (accessor.getBlockEntity() instanceof PerfusionReservoirBlockEntity reservoir) {
                data.putString("fluid", reservoir.fluid().name());
                data.putInt("units", reservoir.units());
                data.putInt("max_units", PerfusionReservoirBlockEntity.MAX_CAPACITY);
            }
        }

        @Override
        public Identifier getUid() {
            return PERFUSION_RESERVOIR_UID;
        }
    }

    private enum TissueAutoclaveDataProvider implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            if (accessor.getBlockEntity() instanceof TissueAutoclaveBlockEntity autoclave) {
                data.putInt("raw_count", autoclave.getItem(0).getCount());
                data.putInt("tissue_count", autoclave.getItem(1).getCount());
                data.putInt("progress", autoclave.progressPercent());
            }
        }

        @Override
        public Identifier getUid() {
            return TISSUE_AUTOCLAVE_UID;
        }
    }

    private enum SampleExtractorDataProvider implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            if (accessor.getBlockEntity() instanceof SampleExtractorBlockEntity extractor) {
                data.putInt("empty_vials", extractor.emptyVialCount());
                data.putInt("filled_vials", extractor.filledVialCount());
                data.putInt("max_vials", SampleExtractorBlockEntity.MAX_VIAL_CAPACITY);
            }
        }

        @Override
        public Identifier getUid() {
            return SAMPLE_EXTRACTOR_UID;
        }
    }

    private enum PipeFlowDataProvider implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            PipeFlowAnalyzer.FlowInfo info = PipeFlowAnalyzer.analyze(accessor.getLevel(), accessor.getPosition());
            data.putString("fluid", info.fluid().name());
            String directionName = switch (info.flowDirection()) {
                case PipeFlowAnalyzer.FlowDirection.None _ -> "";
                case PipeFlowAnalyzer.FlowDirection.Toward(net.minecraft.core.Direction dir) -> dir.getName();
            };
            data.putString("direction", directionName);
            data.putString("source", info.sourceLabel());
            data.putString("sink", info.sinkLabel());
        }

        @Override
        public Identifier getUid() {
            return PIPE_FLOW_UID;
        }
    }

    private enum BloodExtractorDataProvider implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            if (accessor.getBlockEntity() instanceof BloodExtractorBlockEntity extractor) {
                data.putBoolean("has_vial", extractor.hasVial());
                data.putInt("purity", extractor.currentPurity());
                BloodExtractorBlockEntity.BloodTarget target = extractor.findConnectedBloodTarget();
                switch (target) {
                    case BloodExtractorBlockEntity.BloodTarget.CloneVat c -> {
                        data.putString("target_kind", "Bio-Replicator");
                        data.putInt("target_blood", c.vat().bloodSamples());
                        data.putInt("target_max", CloneVatResources.REQUIRED_BLOOD_SAMPLES);
                    }
                    case BloodExtractorBlockEntity.BloodTarget.Reservoir r -> {
                        data.putString("target_kind", "Perfusion Reservoir");
                        data.putInt("target_blood", r.reservoir().bloodSamples());
                        data.putInt("target_max", PerfusionReservoirBlockEntity.MAX_CAPACITY);
                    }
                    case BloodExtractorBlockEntity.BloodTarget.None _ -> data.putString("target_kind", "");
                }
            }
        }

        @Override
        public Identifier getUid() {
            return BLOOD_EXTRACTOR_UID;
        }
    }

    private enum CryoFreezerDataProvider implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            if (!(accessor.getBlockEntity() instanceof CryoFreezerBlockEntity freezer)) {
                return;
            }
            long now = accessor.getLevel() != null ? accessor.getLevel().getGameTime() : 0L;
            Map<String, Integer> splicedCounts = new LinkedHashMap<>();
            for (int i = 0; i < CryoFreezerBlockEntity.MAX_VIALS; i++) {
                ItemStack stack = freezer.getItem(i);
                if (stack.isEmpty()) {
                    continue;
                }
                SplicedVialComponent spliced = stack.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT);
                if (!(spliced instanceof SplicedVialComponent)) {
                    continue;
                }
                int purity = now > 0L ? spliced.combinedPurity(now) : spliced.basePurity();
                String key = spliced.source().displayLabel() + " -> " + spliced.target().displayLabel() + " (" + purity + "%)";
                splicedCounts.merge(key, stack.getCount(), Integer::sum);
            }
            data.putInt("spliced_count", splicedCounts.size());
            int idx = 0;
            for (Map.Entry<String, Integer> entry : splicedCounts.entrySet()) {
                data.putString("spliced_" + idx, entry.getValue() + "x " + entry.getKey());
                idx++;
            }
        }

        @Override
        public Identifier getUid() {
            return CRYO_FREEZER_UID;
        }
    }
}

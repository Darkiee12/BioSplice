package dev.biosplice.compat;

import dev.biosplice.block.DnaAnalyzerBlockEntity;
import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

@WailaPlugin
public class BioSpliceJadePlugin implements IWailaPlugin {
    public static final Identifier ANALYZER_UID = BioSpliceRegistries.id("jade_analyzer");
    public static final Identifier POD_UID = BioSpliceRegistries.id("jade_pod");

    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(AnalyzerDataProvider.INSTANCE, DnaAnalyzerBlockEntity.class);
        registration.registerBlockDataProvider(PodDataProvider.INSTANCE, TransformationPodBlockEntity.class);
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
}

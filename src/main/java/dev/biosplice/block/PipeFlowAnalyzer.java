package dev.biosplice.block;

import org.jspecify.annotations.Nullable;
import dev.biosplice.vat.CloneVatStage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

public final class PipeFlowAnalyzer {
    private static final int MAX_STEPS = 64;

    public record FlowInfo(
            PerfusionTubingBlock.FluidType fluid,
            @Nullable Direction flowDirection,
            String sourceLabel,
            String sinkLabel
    ) {}

    private PipeFlowAnalyzer() {}

    public static FlowInfo analyze(Level level, BlockPos pipePos) {
        if (level == null || pipePos == null) {
            return new FlowInfo(PerfusionTubingBlock.FluidType.EMPTY, null, "", "");
        }
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(pipePos);
        visited.add(pipePos);

        BlockPos nearestSource = null;
        String sourceLabel = "";
        PerfusionTubingBlock.FluidType fluid = PerfusionTubingBlock.FluidType.EMPTY;

        BlockPos nearestSink = null;
        String sinkLabel = "";

        int steps = 0;
        while (!queue.isEmpty() && steps < MAX_STEPS) {
            BlockPos cur = queue.poll();
            if (!cur.equals(pipePos)) {
                steps++;
            }
            for (Direction dir : Direction.values()) {
                if (!PipeNetwork.canTraverse(level, cur, dir)) {
                    continue;
                }
                BlockPos next = cur.relative(dir);
                if (!visited.add(next) || !level.isLoaded(next)) {
                    continue;
                }
                Block b = level.getBlockState(next).getBlock();
                if (b instanceof PerfusionTubingBlock || b instanceof BioPipeBlock) {
                    parent.put(next, cur);
                    queue.add(next);
                    continue;
                }
                if (nearestSource == null) {
                    SourceMatch src = classifySource(level, next, b);
                    if (src != null) {
                        nearestSource = next;
                        sourceLabel = src.label();
                        fluid = src.fluid();
                        parent.put(next, cur);
                    }
                }
                if (nearestSink == null) {
                    String sink = classifySink(b);
                    if (sink != null) {
                        nearestSink = next;
                        sinkLabel = sink;
                        parent.put(next, cur);
                    }
                }
            }
        }

        if (nearestSource == null) {
            return new FlowInfo(PerfusionTubingBlock.FluidType.EMPTY, null, "", sinkLabel);
        }

        Direction flowDir = null;
        if (nearestSink != null) {
            flowDir = firstStepToward(pipePos, nearestSink, parent);
        }
        if (flowDir == null) {
            Direction towardSource = firstStepToward(pipePos, nearestSource, parent);
            if (towardSource != null) {
                flowDir = pickDownstreamDirection(level, pipePos, towardSource);
            }
        }
        return new FlowInfo(fluid, flowDir, sourceLabel, sinkLabel);
    }

    private static @Nullable Direction firstStepToward(BlockPos start, BlockPos target, Map<BlockPos, BlockPos> parent) {
        BlockPos cur = target;
        BlockPos prev = parent.get(cur);
        while (prev != null && !prev.equals(start)) {
            cur = prev;
            prev = parent.get(cur);
        }
        if (prev == null) {
            return null;
        }
        int dx = cur.getX() - start.getX();
        int dy = cur.getY() - start.getY();
        int dz = cur.getZ() - start.getZ();
        for (Direction dir : Direction.values()) {
            if (dir.getStepX() == dx && dir.getStepY() == dy && dir.getStepZ() == dz) {
                return dir;
            }
        }
        return null;
    }

    private static @Nullable Direction pickDownstreamDirection(Level level, BlockPos pos, Direction towardSource) {
        Direction opposite = towardSource.getOpposite();
        if (isPipeOrMachine(level, pos.relative(opposite))) {
            return opposite;
        }
        for (Direction dir : Direction.values()) {
            if (dir != towardSource && isPipeOrMachine(level, pos.relative(dir))) {
                return dir;
            }
        }
        return opposite;
    }

    private static @Nullable boolean isPipeOrMachine(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return false;
        }
        Block b = level.getBlockState(pos).getBlock();
        return b instanceof PerfusionTubingBlock
                || b instanceof BioPipeBlock
                || classifySink(b) != null;
    }

    private @Nullable record SourceMatch(String label, PerfusionTubingBlock.FluidType fluid) {}

    private static @Nullable SourceMatch classifySource(Level level, BlockPos pos, Block b) {
        if (b instanceof BioFluidPumpBlock) {
            for (Direction d : Direction.values()) {
                var adj = level.getBlockState(pos.relative(d));
                if (adj.is(net.minecraft.world.level.block.Blocks.WATER)
                        || adj.getFluidState().is(net.minecraft.tags.FluidTags.WATER)) {
                    return new SourceMatch("Bio-Fluid Pump", PerfusionTubingBlock.FluidType.SALINE);
                }
            }
            return null;
        }
        if (b instanceof BloodExtractorBlock) {
            if (level.getBlockEntity(pos) instanceof BloodExtractorBlockEntity extractor
                    && (extractor.isLocked() || (extractor.hasVial() && extractor.currentPurity() > 0))) {
                return new SourceMatch("Blood Extractor", PerfusionTubingBlock.FluidType.BLOOD);
            }
            return null;
        }
        if (b instanceof TissueAutoclaveBlock) {
            if (level.getBlockEntity(pos) instanceof TissueAutoclaveBlockEntity autoclave && !autoclave.isEmpty()) {
                return new SourceMatch("Tissue Autoclave", PerfusionTubingBlock.FluidType.LYSATE);
            }
            return null;
        }
        if (b instanceof WaterDeionizerBlock) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof WaterDeionizerBlockEntity deionizer && deionizer.salineUnits() > 0) {
                return new SourceMatch("Water Deionizer", PerfusionTubingBlock.FluidType.SALINE);
            }
            return null;
        }
        if (b instanceof PerfusionReservoirBlock) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof PerfusionReservoirBlockEntity reservoir && reservoir.units() > 0) {
                return switch (reservoir.fluid()) {
                    case SALINE -> new SourceMatch("Perfusion Reservoir", PerfusionTubingBlock.FluidType.SALINE);
                    case BLOOD -> new SourceMatch("Perfusion Reservoir", PerfusionTubingBlock.FluidType.BLOOD);
                    case EMPTY -> null;
                };
            }
            return null;
        }
        if (b instanceof CloneVatControllerBlock) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof CloneVatControllerBlockEntity vat && vat.stage() == CloneVatStage.LYSING) {
                return new SourceMatch("Bio-Replicator", PerfusionTubingBlock.FluidType.LYSATE);
            }
        }
        return null;
    }

    private static @Nullable String classifySink(Block b) {
        if (b instanceof CloneVatControllerBlock || b instanceof CloneVatIntakeBlock) {
            return "Bio-Replicator";
        }
        if (b instanceof SampleExtractorBlock) {
            return "Sample Extractor";
        }
        if (b instanceof PerfusionReservoirBlock) {
            return "Perfusion Reservoir";
        }
        if (b instanceof WaterDeionizerBlock) {
            return "Water Deionizer";
        }
        if (b instanceof VialPurifierBlock) {
            return "Vial Purifier";
        }
        if (b instanceof DnaAnalyzerBlock) {
            return "DNA Extractor";
        }
        return null;
    }
}

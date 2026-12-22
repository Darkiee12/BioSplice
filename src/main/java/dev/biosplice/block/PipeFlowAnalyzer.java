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

    private sealed interface SourceMatch permits SourceMatch.None, SourceMatch.Found {
        enum None implements SourceMatch { INSTANCE }
        record Found(BlockPos pos, String label, PerfusionTubingBlock.FluidType fluid) implements SourceMatch {}
    }

    private sealed interface SinkMatch permits SinkMatch.None, SinkMatch.Found {
        enum None implements SinkMatch { INSTANCE }
        record Found(BlockPos pos, String label) implements SinkMatch {}
    }

    private sealed interface StepDirection permits StepDirection.Unreachable, StepDirection.Toward {
        enum Unreachable implements StepDirection { INSTANCE }
        record Toward(Direction direction) implements StepDirection {}
    }

    private PipeFlowAnalyzer() {}

    public static FlowInfo analyze(Level level, BlockPos pipePos) {
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(pipePos);
        visited.add(pipePos);

        SourceMatch nearestSource = SourceMatch.None.INSTANCE;
        SinkMatch nearestSink = SinkMatch.None.INSTANCE;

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
                if (nearestSource instanceof SourceMatch.None) {
                    SourceMatch src = classifySource(level, next, b);
                    if (src instanceof SourceMatch.Found) {
                        nearestSource = src;
                        parent.put(next, cur);
                    }
                }
                if (nearestSink instanceof SinkMatch.None) {
                    SinkMatch sink = classifySink(next, b);
                    if (sink instanceof SinkMatch.Found) {
                        nearestSink = sink;
                        parent.put(next, cur);
                    }
                }
            }
        }

        String sinkLabel = switch (nearestSink) {
            case SinkMatch.None _ -> "";
            case SinkMatch.Found(_, String label) -> label;
        };

        if (!(nearestSource instanceof SourceMatch.Found(BlockPos sourcePos, String sourceLabel, PerfusionTubingBlock.FluidType fluid))) {
            return new FlowInfo(PerfusionTubingBlock.FluidType.EMPTY, null, "", sinkLabel);
        }

        StepDirection flowStep = nearestSink instanceof SinkMatch.Found(BlockPos sinkPos, _)
                ? firstStepToward(pipePos, sinkPos, parent)
                : StepDirection.Unreachable.INSTANCE;

        if (flowStep instanceof StepDirection.Unreachable) {
            if (firstStepToward(pipePos, sourcePos, parent) instanceof StepDirection.Toward(Direction towardSource)) {
                flowStep = new StepDirection.Toward(pickDownstreamDirection(level, pipePos, towardSource));
            }
        }

        @Nullable Direction flowDir = switch (flowStep) {
            case StepDirection.Unreachable _ -> null;
            case StepDirection.Toward(Direction direction) -> direction;
        };
        return new FlowInfo(fluid, flowDir, sourceLabel, sinkLabel);
    }

    private static StepDirection firstStepToward(BlockPos start, BlockPos target, Map<BlockPos, BlockPos> parent) {
        BlockPos cur = target;
        BlockPos prev = parent.get(cur);
        while (prev instanceof BlockPos && !prev.equals(start)) {
            cur = prev;
            prev = parent.get(cur);
        }
        if (!(prev instanceof BlockPos)) {
            return StepDirection.Unreachable.INSTANCE;
        }
        int dx = cur.getX() - start.getX();
        int dy = cur.getY() - start.getY();
        int dz = cur.getZ() - start.getZ();
        for (Direction dir : Direction.values()) {
            if (dir.getStepX() == dx && dir.getStepY() == dy && dir.getStepZ() == dz) {
                return new StepDirection.Toward(dir);
            }
        }
        return StepDirection.Unreachable.INSTANCE;
    }

    private static Direction pickDownstreamDirection(Level level, BlockPos pos, Direction towardSource) {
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

    private static boolean isPipeOrMachine(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            return false;
        }
        Block b = level.getBlockState(pos).getBlock();
        return b instanceof PerfusionTubingBlock
                || b instanceof BioPipeBlock
                || classifySink(pos, b) instanceof SinkMatch.Found;
    }

    private static SourceMatch classifySource(Level level, BlockPos pos, Block b) {
        if (b instanceof BioFluidPumpBlock) {
            for (Direction d : Direction.values()) {
                var adj = level.getBlockState(pos.relative(d));
                if (adj.is(net.minecraft.world.level.block.Blocks.WATER)
                        || adj.getFluidState().is(net.minecraft.tags.FluidTags.WATER)) {
                    return new SourceMatch.Found(pos, "Bio-Fluid Pump", PerfusionTubingBlock.FluidType.SALINE);
                }
            }
            return SourceMatch.None.INSTANCE;
        }
        if (b instanceof BloodExtractorBlock) {
            if (level.getBlockEntity(pos) instanceof BloodExtractorBlockEntity extractor
                    && (extractor.isLocked() || (extractor.hasVial() && extractor.currentPurity() > 0))) {
                return new SourceMatch.Found(pos, "Blood Extractor", PerfusionTubingBlock.FluidType.BLOOD);
            }
            return SourceMatch.None.INSTANCE;
        }
        if (b instanceof TissueAutoclaveBlock) {
            if (level.getBlockEntity(pos) instanceof TissueAutoclaveBlockEntity autoclave && !autoclave.isEmpty()) {
                return new SourceMatch.Found(pos, "Tissue Autoclave", PerfusionTubingBlock.FluidType.LYSATE);
            }
            return SourceMatch.None.INSTANCE;
        }
        if (b instanceof WaterDeionizerBlock) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof WaterDeionizerBlockEntity deionizer && deionizer.salineUnits() > 0) {
                return new SourceMatch.Found(pos, "Water Deionizer", PerfusionTubingBlock.FluidType.SALINE);
            }
            return SourceMatch.None.INSTANCE;
        }
        if (b instanceof PerfusionReservoirBlock) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof PerfusionReservoirBlockEntity reservoir && reservoir.units() > 0) {
                return switch (reservoir.fluid()) {
                    case SALINE -> new SourceMatch.Found(pos, "Perfusion Reservoir", PerfusionTubingBlock.FluidType.SALINE);
                    case BLOOD -> new SourceMatch.Found(pos, "Perfusion Reservoir", PerfusionTubingBlock.FluidType.BLOOD);
                    case EMPTY -> SourceMatch.None.INSTANCE;
                };
            }
            return SourceMatch.None.INSTANCE;
        }
        if (b instanceof CloneVatControllerBlock) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof CloneVatControllerBlockEntity vat && vat.stage() == CloneVatStage.LYSING) {
                return new SourceMatch.Found(pos, "Bio-Replicator", PerfusionTubingBlock.FluidType.LYSATE);
            }
        }
        return SourceMatch.None.INSTANCE;
    }

    private static SinkMatch classifySink(BlockPos pos, Block b) {
        if (b instanceof CloneVatControllerBlock || b instanceof CloneVatIntakeBlock) {
            return new SinkMatch.Found(pos, "Bio-Replicator");
        }
        if (b instanceof SampleExtractorBlock) {
            return new SinkMatch.Found(pos, "Sample Extractor");
        }
        if (b instanceof PerfusionReservoirBlock) {
            return new SinkMatch.Found(pos, "Perfusion Reservoir");
        }
        if (b instanceof WaterDeionizerBlock) {
            return new SinkMatch.Found(pos, "Water Deionizer");
        }
        if (b instanceof VialPurifierBlock) {
            return new SinkMatch.Found(pos, "Vial Purifier");
        }
        if (b instanceof DnaAnalyzerBlock) {
            return new SinkMatch.Found(pos, "DNA Extractor");
        }
        return SinkMatch.None.INSTANCE;
    }
}

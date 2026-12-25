package dev.biosplice.block;

import dev.biosplice.vat.CloneVatStage;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class PipeFlowAnalyzer {
    private static final int MAX_STEPS = 64;
    private static final Direction[] DIRECTIONS = Direction.values();

    public sealed interface FlowDirection permits FlowDirection.None, FlowDirection.Toward {
        enum None implements FlowDirection { INSTANCE }
        record Toward(Direction direction) implements FlowDirection {}
    }

    public record FlowInfo(
            PerfusionTubingBlock.FluidType fluid,
            FlowDirection flowDirection,
            String sourceLabel,
            String sinkLabel
    ) {}

    private sealed interface SourceMatch permits SourceMatch.None, SourceMatch.Found {
        enum None implements SourceMatch { INSTANCE }
        record Found(long posLong, String label, PerfusionTubingBlock.FluidType fluid) implements SourceMatch {}
    }

    private sealed interface SinkMatch permits SinkMatch.None, SinkMatch.Found {
        enum None implements SinkMatch { INSTANCE }
        record Found(long posLong, String label) implements SinkMatch {}
    }

    private PipeFlowAnalyzer() {}

    public static FlowInfo analyze(Level level, BlockPos pipePos) {
        ChunkSectionScanner.FastBlockReader reader = new ChunkSectionScanner.FastBlockReader(level);
        Long2LongOpenHashMap parent = new Long2LongOpenHashMap(64);
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue(64);
        LongOpenHashSet visited = new LongOpenHashSet(64);
        long startLong = pipePos.asLong();
        queue.enqueue(startLong);
        visited.add(startLong);

        SourceMatch nearestSource = SourceMatch.None.INSTANCE;
        SinkMatch nearestSink = SinkMatch.None.INSTANCE;
        BlockPos.MutableBlockPos curPos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos nextPos = new BlockPos.MutableBlockPos();

        int steps = 0;
        while (!queue.isEmpty() && steps < MAX_STEPS) {
            long curLong = queue.dequeueLong();
            if (curLong != startLong) {
                steps++;
            }
            curPos.set(curLong);
            int cx = curPos.getX();
            int cy = curPos.getY();
            int cz = curPos.getZ();
            for (Direction dir : DIRECTIONS) {
                if (!PipeNetwork.canTraverse(level, curPos, dir)) {
                    continue;
                }
                int nx = cx + dir.getStepX();
                int ny = cy + dir.getStepY();
                int nz = cz + dir.getStepZ();
                long nextLong = BlockPos.asLong(nx, ny, nz);
                if (!visited.add(nextLong) || !reader.isLoaded(nx, ny, nz)) {
                    continue;
                }
                Block b = reader.getBlockState(nx, ny, nz).getBlock();
                if (b instanceof PerfusionTubingBlock || b instanceof BioPipeBlock) {
                    parent.put(nextLong, curLong);
                    queue.enqueue(nextLong);
                    continue;
                }
                if (nearestSource instanceof SourceMatch.None) {
                    nextPos.set(nx, ny, nz);
                    SourceMatch src = classifySource(level, reader, nextPos, nextLong, b);
                    if (src instanceof SourceMatch.Found) {
                        nearestSource = src;
                        parent.put(nextLong, curLong);
                    }
                }
                if (nearestSink instanceof SinkMatch.None) {
                    SinkMatch sink = classifySink(nextLong, b);
                    if (sink instanceof SinkMatch.Found) {
                        nearestSink = sink;
                        parent.put(nextLong, curLong);
                    }
                }
            }
        }

        String sinkLabel = switch (nearestSink) {
            case SinkMatch.None _ -> "";
            case SinkMatch.Found(_, String label) -> label;
        };

        if (!(nearestSource instanceof SourceMatch.Found(long sourceLong, String sourceLabel, PerfusionTubingBlock.FluidType fluid))) {
            return new FlowInfo(PerfusionTubingBlock.FluidType.EMPTY, FlowDirection.None.INSTANCE, "", sinkLabel);
        }

        FlowDirection flowStep = nearestSink instanceof SinkMatch.Found(long sinkLong, _)
                ? firstStepToward(startLong, sinkLong, parent)
                : FlowDirection.None.INSTANCE;

        if (flowStep instanceof FlowDirection.None) {
            if (firstStepToward(startLong, sourceLong, parent) instanceof FlowDirection.Toward(Direction towardSource)) {
                flowStep = new FlowDirection.Toward(pickDownstreamDirection(reader, pipePos, towardSource));
            }
        }

        return new FlowInfo(fluid, flowStep, sourceLabel, sinkLabel);
    }

    private static FlowDirection firstStepToward(long startLong, long targetLong, Long2LongOpenHashMap parent) {
        long cur = targetLong;
        if (!parent.containsKey(cur)) {
            return FlowDirection.None.INSTANCE;
        }
        long prev = parent.get(cur);
        while (prev != startLong) {
            cur = prev;
            if (!parent.containsKey(cur)) {
                return FlowDirection.None.INSTANCE;
            }
            prev = parent.get(cur);
        }
        int dx = BlockPos.getX(cur) - BlockPos.getX(startLong);
        int dy = BlockPos.getY(cur) - BlockPos.getY(startLong);
        int dz = BlockPos.getZ(cur) - BlockPos.getZ(startLong);
        for (Direction dir : DIRECTIONS) {
            if (dir.getStepX() == dx && dir.getStepY() == dy && dir.getStepZ() == dz) {
                return new FlowDirection.Toward(dir);
            }
        }
        return FlowDirection.None.INSTANCE;
    }

    private static Direction pickDownstreamDirection(ChunkSectionScanner.FastBlockReader reader, BlockPos pos, Direction towardSource) {
        Direction opposite = towardSource.getOpposite();
        if (isPipeOrMachine(reader, pos.getX() + opposite.getStepX(), pos.getY() + opposite.getStepY(), pos.getZ() + opposite.getStepZ())) {
            return opposite;
        }
        for (Direction dir : DIRECTIONS) {
            if (dir != towardSource
                    && isPipeOrMachine(reader, pos.getX() + dir.getStepX(), pos.getY() + dir.getStepY(), pos.getZ() + dir.getStepZ())) {
                return dir;
            }
        }
        return opposite;
    }

    private static boolean isPipeOrMachine(ChunkSectionScanner.FastBlockReader reader, int x, int y, int z) {
        if (!reader.isLoaded(x, y, z)) {
            return false;
        }
        Block b = reader.getBlockState(x, y, z).getBlock();
        return b instanceof PerfusionTubingBlock
                || b instanceof BioPipeBlock
                || classifySink(BlockPos.asLong(x, y, z), b) instanceof SinkMatch.Found;
    }

    private static SourceMatch classifySource(Level level, ChunkSectionScanner.FastBlockReader reader, BlockPos pos, long posLong, Block b) {
        if (b instanceof BioFluidPumpBlock) {
            int px = pos.getX();
            int py = pos.getY();
            int pz = pos.getZ();
            for (Direction d : DIRECTIONS) {
                var adj = reader.getBlockState(px + d.getStepX(), py + d.getStepY(), pz + d.getStepZ());
                if (adj.is(net.minecraft.world.level.block.Blocks.WATER)
                        || adj.getFluidState().is(net.minecraft.tags.FluidTags.WATER)) {
                    return new SourceMatch.Found(posLong, "Bio-Fluid Pump", PerfusionTubingBlock.FluidType.SALINE);
                }
            }
            return SourceMatch.None.INSTANCE;
        }
            if (b instanceof BloodExtractorBlock) {
                if (level.getBlockEntity(pos) instanceof BloodExtractorBlockEntity extractor
                        && (extractor.isLocked() || (extractor.hasVial() && extractor.currentPurity() > 0))) {
                    return new SourceMatch.Found(posLong, "Blood Extractor", PerfusionTubingBlock.FluidType.BLOOD);
                }
                return SourceMatch.None.INSTANCE;
            }
            if (b instanceof TissueAutoclaveBlock) {
                if (level.getBlockEntity(pos) instanceof TissueAutoclaveBlockEntity autoclave && !autoclave.isEmpty()) {
                    return new SourceMatch.Found(posLong, "Tissue Autoclave", PerfusionTubingBlock.FluidType.LYSATE);
                }
                return SourceMatch.None.INSTANCE;
            }
            if (b instanceof WaterDeionizerBlock) {
                BlockEntity be = level.getBlockEntity(pos);
                if (be instanceof WaterDeionizerBlockEntity deionizer && deionizer.salineUnits() > 0) {
                    return new SourceMatch.Found(posLong, "Water Deionizer", PerfusionTubingBlock.FluidType.SALINE);
                }
                return SourceMatch.None.INSTANCE;
            }
            if (b instanceof PerfusionReservoirBlock) {
                BlockEntity be = level.getBlockEntity(pos);
                if (be instanceof PerfusionReservoirBlockEntity reservoir && reservoir.units() > 0) {
                    return switch (reservoir.fluid()) {
                        case SALINE -> new SourceMatch.Found(posLong, "Perfusion Reservoir", PerfusionTubingBlock.FluidType.SALINE);
                        case BLOOD -> new SourceMatch.Found(posLong, "Perfusion Reservoir", PerfusionTubingBlock.FluidType.BLOOD);
                        case EMPTY -> SourceMatch.None.INSTANCE;
                    };
                }
                return SourceMatch.None.INSTANCE;
            }
            if (b instanceof CloneVatControllerBlock) {
                BlockEntity be = level.getBlockEntity(pos);
                if (be instanceof CloneVatControllerBlockEntity vat && vat.stage() == CloneVatStage.LYSING) {
                    return new SourceMatch.Found(posLong, "Bio-Replicator", PerfusionTubingBlock.FluidType.LYSATE);
                }
            }
            return SourceMatch.None.INSTANCE;
        }

        private static SinkMatch classifySink(long posLong, Block b) {
            if (b instanceof CloneVatControllerBlock || b instanceof CloneVatIntakeBlock) {
                return new SinkMatch.Found(posLong, "Bio-Replicator");
            }
            if (b instanceof SampleExtractorBlock) {
                return new SinkMatch.Found(posLong, "Sample Extractor");
            }
            if (b instanceof PerfusionReservoirBlock) {
                return new SinkMatch.Found(posLong, "Perfusion Reservoir");
            }
            if (b instanceof WaterDeionizerBlock) {
                return new SinkMatch.Found(posLong, "Water Deionizer");
            }
            if (b instanceof VialPurifierBlock) {
                return new SinkMatch.Found(posLong, "Vial Purifier");
            }
            if (b instanceof DnaAnalyzerBlock) {
                return new SinkMatch.Found(posLong, "DNA Extractor");
            }
            return SinkMatch.None.INSTANCE;
        }
}

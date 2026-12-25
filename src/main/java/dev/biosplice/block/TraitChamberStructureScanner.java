package dev.biosplice.block;

import dev.biosplice.domain.trait.TraitBayValidator;
import dev.biosplice.domain.trait.TraitChamberPipeGraph;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class TraitChamberStructureScanner {
    private static final Direction[] DIRECTIONS = Direction.values();

    public record ChamberScan(
            Set<BlockPos> interiorAir,
            Set<BlockPos> shellBlocks,
            List<BlockPos> airlockDoors,
            AABB interiorBounds,
            int restraintArms,
            int helmetRigs,
            boolean hasFluidPortToPump,
            boolean sealedWall,
            String gapHint,
            Set<BlockPos> feedPipeBlocks,
            List<List<BlockPos>> reagentPulsePaths
    ) {}

    private record RawScan(
            LongOpenHashSet airPacked,
            Set<BlockPos> shellBlocks,
            List<BlockPos> airlockDoors,
            AABB interiorBounds,
            int restraintArms,
            int helmetRigs,
            boolean hasFluidPortToPump,
            boolean sealedWall,
            String gapHint
    ) {}

    private sealed interface BestScan permits BestScan.None, BestScan.Found {
        enum None implements BestScan { INSTANCE }
        record Found(RawScan scan, int score) implements BestScan {}
    }

    private TraitChamberStructureScanner() {}

    public static TraitBayValidator.ChamberSummary toSummary(ChamberScan scan) {
        return new TraitBayValidator.ChamberSummary(
                scan.interiorAir().size(),
                scan.airlockDoors().size(),
                scan.restraintArms(),
                scan.helmetRigs(),
                scan.hasFluidPortToPump(),
                scan.sealedWall()
        );
    }

    private static TraitBayValidator.ChamberSummary toSummary(RawScan scan) {
        return new TraitBayValidator.ChamberSummary(
                scan.airPacked().size(),
                scan.airlockDoors().size(),
                scan.restraintArms(),
                scan.helmetRigs(),
                scan.hasFluidPortToPump(),
                scan.sealedWall()
        );
    }

    public static TraitBayValidator.Verdict validate(ChamberScan scan) {
        TraitBayValidator.Verdict verdict = TraitBayValidator.validate(toSummary(scan));
        if (verdict instanceof TraitBayValidator.Verdict.Invalid invalid
                && !scan.sealedWall()
                && !scan.gapHint().isEmpty()) {
            return new TraitBayValidator.Verdict.Invalid(invalid.reason() + " (" + scan.gapHint() + ")");
        }
        return verdict;
    }

    public static ChamberScan scanChamber(ServerLevel sl, BlockPos controllerPos, Direction facing) {
        ChunkSectionScanner.FastBlockReader reader = new ChunkSectionScanner.FastBlockReader(sl);
        int cx = controllerPos.getX();
        int cy = controllerPos.getY();
        int cz = controllerPos.getZ();

        long[] candidates = new long[20];
        int candCount = 0;
        Direction opp = facing.getOpposite();
        candidates[candCount++] = BlockPos.asLong(cx + opp.getStepX(), cy + opp.getStepY(), cz + opp.getStepZ());
        candidates[candCount++] = BlockPos.asLong(cx + opp.getStepX(), cy + opp.getStepY() + 1, cz + opp.getStepZ());
        candidates[candCount++] = BlockPos.asLong(cx + facing.getStepX(), cy + facing.getStepY(), cz + facing.getStepZ());
        candidates[candCount++] = BlockPos.asLong(cx + facing.getStepX(), cy + facing.getStepY() + 1, cz + facing.getStepZ());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                candidates[candCount++] = BlockPos.asLong(cx + dx, cy, cz + dz);
                candidates[candCount++] = BlockPos.asLong(cx + dx, cy + 1, cz + dz);
            }
        }

        BestScan best = BestScan.None.INSTANCE;
        LongOpenHashSet exploredAir = new LongOpenHashSet(256);

        for (int i = 0; i < candCount; i++) {
            long seedPacked = candidates[i];
            if (exploredAir.contains(seedPacked)) continue;
            int sx = BlockPos.getX(seedPacked);
            int sy = BlockPos.getY(seedPacked);
            int sz = BlockPos.getZ(seedPacked);
            if (!reader.isLoaded(sx, sy, sz) || !reader.getBlockState(sx, sy, sz).isAir()) continue;
            RawScan attempt = scanChamberFromSeed(reader, controllerPos, sx, sy, sz, exploredAir);
            if (TraitBayValidator.validate(toSummary(attempt)) instanceof TraitBayValidator.Verdict.Valid) {
                return materialize(reader, controllerPos, attempt);
            }
            int score = scoreScan(attempt);
            boolean better = switch (best) {
                case BestScan.None _ -> true;
                case BestScan.Found(_, int bestScore) -> score > bestScore;
            };
            if (better) {
                best = new BestScan.Found(attempt, score);
            }
        }
        return switch (best) {
            case BestScan.None _ -> new ChamberScan(Set.of(), Set.of(), List.of(), new AABB(controllerPos), 0, 0, false, false, "", Set.of(), List.of());
            case BestScan.Found(RawScan winner, _) -> materialize(reader, controllerPos, winner);
        };
    }

    private static ChamberScan materialize(ChunkSectionScanner.FastBlockReader reader, BlockPos controllerPos, RawScan raw) {
        Set<BlockPos> air = new LinkedHashSet<>(raw.airPacked().size() * 2);
        var it = raw.airPacked().iterator();
        while (it.hasNext()) {
            air.add(BlockPos.of(it.nextLong()));
        }
        TraitChamberPipeGraph.PipeGraphResult pipeGraph = raw.airPacked().size() >= TraitBayValidator.MIN_INTERIOR_AIR
                && raw.airPacked().size() <= TraitBayValidator.MAX_INTERIOR_AIR
                ? TraitChamberPipeGraph.resolveFeedPipes(
                        controllerPos,
                        raw.interiorBounds(),
                        p -> reader.isLoaded(p) && isReagentFeedPipe(reader.getBlockState(p).getBlock()),
                        p -> reader.isLoaded(p) && isReagentFeedEndpoint(reader.getBlockState(p).getBlock())
                )
                : TraitChamberPipeGraph.PipeGraphResult.EMPTY;
        return new ChamberScan(
                air,
                raw.shellBlocks(),
                raw.airlockDoors(),
                raw.interiorBounds(),
                raw.restraintArms(),
                raw.helmetRigs(),
                raw.hasFluidPortToPump(),
                raw.sealedWall(),
                raw.gapHint(),
                pipeGraph.lockedPipes(),
                pipeGraph.pulsePaths()
        );
    }

    private static int scoreScan(RawScan scan) {
        int airCount = scan.airPacked().size();
        if (airCount < TraitBayValidator.MIN_INTERIOR_AIR) return 0;
        if (airCount > TraitBayValidator.MAX_INTERIOR_AIR) return 1;
        int score = 10;
        if (scan.sealedWall()) score += 100;
        if (!scan.airlockDoors().isEmpty()) score += 20;
        score += Math.min(scan.restraintArms(), TraitBayValidator.REQUIRED_RESTRAINT_ARMS) * 5;
        if (scan.helmetRigs() >= 1) score += 10;
        if (scan.hasFluidPortToPump()) score += 10;
        return score;
    }

    private static RawScan scanChamberFromSeed(
            ChunkSectionScanner.FastBlockReader reader,
            BlockPos controllerPos,
            int seedX,
            int seedY,
            int seedZ,
            LongOpenHashSet exploredAir
    ) {
        LongOpenHashSet air = new LongOpenHashSet(128);
        LongOpenHashSet shellPacked = new LongOpenHashSet(128);
        Set<BlockPos> shell = new LinkedHashSet<>();
        List<BlockPos> airlocks = new ArrayList<>();
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue(128);
        long seedPacked = BlockPos.asLong(seedX, seedY, seedZ);
        air.add(seedPacked);
        exploredAir.add(seedPacked);
        queue.enqueue(seedPacked);
        boolean sealed = true;
        int arms = 0;
        int helmets = 0;
        String gapHint = "";

        int minX = seedX, minY = seedY, minZ = seedZ;
        int maxX = seedX, maxY = seedY, maxZ = seedZ;
        int limit = TraitBayValidator.MAX_INTERIOR_AIR + 1;

        while (!queue.isEmpty() && air.size() <= limit) {
            long cur = queue.dequeueLong();
            int curX = BlockPos.getX(cur);
            int curY = BlockPos.getY(cur);
            int curZ = BlockPos.getZ(cur);
            if (curX < minX) minX = curX;
            if (curY < minY) minY = curY;
            if (curZ < minZ) minZ = curZ;
            if (curX > maxX) maxX = curX;
            if (curY > maxY) maxY = curY;
            if (curZ > maxZ) maxZ = curZ;

            for (Direction dir : DIRECTIONS) {
                int nx = curX + dir.getStepX();
                int ny = curY + dir.getStepY();
                int nz = curZ + dir.getStepZ();
                long nextPacked = BlockPos.asLong(nx, ny, nz);
                if (air.contains(nextPacked) || shellPacked.contains(nextPacked)) continue;
                if (!reader.isLoaded(nx, ny, nz)) {
                    sealed = false;
                    if (gapHint.isEmpty()) {
                        gapHint = "unloaded at " + nx + "," + ny + "," + nz;
                    }
                    continue;
                }
                BlockState nextState = reader.getBlockState(nx, ny, nz);
                if (nextState.isAir()) {
                    air.add(nextPacked);
                    exploredAir.add(nextPacked);
                    queue.enqueue(nextPacked);
                } else {
                    Block b = nextState.getBlock();
                    if (isChamberShellBlock(b)) {
                        if (shellPacked.add(nextPacked)) {
                            BlockPos pos = new BlockPos(nx, ny, nz);
                            shell.add(pos);
                            if (b instanceof AirlockDoorBlock) airlocks.add(pos);
                            if (b instanceof RestraintArmBlock) arms++;
                            if (b instanceof StasisHelmetRigBlock) helmets++;
                        }
                    } else {
                        sealed = false;
                        if (gapHint.isEmpty()) {
                            gapHint = b.getName().getString() + " at " + nx + "," + ny + "," + nz;
                        }
                    }
                }
            }
        }
        shell.add(controllerPos.immutable());
        int airCount = air.size();
        boolean hasPump = airCount >= TraitBayValidator.MIN_INTERIOR_AIR
                && airCount <= TraitBayValidator.MAX_INTERIOR_AIR
                && hasExternalPumpThroughPort(reader, shell);
        AABB bounds = new AABB(minX, minY, minZ, maxX + 1.0, maxY + 1.0, maxZ + 1.0);
        return new RawScan(air, shell, airlocks, bounds, arms, helmets, hasPump, sealed, gapHint);
    }

    public static boolean isReagentFeedPipe(Block b) {
        return b instanceof BioPipeBlock || b instanceof PerfusionTubingBlock;
    }

    public static boolean isReagentFeedEndpoint(Block b) {
        return b instanceof StasisHelmetRigBlock || b instanceof RestraintArmBlock || b instanceof BioIntakePortBlock || b instanceof BioFluidPumpBlock;
    }

    public static boolean isChamberShellBlock(Block b) {
        return b instanceof LabCasingBlock
                || b instanceof ContainmentGlassBlock
                || b instanceof ContainmentGlassCubeBlock
                || b instanceof AirlockDoorBlock
                || b instanceof RestraintArmBlock
                || b instanceof StasisHelmetRigBlock
                || b instanceof GeneSculptorBlock
                || b instanceof TransformationPodBlock
                || b instanceof CreativePodControllerBlock
                || b instanceof CloneVatIntakeBlock
                || b instanceof BioIntakePortBlock
                || b instanceof CloneVatGlassProxyBlock
                || b instanceof LabMonitorBlock
                || b instanceof LabCameraBlock
                || b instanceof DroneSupplyBayBlock
                || b instanceof BioPipeBlock
                || b instanceof BioFluidPumpBlock
                || b instanceof BioLinkRouterBlock;
    }

    private static boolean hasExternalPumpThroughPort(ChunkSectionScanner.FastBlockReader reader, Set<BlockPos> shell) {
        LongArrayFIFOQueue queue = new LongArrayFIFOQueue(32);
        LongOpenHashSet visited = new LongOpenHashSet(64);
        for (BlockPos p : shell) {
            Block b = reader.getBlockState(p).getBlock();
            if (b instanceof CloneVatIntakeBlock || b instanceof BioIntakePortBlock || b instanceof BioPipeBlock) {
                long packed = p.asLong();
                if (visited.add(packed)) {
                    queue.enqueue(packed);
                }
            }
        }
        int hops = 0;
        int maxHops = TraitBayValidator.MAX_PIPE_HOPS * 6;
        while (!queue.isEmpty() && hops <= maxHops) {
            long cur = queue.dequeueLong();
            int cx = BlockPos.getX(cur);
            int cy = BlockPos.getY(cur);
            int cz = BlockPos.getZ(cur);
            hops++;
            for (Direction d : DIRECTIONS) {
                int nx = cx + d.getStepX();
                int ny = cy + d.getStepY();
                int nz = cz + d.getStepZ();
                long nextPacked = BlockPos.asLong(nx, ny, nz);
                if (!visited.add(nextPacked) || !reader.isLoaded(nx, ny, nz)) continue;
                Block b = reader.getBlockState(nx, ny, nz).getBlock();
                if (b instanceof BioFluidPumpBlock) {
                    return true;
                }
                if (b instanceof BioPipeBlock || b instanceof CloneVatIntakeBlock || b instanceof BioIntakePortBlock) {
                    queue.enqueue(nextPacked);
                }
            }
        }
        return false;
    }
}

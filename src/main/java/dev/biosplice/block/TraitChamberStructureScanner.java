package dev.biosplice.block;

import dev.biosplice.domain.trait.TraitBayValidator;
import dev.biosplice.domain.trait.TraitChamberPipeGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

public final class TraitChamberStructureScanner {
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
        List<BlockPos> candidates = new ArrayList<>();
        candidates.add(controllerPos.relative(facing.getOpposite()));
        candidates.add(controllerPos.relative(facing.getOpposite()).above());
        candidates.add(controllerPos.relative(facing));
        candidates.add(controllerPos.relative(facing).above());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                candidates.add(controllerPos.offset(dx, 0, dz));
                candidates.add(controllerPos.offset(dx, 1, dz));
            }
        }

        ChamberScan best = new ChamberScan(Set.of(), Set.of(), List.of(), new AABB(controllerPos), 0, 0, false, false, "", Set.of(), List.of());
        int bestScore = -1;
        Set<BlockPos> triedSeeds = new HashSet<>();
        for (BlockPos seed : candidates) {
            if (!triedSeeds.add(seed) || !sl.getBlockState(seed).isAir()) continue;
            ChamberScan attempt = scanChamberFromSeed(sl, controllerPos, seed);
            if (TraitBayValidator.validate(toSummary(attempt)) instanceof TraitBayValidator.Verdict.Valid) {
                return attempt;
            }
            int score = scoreScan(attempt);
            if (score > bestScore) {
                bestScore = score;
                best = attempt;
            }
        }
        return best;
    }

    private static int scoreScan(ChamberScan scan) {
        int airCount = scan.interiorAir().size();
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

    private static ChamberScan scanChamberFromSeed(ServerLevel sl, BlockPos controllerPos, BlockPos seed) {
        Set<BlockPos> air = new LinkedHashSet<>();
        Set<BlockPos> shell = new LinkedHashSet<>();
        List<BlockPos> airlocks = new ArrayList<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        BlockPos seedImm = seed.immutable();
        air.add(seedImm);
        queue.add(seedImm);
        boolean sealed = true;
        int arms = 0;
        int helmets = 0;
        String gapHint = "";

        int minX = seed.getX(), minY = seed.getY(), minZ = seed.getZ();
        int maxX = seed.getX(), maxY = seed.getY(), maxZ = seed.getZ();

        while (!queue.isEmpty() && air.size() <= TraitBayValidator.MAX_INTERIOR_AIR + 1) {
            BlockPos cur = queue.poll();
            minX = Math.min(minX, cur.getX());
            minY = Math.min(minY, cur.getY());
            minZ = Math.min(minZ, cur.getZ());
            maxX = Math.max(maxX, cur.getX());
            maxY = Math.max(maxY, cur.getY());
            maxZ = Math.max(maxZ, cur.getZ());

            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (air.contains(next)) continue;
                if (!sl.isLoaded(next)) {
                    sealed = false;
                    if (gapHint.isEmpty()) {
                        gapHint = "unloaded at " + next.getX() + "," + next.getY() + "," + next.getZ();
                    }
                    continue;
                }
                BlockState nextState = sl.getBlockState(next);
                if (nextState.isAir()) {
                    BlockPos imm = next.immutable();
                    air.add(imm);
                    queue.add(imm);
                } else {
                    Block b = nextState.getBlock();
                    if (isChamberShellBlock(b)) {
                        if (shell.add(next.immutable())) {
                            if (b instanceof AirlockDoorBlock) airlocks.add(next.immutable());
                            if (b instanceof RestraintArmBlock) arms++;
                            if (b instanceof StasisHelmetRigBlock) helmets++;
                        }
                    } else {
                        sealed = false;
                        if (gapHint.isEmpty()) {
                            gapHint = b.getName().getString() + " at " + next.getX() + "," + next.getY() + "," + next.getZ();
                        }
                    }
                }
            }
        }
        shell.add(controllerPos.immutable());
        boolean hasPump = hasExternalPumpThroughPort(sl, shell);
        AABB bounds = new AABB(minX, minY, minZ, maxX + 1.0, maxY + 1.0, maxZ + 1.0);
        TraitChamberPipeGraph.PipeGraphResult pipeGraph = TraitChamberPipeGraph.resolveFeedPipes(
                controllerPos,
                bounds,
                p -> sl.isLoaded(p) && isReagentFeedPipe(sl.getBlockState(p).getBlock()),
                p -> sl.isLoaded(p) && isReagentFeedEndpoint(sl.getBlockState(p).getBlock())
        );
        return new ChamberScan(air, shell, airlocks, bounds, arms, helmets, hasPump, sealed, gapHint, pipeGraph.lockedPipes(), pipeGraph.pulsePaths());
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

    private static boolean hasExternalPumpThroughPort(ServerLevel sl, Set<BlockPos> shell) {
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        for (BlockPos p : shell) {
            Block b = sl.getBlockState(p).getBlock();
            if (b instanceof CloneVatIntakeBlock || b instanceof BioIntakePortBlock || b instanceof BioPipeBlock) {
                queue.add(p);
                visited.add(p);
            }
        }
        int hops = 0;
        while (!queue.isEmpty() && hops <= TraitBayValidator.MAX_PIPE_HOPS * 6) {
            BlockPos cur = queue.poll();
            hops++;
            for (Direction d : Direction.values()) {
                BlockPos next = cur.relative(d);
                if (!visited.add(next) || !sl.isLoaded(next)) continue;
                Block b = sl.getBlockState(next).getBlock();
                if (b instanceof BioFluidPumpBlock) {
                    return true;
                }
                if (b instanceof BioPipeBlock || b instanceof CloneVatIntakeBlock || b instanceof BioIntakePortBlock) {
                    queue.add(next);
                }
            }
        }
        return false;
    }
}

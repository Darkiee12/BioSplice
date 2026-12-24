package dev.biosplice.domain.trait;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraitChamberPipeGraphTest {
    @Test
    void resolvesConnectedFeedPipesToHelmetAndArms() {
        BlockPos controller = new BlockPos(0, 1, 0);
        AABB bounds = new AABB(-2, 1, -2, 3, 6, 3);
        Set<BlockPos> pipes = Set.of(
                new BlockPos(0, 2, 0),
                new BlockPos(0, 3, 0),
                new BlockPos(0, 4, 0),
                new BlockPos(0, 5, 0),
                new BlockPos(0, 5, 1)
        );
        Set<BlockPos> endpoints = Set.of(new BlockPos(0, 5, 2));

        TraitChamberPipeGraph.PipeGraphResult res = TraitChamberPipeGraph.resolveFeedPipes(
                controller, bounds, pipes::contains, endpoints::contains
        );
        assertEquals(pipes, res.lockedPipes());
        assertEquals(1, res.pulsePaths().size());
        assertEquals(new BlockPos(0, 2, 0), res.pulsePaths().getFirst().getFirst());
        assertEquals(new BlockPos(0, 5, 1), res.pulsePaths().getFirst().getLast());
    }

    @Test
    void prunesDeadEndBranchesAndSurvivesCycles() {
        BlockPos controller = new BlockPos(0, 1, 0);
        AABB bounds = new AABB(-3, 1, -3, 4, 6, 4);
        Set<BlockPos> pipes = Set.of(
                new BlockPos(0, 2, 0),
                new BlockPos(1, 2, 0),
                new BlockPos(1, 3, 0),
                new BlockPos(0, 3, 0),
                new BlockPos(-1, 2, 0),
                new BlockPos(-2, 2, 0)
        );
        Set<BlockPos> endpoints = Set.of(new BlockPos(0, 4, 0));

        TraitChamberPipeGraph.PipeGraphResult res = TraitChamberPipeGraph.resolveFeedPipes(
                controller, bounds, pipes::contains, endpoints::contains
        );
        assertTrue(res.lockedPipes().contains(new BlockPos(0, 2, 0)));
        assertTrue(res.lockedPipes().contains(new BlockPos(0, 3, 0)));
        assertFalse(res.lockedPipes().contains(new BlockPos(-1, 2, 0)));
        assertFalse(res.lockedPipes().contains(new BlockPos(-2, 2, 0)));
    }

    @Test
    void rejectsOutOfBoundsAndExcessiveChainsAndEmptyPipeNetworks() {
        BlockPos controller = new BlockPos(0, 1, 0);
        AABB bounds = new AABB(-2, 1, -2, 3, 6, 3);

        TraitChamberPipeGraph.PipeGraphResult empty = TraitChamberPipeGraph.resolveFeedPipes(
                controller, bounds, p -> false, p -> false
        );
        assertTrue(empty.lockedPipes().isEmpty());
        assertTrue(empty.pulsePaths().isEmpty());

        Set<BlockPos> runaway = new HashSet<>();
        for (int x = 1; x <= 40; x++) {
            runaway.add(new BlockPos(x, 1, 0));
        }
        TraitChamberPipeGraph.PipeGraphResult truncated = TraitChamberPipeGraph.resolveFeedPipes(
                controller, bounds, runaway::contains, p -> p.equals(new BlockPos(41, 1, 0))
        );
        assertTrue(truncated.lockedPipes().isEmpty());
    }
}

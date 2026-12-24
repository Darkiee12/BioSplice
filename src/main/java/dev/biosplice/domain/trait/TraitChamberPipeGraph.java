package dev.biosplice.domain.trait;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.NullMarked;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.function.Predicate;

@NullMarked
public final class TraitChamberPipeGraph {
    public static final int MAX_HOPS = 32;
    public static final int MAX_PIPE_BLOCKS = 64;
    public static final double BOUNDS_MARGIN = 2.0;

    public record PipeGraphResult(
            Set<BlockPos> lockedPipes,
            List<List<BlockPos>> pulsePaths
    ) {
        public static final PipeGraphResult EMPTY = new PipeGraphResult(Set.of(), List.of());
    }

    private record Node(BlockPos pos, int depth) {}

    private TraitChamberPipeGraph() {}

    public static PipeGraphResult resolveFeedPipes(
            BlockPos controllerPos,
            AABB chamberBounds,
            Predicate<BlockPos> isPipe,
            Predicate<BlockPos> isEndpoint
    ) {
        AABB searchBox = chamberBounds.inflate(BOUNDS_MARGIN);
        Queue<Node> queue = new ArrayDeque<>();
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        Set<BlockPos> visitedPipes = new LinkedHashSet<>();
        List<BlockPos> reachedEndpointPipes = new ArrayList<>();
        Set<BlockPos> seenEndpoints = new LinkedHashSet<>();

        BlockPos controllerImm = controllerPos.immutable();
        for (Direction dir : Direction.values()) {
            if (dir == Direction.DOWN) continue;
            BlockPos seed = controllerImm.relative(dir).immutable();
            if (!containsBlock(searchBox, seed)) continue;
            if (isPipe.test(seed) && visitedPipes.add(seed)) {
                parent.put(seed, controllerImm);
                queue.add(new Node(seed, 1));
            }
        }

        while (!queue.isEmpty() && visitedPipes.size() <= MAX_PIPE_BLOCKS) {
            Node cur = queue.poll();
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.pos().relative(dir).immutable();
                if (next.equals(controllerImm) || !containsBlock(searchBox, next)) continue;
                if (isEndpoint.test(next) && seenEndpoints.add(next)) {
                    reachedEndpointPipes.add(cur.pos());
                }
                if (cur.depth() < MAX_HOPS
                        && visitedPipes.size() < MAX_PIPE_BLOCKS
                        && isPipe.test(next)
                        && visitedPipes.add(next)) {
                    parent.put(next, cur.pos());
                    queue.add(new Node(next, cur.depth() + 1));
                }
            }
        }

        if (reachedEndpointPipes.isEmpty()) {
            return PipeGraphResult.EMPTY;
        }

        Set<BlockPos> locked = new LinkedHashSet<>();
        List<List<BlockPos>> paths = new ArrayList<>(reachedEndpointPipes.size());
        for (BlockPos terminalPipe : reachedEndpointPipes) {
            List<BlockPos> chain = new ArrayList<>();
            BlockPos cursor = terminalPipe;
            int guard = 0;
            while (cursor != null && !cursor.equals(controllerImm) && guard <= MAX_HOPS + 1) {
                chain.add(cursor);
                locked.add(cursor);
                cursor = parent.get(cursor);
                guard++;
            }
            Collections.reverse(chain);
            if (!chain.isEmpty()) {
                paths.add(List.copyOf(chain));
            }
        }
        return new PipeGraphResult(Set.copyOf(locked), List.copyOf(paths));
    }

    private static boolean containsBlock(AABB box, BlockPos pos) {
        double cx = pos.getX() + 0.5;
        double cy = pos.getY() + 0.5;
        double cz = pos.getZ() + 0.5;
        return cx >= box.minX && cx <= box.maxX
                && cy >= box.minY && cy <= box.maxY
                && cz >= box.minZ && cz <= box.maxZ;
    }
}

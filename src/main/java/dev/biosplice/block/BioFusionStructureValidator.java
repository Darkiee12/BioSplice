package dev.biosplice.block;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.function.Function;

public final class BioFusionStructureValidator {
    public static final int STRUCT_VALID = 0;
    public static final int STRUCT_NO_FLOOR = 1;
    public static final int STRUCT_NO_WALLS = 2;
    public static final int STRUCT_NO_DIVIDER = 3;
    public static final int STRUCT_NO_DOOR_A = 4;
    public static final int STRUCT_NO_DOOR_B = 5;
    public static final int STRUCT_NO_ARMS_A = 6;
    public static final int STRUCT_NO_ARMS_B = 7;
    public static final int STRUCT_NO_HELMET_A = 8;
    public static final int STRUCT_NO_HELMET_B = 9;
    public static final int STRUCT_NO_ROOF = 10;
    public static final int STRUCT_NO_CONDUIT_BRIDGE = 11;

    public static final int MAX_HALF_WIDTH = 16;
    public static final int MAX_DEPTH = 32;
    public static final int MAX_INTERIOR_DY = 30;
    public static final int MAX_BAY_VOLUME = 4096;
    private static final int MAX_PIPE_SCAN = 1024;
    private static final int MAX_AIR_GAPS = 16;
    private static final Direction[] DIRECTIONS = Direction.values();

    public enum BlockKind {
        OTHER,
        ENCLOSURE,
        AIRLOCK_DOOR,
        BIO_PIPE,
        RESTRAINT_ARM,
        STASIS_HELMET,
        CONTROLLER
    }

    private sealed interface PosLookup permits PosLookup.Missing, PosLookup.Found {
        enum Missing implements PosLookup { INSTANCE }
        record Found(BlockPos pos) implements PosLookup {}
    }

    public record LayoutMatch(
            int code,
            BlockPos coreFloorPos,
            BlockPos leftBayPos,
            BlockPos rightBayPos,
            BlockPos leftHelmetPos,
            BlockPos rightHelmetPos,
            List<BlockPos> leftArms,
            List<BlockPos> rightArms,
            Direction front,
            List<BlockPos> airlockDoors,
            List<BlockPos> conduitBridge,
            BlockPos bayAMin,
            BlockPos bayAMax,
            BlockPos bayBMin,
            BlockPos bayBMax,
            List<BlockPos> airGaps
    ) {}

    private static final class BayScan {
        final Set<BlockPos> interior = new HashSet<>();
        final List<BlockPos> arms = new ArrayList<>();
        final List<BlockPos> helmets = new ArrayList<>();
        final Set<BlockPos> doors = new LinkedHashSet<>();
        final Set<BlockPos> boundaryPipes = new LinkedHashSet<>();
        final Set<BlockPos> floorBreaches = new LinkedHashSet<>();
        final Set<BlockPos> roofBreaches = new LinkedHashSet<>();
        final Set<BlockPos> wallBreaches = new LinkedHashSet<>();
        final Map<BlockPos, BlockPos> parent = new HashMap<>();
        boolean overflow = false;
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;

        void recordBounds(BlockPos p) {
            if (p.getX() < minX) minX = p.getX();
            if (p.getY() < minY) minY = p.getY();
            if (p.getZ() < minZ) minZ = p.getZ();
            if (p.getX() > maxX) maxX = p.getX();
            if (p.getY() > maxY) maxY = p.getY();
            if (p.getZ() > maxZ) maxZ = p.getZ();
        }

        BlockPos minPos(BlockPos fallback) {
            return minX == Integer.MAX_VALUE ? fallback : new BlockPos(minX, minY, minZ);
        }

        BlockPos maxPos(BlockPos fallback) {
            return maxX == Integer.MIN_VALUE ? fallback : new BlockPos(maxX, maxY, maxZ);
        }
    }

    private BioFusionStructureValidator() {}

    public static LayoutMatch validate(BlockPos controllerPos, Direction front, Function<BlockPos, BlockKind> lookup) {
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();

        BlockPos coreFloor = controllerPos.below().relative(back, 2);
        BlockPos defaultLeftBay = coreFloor.relative(left, 2).above(1);
        BlockPos defaultRightBay = coreFloor.relative(right, 2).above(1);
        BlockPos defaultLeftHelmet = coreFloor.relative(left, 2).above(3);
        BlockPos defaultRightHelmet = coreFloor.relative(right, 2).above(3);

        PosLookup seedALookup = findBaySeed(controllerPos, back, left, lookup);
        PosLookup seedBLookup = findBaySeed(controllerPos, back, right, lookup);
        if (!(seedALookup instanceof PosLookup.Found(BlockPos seedA))
                || !(seedBLookup instanceof PosLookup.Found(BlockPos seedB))) {
            List<BlockPos> gaps = new ArrayList<>();
            if (seedALookup instanceof PosLookup.Missing) gaps.add(defaultLeftBay);
            if (seedBLookup instanceof PosLookup.Missing) gaps.add(defaultRightBay);
            return fail(STRUCT_NO_WALLS, coreFloor, defaultLeftBay, defaultRightBay, defaultLeftHelmet, defaultRightHelmet,
                    List.of(), List.of(), front, List.of(), List.of(), defaultLeftBay, defaultLeftBay, defaultRightBay, defaultRightBay, gaps);
        }

        BayScan bayA = floodBay(seedA, controllerPos, back, right, lookup);
        if (bayA.interior.contains(seedB)) {
            List<BlockPos> dividerGaps = collectDividerBreaches(bayA, seedB, controllerPos, right);
            return fail(STRUCT_NO_DIVIDER, coreFloor, defaultLeftBay, defaultRightBay, defaultLeftHelmet, defaultRightHelmet,
                    List.of(), List.of(), front, List.of(), List.of(),
                    bayA.minPos(defaultLeftBay), bayA.maxPos(defaultLeftBay), defaultRightBay, defaultRightBay, dividerGaps);
        }

        int bayAFail = checkSealFailure(bayA);
        if (bayAFail != STRUCT_VALID) {
            List<BlockPos> gaps = collectSealGaps(bayA, bayAFail);
            return fail(bayAFail, coreFloor, defaultLeftBay, defaultRightBay, defaultLeftHelmet, defaultRightHelmet,
                    List.of(), List.of(), front, List.of(), List.of(),
                    bayA.minPos(defaultLeftBay), bayA.maxPos(defaultLeftBay), defaultRightBay, defaultRightBay, gaps);
        }

        BayScan bayB = floodBay(seedB, controllerPos, back, right, lookup);
        if (bayB.interior.contains(seedA)) {
            List<BlockPos> dividerGaps = collectDividerBreaches(bayB, seedA, controllerPos, right);
            return fail(STRUCT_NO_DIVIDER, coreFloor, defaultLeftBay, defaultRightBay, defaultLeftHelmet, defaultRightHelmet,
                    List.of(), List.of(), front, List.of(), List.of(),
                    bayA.minPos(defaultLeftBay), bayA.maxPos(defaultLeftBay), bayB.minPos(defaultRightBay), bayB.maxPos(defaultRightBay), dividerGaps);
        }

        int bayBFail = checkSealFailure(bayB);
        if (bayBFail != STRUCT_VALID) {
            List<BlockPos> gaps = collectSealGaps(bayB, bayBFail);
            return fail(bayBFail, coreFloor, defaultLeftBay, defaultRightBay, defaultLeftHelmet, defaultRightHelmet,
                    List.of(), List.of(), front, List.of(), List.of(),
                    bayA.minPos(defaultLeftBay), bayA.maxPos(defaultLeftBay), bayB.minPos(defaultRightBay), bayB.maxPos(defaultRightBay), gaps);
        }

        sortPositions(bayA.arms);
        sortPositions(bayB.arms);
        sortPositions(bayA.helmets);
        sortPositions(bayB.helmets);

        BlockPos bayAMin = bayA.minPos(defaultLeftBay);
        BlockPos bayAMax = bayA.maxPos(defaultLeftBay);
        BlockPos bayBMin = bayB.minPos(defaultRightBay);
        BlockPos bayBMax = bayB.maxPos(defaultRightBay);

        BlockPos leftHelmet = bayA.helmets.isEmpty() ? defaultLeftHelmet : bayA.helmets.get(0);
        BlockPos rightHelmet = bayB.helmets.isEmpty() ? defaultRightHelmet : bayB.helmets.get(0);
        BlockPos leftBayPos = bayA.helmets.isEmpty()
                ? centerFloorPos(bayAMin, bayAMax)
                : new BlockPos(leftHelmet.getX(), bayAMin.getY(), leftHelmet.getZ());
        BlockPos rightBayPos = bayB.helmets.isEmpty()
                ? centerFloorPos(bayBMin, bayBMax)
                : new BlockPos(rightHelmet.getX(), bayBMin.getY(), rightHelmet.getZ());

        Set<BlockPos> allDoorsSet = new LinkedHashSet<>();
        allDoorsSet.addAll(bayA.doors);
        allDoorsSet.addAll(bayB.doors);
        List<BlockPos> allDoors = new ArrayList<>(allDoorsSet);
        sortPositions(allDoors);

        if (bayA.doors.isEmpty()) {
            return fail(STRUCT_NO_DOOR_A, coreFloor, leftBayPos, rightBayPos, leftHelmet, rightHelmet,
                    List.copyOf(bayA.arms), List.copyOf(bayB.arms), front, List.copyOf(allDoors), List.of(),
                    bayAMin, bayAMax, bayBMin, bayBMax, List.of());
        }
        if (bayB.doors.isEmpty()) {
            return fail(STRUCT_NO_DOOR_B, coreFloor, leftBayPos, rightBayPos, leftHelmet, rightHelmet,
                    List.copyOf(bayA.arms), List.copyOf(bayB.arms), front, List.copyOf(allDoors), List.of(),
                    bayAMin, bayAMax, bayBMin, bayBMax, List.of());
        }
        if (bayA.arms.size() < 2) {
            return fail(STRUCT_NO_ARMS_A, coreFloor, leftBayPos, rightBayPos, leftHelmet, rightHelmet,
                    List.copyOf(bayA.arms), List.copyOf(bayB.arms), front, List.copyOf(allDoors), List.of(),
                    bayAMin, bayAMax, bayBMin, bayBMax, List.of());
        }
        if (bayB.arms.size() < 2) {
            return fail(STRUCT_NO_ARMS_B, coreFloor, leftBayPos, rightBayPos, leftHelmet, rightHelmet,
                    List.copyOf(bayA.arms), List.copyOf(bayB.arms), front, List.copyOf(allDoors), List.of(),
                    bayAMin, bayAMax, bayBMin, bayBMax, List.of());
        }
        if (bayA.helmets.isEmpty()) {
            return fail(STRUCT_NO_HELMET_A, coreFloor, leftBayPos, rightBayPos, leftHelmet, rightHelmet,
                    List.copyOf(bayA.arms), List.copyOf(bayB.arms), front, List.copyOf(allDoors), List.of(),
                    bayAMin, bayAMax, bayBMin, bayBMax, List.of());
        }
        if (bayB.helmets.isEmpty()) {
            return fail(STRUCT_NO_HELMET_B, coreFloor, leftBayPos, rightBayPos, leftHelmet, rightHelmet,
                    List.copyOf(bayA.arms), List.copyOf(bayB.arms), front, List.copyOf(allDoors), List.of(),
                    bayAMin, bayAMax, bayBMin, bayBMax, List.of());
        }

        List<BlockPos> bridge = findConduitBridge(controllerPos, bayA, bayB, leftHelmet, rightHelmet, bayAMax.getY(), bayBMax.getY(), lookup);
        if (bridge.isEmpty()) {
            return fail(STRUCT_NO_CONDUIT_BRIDGE, coreFloor, leftBayPos, rightBayPos, leftHelmet, rightHelmet,
                    List.copyOf(bayA.arms), List.copyOf(bayB.arms), front, List.copyOf(allDoors), List.of(),
                    bayAMin, bayAMax, bayBMin, bayBMax, List.of());
        }

        return new LayoutMatch(
                STRUCT_VALID,
                coreFloor,
                leftBayPos,
                rightBayPos,
                leftHelmet,
                rightHelmet,
                List.copyOf(bayA.arms),
                List.copyOf(bayB.arms),
                front,
                List.copyOf(allDoors),
                List.copyOf(bridge),
                bayAMin,
                bayAMax,
                bayBMin,
                bayBMax,
                List.of()
        );
    }

    public static LayoutMatch computeGeometry(BlockPos controllerPos, Direction front) {
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();
        BlockPos coreFloor = controllerPos.below().relative(back, 2);
        BlockPos leftBay = coreFloor.relative(left, 2).above(1);
        BlockPos rightBay = coreFloor.relative(right, 2).above(1);
        BlockPos leftHelmet = coreFloor.relative(left, 2).above(3);
        BlockPos rightHelmet = coreFloor.relative(right, 2).above(3);
        List<BlockPos> leftArms = List.of(
                coreFloor.relative(left, 3).above(1),
                coreFloor.relative(left, 1).above(1)
        );
        List<BlockPos> rightArms = List.of(
                coreFloor.relative(right, 1).above(1),
                coreFloor.relative(right, 3).above(1)
        );
        List<BlockPos> bridge = new ArrayList<>();
        for (int s = -2; s <= 2; s++) {
            bridge.add(shift(coreFloor, front, back, left, right, s, 0).above(5));
        }
        bridge.add(shift(coreFloor, front, back, left, right, 0, 1).above(5));
        bridge.add(shift(coreFloor, front, back, left, right, 0, 2).above(5));
        BlockPos bayAMin = coreFloor.relative(left, 3).relative(back, 1).above(1);
        BlockPos bayAMax = coreFloor.relative(left, 1).relative(front, 1).above(3);
        BlockPos bayBMin = coreFloor.relative(right, 1).relative(back, 1).above(1);
        BlockPos bayBMax = coreFloor.relative(right, 3).relative(front, 1).above(3);
        return new LayoutMatch(
                STRUCT_VALID,
                coreFloor,
                leftBay,
                rightBay,
                leftHelmet,
                rightHelmet,
                leftArms,
                rightArms,
                front,
                List.of(),
                bridge,
                bayAMin,
                bayAMax,
                bayBMin,
                bayBMax,
                List.of()
        );
    }

    private static PosLookup findBaySeed(
            BlockPos controllerPos,
            Direction back,
            Direction sideDir,
            Function<BlockPos, BlockKind> lookup
    ) {
        for (int dy = 0; dy <= 1; dy++) {
            for (int d = 1; d <= 4; d++) {
                for (int s = 1; s <= 4; s++) {
                    BlockPos candidate = controllerPos.relative(back, d).relative(sideDir, s).above(dy);
                    if (isPassable(lookup.apply(candidate))) {
                        return new PosLookup.Found(candidate);
                    }
                }
            }
        }
        return PosLookup.Missing.INSTANCE;
    }

    private static BayScan floodBay(
            BlockPos seed,
            BlockPos controllerPos,
            Direction back,
            Direction right,
            Function<BlockPos, BlockKind> lookup
    ) {
        BayScan scan = new BayScan();
        Queue<BlockPos> queue = new ArrayDeque<>(128);
        LongOpenHashSet visitedInterior = new LongOpenHashSet(256);
        LongOpenHashSet visitedSeals = new LongOpenHashSet(256);
        scan.interior.add(seed);
        visitedInterior.add(seed.asLong());
        BlockKind seedKind = lookup.apply(seed);
        if (seedKind == BlockKind.RESTRAINT_ARM) {
            scan.arms.add(seed);
        } else if (seedKind == BlockKind.STASIS_HELMET) {
            scan.helmets.add(seed);
        }
        queue.add(seed);

        while (!queue.isEmpty()) {
            BlockPos cur = queue.poll();
            scan.recordBounds(cur);

            for (Direction dir : DIRECTIONS) {
                int nx = cur.getX() + dir.getStepX();
                int ny = cur.getY() + dir.getStepY();
                int nz = cur.getZ() + dir.getStepZ();
                long nPacked = BlockPos.asLong(nx, ny, nz);
                if (visitedInterior.contains(nPacked) || visitedSeals.contains(nPacked)) {
                    continue;
                }
                BlockPos n = new BlockPos(nx, ny, nz);
                BlockKind nk = lookup.apply(n);
                if (isSealing(nk)) {
                    visitedSeals.add(nPacked);
                    if (nk == BlockKind.AIRLOCK_DOOR) {
                        scan.doors.add(n);
                    } else if (nk == BlockKind.BIO_PIPE) {
                        scan.boundaryPipes.add(n);
                    }
                    continue;
                }
                int ns = sideOffset(n, controllerPos, right);
                int nd = depthOffset(n, controllerPos, back);
                int ndy = ny - controllerPos.getY();

                if (ndy < 0) {
                    if (cur.equals(seed) || countHorizontalSeals(n, lookup) >= 2) {
                        if (scan.floorBreaches.size() < MAX_AIR_GAPS) {
                            scan.floorBreaches.add(n);
                        }
                    } else if (scan.wallBreaches.size() < MAX_AIR_GAPS) {
                        scan.wallBreaches.add(traceChokePoint(cur, scan.parent, lookup));
                    }
                    continue;
                }
                if (ndy > MAX_INTERIOR_DY) {
                    if (findWallHoleOnPath(cur, scan.parent, lookup) instanceof PosLookup.Found(BlockPos wallHole)) {
                        if (scan.wallBreaches.size() < MAX_AIR_GAPS) {
                            scan.wallBreaches.add(wallHole);
                        }
                    } else if (scan.roofBreaches.size() < MAX_AIR_GAPS) {
                        BlockPos hole = findRoofHoleOnPath(cur, scan.parent, lookup) instanceof PosLookup.Found(BlockPos roofHole)
                                ? roofHole
                                : cur;
                        scan.roofBreaches.add(hole);
                    }
                    continue;
                }
                if (Math.abs(ns) > MAX_HALF_WIDTH || nd < 0 || nd > MAX_DEPTH) {
                    recordEscapeBreach(scan, cur, lookup);
                    continue;
                }
                if (scan.interior.size() >= MAX_BAY_VOLUME) {
                    scan.overflow = true;
                    recordEscapeBreach(scan, cur, lookup);
                    continue;
                }
                visitedInterior.add(nPacked);
                scan.interior.add(n);
                scan.parent.put(n, cur);
                if (nk == BlockKind.RESTRAINT_ARM) {
                    scan.arms.add(n);
                } else if (nk == BlockKind.STASIS_HELMET) {
                    scan.helmets.add(n);
                }
                queue.add(n);
            }
        }
        return scan;
    }

    private static void recordEscapeBreach(BayScan scan, BlockPos cur, Function<BlockPos, BlockKind> lookup) {
        PosLookup wallLookup = findWallHoleOnPath(cur, scan.parent, lookup);
        if (wallLookup instanceof PosLookup.Found(BlockPos wallHole)) {
            if (scan.wallBreaches.size() < MAX_AIR_GAPS) {
                scan.wallBreaches.add(wallHole);
            }
            return;
        }
        if (findRoofHoleOnPath(cur, scan.parent, lookup) instanceof PosLookup.Found(BlockPos roofHole)) {
            if (scan.roofBreaches.size() < MAX_AIR_GAPS) {
                scan.roofBreaches.add(roofHole);
            }
        } else if (scan.wallBreaches.size() < MAX_AIR_GAPS) {
            scan.wallBreaches.add(traceChokePoint(cur, scan.parent, lookup));
        }
    }

    private static PosLookup parentOf(Map<BlockPos, BlockPos> parent, BlockPos cur) {
        BlockPos next = parent.get(cur);
        return next instanceof BlockPos ? new PosLookup.Found(next) : PosLookup.Missing.INSTANCE;
    }

    private static PosLookup findWallHoleOnPath(BlockPos escapePos, Map<BlockPos, BlockPos> parent, Function<BlockPos, BlockKind> lookup) {
        PosLookup step = new PosLookup.Found(escapePos);
        int steps = 0;
        while (step instanceof PosLookup.Found(BlockPos cur) && steps < 32) {
            if (isSealing(lookup.apply(cur.above())) && isSealing(lookup.apply(cur.below()))) {
                return new PosLookup.Found(cur);
            }
            step = parentOf(parent, cur);
            steps++;
        }
        return PosLookup.Missing.INSTANCE;
    }

    private static PosLookup findRoofHoleOnPath(BlockPos escapePos, Map<BlockPos, BlockPos> parent, Function<BlockPos, BlockKind> lookup) {
        PosLookup step = new PosLookup.Found(escapePos);
        int steps = 0;
        while (step instanceof PosLookup.Found(BlockPos cur) && steps < 32) {
            if (!isSealing(lookup.apply(cur.above())) && countHorizontalSeals(cur, lookup) >= 2) {
                return new PosLookup.Found(cur);
            }
            step = parentOf(parent, cur);
            steps++;
        }
        return PosLookup.Missing.INSTANCE;
    }

    private static BlockPos traceChokePoint(BlockPos escapePos, Map<BlockPos, BlockPos> parent, Function<BlockPos, BlockKind> lookup) {
        PosLookup step = new PosLookup.Found(escapePos);
        BlockPos best = escapePos;
        int bestSeals = countAdjacentSeals(escapePos, lookup);
        int steps = 0;
        while (step instanceof PosLookup.Found(BlockPos cur) && steps < 12) {
            int seals = countAdjacentSeals(cur, lookup);
            if (seals > bestSeals) {
                bestSeals = seals;
                best = cur;
            }
            step = parentOf(parent, cur);
            steps++;
        }
        return best;
    }

    private static int countAdjacentSeals(BlockPos pos, Function<BlockPos, BlockKind> lookup) {
        int count = 0;
        for (Direction dir : Direction.values()) {
            if (isSealing(lookup.apply(pos.relative(dir)))) {
                count++;
            }
        }
        return count;
    }

    private static int countHorizontalSeals(BlockPos pos, Function<BlockPos, BlockKind> lookup) {
        int count = 0;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            if (isSealing(lookup.apply(pos.relative(dir)))) {
                count++;
            }
        }
        return count;
    }

    private static int checkSealFailure(BayScan scan) {
        if (!scan.floorBreaches.isEmpty()) {
            return STRUCT_NO_FLOOR;
        }
        if (!scan.roofBreaches.isEmpty()) {
            return STRUCT_NO_ROOF;
        }
        if (!scan.wallBreaches.isEmpty() || scan.overflow || scan.interior.size() < 3) {
            return STRUCT_NO_WALLS;
        }
        return STRUCT_VALID;
    }

    private static List<BlockPos> collectSealGaps(BayScan scan, int code) {
        Set<BlockPos> source = switch (code) {
            case STRUCT_NO_FLOOR -> scan.floorBreaches;
            case STRUCT_NO_ROOF -> scan.roofBreaches;
            default -> scan.wallBreaches;
        };
        List<BlockPos> out = new ArrayList<>(source);
        sortPositions(out);
        return out.size() > MAX_AIR_GAPS ? List.copyOf(out.subList(0, MAX_AIR_GAPS)) : List.copyOf(out);
    }

    private static List<BlockPos> collectDividerBreaches(
            BayScan scan,
            BlockPos otherSeed,
            BlockPos controllerPos,
            Direction right
    ) {
        Set<BlockPos> gaps = new LinkedHashSet<>();
        PosLookup step = new PosLookup.Found(otherSeed);
        int guard = 0;
        while (step instanceof PosLookup.Found(BlockPos cur) && guard < 128) {
            if (sideOffset(cur, controllerPos, right) == 0) {
                gaps.add(cur);
                if (gaps.size() >= MAX_AIR_GAPS) {
                    break;
                }
            }
            step = parentOf(scan.parent, cur);
            guard++;
        }
        if (gaps.isEmpty()) {
            gaps.add(otherSeed);
        }
        return List.copyOf(gaps);
    }

    private static List<BlockPos> findConduitBridge(
            BlockPos controllerPos,
            BayScan bayA,
            BayScan bayB,
            BlockPos leftHelmet,
            BlockPos rightHelmet,
            int bayAMaxY,
            int bayBMaxY,
            Function<BlockPos, BlockKind> lookup
    ) {
        Set<BlockPos> portA = new HashSet<>();
        if (lookup.apply(leftHelmet.above()) == BlockKind.BIO_PIPE) {
            portA.add(leftHelmet.above());
        }
        for (BlockPos p : bayA.boundaryPipes) {
            if (p.getY() >= bayAMaxY) {
                portA.add(p);
            }
        }
        Set<BlockPos> portB = new HashSet<>();
        if (lookup.apply(rightHelmet.above()) == BlockKind.BIO_PIPE) {
            portB.add(rightHelmet.above());
        }
        for (BlockPos p : bayB.boundaryPipes) {
            if (p.getY() >= bayBMaxY) {
                portB.add(p);
            }
        }
        if (portA.isEmpty() || portB.isEmpty()) {
            return List.of();
        }

        Set<BlockPos> controllerPipes = new HashSet<>();
        for (Direction dir : Direction.values()) {
            BlockPos adj = controllerPos.relative(dir);
            if (lookup.apply(adj) == BlockKind.BIO_PIPE) {
                controllerPipes.add(adj);
            }
        }

        int minX = Math.min(controllerPos.getX(), Math.min(bayA.minX, bayB.minX)) - 2;
        int maxX = Math.max(controllerPos.getX(), Math.max(bayA.maxX, bayB.maxX)) + 2;
        int minY = Math.min(controllerPos.getY(), Math.min(bayA.minY, bayB.minY)) - 1;
        int maxY = Math.max(bayAMaxY, bayBMaxY) + 6;
        int minZ = Math.min(controllerPos.getZ(), Math.min(bayA.minZ, bayB.minZ)) - 2;
        int maxZ = Math.max(controllerPos.getZ(), Math.max(bayA.maxZ, bayB.maxZ)) + 2;

        Set<BlockPos> visited = new HashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        for (BlockPos start : portA) {
            visited.add(start);
            queue.add(start);
        }

        boolean reachedB = false;
        boolean reachedController = false;
        while (!queue.isEmpty() && visited.size() < MAX_PIPE_SCAN) {
            BlockPos cur = queue.poll();
            if (portB.contains(cur)) {
                reachedB = true;
            }
            if (controllerPipes.contains(cur)) {
                reachedController = true;
            }
            for (Direction dir : Direction.values()) {
                BlockPos n = cur.relative(dir);
                if (n.getX() < minX || n.getX() > maxX
                        || n.getY() < minY || n.getY() > maxY
                        || n.getZ() < minZ || n.getZ() > maxZ) {
                    continue;
                }
                if (!visited.contains(n) && lookup.apply(n) == BlockKind.BIO_PIPE) {
                    visited.add(n);
                    queue.add(n);
                }
            }
        }

        if (!reachedB || (!controllerPipes.isEmpty() && !reachedController)) {
            return List.of();
        }

        int overheadMinY = Math.max(bayAMaxY, bayBMaxY) + 2;
        List<BlockPos> overhead = new ArrayList<>();
        for (BlockPos p : visited) {
            if (p.getY() >= overheadMinY) {
                overhead.add(p);
            }
        }
        if (overhead.isEmpty()) {
            return List.of();
        }
        sortPositions(overhead);
        return overhead;
    }

    private static boolean isSealing(BlockKind kind) {
        return kind == BlockKind.ENCLOSURE
                || kind == BlockKind.AIRLOCK_DOOR
                || kind == BlockKind.CONTROLLER
                || kind == BlockKind.BIO_PIPE;
    }

    private static boolean isPassable(BlockKind kind) {
        return kind == BlockKind.OTHER
                || kind == BlockKind.RESTRAINT_ARM
                || kind == BlockKind.STASIS_HELMET;
    }

    private static int sideOffset(BlockPos pos, BlockPos origin, Direction right) {
        int dx = pos.getX() - origin.getX();
        int dz = pos.getZ() - origin.getZ();
        return dx * right.getStepX() + dz * right.getStepZ();
    }

    private static int depthOffset(BlockPos pos, BlockPos origin, Direction back) {
        int dx = pos.getX() - origin.getX();
        int dz = pos.getZ() - origin.getZ();
        return dx * back.getStepX() + dz * back.getStepZ();
    }

    private static BlockPos centerFloorPos(BlockPos min, BlockPos max) {
        return new BlockPos((min.getX() + max.getX()) / 2, min.getY(), (min.getZ() + max.getZ()) / 2);
    }

    private static void sortPositions(List<BlockPos> list) {
        list.sort(Comparator.comparingInt((BlockPos p) -> p.getY())
                .thenComparingInt(p -> p.getX())
                .thenComparingInt(p -> p.getZ()));
    }

    private static LayoutMatch fail(
            int code,
            BlockPos coreFloor,
            BlockPos leftBay,
            BlockPos rightBay,
            BlockPos leftHelmet,
            BlockPos rightHelmet,
            List<BlockPos> leftArms,
            List<BlockPos> rightArms,
            Direction front,
            List<BlockPos> doors,
            List<BlockPos> bridge,
            BlockPos bayAMin,
            BlockPos bayAMax,
            BlockPos bayBMin,
            BlockPos bayBMax,
            List<BlockPos> airGaps
    ) {
        return new LayoutMatch(code, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet,
                leftArms, rightArms, front, doors, bridge, bayAMin, bayAMax, bayBMin, bayBMax, airGaps);
    }

    public static String diagnosticMessage(int code) {
        return switch (code) {
            case STRUCT_VALID -> "Ready (1 Recipient in Bay A + 1 Donor in Bay B)";
            case STRUCT_NO_FLOOR -> "Floor Breach Detected (Seal Bay Floors)";
            case STRUCT_NO_WALLS -> "Outer Wall Breach Detected (Seal Both Chambers)";
            case STRUCT_NO_DIVIDER -> "Center Divider Breach (Seal Partition Between Bay A & Bay B)";
            case STRUCT_NO_DOOR_A -> "Bay A (Left): Need Airlock Door";
            case STRUCT_NO_DOOR_B -> "Bay B (Right): Need Airlock Door";
            case STRUCT_NO_ARMS_A -> "Bay A (Left): Need at Least 2x Restraint Arms";
            case STRUCT_NO_ARMS_B -> "Bay B (Right): Need at Least 2x Restraint Arms";
            case STRUCT_NO_HELMET_A -> "Bay A (Left): Need Stasis Helmet Rig";
            case STRUCT_NO_HELMET_B -> "Bay B (Right): Need Stasis Helmet Rig";
            case STRUCT_NO_ROOF -> "Roof Breach Detected (Seal Both Bay Ceilings)";
            case STRUCT_NO_CONDUIT_BRIDGE -> "Need Overhead Fluid Conduit Bridge Linking Both Bays & Controller";
            default -> "Incomplete Structure";
        };
    }

    private static BlockPos shift(
            BlockPos origin,
            Direction front,
            Direction back,
            Direction left,
            Direction right,
            int sideOffset,
            int depthOffset
    ) {
        BlockPos p = origin;
        if (sideOffset < 0) {
            p = p.relative(left, -sideOffset);
        } else if (sideOffset > 0) {
            p = p.relative(right, sideOffset);
        }
        if (depthOffset < 0) {
            p = p.relative(back, -depthOffset);
        } else if (depthOffset > 0) {
            p = p.relative(front, depthOffset);
        }
        return p;
    }
}

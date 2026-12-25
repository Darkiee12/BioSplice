package dev.biosplice.block;

import dev.biosplice.block.BioFusionStructureValidator.BlockKind;
import dev.biosplice.block.BioFusionStructureValidator.LayoutMatch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StructureScanOptimizationTest {

    @Test
    void visitSectionSlicesCoversNegativeAndPositiveCoordsExactlyOnce() {
        int minX = -20, maxX = 19;
        int minY = -20, maxY = 19;
        int minZ = -18, maxZ = 17;
        Set<BlockPos> seen = new HashSet<>();
        AtomicInteger sliceCount = new AtomicInteger();

        ChunkSectionScanner.visitSectionSlices(
                minX, minY, minZ, maxX, maxY, maxZ,
                -64, 319,
                (cx, cz, secY, lMinX, lMaxX, lMinY, lMaxY, lMinZ, lMaxZ) -> {
                    sliceCount.incrementAndGet();
                    assertTrue(lMinX >= 0 && lMaxX <= 15 && lMinX <= lMaxX);
                    assertTrue(lMinY >= 0 && lMaxY <= 15 && lMinY <= lMaxY);
                    assertTrue(lMinZ >= 0 && lMaxZ <= 15 && lMinZ <= lMaxZ);
                    int baseX = cx << 4;
                    int baseY = secY << 4;
                    int baseZ = cz << 4;
                    for (int lx = lMinX; lx <= lMaxX; lx++) {
                        for (int ly = lMinY; ly <= lMaxY; ly++) {
                            for (int lz = lMinZ; lz <= lMaxZ; lz++) {
                                BlockPos p = new BlockPos(baseX + lx, baseY + ly, baseZ + lz);
                                assertTrue(p.getX() >= minX && p.getX() <= maxX);
                                assertTrue(p.getY() >= minY && p.getY() <= maxY);
                                assertTrue(p.getZ() >= minZ && p.getZ() <= maxZ);
                                assertTrue(seen.add(p), "Duplicate block visit at " + p);
                            }
                        }
                    }
                    return true;
                }
        );

        int expectedVolume = (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        assertEquals(expectedVolume, seen.size());
        assertTrue(sliceCount.get() > 1);
    }

    @Test
    void visitSectionSlicesClampsWorldHeightAndSupportsEarlyExit() {
        AtomicInteger visits = new AtomicInteger();
        ChunkSectionScanner.visitSectionSlices(
                0, -100, 0, 2, -70, 2,
                -64, 319,
                (cx, cz, secY, lMinX, lMaxX, lMinY, lMaxY, lMinZ, lMaxZ) -> {
                    visits.incrementAndGet();
                    return true;
                }
        );
        assertEquals(0, visits.get());

        ChunkSectionScanner.visitSectionSlices(
                -32, 0, -32, 32, 64, 32,
                -64, 319,
                (cx, cz, secY, lMinX, lMaxX, lMinY, lMaxY, lMinZ, lMaxZ) -> {
                    visits.incrementAndGet();
                    return false;
                }
        );
        assertEquals(1, visits.get());
    }

    @Test
    void dishSearchAccumulatorPrefersSkyAccessAndStopsEarly() {
        GlobalBioLinkValidator.DishSearchAccumulator acc = new GlobalBioLinkValidator.DishSearchAccumulator();
        BlockPos indoor1 = new BlockPos(1, 64, 1);
        BlockPos indoor2 = new BlockPos(2, 64, 2);
        BlockPos rooftop = new BlockPos(3, 90, 3);

        assertTrue(acc.recordCandidate(indoor1, false));
        assertTrue(acc.recordCandidate(indoor2, false));
        assertFalse(acc.recordCandidate(rooftop, true));

        GlobalBioLinkValidator.DishSearchResult result = acc.result();
        assertTrue(result.hasSky());
        assertEquals(new GlobalBioLinkValidator.NodeSlot.Located(rooftop), result.slot());

        GlobalBioLinkValidator.DishSearchAccumulator indoorOnly = new GlobalBioLinkValidator.DishSearchAccumulator();
        assertTrue(indoorOnly.recordCandidate(indoor1, false));
        assertTrue(indoorOnly.recordCandidate(indoor2, false));
        assertFalse(indoorOnly.result().hasSky());
        assertEquals(new GlobalBioLinkValidator.NodeSlot.Located(indoor1), indoorOnly.result().slot());
    }

    @Test
    void bioFusionFloodBayAvoidsRedundantInteriorLookups() {
        Direction front = Direction.NORTH;
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();
        BlockPos coreFloor = new BlockPos(20, 64, 20);
        BlockPos controller = coreFloor.relative(front, 2).above(1);

        Map<BlockPos, BlockKind> world = new HashMap<>();
        for (int dy = 0; dy <= 5; dy++) {
            for (int d = 0; d <= 4; d++) {
                for (int s = -4; s <= 4; s++) {
                    BlockPos pos = coreFloor.relative(back, d - 2).relative(right, s).above(dy);
                    boolean boundary = dy == 0 || dy == 5 || d == 0 || d == 4 || s == -4 || s == 4 || s == 0;
                    if (boundary) {
                        world.put(pos, BlockKind.ENCLOSURE);
                    }
                }
            }
        }
        world.put(controller, BlockKind.CONTROLLER);
        for (int dy = 1; dy <= 2; dy++) {
            world.put(coreFloor.relative(front, 2).relative(left, 2).above(dy), BlockKind.AIRLOCK_DOOR);
            world.put(coreFloor.relative(front, 2).relative(right, 2).above(dy), BlockKind.AIRLOCK_DOOR);
        }
        world.put(coreFloor.relative(left, 2).above(4), BlockKind.STASIS_HELMET);
        world.put(coreFloor.relative(right, 2).above(4), BlockKind.STASIS_HELMET);
        world.put(coreFloor.relative(left, 3).above(2), BlockKind.RESTRAINT_ARM);
        world.put(coreFloor.relative(left, 1).above(2), BlockKind.RESTRAINT_ARM);
        world.put(coreFloor.relative(right, 3).above(2), BlockKind.RESTRAINT_ARM);
        world.put(coreFloor.relative(right, 1).above(2), BlockKind.RESTRAINT_ARM);
        world.put(coreFloor.relative(left, 2).above(5), BlockKind.BIO_PIPE);
        world.put(coreFloor.relative(right, 2).above(5), BlockKind.BIO_PIPE);
        for (int s = -2; s <= 2; s++) {
            world.put(coreFloor.relative(right, s).above(6), BlockKind.BIO_PIPE);
        }

        Map<BlockPos, Integer> lookupCounts = new HashMap<>();
        LayoutMatch match = BioFusionStructureValidator.validate(
                controller,
                front,
                pos -> {
                    lookupCounts.merge(pos.immutable(), 1, Integer::sum);
                    return world.getOrDefault(pos, BlockKind.OTHER);
                }
        );

        assertEquals(BioFusionStructureValidator.STRUCT_VALID, match.code());
        BlockPos nonSeedInteriorA = coreFloor.relative(left, 3).above(3);
        BlockPos nonSeedInteriorB = coreFloor.relative(right, 3).above(3);
        assertEquals(1, lookupCounts.getOrDefault(nonSeedInteriorA, 0));
        assertEquals(1, lookupCounts.getOrDefault(nonSeedInteriorB, 0));
    }
}

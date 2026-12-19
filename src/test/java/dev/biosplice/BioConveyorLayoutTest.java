package dev.biosplice;

import dev.biosplice.block.BioConveyorStructureValidator;
import dev.biosplice.block.BioConveyorStructureValidator.BlockKind;
import dev.biosplice.block.BioConveyorStructureValidator.LayoutMatch;
import dev.biosplice.dna.PurityMath;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BioConveyorLayoutTest {
    private static Map<BlockPos, BlockKind> buildLargeBooth(BlockPos controllerPos, Direction front, boolean controllerOnLeft) {
        Map<BlockPos, BlockKind> world = new HashMap<>();
        Direction back = front.getOpposite();
        Direction centerSide = controllerOnLeft ? front.getCounterClockWise() : front.getClockWise();
        Direction sideA = front.getCounterClockWise();
        Direction sideB = front.getClockWise();
        BlockPos boothCore = controllerPos.below().relative(centerSide, 2).relative(back, 2);

        world.put(boothCore, BlockKind.BOOTH_CORE);
        world.put(boothCore.relative(front, 1), BlockKind.CONVEYOR_BELT);
        world.put(boothCore.relative(front, 2), BlockKind.CONVEYOR_BELT);
        world.put(boothCore.relative(front, 3), BlockKind.CONVEYOR_BELT);
        world.put(boothCore.relative(front, 4), BlockKind.INTAKE_GATE);
        world.put(boothCore.relative(sideA, 1).above(1), BlockKind.EMITTER_ARM);
        world.put(boothCore.relative(sideB, 1).above(1), BlockKind.EMITTER_ARM);

        for (int s = -2; s <= 2; s++) {
            BlockPos backBase = shift(boothCore.relative(back, 1), sideA, sideB, s);
            world.put(backBase.above(1), BlockKind.ENCLOSURE);
            world.put(backBase.above(2), BlockKind.ENCLOSURE);
            for (int r = -1; r <= 1; r++) {
                BlockPos row = r < 0 ? boothCore.relative(back, 1) : (r > 0 ? boothCore.relative(front, 1) : boothCore);
                world.put(shift(row, sideA, sideB, s).above(3), BlockKind.ENCLOSURE);
            }
        }
        for (int r = 0; r <= 1; r++) {
            BlockPos rowBase = r == 0 ? boothCore : boothCore.relative(front, 1);
            for (int dy = 1; dy <= 2; dy++) {
                world.put(rowBase.relative(sideA, 2).above(dy), BlockKind.ENCLOSURE);
                world.put(rowBase.relative(sideB, 2).above(dy), BlockKind.ENCLOSURE);
            }
        }
        return world;
    }

    private static BlockPos shift(BlockPos base, Direction negDir, Direction posDir, int offset) {
        if (offset < 0) return base.relative(negDir, -offset);
        if (offset > 0) return base.relative(posDir, offset);
        return base;
    }

    @Test
    void validatesLargeBoothLeftAndRightConsole() {
        BlockPos controller = new BlockPos(10, 65, 20);
        Map<BlockPos, BlockKind> leftWorld = buildLargeBooth(controller, Direction.SOUTH, true);
        LayoutMatch leftMatch = BioConveyorStructureValidator.validate(controller, Direction.SOUTH, p -> leftWorld.getOrDefault(p, BlockKind.OTHER));
        assertEquals(BioConveyorStructureValidator.STRUCT_VALID, leftMatch.code());
        assertTrue(leftMatch.largeBooth());
        assertNotNull(leftMatch.leftArm());
        assertNotNull(leftMatch.rightArm());

        Map<BlockPos, BlockKind> rightWorld = buildLargeBooth(controller, Direction.SOUTH, false);
        LayoutMatch rightMatch = BioConveyorStructureValidator.validate(controller, Direction.SOUTH, p -> rightWorld.getOrDefault(p, BlockKind.OTHER));
        assertEquals(BioConveyorStructureValidator.STRUCT_VALID, rightMatch.code());
        assertTrue(rightMatch.largeBooth());
    }

    @Test
    void validatesLegacyCompactBoothFallback() {
        BlockPos controller = new BlockPos(0, 64, 0);
        Direction front = Direction.NORTH;
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();
        Map<BlockPos, BlockKind> world = new HashMap<>();
        BlockPos core = controller.relative(back, 1);
        world.put(core, BlockKind.BOOTH_CORE);
        world.put(core.relative(left).above(), BlockKind.ENCLOSURE);
        world.put(core.relative(right).above(), BlockKind.ENCLOSURE);
        world.put(controller.above(), BlockKind.ENCLOSURE);
        world.put(core.above(2), BlockKind.ENCLOSURE);
        world.put(controller.relative(back, 2), BlockKind.CONVEYOR_BELT);
        world.put(controller.relative(back, 3), BlockKind.CONVEYOR_BELT);
        world.put(controller.relative(back, 4), BlockKind.CONVEYOR_BELT);
        world.put(controller.relative(back, 5), BlockKind.INTAKE_GATE);
        world.put(core.relative(back, 2).relative(left).above(), BlockKind.EMITTER_ARM);
        world.put(core.relative(back, 2).relative(right).above(), BlockKind.EMITTER_ARM);

        LayoutMatch match = BioConveyorStructureValidator.validate(controller, front, p -> world.getOrDefault(p, BlockKind.OTHER));
        assertEquals(BioConveyorStructureValidator.STRUCT_VALID, match.code());
        assertFalse(match.largeBooth());
    }

    @Test
    void reportsExactMissingStageOnIncompleteLargeBooth() {
        BlockPos controller = new BlockPos(4, 65, 8);
        Map<BlockPos, BlockKind> world = buildLargeBooth(controller, Direction.SOUTH, true);
        BlockPos core = controller.below().relative(Direction.EAST, 2).relative(Direction.NORTH, 2);

        world.remove(core.relative(Direction.EAST, 1).above(1));
        LayoutMatch noArms = BioConveyorStructureValidator.validate(controller, Direction.SOUTH, p -> world.getOrDefault(p, BlockKind.OTHER));
        assertEquals(BioConveyorStructureValidator.STRUCT_NO_ARMS, noArms.code());

        world.remove(core.relative(Direction.SOUTH, 4));
        LayoutMatch noGate = BioConveyorStructureValidator.validate(controller, Direction.SOUTH, p -> world.getOrDefault(p, BlockKind.OTHER));
        assertEquals(BioConveyorStructureValidator.STRUCT_NO_GATE, noGate.code());

        world.remove(core.above(3));
        LayoutMatch noWalls = BioConveyorStructureValidator.validate(controller, Direction.SOUTH, p -> world.getOrDefault(p, BlockKind.OTHER));
        assertEquals(BioConveyorStructureValidator.STRUCT_NO_BOOTH_WALLS, noWalls.code());
    }

    @Test
    void dissolutionRollsRandomPurityAndQuarterBabyChance() {
        RandomSource rng = RandomSource.create(424242L);
        int minSeen = Integer.MAX_VALUE;
        int maxSeen = Integer.MIN_VALUE;
        int babyHits = 0;
        int trials = 2000;
        for (int i = 0; i < trials; i++) {
            int purity = PurityMath.rollDissolutionPurity(rng);
            assertTrue(purity >= PurityMath.MIN_DISSOLUTION_PURITY);
            assertTrue(purity <= PurityMath.MAX_DISSOLUTION_PURITY);
            minSeen = Math.min(minSeen, purity);
            maxSeen = Math.max(maxSeen, purity);
            assertFalse(PurityMath.rollDissolutionBaby(false, rng));
            if (PurityMath.rollDissolutionBaby(true, rng)) {
                babyHits++;
            }
        }
        assertTrue(maxSeen > minSeen + 20);
        double ratio = (double) babyHits / trials;
        assertTrue(ratio > 0.20 && ratio < 0.30, "Unexpected baby ratio: " + ratio);
    }
}

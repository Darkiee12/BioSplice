package dev.biosplice;

import dev.biosplice.block.BioFusionStructureValidator;
import dev.biosplice.block.BioFusionStructureValidator.BlockKind;
import dev.biosplice.block.BioFusionStructureValidator.LayoutMatch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class BioFusionLayoutTest {
    @Test
    void validatesTwinBay7x4x3WithOverheadConduitArch() {
        Direction front = Direction.SOUTH;
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();
        BlockPos controller = new BlockPos(10, 65, 10);
        BlockPos coreFloor = controller.below().relative(right, 2).relative(back, 2);

        Map<BlockPos, BlockKind> world = buildValidFusionChamber(coreFloor, front, back, left, right);
        LayoutMatch match = BioFusionStructureValidator.validate(controller, front, pos -> world.getOrDefault(pos, BlockKind.OTHER));

        assertEquals(BioFusionStructureValidator.STRUCT_VALID, match.code());
        assertEquals(coreFloor, match.coreFloorPos());
        assertEquals(coreFloor.relative(left, 2).above(1), match.leftBayPos());
        assertEquals(coreFloor.relative(right, 2).above(1), match.rightBayPos());
        assertFalse(match.airlockDoors().isEmpty());
        assertEquals(5, match.conduitArch().size());
    }

    @Test
    void rejectsMissingConduitArch() {
        Direction front = Direction.SOUTH;
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();
        BlockPos controller = new BlockPos(10, 65, 10);
        BlockPos coreFloor = controller.below().relative(right, 2).relative(back, 2);

        Map<BlockPos, BlockKind> world = buildValidFusionChamber(coreFloor, front, back, left, right);
        world.remove(coreFloor.above(4));

        LayoutMatch match = BioFusionStructureValidator.validate(controller, front, pos -> world.getOrDefault(pos, BlockKind.OTHER));
        assertEquals(BioFusionStructureValidator.STRUCT_NO_CONDUIT_ARCH, match.code());
    }

    @Test
    void rejectsMissingAirlockDoor() {
        Direction front = Direction.SOUTH;
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();
        BlockPos controller = new BlockPos(10, 65, 10);
        BlockPos coreFloor = controller.below().relative(right, 2).relative(back, 2);

        Map<BlockPos, BlockKind> world = buildValidFusionChamber(coreFloor, front, back, left, right);
        world.put(coreFloor.relative(front, 1).above(1), BlockKind.ENCLOSURE);
        world.put(coreFloor.relative(front, 1).above(2), BlockKind.ENCLOSURE);

        LayoutMatch match = BioFusionStructureValidator.validate(controller, front, pos -> world.getOrDefault(pos, BlockKind.OTHER));
        assertEquals(BioFusionStructureValidator.STRUCT_NO_AIRLOCK, match.code());
    }

    private static Map<BlockPos, BlockKind> buildValidFusionChamber(
            BlockPos coreFloor,
            Direction front,
            Direction back,
            Direction left,
            Direction right
    ) {
        Map<BlockPos, BlockKind> world = new HashMap<>();
        for (int s = -3; s <= 3; s++) {
            for (int d = -1; d <= 1; d++) {
                BlockPos base = shift(coreFloor, front, back, left, right, s, d);
                world.put(base, BlockKind.ENCLOSURE);
                world.put(base.above(3), BlockKind.ENCLOSURE);
            }
        }
        for (int dy = 1; dy <= 2; dy++) {
            for (int s = -3; s <= 3; s++) {
                world.put(shift(coreFloor, front, back, left, right, s, -1).above(dy), BlockKind.ENCLOSURE);
                BlockPos frontPos = shift(coreFloor, front, back, left, right, s, 1).above(dy);
                world.put(frontPos, s == 0 ? BlockKind.AIRLOCK_DOOR : BlockKind.ENCLOSURE);
            }
            for (int d = -1; d <= 1; d++) {
                world.put(shift(coreFloor, front, back, left, right, -3, d).above(dy), BlockKind.ENCLOSURE);
                world.put(shift(coreFloor, front, back, left, right, 3, d).above(dy), BlockKind.ENCLOSURE);
            }
        }
        for (int s = -2; s <= 2; s++) {
            world.put(shift(coreFloor, front, back, left, right, s, 0).above(4), BlockKind.BIO_PIPE);
        }
        return world;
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
        if (sideOffset < 0) p = p.relative(left, -sideOffset);
        else if (sideOffset > 0) p = p.relative(right, sideOffset);
        if (depthOffset < 0) p = p.relative(back, -depthOffset);
        else if (depthOffset > 0) p = p.relative(front, depthOffset);
        return p;
    }
}

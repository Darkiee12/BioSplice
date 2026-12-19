package dev.biosplice;

import dev.biosplice.block.BioFusionBlueprint;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

class BioFusionLayoutTest {
    @Test
    void blueprintLayersValidateAcrossAllFourFacings() {
        for (Direction front : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            Direction back = front.getOpposite();
            Direction left = front.getCounterClockWise();
            Direction right = front.getClockWise();
            BlockPos coreFloor = new BlockPos(20, 64, 20);
            BlockPos controller = coreFloor.relative(front, 2).above(1);

            Map<BlockPos, BlockKind> world = buildFromBlueprint(coreFloor, front, back, left, right);
            LayoutMatch match = BioFusionStructureValidator.validate(
                    controller,
                    front,
                    pos -> world.getOrDefault(pos, BlockKind.OTHER)
            );

            assertEquals(BioFusionStructureValidator.STRUCT_VALID, match.code(), "Facing " + front);
            assertEquals(coreFloor, match.coreFloorPos());
            assertEquals(coreFloor.relative(left, 2).above(1), match.leftBayPos());
            assertEquals(coreFloor.relative(right, 2).above(1), match.rightBayPos());
            assertEquals(coreFloor.relative(left, 2).above(3), match.leftHelmetPos());
            assertEquals(coreFloor.relative(right, 2).above(3), match.rightHelmetPos());
            assertEquals(2, match.leftArms().size());
            assertEquals(2, match.rightArms().size());
            assertEquals(6, match.airlockDoors().size());
            assertEquals(7, match.conduitBridge().size());
        }
    }

    @Test
    void validatesWide3x3DoorsInBothBays() {
        Direction front = Direction.SOUTH;
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();
        BlockPos coreFloor = new BlockPos(10, 64, 10);
        BlockPos controller = coreFloor.relative(front, 2).above(1);

        Map<BlockPos, BlockKind> world = buildFromBlueprint(coreFloor, front, back, left, right);
        for (int dy = 1; dy <= 3; dy++) {
            for (int s : new int[]{-3, -2, -1, 1, 2, 3}) {
                world.put(shift(coreFloor, front, back, left, right, s, 2).above(dy), BlockKind.AIRLOCK_DOOR);
            }
        }

        LayoutMatch match = BioFusionStructureValidator.validate(controller, front, pos -> world.getOrDefault(pos, BlockKind.OTHER));
        assertEquals(BioFusionStructureValidator.STRUCT_VALID, match.code());
        assertEquals(18, match.airlockDoors().size());
        assertFalse(match.conduitBridge().isEmpty());
    }

    @Test
    void rejectsMissingCenterDivider() {
        Direction front = Direction.SOUTH;
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();
        BlockPos coreFloor = new BlockPos(10, 64, 10);
        BlockPos controller = coreFloor.relative(front, 2).above(1);

        Map<BlockPos, BlockKind> world = buildFromBlueprint(coreFloor, front, back, left, right);
        world.remove(coreFloor.above(2));

        LayoutMatch match = BioFusionStructureValidator.validate(controller, front, pos -> world.getOrDefault(pos, BlockKind.OTHER));
        assertEquals(BioFusionStructureValidator.STRUCT_NO_DIVIDER, match.code());
    }

    @Test
    void rejectsMissingBayADoorAndBayBDoorSeparately() {
        Direction front = Direction.SOUTH;
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();
        BlockPos coreFloor = new BlockPos(10, 64, 10);
        BlockPos controller = coreFloor.relative(front, 2).above(1);

        Map<BlockPos, BlockKind> worldA = buildFromBlueprint(coreFloor, front, back, left, right);
        for (int dy = 1; dy <= 3; dy++) {
            worldA.put(shift(coreFloor, front, back, left, right, -2, 2).above(dy), BlockKind.ENCLOSURE);
        }
        assertEquals(
                BioFusionStructureValidator.STRUCT_NO_DOOR_A,
                BioFusionStructureValidator.validate(controller, front, pos -> worldA.getOrDefault(pos, BlockKind.OTHER)).code()
        );

        Map<BlockPos, BlockKind> worldB = buildFromBlueprint(coreFloor, front, back, left, right);
        for (int dy = 1; dy <= 3; dy++) {
            worldB.put(shift(coreFloor, front, back, left, right, 2, 2).above(dy), BlockKind.ENCLOSURE);
        }
        assertEquals(
                BioFusionStructureValidator.STRUCT_NO_DOOR_B,
                BioFusionStructureValidator.validate(controller, front, pos -> worldB.getOrDefault(pos, BlockKind.OTHER)).code()
        );
    }

    @Test
    void rejectsMissingRestraintArmsAndHelmetsPerBay() {
        Direction front = Direction.SOUTH;
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();
        BlockPos coreFloor = new BlockPos(10, 64, 10);
        BlockPos controller = coreFloor.relative(front, 2).above(1);

        Map<BlockPos, BlockKind> missingArmA = buildFromBlueprint(coreFloor, front, back, left, right);
        missingArmA.remove(shift(coreFloor, front, back, left, right, -3, 0).above(1));
        assertEquals(
                BioFusionStructureValidator.STRUCT_NO_ARMS_A,
                BioFusionStructureValidator.validate(controller, front, pos -> missingArmA.getOrDefault(pos, BlockKind.OTHER)).code()
        );

        Map<BlockPos, BlockKind> missingArmB = buildFromBlueprint(coreFloor, front, back, left, right);
        missingArmB.remove(shift(coreFloor, front, back, left, right, 3, 0).above(1));
        assertEquals(
                BioFusionStructureValidator.STRUCT_NO_ARMS_B,
                BioFusionStructureValidator.validate(controller, front, pos -> missingArmB.getOrDefault(pos, BlockKind.OTHER)).code()
        );

        Map<BlockPos, BlockKind> missingHelmetA = buildFromBlueprint(coreFloor, front, back, left, right);
        missingHelmetA.remove(shift(coreFloor, front, back, left, right, -2, 0).above(3));
        assertEquals(
                BioFusionStructureValidator.STRUCT_NO_HELMET_A,
                BioFusionStructureValidator.validate(controller, front, pos -> missingHelmetA.getOrDefault(pos, BlockKind.OTHER)).code()
        );

        Map<BlockPos, BlockKind> missingHelmetB = buildFromBlueprint(coreFloor, front, back, left, right);
        missingHelmetB.remove(shift(coreFloor, front, back, left, right, 2, 0).above(3));
        assertEquals(
                BioFusionStructureValidator.STRUCT_NO_HELMET_B,
                BioFusionStructureValidator.validate(controller, front, pos -> missingHelmetB.getOrDefault(pos, BlockKind.OTHER)).code()
        );
    }

    @Test
    void rejectsMissingConduitBridgeOrForwardStem() {
        Direction front = Direction.SOUTH;
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();
        BlockPos coreFloor = new BlockPos(10, 64, 10);
        BlockPos controller = coreFloor.relative(front, 2).above(1);

        Map<BlockPos, BlockKind> missingSpan = buildFromBlueprint(coreFloor, front, back, left, right);
        missingSpan.remove(coreFloor.above(5));
        assertEquals(
                BioFusionStructureValidator.STRUCT_NO_CONDUIT_BRIDGE,
                BioFusionStructureValidator.validate(controller, front, pos -> missingSpan.getOrDefault(pos, BlockKind.OTHER)).code()
        );

        Map<BlockPos, BlockKind> missingStem = buildFromBlueprint(coreFloor, front, back, left, right);
        missingStem.remove(shift(coreFloor, front, back, left, right, 0, 2).above(5));
        assertEquals(
                BioFusionStructureValidator.STRUCT_NO_CONDUIT_BRIDGE,
                BioFusionStructureValidator.validate(controller, front, pos -> missingStem.getOrDefault(pos, BlockKind.OTHER)).code()
        );
    }

    @Test
    void validatesFreeformLargerTwinChamber13x7x7() {
        Direction front = Direction.NORTH;
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();
        BlockPos controller = new BlockPos(40, 65, 40);
        BlockPos floorOrigin = controller.below();

        Map<BlockPos, BlockKind> world = new HashMap<>();
        for (int s = -6; s <= 6; s++) {
            for (int d = 0; d <= 6; d++) {
                world.put(shift(floorOrigin, front, back, left, right, s, -d), BlockKind.ENCLOSURE);
                world.put(shift(floorOrigin, front, back, left, right, s, -d).above(5), BlockKind.ENCLOSURE);
            }
        }
        for (int dy = 1; dy <= 4; dy++) {
            for (int s = -6; s <= 6; s++) {
                world.put(shift(floorOrigin, front, back, left, right, s, 0).above(dy), BlockKind.ENCLOSURE);
                world.put(shift(floorOrigin, front, back, left, right, s, -6).above(dy), BlockKind.ENCLOSURE);
            }
            for (int d = 0; d <= 6; d++) {
                world.put(shift(floorOrigin, front, back, left, right, -6, -d).above(dy), BlockKind.ENCLOSURE);
                world.put(shift(floorOrigin, front, back, left, right, 6, -d).above(dy), BlockKind.ENCLOSURE);
                world.put(shift(floorOrigin, front, back, left, right, 0, -d).above(dy), BlockKind.ENCLOSURE);
            }
        }
        world.put(controller, BlockKind.CONTROLLER);
        for (int dy = 2; dy <= 5; dy++) {
            world.put(floorOrigin.above(dy), BlockKind.BIO_PIPE);
        }
        for (int dy = 1; dy <= 3; dy++) {
            world.put(shift(floorOrigin, front, back, left, right, -3, 0).above(dy), BlockKind.AIRLOCK_DOOR);
            world.put(shift(floorOrigin, front, back, left, right, 3, 0).above(dy), BlockKind.AIRLOCK_DOOR);
        }

        world.put(shift(floorOrigin, front, back, left, right, -4, -3).above(1), BlockKind.RESTRAINT_ARM);
        world.put(shift(floorOrigin, front, back, left, right, -2, -3).above(1), BlockKind.RESTRAINT_ARM);
        world.put(shift(floorOrigin, front, back, left, right, -3, -4).above(1), BlockKind.RESTRAINT_ARM);
        world.put(shift(floorOrigin, front, back, left, right, 2, -3).above(1), BlockKind.RESTRAINT_ARM);
        world.put(shift(floorOrigin, front, back, left, right, 4, -3).above(1), BlockKind.RESTRAINT_ARM);

        BlockPos leftHelmet = shift(floorOrigin, front, back, left, right, -3, -3).above(4);
        BlockPos rightHelmet = shift(floorOrigin, front, back, left, right, 3, -3).above(4);
        world.put(leftHelmet, BlockKind.STASIS_HELMET);
        world.put(rightHelmet, BlockKind.STASIS_HELMET);

        world.put(leftHelmet.above(), BlockKind.BIO_PIPE);
        world.put(rightHelmet.above(), BlockKind.BIO_PIPE);
        for (int s = -3; s <= 3; s++) {
            world.put(shift(floorOrigin, front, back, left, right, s, -3).above(6), BlockKind.BIO_PIPE);
        }
        for (int d = 0; d <= 3; d++) {
            world.put(shift(floorOrigin, front, back, left, right, 0, -d).above(6), BlockKind.BIO_PIPE);
        }

        LayoutMatch match = BioFusionStructureValidator.validate(controller, front, pos -> world.getOrDefault(pos, BlockKind.OTHER));
        assertEquals(BioFusionStructureValidator.STRUCT_VALID, match.code());
        assertEquals(3, match.leftArms().size());
        assertEquals(2, match.rightArms().size());
        assertEquals(leftHelmet, match.leftHelmetPos());
        assertEquals(rightHelmet, match.rightHelmetPos());
        assertTrue(match.airGaps().isEmpty());
        assertFalse(match.conduitBridge().isEmpty());
    }

    @Test
    void detectsAirGapsOnFloorWallAndRoofBreaches() {
        Direction front = Direction.SOUTH;
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();
        BlockPos coreFloor = new BlockPos(10, 64, 10);
        BlockPos controller = coreFloor.relative(front, 2).above(1);

        Map<BlockPos, BlockKind> floorHole = buildFromBlueprint(coreFloor, front, back, left, right);
        BlockPos missingFloor = coreFloor.relative(left, 2);
        floorHole.remove(missingFloor);
        LayoutMatch floorRes = BioFusionStructureValidator.validate(controller, front, pos -> floorHole.getOrDefault(pos, BlockKind.OTHER));
        assertEquals(BioFusionStructureValidator.STRUCT_NO_FLOOR, floorRes.code());
        assertTrue(floorRes.airGaps().contains(missingFloor));

        Map<BlockPos, BlockKind> wallHole = buildFromBlueprint(coreFloor, front, back, left, right);
        wallHole.remove(shift(coreFloor, front, back, left, right, -4, 0).above(2));
        LayoutMatch wallRes = BioFusionStructureValidator.validate(controller, front, pos -> wallHole.getOrDefault(pos, BlockKind.OTHER));
        assertEquals(BioFusionStructureValidator.STRUCT_NO_WALLS, wallRes.code());
        assertFalse(wallRes.airGaps().isEmpty());

        Map<BlockPos, BlockKind> roofHole = buildFromBlueprint(coreFloor, front, back, left, right);
        roofHole.remove(shift(coreFloor, front, back, left, right, 2, -1).above(4));
        LayoutMatch roofRes = BioFusionStructureValidator.validate(controller, front, pos -> roofHole.getOrDefault(pos, BlockKind.OTHER));
        assertEquals(BioFusionStructureValidator.STRUCT_NO_ROOF, roofRes.code());
        assertFalse(roofRes.airGaps().isEmpty());
    }

    private static Map<BlockPos, BlockKind> buildFromBlueprint(
            BlockPos coreFloor,
            Direction front,
            Direction back,
            Direction left,
            Direction right
    ) {
        Map<BlockPos, BlockKind> world = new HashMap<>();
        for (int dy = 0; dy < BioFusionBlueprint.LAYERS.size(); dy++) {
            String[] rows = BioFusionBlueprint.LAYERS.get(dy).rows();
            for (int r = 0; r < rows.length; r++) {
                int d = r - 2;
                String row = rows[r];
                for (int c = 0; c < row.length(); c++) {
                    int s = c - 4;
                    BlockKind kind = kindForChar(row.charAt(c));
                    if (kind != BlockKind.OTHER) {
                        world.put(shift(coreFloor, front, back, left, right, s, d).above(dy), kind);
                    }
                }
            }
        }
        return world;
    }

    private static BlockKind kindForChar(char ch) {
        return switch (ch) {
            case 'C', 'G' -> BlockKind.ENCLOSURE;
            case 'D' -> BlockKind.AIRLOCK_DOOR;
            case 'P' -> BlockKind.BIO_PIPE;
            case 'A' -> BlockKind.RESTRAINT_ARM;
            case 'H' -> BlockKind.STASIS_HELMET;
            case 'N' -> BlockKind.CONTROLLER;
            default -> BlockKind.OTHER;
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
        if (sideOffset < 0) p = p.relative(left, -sideOffset);
        else if (sideOffset > 0) p = p.relative(right, sideOffset);
        if (depthOffset < 0) p = p.relative(back, -depthOffset);
        else if (depthOffset > 0) p = p.relative(front, depthOffset);
        return p;
    }
}

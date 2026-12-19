package dev.biosplice.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.List;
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

    public enum BlockKind {
        OTHER,
        ENCLOSURE,
        AIRLOCK_DOOR,
        BIO_PIPE,
        RESTRAINT_ARM,
        STASIS_HELMET,
        CONTROLLER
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
            List<BlockPos> conduitBridge
    ) {}

    private BioFusionStructureValidator() {}

    public static LayoutMatch validate(BlockPos controllerPos, Direction front, Function<BlockPos, BlockKind> lookup) {
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();

        BlockPos coreFloor = controllerPos.below().relative(back, 2);
        return evaluate(coreFloor, front, back, left, right, lookup);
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
                bridge
        );
    }

    private static LayoutMatch evaluate(
            BlockPos coreFloor,
            Direction front,
            Direction back,
            Direction left,
            Direction right,
            Function<BlockPos, BlockKind> lookup
    ) {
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
        List<BlockPos> doors = new ArrayList<>();
        List<BlockPos> bridge = new ArrayList<>();

        for (int s = -4; s <= 4; s++) {
            for (int d = -2; d <= 2; d++) {
                BlockPos floorPos = shift(coreFloor, front, back, left, right, s, d);
                BlockKind k = lookup.apply(floorPos);
                if (k != BlockKind.ENCLOSURE) {
                    return fail(STRUCT_NO_FLOOR, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
                }
            }
        }

        boolean hasDoorA = false;
        boolean hasDoorB = false;

        for (int dy = 1; dy <= 3; dy++) {
            for (int s = -4; s <= 4; s++) {
                BlockPos backWall = shift(coreFloor, front, back, left, right, s, -2).above(dy);
                if (lookup.apply(backWall) != BlockKind.ENCLOSURE) {
                    return fail(STRUCT_NO_WALLS, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
                }
                BlockPos frontWall = shift(coreFloor, front, back, left, right, s, 2).above(dy);
                BlockKind fk = lookup.apply(frontWall);
                if (s == 0) {
                    if (dy == 1) {
                        if (fk != BlockKind.CONTROLLER) {
                            return fail(STRUCT_NO_WALLS, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
                        }
                    } else if (fk != BlockKind.BIO_PIPE && fk != BlockKind.ENCLOSURE) {
                        return fail(STRUCT_NO_WALLS, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
                    }
                } else if (s == -4 || s == 4) {
                    if (fk != BlockKind.ENCLOSURE) {
                        return fail(STRUCT_NO_WALLS, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
                    }
                } else if (fk == BlockKind.AIRLOCK_DOOR) {
                    doors.add(frontWall);
                    if (s < 0) {
                        hasDoorA = true;
                    } else {
                        hasDoorB = true;
                    }
                } else if (fk != BlockKind.ENCLOSURE) {
                    return fail(STRUCT_NO_WALLS, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
                }
            }
            for (int d = -2; d <= 2; d++) {
                BlockPos leftWall = shift(coreFloor, front, back, left, right, -4, d).above(dy);
                BlockPos rightWall = shift(coreFloor, front, back, left, right, 4, d).above(dy);
                if (lookup.apply(leftWall) != BlockKind.ENCLOSURE || lookup.apply(rightWall) != BlockKind.ENCLOSURE) {
                    return fail(STRUCT_NO_WALLS, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
                }
            }
        }

        for (int dy = 1; dy <= 3; dy++) {
            for (int d = -1; d <= 1; d++) {
                BlockPos dividerPos = shift(coreFloor, front, back, left, right, 0, d).above(dy);
                if (lookup.apply(dividerPos) != BlockKind.ENCLOSURE) {
                    return fail(STRUCT_NO_DIVIDER, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
                }
            }
        }

        if (!hasDoorA) {
            return fail(STRUCT_NO_DOOR_A, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
        }
        if (!hasDoorB) {
            return fail(STRUCT_NO_DOOR_B, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
        }

        for (BlockPos armPos : leftArms) {
            if (lookup.apply(armPos) != BlockKind.RESTRAINT_ARM) {
                return fail(STRUCT_NO_ARMS_A, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
            }
        }
        for (BlockPos armPos : rightArms) {
            if (lookup.apply(armPos) != BlockKind.RESTRAINT_ARM) {
                return fail(STRUCT_NO_ARMS_B, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
            }
        }

        if (lookup.apply(leftHelmet) != BlockKind.STASIS_HELMET) {
            return fail(STRUCT_NO_HELMET_A, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
        }
        if (lookup.apply(rightHelmet) != BlockKind.STASIS_HELMET) {
            return fail(STRUCT_NO_HELMET_B, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
        }

        for (int s = -4; s <= 4; s++) {
            for (int d = -2; d <= 2; d++) {
                BlockPos roofPos = shift(coreFloor, front, back, left, right, s, d).above(4);
                BlockKind rk = lookup.apply(roofPos);
                boolean isPort = (d == 0 && (s == -2 || s == 2)) || (d == 2 && s == 0);
                if (isPort) {
                    if (rk != BlockKind.BIO_PIPE && rk != BlockKind.ENCLOSURE) {
                        return fail(STRUCT_NO_ROOF, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
                    }
                } else if (rk != BlockKind.ENCLOSURE) {
                    return fail(STRUCT_NO_ROOF, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
                }
            }
        }

        for (int s = -2; s <= 2; s++) {
            BlockPos pipePos = shift(coreFloor, front, back, left, right, s, 0).above(5);
            if (lookup.apply(pipePos) != BlockKind.BIO_PIPE) {
                return fail(STRUCT_NO_CONDUIT_BRIDGE, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
            }
            bridge.add(pipePos);
        }
        for (int d = 1; d <= 2; d++) {
            BlockPos stemPos = shift(coreFloor, front, back, left, right, 0, d).above(5);
            if (lookup.apply(stemPos) != BlockKind.BIO_PIPE) {
                return fail(STRUCT_NO_CONDUIT_BRIDGE, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
            }
            bridge.add(stemPos);
        }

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
                doors,
                bridge
        );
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
            List<BlockPos> bridge
    ) {
        return new LayoutMatch(code, coreFloor, leftBay, rightBay, leftHelmet, rightHelmet, leftArms, rightArms, front, doors, bridge);
    }

    public static String diagnosticMessage(int code) {
        return switch (code) {
            case STRUCT_VALID -> "Ready (1 subject in Bay A + 1 in Bay B)";
            case STRUCT_NO_FLOOR -> "Need 9x5 Casing/Glass Floor (Y+0)";
            case STRUCT_NO_WALLS -> "Need Sealed 9x5x3 Outer Walls (Y+1..Y+3)";
            case STRUCT_NO_DIVIDER -> "Need Center Glass/Casing Divider Between Bays";
            case STRUCT_NO_DOOR_A -> "Bay A (Left): Need Front Airlock Door";
            case STRUCT_NO_DOOR_B -> "Bay B (Right): Need Front Airlock Door";
            case STRUCT_NO_ARMS_A -> "Bay A (Left): Need 2x Restraint Arms Flanking Center";
            case STRUCT_NO_ARMS_B -> "Bay B (Right): Need 2x Restraint Arms Flanking Center";
            case STRUCT_NO_HELMET_A -> "Bay A (Left): Need Stasis Helmet Rig on Ceiling (Y+3)";
            case STRUCT_NO_HELMET_B -> "Bay B (Right): Need Stasis Helmet Rig on Ceiling (Y+3)";
            case STRUCT_NO_ROOF -> "Need Sealed 9x5 Roof (Y+4) with Pipe Ports";
            case STRUCT_NO_CONDUIT_BRIDGE -> "Need Overhead Bio-Pipe Bridge (Y+5) Linking Helmets & Controller";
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

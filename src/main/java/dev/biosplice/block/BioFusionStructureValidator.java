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
    public static final int STRUCT_NO_AIRLOCK = 3;
    public static final int STRUCT_NO_ROOF = 4;
    public static final int STRUCT_NO_CONDUIT_ARCH = 5;

    public enum BlockKind {
        OTHER,
        ENCLOSURE,
        AIRLOCK_DOOR,
        BIO_PIPE
    }

    public record LayoutMatch(
            int code,
            BlockPos coreFloorPos,
            BlockPos leftBayPos,
            BlockPos rightBayPos,
            Direction front,
            List<BlockPos> airlockDoors,
            List<BlockPos> conduitArch
    ) {}

    private BioFusionStructureValidator() {}

    public static LayoutMatch validate(BlockPos controllerPos, Direction front, Function<BlockPos, BlockKind> lookup) {
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();

        LayoutMatch fromLeft = evaluate(controllerPos, front, back, right, left, right, lookup);
        if (fromLeft.code() == STRUCT_VALID) {
            return fromLeft;
        }
        LayoutMatch fromRight = evaluate(controllerPos, front, back, left, left, right, lookup);
        if (fromRight.code() == STRUCT_VALID) {
            return fromRight;
        }
        return fromRight.code() > fromLeft.code() ? fromRight : fromLeft;
    }

    private static LayoutMatch evaluate(
            BlockPos controllerPos,
            Direction front,
            Direction back,
            Direction towardCoreSide,
            Direction left,
            Direction right,
            Function<BlockPos, BlockKind> lookup
    ) {
        BlockPos coreFloor = controllerPos.below().relative(towardCoreSide, 2).relative(back, 2);
        BlockPos leftBay = coreFloor.relative(left, 2).above(1);
        BlockPos rightBay = coreFloor.relative(right, 2).above(1);
        List<BlockPos> doors = new ArrayList<>();
        List<BlockPos> arch = new ArrayList<>();

        for (int s = -3; s <= 3; s++) {
            for (int d = -1; d <= 1; d++) {
                BlockPos floorPos = shift(coreFloor, front, back, left, right, s, d);
                if (lookup.apply(floorPos) != BlockKind.ENCLOSURE) {
                    return new LayoutMatch(STRUCT_NO_FLOOR, coreFloor, leftBay, rightBay, front, doors, arch);
                }
            }
        }

        for (int dy = 1; dy <= 2; dy++) {
            for (int s = -3; s <= 3; s++) {
                BlockPos backWall = shift(coreFloor, front, back, left, right, s, -1).above(dy);
                if (lookup.apply(backWall) != BlockKind.ENCLOSURE) {
                    return new LayoutMatch(STRUCT_NO_WALLS, coreFloor, leftBay, rightBay, front, doors, arch);
                }
                BlockPos frontWall = shift(coreFloor, front, back, left, right, s, 1).above(dy);
                BlockKind fk = lookup.apply(frontWall);
                if (fk == BlockKind.AIRLOCK_DOOR) {
                    doors.add(frontWall);
                } else if (fk != BlockKind.ENCLOSURE) {
                    return new LayoutMatch(STRUCT_NO_WALLS, coreFloor, leftBay, rightBay, front, doors, arch);
                }
            }
            for (int d = -1; d <= 1; d++) {
                BlockPos leftWall = shift(coreFloor, front, back, left, right, -3, d).above(dy);
                BlockPos rightWall = shift(coreFloor, front, back, left, right, 3, d).above(dy);
                if (lookup.apply(leftWall) != BlockKind.ENCLOSURE || lookup.apply(rightWall) != BlockKind.ENCLOSURE) {
                    return new LayoutMatch(STRUCT_NO_WALLS, coreFloor, leftBay, rightBay, front, doors, arch);
                }
            }
        }

        if (doors.isEmpty()) {
            return new LayoutMatch(STRUCT_NO_AIRLOCK, coreFloor, leftBay, rightBay, front, doors, arch);
        }

        for (int s = -3; s <= 3; s++) {
            for (int d = -1; d <= 1; d++) {
                BlockPos roofPos = shift(coreFloor, front, back, left, right, s, d).above(3);
                if (lookup.apply(roofPos) != BlockKind.ENCLOSURE) {
                    return new LayoutMatch(STRUCT_NO_ROOF, coreFloor, leftBay, rightBay, front, doors, arch);
                }
            }
        }

        for (int s = -2; s <= 2; s++) {
            BlockPos pipePos = shift(coreFloor, front, back, left, right, s, 0).above(4);
            if (lookup.apply(pipePos) != BlockKind.BIO_PIPE) {
                return new LayoutMatch(STRUCT_NO_CONDUIT_ARCH, coreFloor, leftBay, rightBay, front, doors, arch);
            }
            arch.add(pipePos);
        }

        return new LayoutMatch(STRUCT_VALID, coreFloor, leftBay, rightBay, front, doors, arch);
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

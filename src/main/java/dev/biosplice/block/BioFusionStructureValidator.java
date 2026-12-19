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

        LayoutMatch floorCenter = evaluate(controllerPos.relative(back, 3), front, back, left, right, lookup);
        if (floorCenter.code() == STRUCT_VALID) {
            return floorCenter;
        }
        LayoutMatch elevatedCenter = evaluate(controllerPos.below().relative(back, 3), front, back, left, right, lookup);
        if (elevatedCenter.code() == STRUCT_VALID) {
            return elevatedCenter;
        }
        return elevatedCenter.code() > floorCenter.code() ? elevatedCenter : floorCenter;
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
        List<BlockPos> doors = new ArrayList<>();
        List<BlockPos> arch = new ArrayList<>();

        for (int s = -4; s <= 4; s++) {
            for (int d = -2; d <= 2; d++) {
                BlockPos floorPos = shift(coreFloor, front, back, left, right, s, d);
                BlockKind k = lookup.apply(floorPos);
                if (k != BlockKind.ENCLOSURE && !(d == 2 && k == BlockKind.AIRLOCK_DOOR)) {
                    return new LayoutMatch(STRUCT_NO_FLOOR, coreFloor, leftBay, rightBay, front, doors, arch);
                }
            }
        }

        for (int dy = 1; dy <= 3; dy++) {
            for (int s = -4; s <= 4; s++) {
                BlockPos backWall = shift(coreFloor, front, back, left, right, s, -2).above(dy);
                if (lookup.apply(backWall) != BlockKind.ENCLOSURE) {
                    return new LayoutMatch(STRUCT_NO_WALLS, coreFloor, leftBay, rightBay, front, doors, arch);
                }
                BlockPos frontWall = shift(coreFloor, front, back, left, right, s, 2).above(dy);
                BlockKind fk = lookup.apply(frontWall);
                if (fk == BlockKind.AIRLOCK_DOOR) {
                    doors.add(frontWall);
                } else if (fk != BlockKind.ENCLOSURE) {
                    return new LayoutMatch(STRUCT_NO_WALLS, coreFloor, leftBay, rightBay, front, doors, arch);
                }
            }
            for (int d = -2; d <= 2; d++) {
                BlockPos leftWall = shift(coreFloor, front, back, left, right, -4, d).above(dy);
                BlockPos rightWall = shift(coreFloor, front, back, left, right, 4, d).above(dy);
                if (lookup.apply(leftWall) != BlockKind.ENCLOSURE || lookup.apply(rightWall) != BlockKind.ENCLOSURE) {
                    return new LayoutMatch(STRUCT_NO_WALLS, coreFloor, leftBay, rightBay, front, doors, arch);
                }
            }
        }

        if (doors.isEmpty()) {
            return new LayoutMatch(STRUCT_NO_AIRLOCK, coreFloor, leftBay, rightBay, front, doors, arch);
        }

        for (int s = -4; s <= 4; s++) {
            for (int d = -2; d <= 2; d++) {
                BlockPos roofPos = shift(coreFloor, front, back, left, right, s, d).above(4);
                if (lookup.apply(roofPos) != BlockKind.ENCLOSURE) {
                    return new LayoutMatch(STRUCT_NO_ROOF, coreFloor, leftBay, rightBay, front, doors, arch);
                }
            }
        }

        for (int s = -2; s <= 2; s++) {
            BlockPos pipePos = shift(coreFloor, front, back, left, right, s, 0).above(5);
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

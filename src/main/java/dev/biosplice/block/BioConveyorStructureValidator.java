package dev.biosplice.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.function.Function;

public final class BioConveyorStructureValidator {
    public static final int STRUCT_VALID = 0;
    public static final int STRUCT_NO_BOOTH_CORE = 1;
    public static final int STRUCT_NO_BOOTH_WALLS = 2;
    public static final int STRUCT_NO_BELT = 3;
    public static final int STRUCT_NO_GATE = 4;
    public static final int STRUCT_NO_ARMS = 5;

    public enum BlockKind {
        OTHER,
        BOOTH_CORE,
        ENCLOSURE,
        CONVEYOR_BELT,
        INTAKE_GATE,
        EMITTER_ARM
    }

    public sealed interface ArmSlot permits ArmSlot.Missing, ArmSlot.Located {
        enum Missing implements ArmSlot { INSTANCE }
        record Located(BlockPos pos) implements ArmSlot {}
    }

    public record LayoutMatch(
            int code,
            boolean largeBooth,
            BlockPos boothCore,
            BlockPos gatePos,
            Direction trackToIntake,
            ArmSlot leftArm,
            ArmSlot rightArm
    ) {}

    private BioConveyorStructureValidator() {}

    public static LayoutMatch validate(BlockPos controllerPos, Direction front, Function<BlockPos, BlockKind> lookup) {
        Direction back = front.getOpposite();
        Direction left = front.getCounterClockWise();
        Direction right = front.getClockWise();

        LayoutMatch largeLeft = evaluateLargeBooth(controllerPos, front, back, left, lookup);
        if (largeLeft.code() == STRUCT_VALID) {
            return largeLeft;
        }
        LayoutMatch largeRight = evaluateLargeBooth(controllerPos, front, back, right, lookup);
        if (largeRight.code() == STRUCT_VALID) {
            return largeRight;
        }
        LayoutMatch compact = evaluateCompactBooth(controllerPos, back, left, right, lookup);
        if (compact.code() == STRUCT_VALID) {
            return compact;
        }
        return pickBestIncomplete(largeLeft, largeRight, compact);
    }

    private static LayoutMatch pickBestIncomplete(LayoutMatch a, LayoutMatch b, LayoutMatch c) {
        LayoutMatch best = a;
        if (b.code() > best.code()) {
            best = b;
        }
        if (c.code() > best.code()) {
            best = c;
        }
        return best;
    }

    private static LayoutMatch evaluateLargeBooth(
            BlockPos controllerPos,
            Direction front,
            Direction back,
            Direction centerSide,
            Function<BlockPos, BlockKind> lookup
    ) {
        BlockPos boothCore = controllerPos.below().relative(centerSide, 2).relative(back, 2);
        BlockPos gate = boothCore.relative(front, 4);
        if (lookup.apply(boothCore) != BlockKind.BOOTH_CORE) {
            return new LayoutMatch(STRUCT_NO_BOOTH_CORE, true, boothCore, gate, front, ArmSlot.Missing.INSTANCE, ArmSlot.Missing.INSTANCE);
        }
        Direction sideA = front.getCounterClockWise();
        Direction sideB = front.getClockWise();
        if (!isLargeBoothEnclosed(boothCore, front, back, sideA, sideB, lookup)) {
            return new LayoutMatch(STRUCT_NO_BOOTH_WALLS, true, boothCore, gate, front, ArmSlot.Missing.INSTANCE, ArmSlot.Missing.INSTANCE);
        }
        if (lookup.apply(boothCore.relative(front, 1)) != BlockKind.CONVEYOR_BELT
                || lookup.apply(boothCore.relative(front, 2)) != BlockKind.CONVEYOR_BELT
                || lookup.apply(boothCore.relative(front, 3)) != BlockKind.CONVEYOR_BELT) {
            return new LayoutMatch(STRUCT_NO_BELT, true, boothCore, gate, front, ArmSlot.Missing.INSTANCE, ArmSlot.Missing.INSTANCE);
        }
        if (lookup.apply(gate) != BlockKind.INTAKE_GATE) {
            return new LayoutMatch(STRUCT_NO_GATE, true, boothCore, gate, front, ArmSlot.Missing.INSTANCE, ArmSlot.Missing.INSTANCE);
        }
        ArmSlot foundLeft = findArmRelative(boothCore, front, sideA, 0, 3, lookup);
        ArmSlot foundRight = findArmRelative(boothCore, front, sideB, 0, 3, lookup);
        if (foundLeft instanceof ArmSlot.Missing || foundRight instanceof ArmSlot.Missing) {
            return new LayoutMatch(STRUCT_NO_ARMS, true, boothCore, gate, front, foundLeft, foundRight);
        }
        return new LayoutMatch(STRUCT_VALID, true, boothCore, gate, front, foundLeft, foundRight);
    }

    private static boolean isLargeBoothEnclosed(
            BlockPos boothCore,
            Direction front,
            Direction back,
            Direction sideA,
            Direction sideB,
            Function<BlockPos, BlockKind> lookup
    ) {
        for (int s = -2; s <= 2; s++) {
            BlockPos backBase = shiftSide(boothCore.relative(back, 1), sideA, sideB, s);
            if (lookup.apply(backBase.above(1)) != BlockKind.ENCLOSURE
                    || lookup.apply(backBase.above(2)) != BlockKind.ENCLOSURE) {
                return false;
            }
            for (int r = -1; r <= 1; r++) {
                BlockPos row = r < 0 ? boothCore.relative(back, 1) : (r > 0 ? boothCore.relative(front, 1) : boothCore);
                BlockPos roofBase = shiftSide(row, sideA, sideB, s);
                if (lookup.apply(roofBase.above(3)) != BlockKind.ENCLOSURE) {
                    return false;
                }
            }
        }
        for (int r = 0; r <= 1; r++) {
            BlockPos rowBase = r == 0 ? boothCore : boothCore.relative(front, 1);
            for (int dy = 1; dy <= 2; dy++) {
                if (lookup.apply(rowBase.relative(sideA, 2).above(dy)) != BlockKind.ENCLOSURE
                        || lookup.apply(rowBase.relative(sideB, 2).above(dy)) != BlockKind.ENCLOSURE) {
                    return false;
                }
            }
        }
        return true;
    }

    private static BlockPos shiftSide(BlockPos base, Direction negDir, Direction posDir, int offset) {
        if (offset < 0) {
            return base.relative(negDir, -offset);
        }
        if (offset > 0) {
            return base.relative(posDir, offset);
        }
        return base;
    }

    private static LayoutMatch evaluateCompactBooth(
            BlockPos controllerPos,
            Direction back,
            Direction left,
            Direction right,
            Function<BlockPos, BlockKind> lookup
    ) {
        BlockPos boothCore = controllerPos.relative(back, 1);
        BlockPos gate = controllerPos.relative(back, 5);
        if (lookup.apply(boothCore) != BlockKind.BOOTH_CORE) {
            return new LayoutMatch(STRUCT_NO_BOOTH_CORE, false, boothCore, gate, back, ArmSlot.Missing.INSTANCE, ArmSlot.Missing.INSTANCE);
        }
        if (lookup.apply(boothCore.relative(left).above()) != BlockKind.ENCLOSURE
                || lookup.apply(boothCore.relative(right).above()) != BlockKind.ENCLOSURE
                || lookup.apply(controllerPos.above()) != BlockKind.ENCLOSURE
                || lookup.apply(boothCore.above(2)) != BlockKind.ENCLOSURE) {
            return new LayoutMatch(STRUCT_NO_BOOTH_WALLS, false, boothCore, gate, back, ArmSlot.Missing.INSTANCE, ArmSlot.Missing.INSTANCE);
        }
        if (lookup.apply(controllerPos.relative(back, 2)) != BlockKind.CONVEYOR_BELT
                || lookup.apply(controllerPos.relative(back, 3)) != BlockKind.CONVEYOR_BELT
                || lookup.apply(controllerPos.relative(back, 4)) != BlockKind.CONVEYOR_BELT) {
            return new LayoutMatch(STRUCT_NO_BELT, false, boothCore, gate, back, ArmSlot.Missing.INSTANCE, ArmSlot.Missing.INSTANCE);
        }
        if (lookup.apply(gate) != BlockKind.INTAKE_GATE) {
            return new LayoutMatch(STRUCT_NO_GATE, false, boothCore, gate, back, ArmSlot.Missing.INSTANCE, ArmSlot.Missing.INSTANCE);
        }
        ArmSlot foundLeft = findArmRelative(boothCore, back, left, 0, 3, lookup);
        ArmSlot foundRight = findArmRelative(boothCore, back, right, 0, 3, lookup);
        if (foundLeft instanceof ArmSlot.Missing || foundRight instanceof ArmSlot.Missing) {
            return new LayoutMatch(STRUCT_NO_ARMS, false, boothCore, gate, back, foundLeft, foundRight);
        }
        return new LayoutMatch(STRUCT_VALID, false, boothCore, gate, back, foundLeft, foundRight);
    }

    private static ArmSlot findArmRelative(
            BlockPos boothCore,
            Direction trackDir,
            Direction side,
            int minDist,
            int maxDist,
            Function<BlockPos, BlockKind> lookup
    ) {
        for (int dist = minDist; dist <= maxDist; dist++) {
            for (int dy = 1; dy >= 0; dy--) {
                BlockPos candidate = boothCore.relative(trackDir, dist).relative(side, 1).above(dy);
                if (lookup.apply(candidate) == BlockKind.EMITTER_ARM) {
                    return new ArmSlot.Located(candidate);
                }
            }
        }
        return ArmSlot.Missing.INSTANCE;
    }
}

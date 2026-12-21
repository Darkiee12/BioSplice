package dev.biosplice.drone;

import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.function.Function;

public final class DroneConstructValidator {
    private DroneConstructValidator() {
    }

    public enum BlockKind {
        LAB_CASING,
        RESTRAINT_ARM,
        STASIS_HELMET_RIG,
        OTHER
    }

    public enum Axis2D {
        X,
        Z
    }

    public sealed interface MatchResult permits MatchResult.Matched, MatchResult.NotMatched {
        record Matched(
                BlockPos headPos,
                BlockPos bodyPos,
                BlockPos armA,
                BlockPos armB,
                Axis2D axis
        ) implements MatchResult {
            public List<BlockPos> allBlocks() {
                return List.of(headPos, bodyPos, armA, armB);
            }
        }

        record NotMatched() implements MatchResult {
        }
    }

    public static MatchResult matchFromHead(BlockPos headPos, Function<BlockPos, BlockKind> reader) {
        if (reader.apply(headPos) != BlockKind.STASIS_HELMET_RIG) {
            return new MatchResult.NotMatched();
        }
        BlockPos bodyPos = headPos.below();
        if (reader.apply(bodyPos) != BlockKind.LAB_CASING) {
            return new MatchResult.NotMatched();
        }
        BlockPos west = bodyPos.west();
        BlockPos east = bodyPos.east();
        if (reader.apply(west) == BlockKind.RESTRAINT_ARM && reader.apply(east) == BlockKind.RESTRAINT_ARM) {
            return new MatchResult.Matched(headPos.immutable(), bodyPos.immutable(), west.immutable(), east.immutable(), Axis2D.X);
        }
        BlockPos north = bodyPos.north();
        BlockPos south = bodyPos.south();
        if (reader.apply(north) == BlockKind.RESTRAINT_ARM && reader.apply(south) == BlockKind.RESTRAINT_ARM) {
            return new MatchResult.Matched(headPos.immutable(), bodyPos.immutable(), north.immutable(), south.immutable(), Axis2D.Z);
        }
        return new MatchResult.NotMatched();
    }
}

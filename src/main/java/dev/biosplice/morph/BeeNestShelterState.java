package dev.biosplice.morph;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class BeeNestShelterState {
    public static final int MAX_HIVE_OCCUPANTS = 3;
    public static final int HEAL_INTERVAL_TICKS = 40;
    public static final int HONEY_DEPOSIT_TICKS = 200;

    private BeeNestShelterState() {}

    public sealed interface HiveKind permits HiveKind.BeeNest, HiveKind.Beehive, HiveKind.Custom {
        String displayName();

        static HiveKind fromBlock(Block block) {
            if (block == Blocks.BEEHIVE) {
                return Beehive.INSTANCE;
            }
            if (block == Blocks.BEE_NEST) {
                return BeeNest.INSTANCE;
            }
            return new Custom(block.getName().getString());
        }

        enum BeeNest implements HiveKind {
            INSTANCE;

            @Override
            public String displayName() {
                return "Bee Nest";
            }
        }

        enum Beehive implements HiveKind {
            INSTANCE;

            @Override
            public String displayName() {
                return "Beehive";
            }
        }

        record Custom(String displayName) implements HiveKind {
            public Custom {
                displayName = displayName.isBlank() ? "Beehive" : displayName;
            }
        }
    }

    public record HiveOccupancy(int storedBees, int shelteredPlayers, int capacity) {
        public HiveOccupancy {
            storedBees = Math.max(0, storedBees);
            shelteredPlayers = Math.max(0, shelteredPlayers);
            capacity = Math.max(1, capacity);
        }

        public static HiveOccupancy of(int storedBees, int shelteredPlayers) {
            return new HiveOccupancy(storedBees, shelteredPlayers, MAX_HIVE_OCCUPANTS);
        }

        public int total() {
            return storedBees + shelteredPlayers;
        }

        public int remaining() {
            return Math.max(0, capacity - total());
        }

        public boolean isFull() {
            return total() >= capacity;
        }

        public HiveOccupancy withAdditionalPlayer() {
            return new HiveOccupancy(storedBees, shelteredPlayers + 1, capacity);
        }

        public String formattedFraction() {
            return total() + "/" + capacity;
        }
    }

    public enum DeniedReason {
        NOT_BEE_MORPH,
        ALREADY_SHELTERED,
        HIVE_FULL,
        ON_FIRE,
        SPECTATOR
    }

    public sealed interface EntryEligibility permits EntryEligibility.Allowed, EntryEligibility.Denied {
        record Allowed(HiveKind hiveKind, HiveOccupancy nextOccupancy) implements EntryEligibility {}

        record Denied(HiveKind hiveKind, DeniedReason reason, HiveOccupancy occupancy) implements EntryEligibility {}
    }

    public sealed interface ShelterSession permits ShelterSession.Outside, ShelterSession.Inside {
        enum Outside implements ShelterSession {
            INSTANCE
        }

        record Inside(
                ResourceKey<Level> dimension,
                BlockPos hivePos,
                HiveKind hiveKind,
                Vec3 entryPos,
                int ticksInside,
                boolean honeyDeposited
        ) implements ShelterSession {
            public Inside {
                hivePos = hivePos.immutable();
                ticksInside = Math.max(0, ticksInside);
            }
        }
    }

    public enum EjectReason {
        PLAYER_EXITED,
        HIVE_BROKEN,
        UNMORPHED,
        HIVE_BURNING,
        DIMENSION_CHANGED
    }

    public sealed interface TickOutcome permits TickOutcome.Continue, TickOutcome.Eject {
        record Continue(ShelterSession.Inside next, boolean shouldHeal, boolean shouldDepositHoney) implements TickOutcome {}

        record Eject(EjectReason reason, Vec3 exitPos) implements TickOutcome {}
    }

    public static EntryEligibility evaluateEntry(
            HiveKind hiveKind,
            boolean isBeeMorph,
            boolean alreadySheltered,
            HiveOccupancy occupancy,
            boolean onFire,
            boolean spectator
    ) {
        if (spectator) {
            return new EntryEligibility.Denied(hiveKind, DeniedReason.SPECTATOR, occupancy);
        }
        if (!isBeeMorph) {
            return new EntryEligibility.Denied(hiveKind, DeniedReason.NOT_BEE_MORPH, occupancy);
        }
        if (alreadySheltered) {
            return new EntryEligibility.Denied(hiveKind, DeniedReason.ALREADY_SHELTERED, occupancy);
        }
        if (onFire) {
            return new EntryEligibility.Denied(hiveKind, DeniedReason.ON_FIRE, occupancy);
        }
        if (occupancy.isFull()) {
            return new EntryEligibility.Denied(hiveKind, DeniedReason.HIVE_FULL, occupancy);
        }
        return new EntryEligibility.Allowed(hiveKind, occupancy.withAdditionalPlayer());
    }

    public static TickOutcome step(
            ShelterSession.Inside current,
            boolean stillBeeMorph,
            boolean hiveIntact,
            boolean hiveBurning,
            boolean wantsExit,
            boolean sameDimension,
            Vec3 safeExitPos
    ) {
        if (!sameDimension) {
            return new TickOutcome.Eject(EjectReason.DIMENSION_CHANGED, safeExitPos);
        }
        if (!hiveIntact) {
            return new TickOutcome.Eject(EjectReason.HIVE_BROKEN, safeExitPos);
        }
        if (!stillBeeMorph) {
            return new TickOutcome.Eject(EjectReason.UNMORPHED, safeExitPos);
        }
        if (hiveBurning) {
            return new TickOutcome.Eject(EjectReason.HIVE_BURNING, safeExitPos);
        }
        if (wantsExit && current.ticksInside() >= 6) {
            return new TickOutcome.Eject(EjectReason.PLAYER_EXITED, safeExitPos);
        }
        int nextTicks = current.ticksInside() + 1;
        boolean shouldHeal = nextTicks % HEAL_INTERVAL_TICKS == 0;
        boolean shouldDeposit = !current.honeyDeposited() && nextTicks >= HONEY_DEPOSIT_TICKS;
        ShelterSession.Inside next = new ShelterSession.Inside(
                current.dimension(),
                current.hivePos(),
                current.hiveKind(),
                current.entryPos(),
                nextTicks,
                current.honeyDeposited() || shouldDeposit
        );
        return new TickOutcome.Continue(next, shouldHeal, shouldDeposit);
    }

    public static Vec3 computeExitPosition(BlockPos hivePos, Direction facing) {
        BlockPos front = hivePos.relative(facing);
        return new Vec3(front.getX() + 0.5, front.getY() + 0.15, front.getZ() + 0.5);
    }
}

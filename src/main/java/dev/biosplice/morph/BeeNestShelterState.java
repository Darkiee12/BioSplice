package dev.biosplice.morph;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class BeeNestShelterState {
    public static final int MAX_HIVE_OCCUPANTS = 3;
    public static final int HEAL_INTERVAL_TICKS = 40;
    public static final int HONEY_DEPOSIT_TICKS = 200;

    private BeeNestShelterState() {}

    public enum DeniedReason {
        NOT_BEE_MORPH,
        ALREADY_SHELTERED,
        HIVE_FULL,
        ON_FIRE,
        SPECTATOR
    }

    public sealed interface EntryEligibility permits EntryEligibility.Allowed, EntryEligibility.Denied {
        enum Allowed implements EntryEligibility {
            INSTANCE
        }

        record Denied(DeniedReason reason) implements EntryEligibility {}
    }

    public sealed interface ShelterSession permits ShelterSession.Outside, ShelterSession.Inside {
        enum Outside implements ShelterSession {
            INSTANCE
        }

        record Inside(
                ResourceKey<Level> dimension,
                BlockPos hivePos,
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
            boolean isBeeMorph,
            boolean alreadySheltered,
            int existingBeeOccupants,
            int shelteredPlayersInHive,
            boolean onFire,
            boolean spectator
    ) {
        if (spectator) {
            return new EntryEligibility.Denied(DeniedReason.SPECTATOR);
        }
        if (!isBeeMorph) {
            return new EntryEligibility.Denied(DeniedReason.NOT_BEE_MORPH);
        }
        if (alreadySheltered) {
            return new EntryEligibility.Denied(DeniedReason.ALREADY_SHELTERED);
        }
        if (onFire) {
            return new EntryEligibility.Denied(DeniedReason.ON_FIRE);
        }
        int totalOccupants = Math.max(0, existingBeeOccupants) + Math.max(0, shelteredPlayersInHive);
        if (totalOccupants >= MAX_HIVE_OCCUPANTS) {
            return new EntryEligibility.Denied(DeniedReason.HIVE_FULL);
        }
        return EntryEligibility.Allowed.INSTANCE;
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

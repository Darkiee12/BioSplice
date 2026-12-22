package dev.biosplice;

import dev.biosplice.morph.BeeNestShelterState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BeeNestShelterStateTest {
    @Test
    void evaluateEntryChecksMorphCapacityFireAndSpectator() {
        assertEquals(
                BeeNestShelterState.EntryEligibility.Allowed.INSTANCE,
                BeeNestShelterState.evaluateEntry(true, false, 1, 1, false, false)
        );
        assertEquals(
                new BeeNestShelterState.EntryEligibility.Denied(BeeNestShelterState.DeniedReason.NOT_BEE_MORPH),
                BeeNestShelterState.evaluateEntry(false, false, 0, 0, false, false)
        );
        assertEquals(
                new BeeNestShelterState.EntryEligibility.Denied(BeeNestShelterState.DeniedReason.HIVE_FULL),
                BeeNestShelterState.evaluateEntry(true, false, 2, 1, false, false)
        );
        assertEquals(
                new BeeNestShelterState.EntryEligibility.Denied(BeeNestShelterState.DeniedReason.ON_FIRE),
                BeeNestShelterState.evaluateEntry(true, false, 0, 0, true, false)
        );
        assertEquals(
                new BeeNestShelterState.EntryEligibility.Denied(BeeNestShelterState.DeniedReason.SPECTATOR),
                BeeNestShelterState.evaluateEntry(true, false, 0, 0, false, true)
        );
    }

    @Test
    void stepHealsDepositsHoneyAndEjectsSafely() {
        BlockPos hive = new BlockPos(10, 65, -4);
        Vec3 entry = new Vec3(10.5, 65.0, -2.5);
        Vec3 exit = BeeNestShelterState.computeExitPosition(hive, Direction.SOUTH);
        assertEquals(10.5, exit.x, 1e-6);
        assertEquals(-2.5, exit.z, 1e-6);

        BeeNestShelterState.ShelterSession.Inside inside =
                new BeeNestShelterState.ShelterSession.Inside(ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("overworld")), hive, entry, BeeNestShelterState.HEAL_INTERVAL_TICKS - 1, false);
        BeeNestShelterState.TickOutcome healTick = BeeNestShelterState.step(inside, true, true, false, false, true, exit);
        BeeNestShelterState.TickOutcome.Continue cont = assertInstanceOf(BeeNestShelterState.TickOutcome.Continue.class, healTick);
        assertTrue(cont.shouldHeal());
        assertFalse(cont.shouldDepositHoney());

        BeeNestShelterState.ShelterSession.Inside nearHoney =
                new BeeNestShelterState.ShelterSession.Inside(ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("overworld")), hive, entry, BeeNestShelterState.HONEY_DEPOSIT_TICKS - 1, false);
        BeeNestShelterState.TickOutcome honeyTick = BeeNestShelterState.step(nearHoney, true, true, false, false, true, exit);
        BeeNestShelterState.TickOutcome.Continue honeyCont = assertInstanceOf(BeeNestShelterState.TickOutcome.Continue.class, honeyTick);
        assertTrue(honeyCont.shouldDepositHoney());
        assertTrue(honeyCont.next().honeyDeposited());

        BeeNestShelterState.TickOutcome sneakExit = BeeNestShelterState.step(honeyCont.next(), true, true, false, true, true, exit);
        BeeNestShelterState.TickOutcome.Eject eject = assertInstanceOf(BeeNestShelterState.TickOutcome.Eject.class, sneakExit);
        assertEquals(BeeNestShelterState.EjectReason.PLAYER_EXITED, eject.reason());
        assertEquals(exit, eject.exitPos());

        BeeNestShelterState.TickOutcome brokenExit = BeeNestShelterState.step(honeyCont.next(), true, false, false, false, true, entry);
        BeeNestShelterState.TickOutcome.Eject broken = assertInstanceOf(BeeNestShelterState.TickOutcome.Eject.class, brokenExit);
        assertEquals(BeeNestShelterState.EjectReason.HIVE_BROKEN, broken.reason());
    }
}

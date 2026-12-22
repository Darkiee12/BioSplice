package dev.biosplice;

import dev.biosplice.morph.BeeNestShelterState;
import dev.biosplice.morph.BeeStingState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BeeNestShelterStateTest {
    @Test
    void hiveOccupancyTracksCapacityAndFormatsFractions() {
        BeeNestShelterState.HiveOccupancy open = BeeNestShelterState.HiveOccupancy.of(1, 1);
        assertEquals(2, open.total());
        assertEquals(1, open.remaining());
        assertFalse(open.isFull());
        assertEquals("2/3", open.formattedFraction());

        BeeNestShelterState.HiveOccupancy full = open.withAdditionalPlayer();
        assertEquals(3, full.total());
        assertEquals(0, full.remaining());
        assertTrue(full.isFull());
        assertEquals("3/3", full.formattedFraction());

        BeeNestShelterState.HiveOccupancy clamped = BeeNestShelterState.HiveOccupancy.of(-2, -1);
        assertEquals(0, clamped.total());
        assertEquals(3, clamped.remaining());
    }

    @Test
    void hiveKindDistinguishesBeeNestBeehiveAndCustom() {
        assertEquals("Bee Nest", BeeNestShelterState.HiveKind.BeeNest.INSTANCE.displayName());
        assertEquals("Beehive", BeeNestShelterState.HiveKind.Beehive.INSTANCE.displayName());
        assertEquals("Oak Hive", new BeeNestShelterState.HiveKind.Custom("Oak Hive").displayName());
        assertEquals("Beehive", new BeeNestShelterState.HiveKind.Custom("   ").displayName());
    }

    @Test
    void evaluateEntryChecksMorphCapacityFireAndSpectator() {
        BeeNestShelterState.HiveOccupancy twoOfThree = BeeNestShelterState.HiveOccupancy.of(1, 1);
        BeeNestShelterState.HiveOccupancy threeOfThree = BeeNestShelterState.HiveOccupancy.of(2, 1);
        BeeNestShelterState.HiveOccupancy empty = BeeNestShelterState.HiveOccupancy.of(0, 0);

        assertEquals(
                new BeeNestShelterState.EntryEligibility.Allowed(
                        BeeNestShelterState.HiveKind.Beehive.INSTANCE,
                        BeeNestShelterState.HiveOccupancy.of(1, 2)
                ),
                BeeNestShelterState.evaluateEntry(
                        BeeNestShelterState.HiveKind.Beehive.INSTANCE,
                        true,
                        false,
                        twoOfThree,
                        false,
                        false
                )
        );
        assertEquals(
                new BeeNestShelterState.EntryEligibility.Denied(
                        BeeNestShelterState.HiveKind.BeeNest.INSTANCE,
                        BeeNestShelterState.DeniedReason.NOT_BEE_MORPH,
                        empty
                ),
                BeeNestShelterState.evaluateEntry(
                        BeeNestShelterState.HiveKind.BeeNest.INSTANCE,
                        false,
                        false,
                        empty,
                        false,
                        false
                )
        );
        assertEquals(
                new BeeNestShelterState.EntryEligibility.Denied(
                        BeeNestShelterState.HiveKind.Beehive.INSTANCE,
                        BeeNestShelterState.DeniedReason.HIVE_FULL,
                        threeOfThree
                ),
                BeeNestShelterState.evaluateEntry(
                        BeeNestShelterState.HiveKind.Beehive.INSTANCE,
                        true,
                        false,
                        threeOfThree,
                        false,
                        false
                )
        );
        assertEquals(
                new BeeNestShelterState.EntryEligibility.Denied(
                        BeeNestShelterState.HiveKind.BeeNest.INSTANCE,
                        BeeNestShelterState.DeniedReason.ON_FIRE,
                        empty
                ),
                BeeNestShelterState.evaluateEntry(
                        BeeNestShelterState.HiveKind.BeeNest.INSTANCE,
                        true,
                        false,
                        empty,
                        true,
                        false
                )
        );
        assertEquals(
                new BeeNestShelterState.EntryEligibility.Denied(
                        BeeNestShelterState.HiveKind.BeeNest.INSTANCE,
                        BeeNestShelterState.DeniedReason.SPECTATOR,
                        empty
                ),
                BeeNestShelterState.evaluateEntry(
                        BeeNestShelterState.HiveKind.BeeNest.INSTANCE,
                        true,
                        false,
                        empty,
                        false,
                        true
                )
        );
    }

    @Test
    void stepHealsDepositsHoneyPreservesHiveKindAndEjectsSafely() {
        BlockPos hive = new BlockPos(10, 65, -4);
        Vec3 entry = new Vec3(10.5, 65.0, -2.5);
        Vec3 exit = BeeNestShelterState.computeExitPosition(hive, Direction.SOUTH);
        assertEquals(10.5, exit.x, 1e-6);
        assertEquals(-2.5, exit.z, 1e-6);
        ResourceKey<Level> overworld = ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("overworld"));

        BeeNestShelterState.ShelterSession.Inside inside = new BeeNestShelterState.ShelterSession.Inside(
                overworld,
                hive,
                BeeNestShelterState.HiveKind.Beehive.INSTANCE,
                entry,
                BeeNestShelterState.HEAL_INTERVAL_TICKS - 1,
                false
        );
        BeeNestShelterState.TickOutcome healTick = BeeNestShelterState.step(inside, true, true, false, false, true, exit);
        BeeNestShelterState.TickOutcome.Continue cont = assertInstanceOf(BeeNestShelterState.TickOutcome.Continue.class, healTick);
        assertTrue(cont.shouldHeal());
        assertFalse(cont.shouldDepositHoney());
        assertEquals(BeeNestShelterState.HiveKind.Beehive.INSTANCE, cont.next().hiveKind());

        BeeNestShelterState.ShelterSession.Inside nearHoney = new BeeNestShelterState.ShelterSession.Inside(
                overworld,
                hive,
                BeeNestShelterState.HiveKind.Beehive.INSTANCE,
                entry,
                BeeNestShelterState.HONEY_DEPOSIT_TICKS - 1,
                false
        );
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

    @Test
    void beeStingAppliesDifficultyScaledPoisonOnlyOnDirectUnblockedMeleeHits() {
        assertEquals(
                new BeeStingState.StingOutcome.ApplyPoison(BeeStingState.EASY_POISON_TICKS, 0, true),
                BeeStingState.evaluateSting(true, true, false, false, true, false, 2.0f, Difficulty.EASY)
        );
        assertEquals(
                new BeeStingState.StingOutcome.ApplyPoison(BeeStingState.NORMAL_POISON_TICKS, 0, true),
                BeeStingState.evaluateSting(true, true, false, false, true, false, 2.0f, Difficulty.NORMAL)
        );
        assertEquals(
                new BeeStingState.StingOutcome.ApplyPoison(BeeStingState.HARD_POISON_TICKS, 0, true),
                BeeStingState.evaluateSting(true, true, false, false, true, false, 2.0f, Difficulty.HARD)
        );
        assertEquals(
                BeeStingState.StingOutcome.None.INSTANCE,
                BeeStingState.evaluateSting(false, true, false, false, true, false, 2.0f, Difficulty.NORMAL)
        );
        assertEquals(
                BeeStingState.StingOutcome.None.INSTANCE,
                BeeStingState.evaluateSting(true, false, false, false, true, false, 2.0f, Difficulty.NORMAL)
        );
        assertEquals(
                BeeStingState.StingOutcome.None.INSTANCE,
                BeeStingState.evaluateSting(true, true, true, false, true, false, 2.0f, Difficulty.NORMAL)
        );
        assertEquals(
                BeeStingState.StingOutcome.None.INSTANCE,
                BeeStingState.evaluateSting(true, true, false, true, true, false, 2.0f, Difficulty.NORMAL)
        );
        assertEquals(
                BeeStingState.StingOutcome.None.INSTANCE,
                BeeStingState.evaluateSting(true, true, false, false, true, true, 2.0f, Difficulty.NORMAL)
        );
        assertEquals(
                BeeStingState.StingOutcome.None.INSTANCE,
                BeeStingState.evaluateSting(true, true, false, false, true, false, 0.0f, Difficulty.NORMAL)
        );
    }
}

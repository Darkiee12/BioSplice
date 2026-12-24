package dev.biosplice;

import dev.biosplice.domain.containment.BlockPosKey;
import dev.biosplice.domain.containment.BoundForm;
import dev.biosplice.domain.containment.ContainmentExitReason;
import dev.biosplice.domain.containment.ContainmentLedger;
import dev.biosplice.domain.containment.ContainmentState;
import dev.biosplice.domain.containment.CopperStatuePose;
import dev.biosplice.domain.containment.IncubationRules;
import dev.biosplice.domain.containment.IncubationSpecies;
import dev.biosplice.domain.containment.ItemizedCarrier;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContainmentAndIncubationTest {
    @Test
    void rejectsStaleOrDuplicatedContainmentTokens() {
        ContainmentLedger ledger = new ContainmentLedger();
        UUID playerId = UUID.randomUUID();
        BlockPosKey pos = new BlockPosKey("minecraft:overworld", 10, 64, -5);

        ContainmentState.WorldBound first = ledger.bindToBlock(
                playerId,
                pos,
                new BoundForm.CopperStatue(CopperStatuePose.STANDING, 3, false),
                100L
        );
        ContainmentState.Itemized itemized = ledger.itemize(
                playerId,
                new ItemizedCarrier.CopperStatueItem(CopperStatuePose.STANDING, 3, false),
                120L
        );

        assertEquals(2L, itemized.token().generation());
        assertInstanceOf(
                ContainmentLedger.ReleaseResult.Rejected.class,
                ledger.releaseWithToken(first.token(), ContainmentExitReason.PLACED_FROM_ITEM)
        );
        assertInstanceOf(
                ContainmentLedger.ReleaseResult.Released.class,
                ledger.releaseWithToken(itemized.token(), ContainmentExitReason.PLACED_FROM_ITEM)
        );
        assertEquals(ContainmentState.Active.INSTANCE, ledger.stateOf(playerId));
    }

    @Test
    void disconnectPolicyPersistsEggsAndEjectsInfestedStone() {
        ContainmentLedger ledger = new ContainmentLedger();
        UUID turtlePlayer = UUID.randomUUID();
        UUID silverfishPlayer = UUID.randomUUID();

        ledger.bindToBlock(
                turtlePlayer,
                new BlockPosKey("minecraft:overworld", 1, 64, 1),
                IncubationRules.start(IncubationSpecies.TURTLE_EGG, false, false),
                10L
        );
        ledger.bindToBlock(
                silverfishPlayer,
                new BlockPosKey("minecraft:overworld", 2, 64, 2),
                new BoundForm.InfestedStone("minecraft:stone"),
                10L
        );

        assertTrue(ledger.onPlayerDisconnect(turtlePlayer).isEmpty());
        assertInstanceOf(ContainmentState.WorldBound.class, ledger.stateOf(turtlePlayer));

        assertTrue(ledger.onPlayerDisconnect(silverfishPlayer).isPresent());
        assertEquals(ContainmentState.Active.INSTANCE, ledger.stateOf(silverfishPlayer));
    }

    @Test
    void incubationRulesCoverAllFourSpeciesAndExcludeEnderDragon() {
        assertTrue(IncubationSpecies.forMobId("minecraft:ender_dragon").isEmpty());
        assertEquals(IncubationSpecies.DRIED_GHAST, IncubationSpecies.forMobId("minecraft:happy_ghast").orElseThrow());

        BoundForm.IncubatingEgg ghast = IncubationRules.start(IncubationSpecies.DRIED_GHAST, true, false);
        var hydrated = assertInstanceOf(
                IncubationRules.TickOutcome.Incubating.class,
                IncubationRules.tick(ghast, 6000, 1000L, true, false)
        );
        assertEquals(6000, hydrated.updated().progressTicks());
        var dried = assertInstanceOf(
                IncubationRules.TickOutcome.Incubating.class,
                IncubationRules.tick(hydrated.updated(), 2000, 3000L, false, false)
        );
        assertEquals(4000, dried.updated().progressTicks());

        BoundForm.IncubatingEgg snifferOnMoss = IncubationRules.start(IncubationSpecies.SNIFFER_EGG, false, true);
        assertEquals(12000, snifferOnMoss.requiredTicks());
        var hatched = assertInstanceOf(
                IncubationRules.TickOutcome.Hatched.class,
                IncubationRules.tick(snifferOnMoss, 12000, 5000L, false, true)
        );
        assertEquals("minecraft:sniffer", hatched.hatchedMobId());

        assertTrue(IncubationRules.isTrampledBy(IncubationSpecies.TURTLE_EGG, false));
        assertFalse(IncubationRules.isTrampledBy(IncubationSpecies.TURTLE_EGG, true));
    }
}

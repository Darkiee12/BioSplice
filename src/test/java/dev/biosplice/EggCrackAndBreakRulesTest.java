package dev.biosplice;

import dev.biosplice.domain.containment.ContainmentExitReason;
import dev.biosplice.domain.containment.EggBreakOutcome;
import dev.biosplice.domain.containment.EggCrackRules;
import dev.biosplice.domain.containment.IncubationSpecies;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class EggCrackAndBreakRulesTest {

    @Test
    void cooldownBlocksRapidSpamWithinFourTicks() {
        EggCrackRules.ExertionState state = EggCrackRules.ExertionState.INITIAL;
        EggCrackRules.ExertionOutcome first = EggCrackRules.applyExertion(state, 100L);
        EggCrackRules.ExertionOutcome.Accepted accepted = assertInstanceOf(EggCrackRules.ExertionOutcome.Accepted.class, first);
        assertEquals(EggCrackRules.BASE_PROGRESS_PER_INPUT, accepted.progressGain());

        EggCrackRules.ExertionOutcome tooFast = EggCrackRules.applyExertion(accepted.nextState(), 102L);
        assertInstanceOf(EggCrackRules.ExertionOutcome.Cooldown.class, tooFast);

        EggCrackRules.ExertionOutcome allowed = EggCrackRules.applyExertion(accepted.nextState(), 104L);
        assertInstanceOf(EggCrackRules.ExertionOutcome.Accepted.class, allowed);
    }

    @Test
    void diminishingReturnsAndOverheatCapExertionPerSecond() {
        EggCrackRules.ExertionState state = EggCrackRules.ExertionState.INITIAL;
        int totalGain = 0;
        boolean hitOverheat = false;
        long tick = 200L;
        for (int i = 0; i < 6; i++) {
            EggCrackRules.ExertionOutcome out = EggCrackRules.applyExertion(state, tick);
            if (out instanceof EggCrackRules.ExertionOutcome.Accepted acc) {
                totalGain += acc.progressGain();
                state = acc.nextState();
                if (acc.triggeredOverheat()) {
                    hitOverheat = true;
                }
            } else {
                state = out.nextState();
            }
            tick += EggCrackRules.INPUT_COOLDOWN_TICKS;
        }
        assertTrue(hitOverheat);
        assertTrue(totalGain <= 240, "Exertion gain in 1s window should be bounded, got " + totalGain);

        EggCrackRules.ExertionOutcome locked = EggCrackRules.applyExertion(state, tick);
        EggCrackRules.ExertionOutcome.Overheated overheated = assertInstanceOf(EggCrackRules.ExertionOutcome.Overheated.class, locked);
        assertEquals(EggCrackRules.OVERHEAT_LOCKOUT_TICKS, overheated.remainingLockoutTicks());

        EggCrackRules.ExertionState cooled = EggCrackRules.tickCool(state, EggCrackRules.OVERHEAT_LOCKOUT_TICKS);
        assertEquals(0, cooled.lockoutTicks());
        assertTrue(cooled.heat() < EggCrackRules.MAX_HEAT);
    }

    @Test
    void silkTouchVsLethalBreakOutcomes() {
        EggBreakOutcome silkTurtle = EggBreakOutcome.evaluate(IncubationSpecies.TURTLE_EGG, EggBreakOutcome.BreakCause.PLAYER_SILK_TOUCH);
        EggBreakOutcome.SilkPickedUp turtlePicked = assertInstanceOf(EggBreakOutcome.SilkPickedUp.class, silkTurtle);
        assertFalse(turtlePicked.useCapsuleFallback());

        EggBreakOutcome silkFrog = EggBreakOutcome.evaluate(IncubationSpecies.FROGSPAWN, EggBreakOutcome.BreakCause.PLAYER_SILK_TOUCH);
        EggBreakOutcome.SilkPickedUp frogPicked = assertInstanceOf(EggBreakOutcome.SilkPickedUp.class, silkFrog);
        assertTrue(frogPicked.useCapsuleFallback());

        EggBreakOutcome noSilk = EggBreakOutcome.evaluate(IncubationSpecies.TURTLE_EGG, EggBreakOutcome.BreakCause.PLAYER_NO_SILK);
        EggBreakOutcome.LethalBreach breach = assertInstanceOf(EggBreakOutcome.LethalBreach.class, noSilk);
        assertEquals(ContainmentExitReason.BLOCK_BROKEN, breach.reason());

        EggBreakOutcome trample = EggBreakOutcome.evaluate(IncubationSpecies.TURTLE_EGG, EggBreakOutcome.BreakCause.MOB_TRAMPLE);
        EggBreakOutcome.LethalBreach trampled = assertInstanceOf(EggBreakOutcome.LethalBreach.class, trample);
        assertEquals(ContainmentExitReason.TRAMPLED, trampled.reason());

        EggBreakOutcome piston = EggBreakOutcome.evaluate(IncubationSpecies.SNIFFER_EGG, EggBreakOutcome.BreakCause.PISTON_PUSH);
        assertInstanceOf(EggBreakOutcome.PistonCancelled.class, piston);
    }

    @Test
    void ghastAndHappyGhastBothMapToDriedGhast() {
        assertEquals(IncubationSpecies.DRIED_GHAST, IncubationSpecies.forMobId("minecraft:ghast").orElseThrow());
        assertEquals(IncubationSpecies.DRIED_GHAST, IncubationSpecies.forMobId("minecraft:happy_ghast").orElseThrow());
    }
}

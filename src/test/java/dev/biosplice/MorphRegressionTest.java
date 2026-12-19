package dev.biosplice;

import dev.biosplice.dna.MobDnaProfile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MorphRegressionTest {
    @Test
    void nonHumanMobsNeverFallbackToHumanTraits() {
        List<String> human = MobDnaProfile.traitsFor("biosplice:human");
        assertEquals(MobDnaProfile.HUMAN_TRAITS, human);

        List<String> pig = MobDnaProfile.traitsFor("minecraft:pig");
        assertEquals(3, pig.size());
        assertNotEquals(human, pig);
        assertTrue(pig.contains("Foraging Snout"));

        List<String> cobblemon = MobDnaProfile.traitsFor("cobblemon:pokemon");
        assertEquals(3, cobblemon.size());
        assertNotEquals(human, cobblemon);
        assertTrue(cobblemon.contains("Aura Resonance"));

        List<String> unknownModMob = MobDnaProfile.traitsFor("some_mod:alien_critter");
        assertEquals(3, unknownModMob.size());
        assertNotEquals(human, unknownModMob);
        assertTrue(unknownModMob.contains("Adaptive Physiology"));
    }

    @Test
    void humanTraitsReturnedForBlankOrHumanId() {
        assertEquals(MobDnaProfile.HUMAN_TRAITS, MobDnaProfile.traitsFor(""));
        assertEquals(MobDnaProfile.HUMAN_TRAITS, MobDnaProfile.traitsFor(null));
        assertEquals(MobDnaProfile.HUMAN_TRAITS, MobDnaProfile.traitsFor("biosplice:human"));
    }
}

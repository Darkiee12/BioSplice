package dev.biosplice;

import dev.biosplice.morph.BucketedPlayerRules;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BucketedPlayerRulesTest {
    @Test
    void aquaticMobsRequireWaterBucketAndSulfurCubeRequiresEmptyBucket() {
        assertEquals(
                new BucketedPlayerRules.ScoopDecision.Scoop(BucketedPlayerRules.BucketSpecies.AXOLOTL),
                BucketedPlayerRules.evaluateScoop("axolotl", false, true, false)
        );
        assertEquals(
                BucketedPlayerRules.ScoopDecision.Ignored.INSTANCE,
                BucketedPlayerRules.evaluateScoop("axolotl", false, false, true)
        );
        assertEquals(
                new BucketedPlayerRules.ScoopDecision.Scoop(BucketedPlayerRules.BucketSpecies.TADPOLE),
                BucketedPlayerRules.evaluateScoop("tadpole", false, true, false)
        );
        assertEquals(
                new BucketedPlayerRules.ScoopDecision.Scoop(BucketedPlayerRules.BucketSpecies.COD),
                BucketedPlayerRules.evaluateScoop("cod", false, true, false)
        );
        assertEquals(
                new BucketedPlayerRules.ScoopDecision.Scoop(BucketedPlayerRules.BucketSpecies.SALMON),
                BucketedPlayerRules.evaluateScoop("salmon", false, true, false)
        );
        assertEquals(
                new BucketedPlayerRules.ScoopDecision.Scoop(BucketedPlayerRules.BucketSpecies.PUFFERFISH),
                BucketedPlayerRules.evaluateScoop("pufferfish", false, true, false)
        );
        assertEquals(
                new BucketedPlayerRules.ScoopDecision.Scoop(BucketedPlayerRules.BucketSpecies.TROPICAL_FISH),
                BucketedPlayerRules.evaluateScoop("tropical_fish", false, true, false)
        );
        assertEquals(
                new BucketedPlayerRules.ScoopDecision.Scoop(BucketedPlayerRules.BucketSpecies.SULFUR_CUBE),
                BucketedPlayerRules.evaluateScoop("sulfur_cube", false, false, true)
        );
        assertEquals(
                BucketedPlayerRules.ScoopDecision.Ignored.INSTANCE,
                BucketedPlayerRules.evaluateScoop("sulfur_cube", false, true, false)
        );
        assertEquals(
                BucketedPlayerRules.ScoopDecision.Ignored.INSTANCE,
                BucketedPlayerRules.evaluateScoop("axolotl", true, true, false)
        );
        assertEquals(
                BucketedPlayerRules.ScoopDecision.Ignored.INSTANCE,
                BucketedPlayerRules.evaluateScoop("cow", false, false, true)
        );
    }

    @Test
    void releaseValidationEnforcesActiveInstanceOnlineMorphAndSpace() {
        assertEquals(
                BucketedPlayerRules.ReleaseValidation.Allowed.INSTANCE,
                BucketedPlayerRules.evaluateRelease(true, true, true, true, true)
        );
        assertEquals(
                BucketedPlayerRules.ReleaseValidation.StaleCopy.INSTANCE,
                BucketedPlayerRules.evaluateRelease(true, true, false, false, true)
        );
        assertEquals(
                BucketedPlayerRules.ReleaseValidation.StaleCopy.INSTANCE,
                BucketedPlayerRules.evaluateRelease(true, true, true, false, true)
        );
        assertEquals(
                BucketedPlayerRules.ReleaseValidation.StaleCopy.INSTANCE,
                BucketedPlayerRules.evaluateRelease(true, false, true, true, true)
        );
        assertEquals(
                BucketedPlayerRules.ReleaseValidation.SubjectOffline.INSTANCE,
                BucketedPlayerRules.evaluateRelease(false, false, true, true, true)
        );
        assertEquals(
                BucketedPlayerRules.ReleaseValidation.BlockedSpace.INSTANCE,
                BucketedPlayerRules.evaluateRelease(true, true, true, true, false)
        );
    }

    @Test
    void despawnThresholdMatchesFiveMinuteItemLifetime() {
        assertFalse(BucketedPlayerRules.isDespawnDeath(0));
        assertFalse(BucketedPlayerRules.isDespawnDeath(5900));
        assertTrue(BucketedPlayerRules.isDespawnDeath(5960));
        assertTrue(BucketedPlayerRules.isDespawnDeath(BucketedPlayerRules.DESPAWN_LIFETIME_TICKS));
        assertEquals("Tropical Fish", BucketedPlayerRules.displayLabelFor("tropical_fish"));
        assertEquals("Axolotl", BucketedPlayerRules.displayLabelFor("axolotl"));
    }
}

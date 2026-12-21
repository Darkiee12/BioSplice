package dev.biosplice.morph;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PodTransformationFxPlanTest {
    @Test
    void pulseArrivalSyncPeaksNearTipAndKicksSkinWave() {
        var idle = PodTransformationFxPlan.evaluatePulseArrival(0.95f, 1.0f, false);
        assertEquals(0.0f, idle.arrivalFlash());
        assertEquals(0.0f, idle.skinWaveKick());

        var arriving = PodTransformationFxPlan.evaluatePulseArrival(0.98f, 1.0f, true);
        var midWire = PodTransformationFxPlan.evaluatePulseArrival(0.50f, 1.0f, true);
        assertTrue(arriving.arrivalFlash() > midWire.arrivalFlash());
        assertTrue(arriving.skinWaveKick() > 0.01f);
    }

    @Test
    void subdermalCreepDistinguishesOrganicAndSyntheticSpecies() {
        var organic = PodTransformationFxPlan.evaluateSubdermalCreep(MorphPhase.PARTIAL_MORPH, "wolf", 0.50f, 0xFF88CCAA, 0.5f);
        assertTrue(organic.active());
        assertInstanceOf(PodTransformationFxPlan.SubdermalPattern.OrganicVeins.class, organic.pattern());
        assertTrue(organic.leadFront() > 0.50f);

        var synthetic = PodTransformationFxPlan.evaluateSubdermalCreep(MorphPhase.PARTIAL_MORPH, "iron_golem", 0.50f, 0xFFAAAAAA, 0.5f);
        assertTrue(synthetic.active());
        assertInstanceOf(PodTransformationFxPlan.SubdermalPattern.SyntheticHexGrid.class, synthetic.pattern());
    }

    @Test
    void zeroGSuspensionLiftsInScaleAndTorsoAndKeepsHoverersElevated() {
        var grounded = PodTransformationFxPlan.evaluateZeroGSuspension(
                MorphPhase.PARTIAL_MORPH, TransformStage.TORSO, 1.0f, 0.5f, 0.5f, 0.0f, "wolf", 10.0f
        );
        assertTrue(grounded.liftBlocks() >= 0.30f && grounded.liftBlocks() <= 0.50f);
        assertFalse(grounded.hoveringSpecies());

        var wolfSettled = PodTransformationFxPlan.evaluateZeroGSuspension(
                MorphPhase.STABILIZING, TransformStage.FINALIZE, 1.0f, 1.0f, 1.0f, 1.0f, "wolf", 20.0f
        );
        assertEquals(0.0f, wolfSettled.liftBlocks(), 0.001f);

        var beeSettled = PodTransformationFxPlan.evaluateZeroGSuspension(
                MorphPhase.STABILIZING, TransformStage.FINALIZE, 1.0f, 1.0f, 1.0f, 1.0f, "bee", 20.0f
        );
        assertTrue(beeSettled.hoveringSpecies());
        assertTrue(beeSettled.liftBlocks() > 0.15f);
    }

    @Test
    void biometricEcgBlendsHumanToTargetBpm() {
        var bee = PodTransformationFxPlan.classifyEcg("bee");
        var golem = PodTransformationFxPlan.classifyEcg("iron_golem");
        assertEquals(PodTransformationFxPlan.EcgArchetype.RAPID_INSECT, bee);
        assertEquals(PodTransformationFxPlan.EcgArchetype.HEAVY_GOLEM, golem);
        assertEquals(72.0f, PodTransformationFxPlan.blendedBpm(bee, 0.0f), 0.01f);
        assertEquals(165.0f, PodTransformationFxPlan.blendedBpm(bee, 1.0f), 0.01f);
        assertTrue(PodTransformationFxPlan.blendedBpm(golem, 1.0f) < 50.0f);
    }

    @Test
    void elementalReactionsClassifyFrostHeatStaticAndEnd() {
        assertInstanceOf(PodTransformationFxPlan.ElementalReaction.FrostCreep.class,
                PodTransformationFxPlan.classifyElementalReaction(MorphPhase.PARTIAL_MORPH, "stray", 0.6f));
        assertInstanceOf(PodTransformationFxPlan.ElementalReaction.HeatEmbers.class,
                PodTransformationFxPlan.classifyElementalReaction(MorphPhase.PARTIAL_MORPH, "blaze", 0.6f));
        assertInstanceOf(PodTransformationFxPlan.ElementalReaction.StaticArcs.class,
                PodTransformationFxPlan.classifyElementalReaction(MorphPhase.PARTIAL_MORPH, "jolteon", 0.6f));
        assertInstanceOf(PodTransformationFxPlan.ElementalReaction.EndPortalMotes.class,
                PodTransformationFxPlan.classifyElementalReaction(MorphPhase.PARTIAL_MORPH, "enderman", 0.6f));
        assertInstanceOf(PodTransformationFxPlan.ElementalReaction.None.class,
                PodTransformationFxPlan.classifyElementalReaction(MorphPhase.PARTIAL_MORPH, "cow", 0.6f));
    }

    @Test
    void acousticCalibrationRingTriggersCryBeatInLateHead() {
        var early = PodTransformationFxPlan.evaluateAcousticRing(MorphPhase.PARTIAL_MORPH, 0.30f, 0.25f, 10.0f);
        assertFalse(early.active());

        var crossing = PodTransformationFxPlan.evaluateAcousticRing(MorphPhase.PARTIAL_MORPH, 0.78f, 0.74f, 12.0f);
        assertTrue(crossing.active());
        assertTrue(crossing.triggerVocalCry());
        assertTrue(crossing.ringRadius() >= 0.24f);
    }

    @Test
    void emergencyAbortRunsForThirtyTicksThenStops() {
        var start = PodTransformationFxPlan.evaluateEmergencyAbort(PodTransformationFxPlan.ABORT_DURATION_TICKS);
        assertTrue(start.active());
        assertTrue(start.reverseDissolve() > 0.9f);
        assertTrue(start.cuffSparkIntensity() > 0.9f);

        var done = PodTransformationFxPlan.evaluateEmergencyAbort(0);
        assertFalse(done.active());
    }
}

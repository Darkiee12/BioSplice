package dev.biosplice.morph;

import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.domain.containment.EggCrackRules;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EggStageVisualMathTest {

    @Test
    void liquefyScaleShrinksSmoothlyToFloor() {
        float start = EggStageVisualMath.liquefyEntityScale(0.0f);
        float mid = EggStageVisualMath.liquefyEntityScale(0.5f);
        float end = EggStageVisualMath.liquefyEntityScale(1.0f);
        assertEquals(1.0f, start, 1e-4f);
        assertTrue(mid < start && mid > end);
        assertEquals(0.14f, end, 1e-4f);
    }

    @Test
    void sleeveAndSiphonChoreographySequencesCleanly() {
        EggStageVisualMath.SleeveSample sealingMid = EggStageVisualMath.evaluateSleeve(
                EggStageVisualMath.EggVisualPhase.SEALING, 0.5f
        );
        assertTrue(sealingMid.visible());
        assertTrue(sealingMid.dropProgress() > 0.3f && sealingMid.dropProgress() < 0.7f);
        assertEquals(0.0f, sealingMid.fluidFill(), 1e-4f);

        EggStageVisualMath.SleeveSample liquefyMid = EggStageVisualMath.evaluateSleeve(
                EggStageVisualMath.EggVisualPhase.LIQUEFYING, 0.5f
        );
        assertTrue(liquefyMid.visible());
        assertTrue(liquefyMid.fluidFill() > 0.5f);
        assertTrue(liquefyMid.babyMorphMix() > 0.5f);

        EggStageVisualMath.SiphonSample siphonMid = EggStageVisualMath.evaluateSiphon(
                EggStageVisualMath.EggVisualPhase.SIPHONING, 0.5f
        );
        assertTrue(siphonMid.visible());
        assertTrue(siphonMid.slug0() > 0.4f);
        assertTrue(siphonMid.armExtend() > 0.6f);

        EggStageVisualMath.SiphonSample matMid = EggStageVisualMath.evaluateSiphon(
                EggStageVisualMath.EggVisualPhase.MATERIALIZING, 0.4f
        );
        assertTrue(matMid.visible());
        assertTrue(matMid.streamActive() > 0.8f);
        assertTrue(matMid.eggBuildFraction() > 0.3f);
    }

    @Test
    void cinematicShotPansFromSubjectToEggDuringSiphoning() {
        EggStageVisualMath.CinematicShot start = EggStageVisualMath.evaluateCinematicShot(
                EggStageVisualMath.EggVisualPhase.SIPHONING, 0.0f, 0.0f, 10.0f, false, 0, 0.5f,
                0.5, 64.0, 0.5, 66.5, 2.5, 64.0, 0.5
        );
        EggStageVisualMath.CinematicShot mid = EggStageVisualMath.evaluateCinematicShot(
                EggStageVisualMath.EggVisualPhase.SIPHONING, 0.5f, 0.0f, 20.0f, false, 0, 0.5f,
                0.5, 64.0, 0.5, 66.5, 2.5, 64.0, 0.5
        );
        EggStageVisualMath.CinematicShot end = EggStageVisualMath.evaluateCinematicShot(
                EggStageVisualMath.EggVisualPhase.SIPHONING, 1.0f, 0.0f, 30.0f, false, 0, 0.5f,
                0.5, 64.0, 0.5, 66.5, 2.5, 64.0, 0.5
        );
        assertEquals(0.5, start.targetX(), 1e-4);
        assertEquals(1.5, mid.targetX(), 1e-4);
        assertEquals(2.5, end.targetX(), 1e-4);
        assertTrue(mid.targetY() > start.targetY());
    }

    @Test
    void babyInEggIsVisibleDuringIncubationAndHatchingWithoutRedBox() {
        EggStageVisualMath.BabyEggSample inc = EggStageVisualMath.evaluateBabyInEgg(
                EggStageVisualMath.EggVisualPhase.INCUBATING, 0.0f, 0.5f, 12.0f, true, 1
        );
        assertTrue(inc.visible());
        assertTrue(inc.scale() > 0.30f && inc.scale() < 0.45f);
        assertTrue(inc.heatAccent());

        EggStageVisualMath.CocoonSample incCocoon = EggStageVisualMath.evaluateCocoon(
                EggStageVisualMath.EggVisualPhase.INCUBATING, 0.0f, 0.0f, 12.0f, 0
        );
        assertFalse(incCocoon.visible());

        EggStageVisualMath.CocoonSample hatchCocoon = EggStageVisualMath.evaluateCocoon(
                EggStageVisualMath.EggVisualPhase.HATCHING, 0.5f, 0.0f, 20.0f, 2
        );
        assertTrue(hatchCocoon.visible());
        assertTrue(hatchCocoon.burstSpread() > 0.1f);
    }

    @Test
    void eggCrackSpeedMultiplierScalesProgressWithoutScalingHeat() {
        EggCrackRules.ExertionOutcome baseOutcome = EggCrackRules.applyExertion(
                EggCrackRules.ExertionState.INITIAL, 100L, 1.0
        );
        EggCrackRules.ExertionOutcome fastOutcome = EggCrackRules.applyExertion(
                EggCrackRules.ExertionState.INITIAL, 100L, 2.5
        );
        EggCrackRules.ExertionOutcome.Accepted baseAcc = assertInstanceOf(EggCrackRules.ExertionOutcome.Accepted.class, baseOutcome);
        EggCrackRules.ExertionOutcome.Accepted fastAcc = assertInstanceOf(EggCrackRules.ExertionOutcome.Accepted.class, fastOutcome);
        assertTrue(fastAcc.progressGain() > baseAcc.progressGain() * 2);
        assertEquals(baseAcc.nextState().heat(), fastAcc.nextState().heat());
    }

    @Test
    void configClampsAndAppliesEggCrackSpeedPresets() {
        BioSpliceConfig cfg = new BioSpliceConfig();
        cfg.applyPreset(BioSpliceConfig.Preset.SNAPPY);
        assertEquals(1.75, cfg.eggCrackSpeedMultiplier, 1e-4);
        cfg.eggCrackSpeedMultiplier = 99.0;
        cfg.clampAll();
        assertEquals(BioSpliceConfig.MAX_EGG_CRACK_SPEED, cfg.eggCrackSpeedMultiplier, 1e-4);
    }

    @Test
    void phaseOrdinalClampsOutOfRangeSafely() {
        assertEquals(EggStageVisualMath.EggVisualPhase.SEALING, EggStageVisualMath.EggVisualPhase.fromOrdinal(0));
        assertEquals(EggStageVisualMath.EggVisualPhase.SIPHONING, EggStageVisualMath.EggVisualPhase.fromOrdinal(2));
        assertEquals(EggStageVisualMath.EggVisualPhase.INCUBATING, EggStageVisualMath.EggVisualPhase.fromOrdinal(-1));
        assertEquals(EggStageVisualMath.EggVisualPhase.INCUBATING, EggStageVisualMath.EggVisualPhase.fromOrdinal(999));
    }
}

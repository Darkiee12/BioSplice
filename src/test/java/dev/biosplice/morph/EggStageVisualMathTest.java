package dev.biosplice.morph;

import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NullMarked
class EggStageVisualMathTest {
    @Test
    void firstPersonEyeHeightNeverClipsIntoFloorDuringEggPhases() {
        for (EggStageVisualMath.EggVisualPhase phase : EggStageVisualMath.EggVisualPhase.values()) {
            EggStageVisualMath.CameraFraming start = EggStageVisualMath.evaluateCamera(phase, 0.0f, 0.0f, 10.0f, false, 0, 1.0f);
            EggStageVisualMath.CameraFraming end = EggStageVisualMath.evaluateCamera(phase, 1.0f, 0.0f, 10.0f, false, 2, 1.0f);
            assertTrue(start.firstPersonEyeY() >= 0.58, "Start FP eye too low for " + phase + ": " + start.firstPersonEyeY());
            assertTrue(end.firstPersonEyeY() >= 0.58, "End FP eye too low for " + phase + ": " + end.firstPersonEyeY());
            assertTrue(start.thirdPersonDistance() >= 1.8 && start.thirdPersonDistance() <= 3.5);
        }
    }

    @Test
    void liquefyingSmoothlyShrinksScaleAndLowersCamera() {
        float s0 = EggStageVisualMath.liquefyEntityScale(0.0f);
        float sMid = EggStageVisualMath.liquefyEntityScale(0.5f);
        float sEnd = EggStageVisualMath.liquefyEntityScale(1.0f);
        assertEquals(1.0f, s0, 0.001f);
        assertTrue(sMid < s0 && sMid > sEnd);
        assertEquals(0.12f, sEnd, 0.001f);

        EggStageVisualMath.CameraFraming c0 = EggStageVisualMath.evaluateCamera(EggStageVisualMath.EggVisualPhase.LIQUEFYING, 0.0f, 0.0f, 0.0f, false, 0, 0.0f);
        EggStageVisualMath.CameraFraming c1 = EggStageVisualMath.evaluateCamera(EggStageVisualMath.EggVisualPhase.LIQUEFYING, 1.0f, 0.0f, 0.0f, false, 0, 0.0f);
        assertTrue(c0.firstPersonEyeY() > c1.firstPersonEyeY());
        assertTrue(c0.thirdPersonDistance() > c1.thirdPersonDistance());
    }

    @Test
    void exertionImpulseCreatesCameraJoltAndShellTilt() {
        EggStageVisualMath.CameraFraming calm = EggStageVisualMath.evaluateCamera(EggStageVisualMath.EggVisualPhase.INCUBATING, 0.0f, 0.0f, 3.0f, false, 1, 1.0f);
        EggStageVisualMath.CameraFraming jolted = EggStageVisualMath.evaluateCamera(EggStageVisualMath.EggVisualPhase.INCUBATING, 0.0f, 0.95f, 3.0f, false, 1, 1.0f);
        assertEquals(0.0f, calm.joltRollDeg(), 0.0001f);
        assertTrue(Math.abs(jolted.joltRollDeg()) > 0.5f || Math.abs(jolted.joltPitchDeg()) > 0.5f);

        EggStageVisualMath.CocoonSample idleCocoon = EggStageVisualMath.evaluateCocoon(EggStageVisualMath.EggVisualPhase.INCUBATING, 0.0f, 0.0f, 3.0f, 0);
        EggStageVisualMath.CocoonSample hitCocoon = EggStageVisualMath.evaluateCocoon(EggStageVisualMath.EggVisualPhase.INCUBATING, 0.0f, 0.95f, 3.0f, 0);
        assertFalse(idleCocoon.visible());
        assertTrue(hitCocoon.visible());
        assertTrue(Math.abs(hitCocoon.tiltDeg()) > 1.0f);
    }

    @Test
    void hatchingCocoonBurstsOutwardAndPalettesDiffer() {
        EggStageVisualMath.CocoonSample hatchMid = EggStageVisualMath.evaluateCocoon(EggStageVisualMath.EggVisualPhase.HATCHING, 0.5f, 0.0f, 12.0f, 2);
        assertTrue(hatchMid.visible());
        assertTrue(hatchMid.burstSpread() > 0.1f);

        EggStageVisualMath.SpeciesPalette turtle = EggStageVisualMath.paletteFor("minecraft:turtle");
        EggStageVisualMath.SpeciesPalette sniffer = EggStageVisualMath.paletteFor("minecraft:sniffer");
        EggStageVisualMath.SpeciesPalette frog = EggStageVisualMath.paletteFor("minecraft:frog");
        EggStageVisualMath.SpeciesPalette ghast = EggStageVisualMath.paletteFor("minecraft:ghast");
        assertNotEquals(turtle.shellRgb(), sniffer.shellRgb());
        assertNotEquals(turtle.shellRgb(), frog.shellRgb());
        assertNotEquals(sniffer.shellRgb(), ghast.shellRgb());
    }
}

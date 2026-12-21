package dev.biosplice;

import dev.biosplice.block.VialPurifierAnimation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VialPurifierAnimationTest {
    @Test
    void idleStatesReflectInventoryWithoutActiveEffects() {
        VialPurifierAnimation.Frame empty = VialPurifierAnimation.evaluate(false, 0.0f, false, false, 50, 0xEF4444, 1.0f);
        assertInstanceOf(VialPurifierAnimation.VisualState.Empty.class, empty.state());
        assertFalse(empty.hasVial());
        assertEquals(0.5f, empty.waterFill(), 1e-4f);

        VialPurifierAnimation.Frame waiting = VialPurifierAnimation.evaluate(false, 0.0f, true, false, 0, 0xEF4444, 1.0f);
        assertInstanceOf(VialPurifierAnimation.VisualState.WaitingDirty.class, waiting.state());
        assertTrue(waiting.hasVial());
        assertTrue(waiting.liquidFill() > 0.8f);
        assertEquals(0.0f, waiting.waterJetAlpha(), 1e-4f);
        assertEquals(0.0f, waiting.scanRingAlpha(), 1e-4f);

        VialPurifierAnimation.Frame clean = VialPurifierAnimation.evaluate(false, 0.0f, false, true, 100, 0xEF4444, 1.0f);
        assertInstanceOf(VialPurifierAnimation.VisualState.CleanReady.class, clean.state());
        assertTrue(clean.hasVial());
        assertEquals(0.0f, clean.liquidFill(), 1e-4f);
        assertTrue(clean.polishGleamAlpha() > 0.0f);
    }

    @Test
    void purifyingCycleTransitionsFromFlushToSterilizeToPolish() {
        VialPurifierAnimation.Frame flush = VialPurifierAnimation.evaluate(true, 0.25f, true, false, 100, 0xEF4444, 0.3f);
        VialPurifierAnimation.VisualState.Purifying flushState = assertInstanceOf(VialPurifierAnimation.VisualState.Purifying.class, flush.state());
        assertEquals(VialPurifierAnimation.PurifyPhase.FLUSH, flushState.phase());
        assertTrue(flush.waterJetAlpha() > 0.8f);
        assertTrue(flush.capLift() > 0.04f);
        assertEquals(0.0f, flush.scanRingAlpha(), 1e-4f);

        VialPurifierAnimation.Frame sterilize = VialPurifierAnimation.evaluate(true, 0.65f, true, false, 100, 0xEF4444, 1.2f);
        VialPurifierAnimation.VisualState.Purifying sterilizeState = assertInstanceOf(VialPurifierAnimation.VisualState.Purifying.class, sterilize.state());
        assertEquals(VialPurifierAnimation.PurifyPhase.STERILIZE, sterilizeState.phase());
        assertEquals(0.0f, sterilize.waterJetAlpha(), 1e-4f);
        assertTrue(sterilize.scanRingAlpha() > 0.8f);
        assertTrue(sterilize.liquidFill() < flush.liquidFill());

        VialPurifierAnimation.Frame polish = VialPurifierAnimation.evaluate(true, 0.92f, true, false, 100, 0xEF4444, 2.1f);
        VialPurifierAnimation.VisualState.Purifying polishState = assertInstanceOf(VialPurifierAnimation.VisualState.Purifying.class, polish.state());
        assertEquals(VialPurifierAnimation.PurifyPhase.POLISH, polishState.phase());
        assertEquals(0.0f, polish.liquidFill(), 1e-4f);
        assertEquals(0.0f, polish.capLift(), 1e-4f);
        assertEquals(0.0f, polish.scanRingAlpha(), 1e-4f);
        assertTrue(polish.polishGleamAlpha() > 0.8f);
    }

    @Test
    void liquidDrainsMonotonicallyAndRejectsInvalidFrameBounds() {
        float prev = 1.0f;
        for (int i = 0; i <= 20; i++) {
            float p = i / 20.0f;
            VialPurifierAnimation.Frame f = VialPurifierAnimation.evaluate(true, p, true, false, 100, 0x7A6348, i * 0.1f);
            assertTrue(f.liquidFill() <= prev + 1e-5f);
            prev = f.liquidFill();
        }
        assertEquals(0.0f, prev, 1e-5f);
        assertThrows(IllegalArgumentException.class, () ->
                new VialPurifierAnimation.VisualState.Purifying(VialPurifierAnimation.PurifyPhase.FLUSH, 1.5f));
    }
}

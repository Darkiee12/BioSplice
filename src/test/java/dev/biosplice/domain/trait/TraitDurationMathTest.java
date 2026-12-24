package dev.biosplice.domain.trait;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TraitDurationMathTest {
    @Test
    void scalesDurationByTraitCategoryAndSpeedWithClamps() {
        assertEquals(200, TraitDurationMath.computeTrainingTicks(1.0f, 200, 1.0, 1.0, 20, 72000));
        assertEquals(400, TraitDurationMath.computeTrainingTicks(2.0f, 200, 1.0, 1.0, 20, 72000));
        assertEquals(150, TraitDurationMath.computeTrainingTicks(1.5f, 200, 2.0, 1.0, 20, 72000));
        assertEquals(20, TraitDurationMath.computeTrainingTicks(0.25f, 20, 4.0, 0.5, 20, 72000));
        assertEquals(600, TraitDurationMath.computeTrainingTicks(10.0f, 200, 0.1, 2.0, 20, 600));
    }

    @Test
    void analyzeDurationRespectsBounds() {
        assertEquals(120, TraitDurationMath.computeAnalyzeTicks(120, 1.0));
        assertEquals(30, TraitDurationMath.computeAnalyzeTicks(120, 10.0));
        assertEquals(1200, TraitDurationMath.computeAnalyzeTicks(120, 0.05));
    }
}

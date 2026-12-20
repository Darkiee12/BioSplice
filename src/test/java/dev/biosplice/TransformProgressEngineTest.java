package dev.biosplice;

import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.morph.TransformProgressEngine;
import dev.biosplice.morph.TransformStage;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransformProgressEngineTest {
    @Test
    void advancesThroughAllStagesInStrictOrder() {
        BioSpliceConfig cfg = new BioSpliceConfig();
        cfg.applyPreset(BioSpliceConfig.Preset.SNAPPY);
        TransformProgressEngine engine = new TransformProgressEngine();

        List<TransformStage> visited = new ArrayList<>();
        visited.add(engine.stage());
        float prevOverall = 0.0f;

        while (!engine.isCompleted() && engine.elapsedTicks() < 2000) {
            engine.tick(cfg);
            if (visited.get(visited.size() - 1) != engine.stage()) {
                visited.add(engine.stage());
            }
            assertTrue(engine.overallProgress() >= prevOverall - 1e-5f);
            prevOverall = engine.overallProgress();
        }

        assertTrue(engine.isCompleted());
        assertFalse(engine.isTimedOut());
        assertEquals(List.of(
                TransformStage.LOCKING,
                TransformStage.SCALE,
                TransformStage.LIMBS,
                TransformStage.TORSO,
                TransformStage.BODY_FEATURES,
                TransformStage.HEAD,
                TransformStage.HEAD_FEATURES,
                TransformStage.FINALIZE
        ), visited);
        assertEquals(1.0f, engine.overallProgress(), 1e-4f);
    }

    @Test
    void enforcesSafetyTimeoutCapOnUltraSlowConfig() {
        BioSpliceConfig cfg = new BioSpliceConfig();
        cfg.overallSpeedMultiplier = 0.25;
        cfg.scaleStageSpeed = 0.5;
        cfg.limbsStageSpeed = 0.5;
        cfg.torsoStageSpeed = 0.5;
        cfg.headStageSpeed = 0.5;
        cfg.safetyTimeoutMinutes = 1;
        TransformProgressEngine engine = new TransformProgressEngine();

        int cap = cfg.safetyTimeoutTicks();
        for (int i = 0; i < cap + 200 && !engine.isCompleted(); i++) {
            engine.tick(cfg);
        }

        assertTrue(engine.isTimedOut());
        assertTrue(engine.isCompleted());
        assertTrue(engine.elapsedTicks() <= cap);
        assertEquals(TransformStage.FINALIZE, engine.stage());
        assertEquals(1.0f, engine.scaleProgress(), 1e-4f);
        assertEquals(1.0f, engine.limbsProgress(), 1e-4f);
        assertEquals(1.0f, engine.torsoProgress(), 1e-4f);
        assertEquals(1.0f, engine.headProgress(), 1e-4f);
    }

    @Test
    void clampsInfiniteSpeedToMaximumInsteadOfDefaulting() {
        BioSpliceConfig inf = new BioSpliceConfig();
        inf.overallSpeedMultiplier = Double.POSITIVE_INFINITY;
        TransformProgressEngine infEng = new TransformProgressEngine();
        while (!infEng.isCompleted() && infEng.elapsedTicks() < 2000) {
            infEng.tick(inf);
        }
        BioSpliceConfig normal = new BioSpliceConfig();
        TransformProgressEngine normEng = new TransformProgressEngine();
        while (!normEng.isCompleted() && normEng.elapsedTicks() < 2000) {
            normEng.tick(normal);
        }
        assertTrue(infEng.isCompleted());
        assertTrue(infEng.elapsedTicks() < normEng.elapsedTicks());
    }

    @Test
    void speedMultipliersDirectlyAffectCompletionTicks() {
        BioSpliceConfig fast = new BioSpliceConfig();
        fast.applyPreset(BioSpliceConfig.Preset.SNAPPY);
        BioSpliceConfig slow = new BioSpliceConfig();
        slow.applyPreset(BioSpliceConfig.Preset.CINEMATIC);

        TransformProgressEngine fastEng = new TransformProgressEngine();
        while (!fastEng.isCompleted()) {
            fastEng.tick(fast);
        }
        TransformProgressEngine slowEng = new TransformProgressEngine();
        while (!slowEng.isCompleted()) {
            slowEng.tick(slow);
        }

        assertTrue(fastEng.elapsedTicks() < slowEng.elapsedTicks());
    }
}

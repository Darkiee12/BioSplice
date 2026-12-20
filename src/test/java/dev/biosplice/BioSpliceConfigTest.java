package dev.biosplice;

import dev.biosplice.config.BioSpliceConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BioSpliceConfigTest {
    @Test
    void presetsApplyExpectedValuesAndDetectCleanly() {
        BioSpliceConfig cfg = new BioSpliceConfig();
        assertEquals(BioSpliceConfig.Preset.BALANCED, cfg.detectPreset());

        cfg.applyPreset(BioSpliceConfig.Preset.CINEMATIC);
        assertEquals(0.6, cfg.overallSpeedMultiplier, 1e-4);
        assertEquals(5, cfg.safetyTimeoutMinutes);
        assertEquals(50, cfg.cameraShakeIntensity);
        assertEquals(125, cfg.particleDensity);
        assertEquals(BioSpliceConfig.Preset.CINEMATIC, cfg.detectPreset());

        cfg.applyPreset(BioSpliceConfig.Preset.COMFORT);
        assertEquals(30, cfg.bodyShakeIntensity);
        assertEquals(0, cfg.cameraShakeIntensity);
        assertEquals(50, cfg.particleDensity);
        assertEquals(BioSpliceConfig.Preset.COMFORT, cfg.detectPreset());

        cfg.headStageSpeed = 2.25;
        assertEquals(BioSpliceConfig.Preset.CUSTOM, cfg.detectPreset());
    }

    @Test
    void clampAllSanitizesOutOfRangeAndNonFiniteValues() {
        BioSpliceConfig cfg = new BioSpliceConfig();
        cfg.preset = null;
        cfg.overallSpeedMultiplier = Double.NaN;
        cfg.scaleStageSpeed = 99.0;
        cfg.limbsStageSpeed = -5.0;
        cfg.torsoStageSpeed = Double.POSITIVE_INFINITY;
        cfg.headStageSpeed = 0.01;
        cfg.safetyTimeoutMinutes = 999;
        cfg.bodyShakeIntensity = -10;
        cfg.cameraShakeIntensity = 250;
        cfg.particleDensity = 999;

        cfg.clampAll();

        assertEquals(1.0, cfg.overallSpeedMultiplier, 1e-4);
        assertEquals(BioSpliceConfig.MAX_STAGE_SPEED, cfg.scaleStageSpeed, 1e-4);
        assertEquals(BioSpliceConfig.MIN_STAGE_SPEED, cfg.limbsStageSpeed, 1e-4);
        assertEquals(1.0, cfg.torsoStageSpeed, 1e-4);
        assertEquals(BioSpliceConfig.MIN_STAGE_SPEED, cfg.headStageSpeed, 1e-4);
        assertEquals(BioSpliceConfig.MAX_TIMEOUT_MINUTES, cfg.safetyTimeoutMinutes);
        assertEquals(BioSpliceConfig.MIN_BODY_SHAKE, cfg.bodyShakeIntensity);
        assertEquals(BioSpliceConfig.MAX_CAMERA_SHAKE, cfg.cameraShakeIntensity);
        assertEquals(BioSpliceConfig.MAX_PARTICLE_DENSITY, cfg.particleDensity);
        assertEquals(BioSpliceConfig.Preset.CUSTOM, cfg.preset);
    }

    @Test
    void jsonSaveAndLoadRoundTripsAndHandlesCorruptFile(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("biosplice.json");
        BioSpliceConfig initial = new BioSpliceConfig();
        initial.applyPreset(BioSpliceConfig.Preset.SNAPPY);
        initial.showStageLabelInHud = false;
        initial.enableLiquidPulses = false;
        BioSpliceConfig.save(initial, file);

        assertTrue(Files.exists(file));
        BioSpliceConfig loaded = BioSpliceConfig.load(file);
        assertEquals(BioSpliceConfig.Preset.SNAPPY, loaded.preset);
        assertEquals(2.0, loaded.overallSpeedMultiplier, 1e-4);
        assertEquals(2, loaded.safetyTimeoutMinutes);
        assertFalse(loaded.showStageLabelInHud);
        assertFalse(loaded.enableLiquidPulses);

        Path corrupt = tempDir.resolve("corrupt.json");
        Files.writeString(corrupt, "{not valid json", StandardCharsets.UTF_8);
        BioSpliceConfig recovered = BioSpliceConfig.load(corrupt);
        assertEquals(BioSpliceConfig.Preset.BALANCED, recovered.preset);
        assertEquals(3, recovered.safetyTimeoutMinutes);
    }

    @Test
    void safetyTimeoutTicksAndEffectiveSpeedComputeAccurately() {
        BioSpliceConfig cfg = new BioSpliceConfig();
        cfg.overallSpeedMultiplier = 2.0;
        cfg.limbsStageSpeed = 1.5;
        cfg.safetyTimeoutMinutes = 4;

        assertEquals(4 * 60 * 20, cfg.safetyTimeoutTicks());
        assertEquals(3.0, cfg.effectiveStageSpeed(cfg.limbsStageSpeed), 1e-4);
    }

    @Test
    void selectablePresetCyclingSkipsCustomAndWrapsBothDirections() {
        BioSpliceConfig.Preset p = BioSpliceConfig.Preset.CINEMATIC;
        assertEquals(BioSpliceConfig.Preset.BALANCED, p.nextSelectable());
        assertEquals(BioSpliceConfig.Preset.SNAPPY, BioSpliceConfig.Preset.BALANCED.nextSelectable());
        assertEquals(BioSpliceConfig.Preset.COMFORT, BioSpliceConfig.Preset.SNAPPY.nextSelectable());
        assertEquals(BioSpliceConfig.Preset.CINEMATIC, BioSpliceConfig.Preset.COMFORT.nextSelectable());

        assertEquals(BioSpliceConfig.Preset.COMFORT, BioSpliceConfig.Preset.CINEMATIC.prevSelectable());
        assertEquals(BioSpliceConfig.Preset.SNAPPY, BioSpliceConfig.Preset.COMFORT.prevSelectable());

        assertEquals(BioSpliceConfig.Preset.CINEMATIC, BioSpliceConfig.Preset.CUSTOM.nextSelectable());
        assertEquals(BioSpliceConfig.Preset.COMFORT, BioSpliceConfig.Preset.CUSTOM.prevSelectable());
    }

    @Test
    void ultraSlowSpeedFloorsArePermittedByClampAll() {
        BioSpliceConfig cfg = new BioSpliceConfig();
        cfg.overallSpeedMultiplier = 0.10;
        cfg.scaleStageSpeed = 0.25;
        cfg.clampAll();

        assertEquals(0.10, cfg.overallSpeedMultiplier, 1e-4);
        assertEquals(0.25, cfg.scaleStageSpeed, 1e-4);
    }

    @Test
    void particleDensityScalesCountsAcrossZeroLowDefaultAndHigh() {
        BioSpliceConfig cfg = new BioSpliceConfig();
        cfg.particleDensity = 0;
        assertEquals(0, cfg.scaleParticleCount(10, 0.0));

        cfg.particleDensity = 100;
        assertEquals(7, cfg.scaleParticleCount(7, 0.99));

        cfg.particleDensity = 200;
        assertEquals(14, cfg.scaleParticleCount(7, 0.5));

        cfg.particleDensity = 25;
        assertEquals(1, cfg.scaleParticleCount(1, 0.10));
        assertEquals(0, cfg.scaleParticleCount(1, 0.50));

        cfg.particleDensity = 50;
        assertEquals(2, cfg.scaleParticleCount(3, 0.25));
        assertEquals(1, cfg.scaleParticleCount(3, 0.75));
    }
}

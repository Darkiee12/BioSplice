package dev.biosplice.morph;

import dev.biosplice.config.BioSpliceConfig;

public final class TransformProgressEngine {
    public static final float LOCK_BASE_TICKS = 90.0f;
    public static final float SCALE_BASE_TICKS = 100.0f;
    public static final float LIMBS_BASE_TICKS = 140.0f;
    public static final float TORSO_BASE_TICKS = 130.0f;
    public static final float HEAD_BASE_TICKS = 120.0f;
    public static final float FINALIZE_BASE_TICKS = 100.0f;

    private TransformStage stage = TransformStage.LOCKING;
    private float lockingProgress = 0.0f;
    private float scaleProgress = 0.0f;
    private float limbsProgress = 0.0f;
    private float torsoProgress = 0.0f;
    private float headProgress = 0.0f;
    private float finalizeProgress = 0.0f;
    private int elapsedTicks = 0;
    private boolean timedOut = false;
    private boolean completed = false;

    public void tick(BioSpliceConfig config) {
        if (completed) {
            return;
        }
        BioSpliceConfig cfg = config != null ? config : new BioSpliceConfig();
        elapsedTicks++;

        int safetyCap = Math.max(200, cfg.safetyTimeoutTicks());
        int timeoutTrigger = Math.max(1, safetyCap - (int) FINALIZE_BASE_TICKS - 1);
        if (elapsedTicks >= timeoutTrigger && stage != TransformStage.FINALIZE) {
            timedOut = true;
            lockingProgress = 1.0f;
            scaleProgress = 1.0f;
            limbsProgress = 1.0f;
            torsoProgress = 1.0f;
            headProgress = 1.0f;
            stage = TransformStage.FINALIZE;
            return;
        }
        if (elapsedTicks >= safetyCap) {
            timedOut = true;
            lockingProgress = 1.0f;
            scaleProgress = 1.0f;
            limbsProgress = 1.0f;
            torsoProgress = 1.0f;
            headProgress = 1.0f;
            finalizeProgress = 1.0f;
            stage = TransformStage.FINALIZE;
            completed = true;
            return;
        }

        switch (stage) {
            case IDLE -> {
                stage = TransformStage.LOCKING;
            }
            case LOCKING -> {
                lockingProgress = Math.min(1.0f, lockingProgress + (1.0f / LOCK_BASE_TICKS));
                if (lockingProgress >= 1.0f) {
                    stage = TransformStage.SCALE;
                }
            }
            case SCALE -> {
                float step = (1.0f / SCALE_BASE_TICKS) * clampSpeed(cfg.overallSpeedMultiplier * cfg.scaleStageSpeed);
                scaleProgress = Math.min(1.0f, scaleProgress + step);
                if (scaleProgress >= 1.0f) {
                    stage = TransformStage.LIMBS;
                }
            }
            case LIMBS -> {
                float step = (1.0f / LIMBS_BASE_TICKS) * clampSpeed(cfg.overallSpeedMultiplier * cfg.limbsStageSpeed);
                limbsProgress = Math.min(1.0f, limbsProgress + step);
                if (limbsProgress >= 1.0f) {
                    stage = TransformStage.TORSO;
                }
            }
            case TORSO -> {
                float step = (1.0f / TORSO_BASE_TICKS) * clampSpeed(cfg.overallSpeedMultiplier * cfg.torsoStageSpeed);
                torsoProgress = Math.min(1.0f, torsoProgress + step);
                if (torsoProgress >= 1.0f) {
                    stage = TransformStage.HEAD;
                }
            }
            case HEAD -> {
                float step = (1.0f / HEAD_BASE_TICKS) * clampSpeed(cfg.overallSpeedMultiplier * cfg.headStageSpeed);
                headProgress = Math.min(1.0f, headProgress + step);
                if (headProgress >= 1.0f) {
                    stage = TransformStage.FINALIZE;
                }
            }
            case FINALIZE -> {
                finalizeProgress = Math.min(1.0f, finalizeProgress + (1.0f / FINALIZE_BASE_TICKS));
                if (finalizeProgress >= 0.9999f) {
                    finalizeProgress = 1.0f;
                    completed = true;
                }
            }
        }
    }

    public int estimatedScaleDurationTicks(BioSpliceConfig config) {
        BioSpliceConfig cfg = config != null ? config : new BioSpliceConfig();
        return Math.max(10, Math.round(SCALE_BASE_TICKS / clampSpeed(cfg.overallSpeedMultiplier * cfg.scaleStageSpeed)));
    }

    public MorphPhase toMorphPhase() {
        return switch (stage) {
            case IDLE -> MorphPhase.IDLE;
            case LOCKING -> MorphPhase.LOCKING;
            case SCALE -> MorphPhase.INJECTING;
            case LIMBS, TORSO, HEAD -> MorphPhase.PARTIAL_MORPH;
            case FINALIZE -> finalizeProgress < 0.45f ? MorphPhase.NEURAL_LOCK : MorphPhase.STABILIZING;
        };
    }

    public float overallProgress() {
        float raw = 0.08f * lockingProgress
                + 0.16f * scaleProgress
                + 0.24f * limbsProgress
                + 0.22f * torsoProgress
                + 0.20f * headProgress
                + 0.10f * finalizeProgress;
        return Math.max(0.0f, Math.min(1.0f, raw));
    }

    public float skinSpreadProgress() {
        return Math.max(0.0f, Math.min(1.0f, (limbsProgress + torsoProgress + headProgress) / 3.0f));
    }

    public TransformStage stage() { return stage; }
    public float lockingProgress() { return lockingProgress; }
    public float scaleProgress() { return scaleProgress; }
    public float limbsProgress() { return limbsProgress; }
    public float torsoProgress() { return torsoProgress; }
    public float headProgress() { return headProgress; }
    public float finalizeProgress() { return finalizeProgress; }
    public int elapsedTicks() { return elapsedTicks; }
    public boolean isTimedOut() { return timedOut; }
    public boolean isCompleted() { return completed; }

    private static float clampSpeed(double speed) {
        if (Double.isNaN(speed)) {
            return 1.0f;
        }
        if (Double.isInfinite(speed)) {
            return speed > 0 ? 12.0f : 0.05f;
        }
        return (float) Math.max(0.05, Math.min(12.0, speed));
    }
}

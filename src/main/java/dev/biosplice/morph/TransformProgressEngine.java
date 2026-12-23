package dev.biosplice.morph;

import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.type.UnitInterval;

import java.util.List;
public final class TransformProgressEngine {
    public static final float LOCK_BASE_TICKS = 90.0f;
    public static final float SCALE_BASE_TICKS = 100.0f;
    public static final float LIMBS_BASE_TICKS = 140.0f;
    public static final float LIMBS_LIMBLESS_BASE_TICKS = 210.0f;
    public static final float TORSO_BASE_TICKS = 130.0f;
    public static final float BODY_FEATURES_BASE_TICKS = 75.0f;
    public static final float HEAD_BASE_TICKS = 120.0f;
    public static final float HEAD_FEATURES_BASE_TICKS = 65.0f;
    public static final float FINALIZE_BASE_TICKS = 100.0f;

    private final SpeciesFeatureProfile featureProfile;
    private final List<TransformStage> stagePlan;
    private int stageIndex = 0;
    private float stageProgress = 0.0f;
    private boolean completed = false;
    private boolean timedOut = false;
    private int elapsedTicks = 0;

    public TransformProgressEngine() {
        this(SpeciesFeatureProfile.ALL);
    }

    public TransformProgressEngine(SpeciesFeatureProfile featureProfile) {
        this.featureProfile = featureProfile;
        this.stagePlan = this.featureProfile.stagePlan();
    }

    public TransformProgressEngine(boolean hasBodyFeatures, boolean hasHeadFeatures) {
        this(new SpeciesFeatureProfile(hasBodyFeatures, hasHeadFeatures));
    }

    public SpeciesFeatureProfile featureProfile() {
        return featureProfile;
    }

    public List<TransformStage> stagePlan() {
        return stagePlan;
    }

    public void tick(BioSpliceConfig config) {
        if (completed) {
            return;
        }
        BioSpliceConfig cfg = config;
        elapsedTicks++;

        int safetyCap = Math.max(200, cfg.safetyTimeoutTicks());
        int timeoutTrigger = Math.max(1, safetyCap - (int) FINALIZE_BASE_TICKS - 1);
        TransformStage current = currentStage();
        if (elapsedTicks >= timeoutTrigger && current != TransformStage.FINALIZE) {
            jumpToFinalize(true);
            return;
        }
        if (elapsedTicks >= safetyCap) {
            completed = true;
            timedOut = true;
            stageIndex = stagePlan.size() - 1;
            stageProgress = 1.0f;
            return;
        }

        float step = stageStep(current, cfg);
        float next = Math.min(1.0f, stageProgress + step);
        float threshold = current == TransformStage.FINALIZE ? 0.9999f : 1.0f;
        if (next >= threshold) {
            if (stageIndex + 1 < stagePlan.size()) {
                stageIndex++;
                stageProgress = 0.0f;
            } else {
                completed = true;
                stageProgress = 1.0f;
            }
        } else {
            stageProgress = next;
        }
    }

    private void jumpToFinalize(boolean isTimeout) {
        int finIdx = stagePlan.indexOf(TransformStage.FINALIZE);
        stageIndex = finIdx >= 0 ? finIdx : stagePlan.size() - 1;
        stageProgress = 0.0f;
        timedOut = isTimeout;
    }

    private float stageStep(TransformStage stage, BioSpliceConfig cfg) {
        return switch (stage) {
            case IDLE, LOCKING -> (1.0f / LOCK_BASE_TICKS) * clampSpeed(cfg.overallSpeedMultiplier * cfg.lockingStageSpeed);
            case SCALE -> (1.0f / SCALE_BASE_TICKS) * clampSpeed(cfg.overallSpeedMultiplier * cfg.scaleStageSpeed);
            case LIMBS -> {
                float limbsBase = featureProfile.limbless() ? LIMBS_LIMBLESS_BASE_TICKS : LIMBS_BASE_TICKS;
                double speed = cfg.overallSpeedMultiplier * cfg.limbsStageSpeed * subPhaseSpeed(stage, stageProgress, cfg);
                yield (1.0f / limbsBase) * clampSpeed(speed);
            }
            case TORSO -> {
                double speed = cfg.overallSpeedMultiplier * cfg.torsoStageSpeed * subPhaseSpeed(stage, stageProgress, cfg);
                yield (1.0f / TORSO_BASE_TICKS) * clampSpeed(speed);
            }
            case BODY_FEATURES -> (1.0f / BODY_FEATURES_BASE_TICKS) * clampSpeed(cfg.overallSpeedMultiplier * cfg.bodyFeaturesStageSpeed);
            case HEAD -> {
                double speed = cfg.overallSpeedMultiplier * cfg.headStageSpeed * subPhaseSpeed(stage, stageProgress, cfg);
                yield (1.0f / HEAD_BASE_TICKS) * clampSpeed(speed);
            }
            case HEAD_FEATURES -> (1.0f / HEAD_FEATURES_BASE_TICKS) * clampSpeed(cfg.overallSpeedMultiplier * cfg.headFeaturesStageSpeed);
            case FINALIZE -> (1.0f / FINALIZE_BASE_TICKS) * clampSpeed(cfg.overallSpeedMultiplier * cfg.finalizeStageSpeed);
        };
    }

    private static float stageWeight(TransformStage stage) {
        return switch (stage) {
            case IDLE -> 0.0f;
            case LOCKING -> 0.07f;
            case SCALE -> 0.14f;
            case LIMBS -> 0.20f;
            case TORSO -> 0.18f;
            case BODY_FEATURES -> 0.11f;
            case HEAD -> 0.14f;
            case HEAD_FEATURES -> 0.08f;
            case FINALIZE -> 0.08f;
        };
    }

    private TransformStage currentStage() {
        return stagePlan.get(Math.min(stageIndex, stagePlan.size() - 1));
    }

    private float progressFor(TransformStage target) {
        if (completed) {
            return 1.0f;
        }
        int idx = stagePlan.indexOf(target);
        if (idx < 0) {
            return 0.0f;
        }
        if (idx < stageIndex) {
            return 1.0f;
        }
        if (idx == stageIndex) {
            return stageProgress;
        }
        return 0.0f;
    }

    public int estimatedScaleDurationTicks(BioSpliceConfig config) {
        BioSpliceConfig cfg = config;
        return Math.max(10, Math.round(SCALE_BASE_TICKS / clampSpeed(cfg.overallSpeedMultiplier * cfg.scaleStageSpeed)));
    }

    public void completeImmediately() {
        this.completed = true;
        this.timedOut = false;
        this.stageIndex = stagePlan.size() - 1;
        this.stageProgress = 1.0f;
    }

    public TransformProgress state() {
        if (completed) {
            return new TransformProgress.Completed(timedOut);
        }
        UnitInterval p = UnitInterval.ofClamped(stageProgress);
        return switch (currentStage()) {
            case IDLE -> TransformProgress.IDLE;
            case LOCKING -> new TransformProgress.Locking(p);
            case SCALE -> new TransformProgress.Scaling(p);
            case LIMBS -> new TransformProgress.InfusingLimbs(p);
            case TORSO -> new TransformProgress.InfusingTorso(p);
            case BODY_FEATURES -> new TransformProgress.DevelopingBodyFeatures(p);
            case HEAD -> new TransformProgress.RemappingHead(p);
            case HEAD_FEATURES -> new TransformProgress.DevelopingHeadFeatures(p);
            case FINALIZE -> new TransformProgress.Finalizing(p, timedOut);
        };
    }

    public MorphPhase toMorphPhase() {
        return state().toMorphPhase();
    }

    public float overallProgress() {
        if (completed) {
            return 1.0f;
        }
        float done = 0.0f;
        float total = 0.0f;
        for (int i = 0; i < stagePlan.size(); i++) {
            float w = stageWeight(stagePlan.get(i));
            total += w;
            if (i < stageIndex) {
                done += w;
            } else if (i == stageIndex) {
                done += w * stageProgress;
            }
        }
        return total > 1e-5f ? Math.max(0.0f, Math.min(1.0f, done / total)) : 0.0f;
    }

    public float skinSpreadProgress() {
        return Math.max(0.0f, Math.min(1.0f, (limbsProgress() + torsoProgress() + headProgress()) / 3.0f));
    }

    public StageProgresses toStageProgresses() {
        return StageProgresses.ofClamped(
                scaleProgress(),
                limbsProgress(),
                torsoProgress(),
                bodyFeaturesProgress(),
                headProgress(),
                headFeaturesProgress(),
                overallProgress()
        );
    }

    public TransformStage stage() { return completed ? TransformStage.FINALIZE : currentStage(); }
    public float lockingProgress() { return progressFor(TransformStage.LOCKING); }
    public float scaleProgress() { return progressFor(TransformStage.SCALE); }
    public float limbsProgress() { return progressFor(TransformStage.LIMBS); }
    public float torsoProgress() { return progressFor(TransformStage.TORSO); }
    public float bodyFeaturesProgress() { return progressFor(TransformStage.BODY_FEATURES); }
    public float headProgress() { return progressFor(TransformStage.HEAD); }
    public float headFeaturesProgress() { return progressFor(TransformStage.HEAD_FEATURES); }
    public float finalizeProgress() { return progressFor(TransformStage.FINALIZE); }
    public int elapsedTicks() { return elapsedTicks; }
    public boolean isTimedOut() { return timedOut; }
    public boolean isCompleted() { return completed; }

    private static float clampSpeed(double speed) {
        if (Double.isNaN(speed)) {
            return 1.0f;
        }
        if (Double.isInfinite(speed)) {
            return speed > 0 ? 24.0f : 0.02f;
        }
        return (float) Math.max(0.02, Math.min(24.0, speed));
    }

    private static double subPhaseSpeed(TransformStage stage, float progress, BioSpliceConfig cfg) {
        return switch (stage) {
            case LIMBS -> progress < 0.36f
                    ? cfg.paintSubPhaseSpeed
                    : (progress < 0.68f ? cfg.resizeSubPhaseSpeed : cfg.carveSubPhaseSpeed);
            case TORSO -> progress < 0.36f
                    ? cfg.paintSubPhaseSpeed
                    : (progress < 0.72f ? cfg.resizeSubPhaseSpeed : cfg.carveSubPhaseSpeed);
            case HEAD -> progress < 0.44f
                    ? cfg.paintSubPhaseSpeed
                    : (progress < 0.74f ? cfg.resizeSubPhaseSpeed : cfg.carveSubPhaseSpeed);
            default -> 1.0;
        };
    }
}

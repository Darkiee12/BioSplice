package dev.biosplice.morph;

import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.type.UnitInterval;

public final class TransformProgressEngine {
    public static final float LOCK_BASE_TICKS = 90.0f;
    public static final float SCALE_BASE_TICKS = 100.0f;
    public static final float LIMBS_BASE_TICKS = 140.0f;
    public static final float TORSO_BASE_TICKS = 130.0f;
    public static final float BODY_FEATURES_BASE_TICKS = 75.0f;
    public static final float HEAD_BASE_TICKS = 120.0f;
    public static final float HEAD_FEATURES_BASE_TICKS = 65.0f;
    public static final float FINALIZE_BASE_TICKS = 100.0f;

    private final SpeciesFeatureProfile featureProfile;
    private TransformProgress state = new TransformProgress.Locking(UnitInterval.ZERO);
    private int elapsedTicks = 0;

    public TransformProgressEngine() {
        this(SpeciesFeatureProfile.ALL);
    }

    public TransformProgressEngine(SpeciesFeatureProfile featureProfile) {
        this.featureProfile = featureProfile != null ? featureProfile : SpeciesFeatureProfile.ALL;
    }

    public TransformProgressEngine(boolean hasBodyFeatures, boolean hasHeadFeatures) {
        this(new SpeciesFeatureProfile(hasBodyFeatures, hasHeadFeatures));
    }

    public SpeciesFeatureProfile featureProfile() {
        return featureProfile;
    }

    public void tick(BioSpliceConfig config) {
        if (state.isCompleted()) {
            return;
        }
        BioSpliceConfig cfg = config != null ? config : new BioSpliceConfig();
        elapsedTicks++;

        int safetyCap = Math.max(200, cfg.safetyTimeoutTicks());
        int timeoutTrigger = Math.max(1, safetyCap - (int) FINALIZE_BASE_TICKS - 1);
        if (elapsedTicks >= timeoutTrigger && state.stage() != TransformStage.FINALIZE) {
            state = new TransformProgress.Finalizing(UnitInterval.ZERO, true);
            return;
        }
        if (elapsedTicks >= safetyCap) {
            state = new TransformProgress.Completed(true);
            return;
        }

        state = switch (state) {
            case TransformProgress.Idle i -> new TransformProgress.Locking(UnitInterval.ZERO);
            case TransformProgress.Locking l -> {
                float next = Math.min(1.0f, l.progress().value() + (1.0f / LOCK_BASE_TICKS));
                yield next >= 1.0f
                        ? new TransformProgress.Scaling(UnitInterval.ZERO)
                        : new TransformProgress.Locking(UnitInterval.ofClamped(next));
            }
            case TransformProgress.Scaling s -> {
                float step = (1.0f / SCALE_BASE_TICKS) * clampSpeed(cfg.overallSpeedMultiplier * cfg.scaleStageSpeed);
                float next = Math.min(1.0f, s.progress().value() + step);
                yield next >= 1.0f
                        ? new TransformProgress.InfusingLimbs(UnitInterval.ZERO)
                        : new TransformProgress.Scaling(UnitInterval.ofClamped(next));
            }
            case TransformProgress.InfusingLimbs l -> {
                float step = (1.0f / LIMBS_BASE_TICKS) * clampSpeed(cfg.overallSpeedMultiplier * cfg.limbsStageSpeed);
                float next = Math.min(1.0f, l.progress().value() + step);
                yield next >= 1.0f
                        ? new TransformProgress.InfusingTorso(UnitInterval.ZERO)
                        : new TransformProgress.InfusingLimbs(UnitInterval.ofClamped(next));
            }
            case TransformProgress.InfusingTorso t -> {
                float step = (1.0f / TORSO_BASE_TICKS) * clampSpeed(cfg.overallSpeedMultiplier * cfg.torsoStageSpeed);
                float next = Math.min(1.0f, t.progress().value() + step);
                yield next >= 1.0f
                        ? (featureProfile.hasBodyFeatures()
                                ? new TransformProgress.DevelopingBodyFeatures(UnitInterval.ZERO)
                                : new TransformProgress.RemappingHead(UnitInterval.ZERO))
                        : new TransformProgress.InfusingTorso(UnitInterval.ofClamped(next));
            }
            case TransformProgress.DevelopingBodyFeatures bf -> {
                float step = (1.0f / BODY_FEATURES_BASE_TICKS) * clampSpeed(cfg.overallSpeedMultiplier * cfg.bodyFeaturesStageSpeed);
                float next = Math.min(1.0f, bf.progress().value() + step);
                yield next >= 1.0f
                        ? new TransformProgress.RemappingHead(UnitInterval.ZERO)
                        : new TransformProgress.DevelopingBodyFeatures(UnitInterval.ofClamped(next));
            }
            case TransformProgress.RemappingHead h -> {
                float step = (1.0f / HEAD_BASE_TICKS) * clampSpeed(cfg.overallSpeedMultiplier * cfg.headStageSpeed);
                float next = Math.min(1.0f, h.progress().value() + step);
                yield next >= 1.0f
                        ? (featureProfile.hasHeadFeatures()
                                ? new TransformProgress.DevelopingHeadFeatures(UnitInterval.ZERO)
                                : new TransformProgress.Finalizing(UnitInterval.ZERO, false))
                        : new TransformProgress.RemappingHead(UnitInterval.ofClamped(next));
            }
            case TransformProgress.DevelopingHeadFeatures hf -> {
                float step = (1.0f / HEAD_FEATURES_BASE_TICKS) * clampSpeed(cfg.overallSpeedMultiplier * cfg.headFeaturesStageSpeed);
                float next = Math.min(1.0f, hf.progress().value() + step);
                yield next >= 1.0f
                        ? new TransformProgress.Finalizing(UnitInterval.ZERO, false)
                        : new TransformProgress.DevelopingHeadFeatures(UnitInterval.ofClamped(next));
            }
            case TransformProgress.Finalizing f -> {
                float next = Math.min(1.0f, f.progress().value() + (1.0f / FINALIZE_BASE_TICKS));
                yield next >= 0.9999f
                        ? new TransformProgress.Completed(f.timedOut())
                        : new TransformProgress.Finalizing(UnitInterval.ofClamped(next), f.timedOut());
            }
            case TransformProgress.Completed c -> c;
        };
    }

    public int estimatedScaleDurationTicks(BioSpliceConfig config) {
        BioSpliceConfig cfg = config != null ? config : new BioSpliceConfig();
        return Math.max(10, Math.round(SCALE_BASE_TICKS / clampSpeed(cfg.overallSpeedMultiplier * cfg.scaleStageSpeed)));
    }

    public void completeImmediately() {
        this.state = new TransformProgress.Completed(false);
    }

    public TransformProgress state() { return state; }
    public MorphPhase toMorphPhase() { return state.toMorphPhase(); }
    public float overallProgress() { return state.overall().value(); }
    public float skinSpreadProgress() { return state.skinSpread().value(); }
    public StageProgresses toStageProgresses() { return state.toStageProgresses(); }

    public TransformStage stage() { return state.stage(); }
    public float lockingProgress() { return state.locking().value(); }
    public float scaleProgress() { return state.scale().value(); }
    public float limbsProgress() { return state.limbs().value(); }
    public float torsoProgress() { return state.torso().value(); }
    public float bodyFeaturesProgress() { return state.bodyFeatures().value(); }
    public float headProgress() { return state.head().value(); }
    public float headFeaturesProgress() { return state.headFeatures().value(); }
    public float finalizeProgress() { return state.finalizeStage().value(); }
    public int elapsedTicks() { return elapsedTicks; }
    public boolean isTimedOut() { return state.isTimedOut(); }
    public boolean isCompleted() { return state.isCompleted(); }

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

package dev.biosplice.morph;

import dev.biosplice.type.UnitInterval;

public sealed interface TransformProgress permits
        TransformProgress.Idle,
        TransformProgress.Locking,
        TransformProgress.Scaling,
        TransformProgress.InfusingLimbs,
        TransformProgress.InfusingTorso,
        TransformProgress.RemappingHead,
        TransformProgress.Finalizing,
        TransformProgress.Completed {

    Idle IDLE = new Idle();

    record Idle() implements TransformProgress {}
    record Locking(UnitInterval progress) implements TransformProgress {}
    record Scaling(UnitInterval progress) implements TransformProgress {}
    record InfusingLimbs(UnitInterval progress) implements TransformProgress {}
    record InfusingTorso(UnitInterval progress) implements TransformProgress {}
    record RemappingHead(UnitInterval progress) implements TransformProgress {}
    record Finalizing(UnitInterval progress, boolean timedOut) implements TransformProgress {
        public Finalizing(UnitInterval progress) {
            this(progress, false);
        }
    }
    record Completed(boolean timedOut) implements TransformProgress {}

    default TransformStage stage() {
        return switch (this) {
            case Idle i -> TransformStage.IDLE;
            case Locking l -> TransformStage.LOCKING;
            case Scaling s -> TransformStage.SCALE;
            case InfusingLimbs l -> TransformStage.LIMBS;
            case InfusingTorso t -> TransformStage.TORSO;
            case RemappingHead h -> TransformStage.HEAD;
            case Finalizing f -> TransformStage.FINALIZE;
            case Completed c -> TransformStage.FINALIZE;
        };
    }

    default MorphPhase toMorphPhase() {
        return switch (this) {
            case Idle i -> MorphPhase.IDLE;
            case Locking l -> MorphPhase.LOCKING;
            case Scaling s -> MorphPhase.INJECTING;
            case InfusingLimbs l -> MorphPhase.PARTIAL_MORPH;
            case InfusingTorso t -> MorphPhase.PARTIAL_MORPH;
            case RemappingHead h -> MorphPhase.PARTIAL_MORPH;
            case Finalizing f -> f.progress().value() < 0.45f ? MorphPhase.NEURAL_LOCK : MorphPhase.STABILIZING;
            case Completed c -> MorphPhase.STABILIZING;
        };
    }

    default UnitInterval locking() {
        return switch (this) {
            case Idle _ -> UnitInterval.ZERO;
            case Locking l -> l.progress();
            case Scaling _, InfusingLimbs _, InfusingTorso _, RemappingHead _, Finalizing _, Completed _ -> UnitInterval.ONE;
        };
    }

    default UnitInterval scale() {
        return switch (this) {
            case Idle _, Locking _ -> UnitInterval.ZERO;
            case Scaling s -> s.progress();
            case InfusingLimbs _, InfusingTorso _, RemappingHead _, Finalizing _, Completed _ -> UnitInterval.ONE;
        };
    }

    default UnitInterval limbs() {
        return switch (this) {
            case Idle _, Locking _, Scaling _ -> UnitInterval.ZERO;
            case InfusingLimbs l -> l.progress();
            case InfusingTorso _, RemappingHead _, Finalizing _, Completed _ -> UnitInterval.ONE;
        };
    }

    default UnitInterval torso() {
        return switch (this) {
            case Idle _, Locking _, Scaling _, InfusingLimbs _ -> UnitInterval.ZERO;
            case InfusingTorso t -> t.progress();
            case RemappingHead _, Finalizing _, Completed _ -> UnitInterval.ONE;
        };
    }

    default UnitInterval head() {
        return switch (this) {
            case Idle _, Locking _, Scaling _, InfusingLimbs _, InfusingTorso _ -> UnitInterval.ZERO;
            case RemappingHead h -> h.progress();
            case Finalizing _, Completed _ -> UnitInterval.ONE;
        };
    }

    default UnitInterval finalizeStage() {
        return switch (this) {
            case Idle _, Locking _, Scaling _, InfusingLimbs _, InfusingTorso _, RemappingHead _ -> UnitInterval.ZERO;
            case Finalizing f -> f.progress();
            case Completed _ -> UnitInterval.ONE;
        };
    }

    default UnitInterval overall() {
        float raw = 0.08f * locking().value()
                + 0.16f * scale().value()
                + 0.24f * limbs().value()
                + 0.22f * torso().value()
                + 0.20f * head().value()
                + 0.10f * finalizeStage().value();
        return UnitInterval.ofClamped(raw);
    }

    default UnitInterval skinSpread() {
        return UnitInterval.ofClamped((limbs().value() + torso().value() + head().value()) / 3.0f);
    }

    default StageProgresses toStageProgresses() {
        return new StageProgresses(scale(), limbs(), torso(), head(), overall());
    }

    default boolean isCompleted() {
        return this instanceof Completed;
    }

    default boolean isTimedOut() {
        return switch (this) {
            case Finalizing f -> f.timedOut();
            case Completed c -> c.timedOut();
            default -> false;
        };
    }
}

package dev.biosplice.domain.eggchamber;

import java.util.Objects;
import java.util.UUID;

public sealed interface TransformationState permits
        TransformationState.Idle,
        TransformationState.LockIn,
        TransformationState.Encapsulate,
        TransformationState.BuildEgg,
        TransformationState.SubmergeAndPartialMorph,
        TransformationState.Dissolve,
        TransformationState.PipeTransfer,
        TransformationState.ArmInject,
        TransformationState.IncubationDelay,
        TransformationState.HatchComplete {

    DurationTicks LOCK_IN_DURATION = new DurationTicks(20);
    DurationTicks ENCAPSULATE_DURATION = new DurationTicks(50);
    DurationTicks BUILD_EGG_DURATION = new DurationTicks(40);
    DurationTicks SUBMERGE_DURATION = new DurationTicks(130);
    DurationTicks DISSOLVE_DURATION = new DurationTicks(1200);
    DurationTicks PIPE_TRANSFER_DURATION = new DurationTicks(140);
    DurationTicks ARM_INJECT_DURATION = new DurationTicks(60);
    DurationTicks INCUBATION_DELAY_DURATION = new DurationTicks(40);
    DurationTicks HATCH_COMPLETE_DURATION = new DurationTicks(30);

    int stateId();

    TickCount stateTicks();

    DurationTicks stateDuration();

    record Idle() implements TransformationState {
        public static final Idle INSTANCE = new Idle();

        @Override
        public int stateId() {
            return 0;
        }

        @Override
        public TickCount stateTicks() {
            return TickCount.ZERO;
        }

        @Override
        public DurationTicks stateDuration() {
            return DurationTicks.ONE;
        }
    }

    record LockIn(
            UUID playerId,
            TargetMobId targetMob,
            ChamberAnchor anchor,
            TickCount elapsed,
            CameraBlend cameraBlend
    ) implements TransformationState {
        public LockIn {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(targetMob, "targetMob");
            Objects.requireNonNull(anchor, "anchor");
            Objects.requireNonNull(elapsed, "elapsed");
            Objects.requireNonNull(cameraBlend, "cameraBlend");
        }

        @Override
        public int stateId() {
            return 1;
        }

        @Override
        public TickCount stateTicks() {
            return elapsed;
        }

        @Override
        public DurationTicks stateDuration() {
            return LOCK_IN_DURATION;
        }
    }

    record Encapsulate(
            UUID playerId,
            TargetMobId targetMob,
            ChamberAnchor anchor,
            TickCount elapsed,
            NormalizedProgress rigWrapProgress,
            EggBuildProgress earlyEggProgress
    ) implements TransformationState {
        public Encapsulate {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(targetMob, "targetMob");
            Objects.requireNonNull(anchor, "anchor");
            Objects.requireNonNull(elapsed, "elapsed");
            Objects.requireNonNull(rigWrapProgress, "rigWrapProgress");
            Objects.requireNonNull(earlyEggProgress, "earlyEggProgress");
            if (earlyEggProgress.value() > 0.3501f) {
                throw new IllegalArgumentException("earlyEggProgress exceeds 0.35: " + earlyEggProgress.value());
            }
        }

        @Override
        public int stateId() {
            return 2;
        }

        @Override
        public TickCount stateTicks() {
            return elapsed;
        }

        @Override
        public DurationTicks stateDuration() {
            return ENCAPSULATE_DURATION;
        }
    }

    record BuildEgg(
            UUID playerId,
            TargetMobId targetMob,
            ChamberAnchor anchor,
            TickCount elapsed,
            EggBuildProgress eggProgress
    ) implements TransformationState {
        public BuildEgg {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(targetMob, "targetMob");
            Objects.requireNonNull(anchor, "anchor");
            Objects.requireNonNull(elapsed, "elapsed");
            Objects.requireNonNull(eggProgress, "eggProgress");
            if (eggProgress.value() < 0.3499f) {
                throw new IllegalArgumentException("BuildEgg eggProgress must be >= 0.35: " + eggProgress.value());
            }
        }

        @Override
        public int stateId() {
            return 3;
        }

        @Override
        public TickCount stateTicks() {
            return elapsed;
        }

        @Override
        public DurationTicks stateDuration() {
            return BUILD_EGG_DURATION;
        }
    }

    record SubmergeAndPartialMorph(
            UUID playerId,
            TargetMobId targetMob,
            ChamberAnchor anchor,
            TickCount elapsed,
            PourSubPhase pourPhase,
            FluidLevel fluidLevel,
            MorphFactor morphFactor,
            NormalizedProgress wetnessFactor
    ) implements TransformationState {
        public SubmergeAndPartialMorph {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(targetMob, "targetMob");
            Objects.requireNonNull(anchor, "anchor");
            Objects.requireNonNull(elapsed, "elapsed");
            Objects.requireNonNull(pourPhase, "pourPhase");
            Objects.requireNonNull(fluidLevel, "fluidLevel");
            Objects.requireNonNull(morphFactor, "morphFactor");
            Objects.requireNonNull(wetnessFactor, "wetnessFactor");
            if (elapsed.value() <= 8 && fluidLevel.value() > 0.0f) {
                throw new IllegalArgumentException("fluidLevel must be 0.0 during 8-tick floor impact delay");
            }
        }

        @Override
        public int stateId() {
            return 4;
        }

        @Override
        public TickCount stateTicks() {
            return elapsed;
        }

        @Override
        public DurationTicks stateDuration() {
            return SUBMERGE_DURATION;
        }
    }

    record Dissolve(
            UUID playerId,
            TargetMobId targetMob,
            ChamberAnchor anchor,
            TickCount elapsed,
            EntityAlpha playerAlpha,
            NormalizedProgress agitationLevel,
            DurationTicks duration
    ) implements TransformationState {
        public Dissolve {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(targetMob, "targetMob");
            Objects.requireNonNull(anchor, "anchor");
            Objects.requireNonNull(elapsed, "elapsed");
            Objects.requireNonNull(playerAlpha, "playerAlpha");
            Objects.requireNonNull(agitationLevel, "agitationLevel");
            Objects.requireNonNull(duration, "duration");
        }

        public Dissolve(
                UUID playerId,
                TargetMobId targetMob,
                ChamberAnchor anchor,
                TickCount elapsed,
                EntityAlpha playerAlpha,
                NormalizedProgress agitationLevel
        ) {
            this(playerId, targetMob, anchor, elapsed, playerAlpha, agitationLevel, DISSOLVE_DURATION);
        }

        @Override
        public int stateId() {
            return 5;
        }

        @Override
        public TickCount stateTicks() {
            return elapsed;
        }

        @Override
        public DurationTicks stateDuration() {
            return duration;
        }
    }

    record PipeTransfer(
            UUID playerId,
            TargetMobId targetMob,
            ChamberAnchor anchor,
            TickCount elapsed,
            FluidLevel remainingPodFluid,
            ConduitFlowProgress conduitFlow,
            DurationTicks duration
    ) implements TransformationState {
        public PipeTransfer {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(targetMob, "targetMob");
            Objects.requireNonNull(anchor, "anchor");
            Objects.requireNonNull(elapsed, "elapsed");
            Objects.requireNonNull(remainingPodFluid, "remainingPodFluid");
            Objects.requireNonNull(conduitFlow, "conduitFlow");
            Objects.requireNonNull(duration, "duration");
        }

        public PipeTransfer(
                UUID playerId,
                TargetMobId targetMob,
                ChamberAnchor anchor,
                TickCount elapsed,
                FluidLevel remainingPodFluid,
                ConduitFlowProgress conduitFlow
        ) {
            this(playerId, targetMob, anchor, elapsed, remainingPodFluid, conduitFlow, PIPE_TRANSFER_DURATION);
        }

        @Override
        public int stateId() {
            return 6;
        }

        @Override
        public TickCount stateTicks() {
            return elapsed;
        }

        @Override
        public DurationTicks stateDuration() {
            return duration;
        }
    }

    record ArmInject(
            UUID playerId,
            TargetMobId targetMob,
            ChamberAnchor anchor,
            TickCount elapsed,
            ArmDockProgress armDock,
            NormalizedProgress eggFillLevel
    ) implements TransformationState {
        public ArmInject {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(targetMob, "targetMob");
            Objects.requireNonNull(anchor, "anchor");
            Objects.requireNonNull(elapsed, "elapsed");
            Objects.requireNonNull(armDock, "armDock");
            Objects.requireNonNull(eggFillLevel, "eggFillLevel");
        }

        @Override
        public int stateId() {
            return 7;
        }

        @Override
        public TickCount stateTicks() {
            return elapsed;
        }

        @Override
        public DurationTicks stateDuration() {
            return ARM_INJECT_DURATION;
        }
    }

    record IncubationDelay(
            UUID playerId,
            TargetMobId targetMob,
            ChamberAnchor anchor,
            TickCount elapsed,
            NormalizedProgress rigResetProgress,
            NormalizedProgress eggPulsePhase,
            boolean playerPositionSyncedToEgg
    ) implements TransformationState {
        public IncubationDelay {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(targetMob, "targetMob");
            Objects.requireNonNull(anchor, "anchor");
            Objects.requireNonNull(elapsed, "elapsed");
            Objects.requireNonNull(rigResetProgress, "rigResetProgress");
            Objects.requireNonNull(eggPulsePhase, "eggPulsePhase");
        }

        @Override
        public int stateId() {
            return 8;
        }

        @Override
        public TickCount stateTicks() {
            return elapsed;
        }

        @Override
        public DurationTicks stateDuration() {
            return INCUBATION_DELAY_DURATION;
        }
    }

    record HatchComplete(
            UUID playerId,
            TargetMobId targetMob,
            ChamberAnchor anchor,
            TickCount elapsed,
            NormalizedProgress hatchBreakProgress,
            CameraBlend cameraReturnBlend
    ) implements TransformationState {
        public HatchComplete {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(targetMob, "targetMob");
            Objects.requireNonNull(anchor, "anchor");
            Objects.requireNonNull(elapsed, "elapsed");
            Objects.requireNonNull(hatchBreakProgress, "hatchBreakProgress");
            Objects.requireNonNull(cameraReturnBlend, "cameraReturnBlend");
        }

        @Override
        public int stateId() {
            return 9;
        }

        @Override
        public TickCount stateTicks() {
            return elapsed;
        }

        @Override
        public DurationTicks stateDuration() {
            return HATCH_COMPLETE_DURATION;
        }
    }
}

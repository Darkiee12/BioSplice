package dev.biosplice.domain.eggchamber;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public final class TransformationEngine {
    public static final int VALVE_PHASE_END = 15;
    public static final int FLOOR_IMPACT_DELAY_TICKS = 8;
    public static final int POOL_RISE_END = 115;
    public static final int ENCAPSULATE_EARLY_EGG_START = 30;
    public static final int ARM_DOCK_TICKS = 25;
    public static final int ARM_FILL_START_TICKS = 20;

    private TransformationEngine() {}

    public static StepOutcome step(TransformationState current, ChamberContext ctx) {
        Objects.requireNonNull(current, "current");
        Objects.requireNonNull(ctx, "ctx");

        if (!(current instanceof TransformationState.Idle)) {
            if (!ctx.multiblockIntact()) {
                return abort(current, AbortReason.MULTIBLOCK_BROKEN);
            }
            if (!ctx.playerConnected()) {
                return abort(current, AbortReason.PLAYER_DISCONNECTED);
            }
            if (!ctx.playerAlive()) {
                return abort(current, AbortReason.PLAYER_DIED);
            }
            if (!ctx.sameDimension()) {
                return abort(current, AbortReason.DIMENSION_CHANGED);
            }
        }

        return switch (current) {
            case TransformationState.Idle _ -> stepIdle(ctx);
            case TransformationState.LockIn state -> stepLockIn(state);
            case TransformationState.Encapsulate state -> stepEncapsulate(state);
            case TransformationState.BuildEgg state -> stepBuildEgg(state);
            case TransformationState.SubmergeAndPartialMorph state -> stepSubmerge(state, ctx.dissolveDuration());
            case TransformationState.Dissolve state -> stepDissolve(state, ctx.pipeTransferDuration());
            case TransformationState.PipeTransfer state -> stepPipeTransfer(state);
            case TransformationState.ArmInject state -> stepArmInject(state);
            case TransformationState.IncubationDelay state -> stepIncubationDelay(state);
            case TransformationState.HatchComplete state -> stepHatchComplete(state);
        };
    }

    public static StepOutcome abort(TransformationState current, AbortReason reason) {
        Objects.requireNonNull(current, "current");
        Objects.requireNonNull(reason, "reason");

        return switch (current) {
            case TransformationState.Idle _ -> new StepOutcome(TransformationState.Idle.INSTANCE, List.of());
            case TransformationState.LockIn s -> buildAbortOutcome(s.playerId(), s.anchor(), false, reason);
            case TransformationState.Encapsulate s -> buildAbortOutcome(s.playerId(), s.anchor(), false, reason);
            case TransformationState.BuildEgg s -> buildAbortOutcome(s.playerId(), s.anchor(), false, reason);
            case TransformationState.SubmergeAndPartialMorph s -> buildAbortOutcome(s.playerId(), s.anchor(), false, reason);
            case TransformationState.Dissolve s -> buildAbortOutcome(s.playerId(), s.anchor(), false, reason);
            case TransformationState.PipeTransfer s -> buildAbortOutcome(s.playerId(), s.anchor(), false, reason);
            case TransformationState.ArmInject s -> buildAbortOutcome(s.playerId(), s.anchor(), true, reason);
            case TransformationState.IncubationDelay s -> buildAbortOutcome(s.playerId(), s.anchor(), true, reason);
            case TransformationState.HatchComplete s -> buildAbortOutcome(s.playerId(), s.anchor(), true, reason);
        };
    }

    private static StepOutcome buildAbortOutcome(
            UUID playerId,
            ChamberAnchor anchor,
            boolean mayHaveEggBlock,
            AbortReason reason
    ) {
        List<ChamberEffect> effects = new ArrayList<>();
        effects.add(new ChamberEffect.UnhidePlayerEntity(playerId));
        effects.add(new ChamberEffect.RestoreCamera(playerId));
        effects.add(new ChamberEffect.ReleaseAirlocks(anchor));
        if (mayHaveEggBlock) {
            effects.add(new ChamberEffect.RemoveEggShellBlock(anchor));
        }
        effects.add(new ChamberEffect.ResetPodController(anchor));
        effects.add(new ChamberEffect.PlaySound(anchor.centerPos(), ChamberSoundId.ABORT_ALARM, 0.85f, 0.65f));
        effects.add(new ChamberEffect.NotifyAbort(playerId, reason));
        effects.add(new ChamberEffect.BroadcastState(playerId, TransformationState.Idle.INSTANCE));
        return new StepOutcome(TransformationState.Idle.INSTANCE, effects);
    }

    private static StepOutcome stepIdle(ChamberContext ctx) {
        if (ctx.startRequest().isEmpty() || !ctx.multiblockIntact() || !ctx.playerAlive() || !ctx.playerConnected() || !ctx.sameDimension()) {
            return new StepOutcome(TransformationState.Idle.INSTANCE, List.of());
        }
        ChamberContext.StartRequest req = ctx.startRequest().orElseThrow();
        TransformationState.LockIn next = new TransformationState.LockIn(
                req.playerId(),
                req.targetMob(),
                req.anchor(),
                TickCount.ZERO,
                CameraBlend.FIRST_PERSON
        );
        List<ChamberEffect> effects = List.of(
                new ChamberEffect.SealAirlocks(req.anchor()),
                new ChamberEffect.LockPlayerAtCenter(req.playerId(), req.anchor()),
                new ChamberEffect.SetCameraBlend(req.playerId(), CameraBlend.FIRST_PERSON),
                new ChamberEffect.PlaySound(req.anchor().centerPos(), ChamberSoundId.AIRLOCK_SEAL, 0.9f, 0.8f),
                new ChamberEffect.BroadcastState(req.playerId(), next)
        );
        return new StepOutcome(next, effects);
    }

    private static StepOutcome stepLockIn(TransformationState.LockIn state) {
        TickCount nextTick = state.elapsed().next();
        List<ChamberEffect> effects = new ArrayList<>();
        effects.add(new ChamberEffect.LockPlayerAtCenter(state.playerId(), state.anchor()));
        if (nextTick.isAtLeast(TransformationState.LOCK_IN_DURATION)) {
            effects.add(new ChamberEffect.SetCameraBlend(state.playerId(), CameraBlend.CINEMATIC));
            TransformationState.Encapsulate next = new TransformationState.Encapsulate(
                    state.playerId(),
                    state.targetMob(),
                    state.anchor(),
                    TickCount.ZERO,
                    NormalizedProgress.ZERO,
                    EggBuildProgress.ZERO
            );
            effects.add(new ChamberEffect.PlaySound(state.anchor().centerPos(), ChamberSoundId.RIG_DESCEND, 0.85f, 0.9f));
            effects.add(new ChamberEffect.BroadcastState(state.playerId(), next));
            return new StepOutcome(next, effects);
        }
        CameraBlend blend = new CameraBlend(TransformationState.LOCK_IN_DURATION.fraction(nextTick));
        TransformationState.LockIn next = new TransformationState.LockIn(
                state.playerId(),
                state.targetMob(),
                state.anchor(),
                nextTick,
                blend
        );
        effects.add(new ChamberEffect.SetCameraBlend(state.playerId(), blend));
        effects.add(new ChamberEffect.BroadcastState(state.playerId(), next));
        return new StepOutcome(next, effects);
    }

    private static StepOutcome stepEncapsulate(TransformationState.Encapsulate state) {
        TickCount nextTick = state.elapsed().next();
        List<ChamberEffect> effects = new ArrayList<>();
        effects.add(new ChamberEffect.LockPlayerAtCenter(state.playerId(), state.anchor()));
        if (nextTick.isAtLeast(TransformationState.ENCAPSULATE_DURATION)) {
            TransformationState.BuildEgg next = new TransformationState.BuildEgg(
                    state.playerId(),
                    state.targetMob(),
                    state.anchor(),
                    TickCount.ZERO,
                    EggBuildProgress.ENCAPSULATE_CAP
            );
            effects.add(new ChamberEffect.PlaySound(state.anchor().eggPedestalPos(), ChamberSoundId.EGG_PRINTER, 0.75f, 1.05f));
            effects.add(new ChamberEffect.BroadcastState(state.playerId(), next));
            return new StepOutcome(next, effects);
        }
        NormalizedProgress rigWrap = TransformationState.ENCAPSULATE_DURATION.fraction(nextTick);
        float earlyEggRaw = nextTick.value() <= ENCAPSULATE_EARLY_EGG_START
                ? 0.0f
                : 0.35f * ((nextTick.value() - ENCAPSULATE_EARLY_EGG_START) / (float) (TransformationState.ENCAPSULATE_DURATION.value() - ENCAPSULATE_EARLY_EGG_START));
        EggBuildProgress earlyEgg = EggBuildProgress.of(Math.min(0.35f, Math.max(0.0f, earlyEggRaw)));
        if (nextTick.value() % 10 == 0 && earlyEgg.value() > 0.0f) {
            effects.add(new ChamberEffect.SpawnParticleBurst(state.anchor().eggPedestalPos(), ChamberParticleKind.EGG_PRINT_SPARK, 6));
        }
        TransformationState.Encapsulate next = new TransformationState.Encapsulate(
                state.playerId(),
                state.targetMob(),
                state.anchor(),
                nextTick,
                rigWrap,
                earlyEgg
        );
        effects.add(new ChamberEffect.BroadcastState(state.playerId(), next));
        return new StepOutcome(next, effects);
    }

    private static StepOutcome stepBuildEgg(TransformationState.BuildEgg state) {
        TickCount nextTick = state.elapsed().next();
        List<ChamberEffect> effects = new ArrayList<>();
        effects.add(new ChamberEffect.LockPlayerAtCenter(state.playerId(), state.anchor()));
        if (nextTick.isAtLeast(TransformationState.BUILD_EGG_DURATION)) {
            PourSubPhase initialPour = new PourSubPhase.ValveOpenAndPour(TickCount.ZERO, StreamTipHeight.NOZZLE, false);
            TransformationState.SubmergeAndPartialMorph next = new TransformationState.SubmergeAndPartialMorph(
                    state.playerId(),
                    state.targetMob(),
                    state.anchor(),
                    TickCount.ZERO,
                    initialPour,
                    FluidLevel.EMPTY,
                    MorphFactor.ZERO,
                    NormalizedProgress.ZERO
            );
            effects.add(new ChamberEffect.PlaySound(state.anchor().centerPos(), ChamberSoundId.VALVE_OPEN, 0.9f, 0.95f));
            effects.add(new ChamberEffect.BroadcastState(state.playerId(), next));
            return new StepOutcome(next, effects);
        }
        NormalizedProgress frac = TransformationState.BUILD_EGG_DURATION.fraction(nextTick);
        EggBuildProgress eggProgress = EggBuildProgress.of(0.35f + 0.65f * frac.value());
        if (nextTick.value() % 8 == 0) {
            effects.add(new ChamberEffect.SpawnParticleBurst(state.anchor().eggPedestalPos(), ChamberParticleKind.EGG_PRINT_SPARK, 8));
        }
        TransformationState.BuildEgg next = new TransformationState.BuildEgg(
                state.playerId(),
                state.targetMob(),
                state.anchor(),
                nextTick,
                eggProgress
        );
        effects.add(new ChamberEffect.BroadcastState(state.playerId(), next));
        return new StepOutcome(next, effects);
    }

    private static StepOutcome stepSubmerge(TransformationState.SubmergeAndPartialMorph state, DurationTicks dissolveDuration) {
        TickCount nextTick = state.elapsed().next();
        List<ChamberEffect> effects = new ArrayList<>();
        effects.add(new ChamberEffect.LockPlayerAtCenter(state.playerId(), state.anchor()));
        if (nextTick.isAtLeast(TransformationState.SUBMERGE_DURATION)) {
            TransformationState.Dissolve next = new TransformationState.Dissolve(
                    state.playerId(),
                    state.targetMob(),
                    state.anchor(),
                    TickCount.ZERO,
                    EntityAlpha.OPAQUE,
                    NormalizedProgress.ZERO,
                    dissolveDuration
            );
            effects.add(new ChamberEffect.PlaySound(state.anchor().centerPos(), ChamberSoundId.DISSOLVE_HUM, 0.95f, 1.0f));
            effects.add(new ChamberEffect.BroadcastState(state.playerId(), next));
            return new StepOutcome(next, effects);
        }
        int t = nextTick.value();
        PourSubPhase subPhase;
        FluidLevel fluidLevel;
        MorphFactor morphFactor;
        NormalizedProgress wetness;
        if (t < VALVE_PHASE_END) {
            float tipNorm = t >= FLOOR_IMPACT_DELAY_TICKS
                    ? 0.0f
                    : 1.0f - (t / (float) FLOOR_IMPACT_DELAY_TICKS);
            boolean impacted = t >= FLOOR_IMPACT_DELAY_TICKS;
            subPhase = new PourSubPhase.ValveOpenAndPour(
                    new TickCount(t),
                    StreamTipHeight.of(Math.max(0.0f, Math.min(1.0f, tipNorm))),
                    impacted
            );
            fluidLevel = FluidLevel.EMPTY;
            morphFactor = MorphFactor.ZERO;
            wetness = impacted ? NormalizedProgress.ofClamped((t - FLOOR_IMPACT_DELAY_TICKS) / 14.0f) : NormalizedProgress.ZERO;
            if (t == FLOOR_IMPACT_DELAY_TICKS) {
                effects.add(new ChamberEffect.SpawnParticleBurst(state.anchor().centerPos(), ChamberParticleKind.SPLASH_FOAM, 10));
            }
        } else if (t < POOL_RISE_END) {
            int local = t - VALVE_PHASE_END;
            float span = (float) (POOL_RISE_END - VALVE_PHASE_END);
            float u = Math.min(1.0f, Math.max(0.0f, local / span));
            float pitch = 0.85f + 0.40f * u;
            NormalizedProgress splash = NormalizedProgress.ofClamped(0.55f + 0.45f * (1.0f - Math.abs(2.0f * u - 1.0f)));
            subPhase = new PourSubPhase.PoolRiseAndSplash(new TickCount(local), pitch, splash);
            fluidLevel = FluidLevel.of(0.95f * u);
            morphFactor = MorphFactor.of(0.90f * u);
            wetness = NormalizedProgress.ofClamped(Math.min(1.0f, 0.35f + 0.65f * u));
            if (local % 10 == 0) {
                effects.add(new ChamberEffect.PlaySound(state.anchor().centerPos(), ChamberSoundId.FLUID_POUR, 0.7f, pitch));
                effects.add(new ChamberEffect.SpawnParticleBurst(state.anchor().centerPos(), ChamberParticleKind.SPLASH_FOAM, 6));
            }
        } else {
            int local = t - POOL_RISE_END;
            float span = (float) (TransformationState.SUBMERGE_DURATION.value() - POOL_RISE_END);
            float u = Math.min(1.0f, Math.max(0.0f, local / span));
            NormalizedProgress taper = NormalizedProgress.ofClamped(1.0f - u);
            boolean closed = local >= (TransformationState.SUBMERGE_DURATION.value() - POOL_RISE_END - 1);
            subPhase = new PourSubPhase.TopOffAndShutoff(new TickCount(local), taper, closed);
            fluidLevel = FluidLevel.of(0.95f + 0.05f * u);
            morphFactor = MorphFactor.of(0.90f + 0.10f * u);
            wetness = NormalizedProgress.ONE;
        }
        TransformationState.SubmergeAndPartialMorph next = new TransformationState.SubmergeAndPartialMorph(
                state.playerId(),
                state.targetMob(),
                state.anchor(),
                nextTick,
                subPhase,
                fluidLevel,
                morphFactor,
                wetness
        );
        effects.add(new ChamberEffect.BroadcastState(state.playerId(), next));
        return new StepOutcome(next, effects);
    }

    private static StepOutcome stepDissolve(TransformationState.Dissolve state, DurationTicks pipeDuration) {
        TickCount nextTick = state.elapsed().next();
        List<ChamberEffect> effects = new ArrayList<>();
        effects.add(new ChamberEffect.LockPlayerAtCenter(state.playerId(), state.anchor()));
        DurationTicks activeDuration = state.duration();
        if (nextTick.isAtLeast(activeDuration)) {
            if (!state.playerAlpha().isFullyHidden() && state.elapsed().value() + 1 < activeDuration.value()) {
                throw new IllegalStateException("Cannot enter PipeTransfer before EntityAlpha reaches 0.0");
            }
            effects.add(new ChamberEffect.HidePlayerEntity(state.playerId()));
            TransformationState.PipeTransfer next = new TransformationState.PipeTransfer(
                    state.playerId(),
                    state.targetMob(),
                    state.anchor(),
                    TickCount.ZERO,
                    FluidLevel.FULL,
                    ConduitFlowProgress.ZERO,
                    pipeDuration
            );
            effects.add(new ChamberEffect.PlaySound(state.anchor().centerPos(), ChamberSoundId.CONDUIT_SUCTION, 0.9f, 1.05f));
            effects.add(new ChamberEffect.BroadcastState(state.playerId(), next));
            return new StepOutcome(next, effects);
        }
        NormalizedProgress frac = activeDuration.fraction(nextTick);
        EntityAlpha alpha = new EntityAlpha(frac.inverted());
        if (nextTick.value() % 12 == 0) {
            effects.add(new ChamberEffect.SpawnParticleBurst(state.anchor().centerPos(), ChamberParticleKind.DISSOLVE_VORTEX, 10));
        }
        TransformationState.Dissolve next = new TransformationState.Dissolve(
                state.playerId(),
                state.targetMob(),
                state.anchor(),
                nextTick,
                alpha,
                frac,
                activeDuration
        );
        effects.add(new ChamberEffect.BroadcastState(state.playerId(), next));
        return new StepOutcome(next, effects);
    }

    private static StepOutcome stepPipeTransfer(TransformationState.PipeTransfer state) {
        TickCount nextTick = state.elapsed().next();
        List<ChamberEffect> effects = new ArrayList<>();
        effects.add(new ChamberEffect.LockPlayerAtCenter(state.playerId(), state.anchor()));
        DurationTicks activeDuration = state.duration();
        if (nextTick.isAtLeast(activeDuration)) {
            TransformationState.ArmInject next = new TransformationState.ArmInject(
                    state.playerId(),
                    state.targetMob(),
                    state.anchor(),
                    TickCount.ZERO,
                    ArmDockProgress.RETRACTED,
                    NormalizedProgress.ZERO
            );
            effects.add(new ChamberEffect.PlaySound(state.anchor().eggPedestalPos(), ChamberSoundId.ARM_INJECT, 0.85f, 1.0f));
            effects.add(new ChamberEffect.BroadcastState(state.playerId(), next));
            return new StepOutcome(next, effects);
        }
        NormalizedProgress flow = activeDuration.fraction(nextTick);
        FluidLevel remaining = new FluidLevel(flow.inverted());
        if (nextTick.value() % 6 == 0) {
            effects.add(new ChamberEffect.SpawnParticleBurst(state.anchor().centerPos(), ChamberParticleKind.CONDUIT_PULSE, 5));
        }
        TransformationState.PipeTransfer next = new TransformationState.PipeTransfer(
                state.playerId(),
                state.targetMob(),
                state.anchor(),
                nextTick,
                remaining,
                new ConduitFlowProgress(flow),
                activeDuration
        );
        effects.add(new ChamberEffect.BroadcastState(state.playerId(), next));
        return new StepOutcome(next, effects);
    }

    private static StepOutcome stepArmInject(TransformationState.ArmInject state) {
        TickCount nextTick = state.elapsed().next();
        List<ChamberEffect> effects = new ArrayList<>();
        effects.add(new ChamberEffect.LockPlayerAtCenter(state.playerId(), state.anchor()));
        if (nextTick.isAtLeast(TransformationState.ARM_INJECT_DURATION)) {
            effects.add(new ChamberEffect.PlaceEggShellBlock(state.anchor(), state.targetMob()));
            TransformationState.IncubationDelay next = new TransformationState.IncubationDelay(
                    state.playerId(),
                    state.targetMob(),
                    state.anchor(),
                    TickCount.ZERO,
                    NormalizedProgress.ZERO,
                    NormalizedProgress.ZERO,
                    false
            );
            effects.add(new ChamberEffect.PlaySound(state.anchor().eggPedestalPos(), ChamberSoundId.EGG_PULSE, 0.8f, 0.95f));
            effects.add(new ChamberEffect.BroadcastState(state.playerId(), next));
            return new StepOutcome(next, effects);
        }
        float dockRaw = Math.min(1.0f, nextTick.value() / (float) ARM_DOCK_TICKS);
        float fillRaw = nextTick.value() <= ARM_FILL_START_TICKS
                ? 0.0f
                : Math.min(1.0f, (nextTick.value() - ARM_FILL_START_TICKS) / (float) (TransformationState.ARM_INJECT_DURATION.value() - ARM_FILL_START_TICKS));
        if (fillRaw > 0.0f && nextTick.value() % 6 == 0) {
            effects.add(new ChamberEffect.SpawnParticleBurst(state.anchor().eggPedestalPos(), ChamberParticleKind.EGG_INJECT_DRIP, 6));
        }
        TransformationState.ArmInject next = new TransformationState.ArmInject(
                state.playerId(),
                state.targetMob(),
                state.anchor(),
                nextTick,
                ArmDockProgress.of(dockRaw),
                NormalizedProgress.ofClamped(fillRaw)
        );
        effects.add(new ChamberEffect.BroadcastState(state.playerId(), next));
        return new StepOutcome(next, effects);
    }

    private static StepOutcome stepIncubationDelay(TransformationState.IncubationDelay state) {
        TickCount nextTick = state.elapsed().next();
        List<ChamberEffect> effects = new ArrayList<>();
        boolean synced = state.playerPositionSyncedToEgg();
        if (!synced) {
            effects.add(new ChamberEffect.SyncHiddenPlayerToEgg(state.playerId(), state.anchor()));
            synced = true;
        }
        if (nextTick.isAtLeast(TransformationState.INCUBATION_DELAY_DURATION)) {
            TransformationState.HatchComplete next = new TransformationState.HatchComplete(
                    state.playerId(),
                    state.targetMob(),
                    state.anchor(),
                    TickCount.ZERO,
                    NormalizedProgress.ZERO,
                    CameraBlend.FIRST_PERSON
            );
            effects.add(new ChamberEffect.PlaySound(state.anchor().eggPedestalPos(), ChamberSoundId.EGG_CRACK, 0.95f, 1.0f));
            effects.add(new ChamberEffect.BroadcastState(state.playerId(), next));
            return new StepOutcome(next, effects);
        }
        NormalizedProgress rigReset = TransformationState.INCUBATION_DELAY_DURATION.fraction(nextTick);
        NormalizedProgress pulse = NormalizedProgress.ofClamped((nextTick.value() % 20) / 20.0f);
        if (nextTick.value() % 20 == 0) {
            effects.add(new ChamberEffect.PlaySound(state.anchor().eggPedestalPos(), ChamberSoundId.EGG_PULSE, 0.7f, 1.05f));
        }
        TransformationState.IncubationDelay next = new TransformationState.IncubationDelay(
                state.playerId(),
                state.targetMob(),
                state.anchor(),
                nextTick,
                rigReset,
                pulse,
                synced
        );
        effects.add(new ChamberEffect.BroadcastState(state.playerId(), next));
        return new StepOutcome(next, effects);
    }

    private static StepOutcome stepHatchComplete(TransformationState.HatchComplete state) {
        TickCount nextTick = state.elapsed().next();
        List<ChamberEffect> effects = new ArrayList<>();
        if (nextTick.isAtLeast(TransformationState.HATCH_COMPLETE_DURATION)) {
            effects.add(new ChamberEffect.RemoveEggShellBlock(state.anchor()));
            effects.add(new ChamberEffect.UnhidePlayerEntity(state.playerId()));
            effects.add(new ChamberEffect.RevealTransformedBabyPlayer(state.playerId(), state.targetMob(), state.anchor()));
            effects.add(new ChamberEffect.RestoreCamera(state.playerId()));
            effects.add(new ChamberEffect.ReleaseAirlocks(state.anchor()));
            effects.add(new ChamberEffect.ResetPodController(state.anchor()));
            effects.add(new ChamberEffect.PlaySound(state.anchor().eggPedestalPos(), ChamberSoundId.HATCH_BURST, 1.0f, 1.1f));
            effects.add(new ChamberEffect.SpawnParticleBurst(state.anchor().eggPedestalPos(), ChamberParticleKind.HATCH_SHELL_BURST, 24));
            effects.add(new ChamberEffect.BroadcastState(state.playerId(), TransformationState.Idle.INSTANCE));
            return new StepOutcome(TransformationState.Idle.INSTANCE, effects);
        }
        NormalizedProgress frac = TransformationState.HATCH_COMPLETE_DURATION.fraction(nextTick);
        CameraBlend returnBlend = new CameraBlend(frac);
        TransformationState.HatchComplete next = new TransformationState.HatchComplete(
                state.playerId(),
                state.targetMob(),
                state.anchor(),
                nextTick,
                frac,
                returnBlend
        );
        effects.add(new ChamberEffect.SetCameraBlend(state.playerId(), new CameraBlend(frac.inverted())));
        effects.add(new ChamberEffect.BroadcastState(state.playerId(), next));
        return new StepOutcome(next, effects);
    }
}

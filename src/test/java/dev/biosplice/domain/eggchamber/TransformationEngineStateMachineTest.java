package dev.biosplice.domain.eggchamber;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransformationEngineStateMachineTest {
    private static final UUID PLAYER = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final TargetMobId TURTLE = new TargetMobId("minecraft:turtle");
    private static final ChamberAnchor ANCHOR = new ChamberAnchor(
            "minecraft:overworld",
            new BlockCoord(0, 64, 0),
            new BlockCoord(2, 64, 0),
            new BlockCoord(-1, 64, 0),
            new PodRigMount.Present(new BlockCoord(0, 68, 0)),
            new PodRigMount.Present(new BlockCoord(2, 67, 0))
    );

    @Test
    void fullSequenceAdvancesThroughAllTenStatesWithStrictInvariants() {
        TransformationState state = TransformationState.Idle.INSTANCE;
        StepOutcome startOutcome = TransformationEngine.step(state, ChamberContext.start(PLAYER, TURTLE, ANCHOR));
        state = startOutcome.nextState();
        assertInstanceOf(TransformationState.LockIn.class, state);
        assertTrue(startOutcome.effects().stream().anyMatch(e -> e instanceof ChamberEffect.SealAirlocks));

        List<Integer> visitedOrder = new ArrayList<>();
        visitedOrder.add(state.stateId());

        float lastFluid = -1.0f;
        float lastMorph = -1.0f;
        float lastAlpha = 2.0f;
        float minPitch = Float.MAX_VALUE;
        float maxPitch = Float.MIN_VALUE;
        boolean sawValve = false;
        boolean sawPoolRise = false;
        boolean sawTopOff = false;
        boolean sawHideEntity = false;
        int syncToEggCount = 0;
        boolean sawRevealBaby = false;
        boolean sawRestoreCamera = false;
        boolean sawReleaseAirlocks = false;
        boolean sawResetPod = false;

        int totalTicks = 0;
        ChamberContext healthy = ChamberContext.activeHealthy();

        while (!(state instanceof TransformationState.Idle)) {
            TransformationState before = state;
            StepOutcome outcome = TransformationEngine.step(state, healthy);
            totalTicks++;
            assertTrue(totalTicks <= 1800, "Sequence did not terminate within expected tick budget");

            for (ChamberEffect effect : outcome.effects()) {
                if (effect instanceof ChamberEffect.HidePlayerEntity) {
                    assertInstanceOf(TransformationState.Dissolve.class, before);
                    assertInstanceOf(TransformationState.PipeTransfer.class, outcome.nextState());
                    sawHideEntity = true;
                }
                if (effect instanceof ChamberEffect.SyncHiddenPlayerToEgg) {
                    assertInstanceOf(TransformationState.IncubationDelay.class, before);
                    syncToEggCount++;
                }
                if (effect instanceof ChamberEffect.RevealTransformedBabyPlayer) {
                    assertInstanceOf(TransformationState.HatchComplete.class, before);
                    sawRevealBaby = true;
                }
                if (effect instanceof ChamberEffect.RestoreCamera) {
                    sawRestoreCamera = true;
                }
                if (effect instanceof ChamberEffect.ReleaseAirlocks) {
                    sawReleaseAirlocks = true;
                }
                if (effect instanceof ChamberEffect.ResetPodController) {
                    sawResetPod = true;
                }
            }

            state = outcome.nextState();
            if (visitedOrder.get(visitedOrder.size() - 1) != state.stateId()) {
                visitedOrder.add(state.stateId());
            }

            switch (state) {
                case TransformationState.SubmergeAndPartialMorph sub -> {
                    if (sub.elapsed().value() <= TransformationEngine.FLOOR_IMPACT_DELAY_TICKS) {
                        assertEquals(0.0f, sub.fluidLevel().value(), 1e-6f);
                    }
                    assertTrue(sub.fluidLevel().value() >= lastFluid - 1e-6f);
                    assertTrue(sub.morphFactor().value() >= lastMorph - 1e-6f);
                    lastFluid = sub.fluidLevel().value();
                    lastMorph = sub.morphFactor().value();
                    switch (sub.pourPhase()) {
                        case PourSubPhase.ValveOpenAndPour _ -> sawValve = true;
                        case PourSubPhase.PoolRiseAndSplash p -> {
                            sawPoolRise = true;
                            minPitch = Math.min(minPitch, p.pourAudioPitch());
                            maxPitch = Math.max(maxPitch, p.pourAudioPitch());
                        }
                        case PourSubPhase.TopOffAndShutoff _ -> sawTopOff = true;
                    }
                }
                case TransformationState.Dissolve dis -> {
                    assertTrue(dis.playerAlpha().value() <= lastAlpha + 1e-6f);
                    lastAlpha = dis.playerAlpha().value();
                }
                case TransformationState.Idle _ -> {}
                case TransformationState.LockIn _ -> {}
                case TransformationState.Encapsulate _ -> {}
                case TransformationState.BuildEgg _ -> {}
                case TransformationState.PipeTransfer _ -> {}
                case TransformationState.ArmInject _ -> {}
                case TransformationState.IncubationDelay _ -> {}
                case TransformationState.HatchComplete _ -> {}
            }
        }

        assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 0), visitedOrder);
        assertEquals(1710, totalTicks);
        assertTrue(sawValve);
        assertTrue(sawPoolRise);
        assertTrue(sawTopOff);
        assertTrue(minPitch >= 0.849f && minPitch <= 0.86f);
        assertTrue(maxPitch >= 1.24f && maxPitch <= 1.251f);
        assertTrue(sawHideEntity);
        assertEquals(1, syncToEggCount);
        assertTrue(sawRevealBaby);
        assertTrue(sawRestoreCamera);
        assertTrue(sawReleaseAirlocks);
        assertTrue(sawResetPod);
    }

    @Test
    void idleRemainsIdleWithoutHealthyStartRequest() {
        StepOutcome noReq = TransformationEngine.step(TransformationState.Idle.INSTANCE, ChamberContext.activeHealthy());
        assertInstanceOf(TransformationState.Idle.class, noReq.nextState());
        assertTrue(noReq.effects().isEmpty());

        ChamberContext brokenStart = new ChamberContext(
                java.util.Optional.of(new ChamberContext.StartRequest(PLAYER, TURTLE, ANCHOR)),
                false,
                true,
                true,
                true
        );
        StepOutcome rejected = TransformationEngine.step(TransformationState.Idle.INSTANCE, brokenStart);
        assertInstanceOf(TransformationState.Idle.class, rejected.nextState());
        assertFalse(rejected.effects().stream().anyMatch(e -> e instanceof ChamberEffect.SealAirlocks));
    }

    @Test
    void pipeTransferRespectsConfiguredDuration() {
        UUID playerId = UUID.randomUUID();
        TargetMobId mob = new TargetMobId("minecraft:turtle");
        ChamberAnchor anchor = new ChamberAnchor("minecraft:overworld", new BlockCoord(0, 64, 0), new BlockCoord(2, 64, 0), new BlockCoord(0, 64, 2), PodRigMount.Absent.INSTANCE, PodRigMount.Absent.INSTANCE);
        DurationTicks customDuration = new DurationTicks(240);
        TransformationState.Dissolve endDissolve = new TransformationState.Dissolve(
                playerId,
                mob,
                anchor,
                new TickCount(TransformationState.DISSOLVE_DURATION.value() - 1),
                EntityAlpha.TRANSPARENT,
                NormalizedProgress.ONE
        );
        StepOutcome entered = TransformationEngine.step(endDissolve, ChamberContext.activeHealthy(customDuration));
        assertInstanceOf(TransformationState.PipeTransfer.class, entered.nextState());
        TransformationState.PipeTransfer pipe = (TransformationState.PipeTransfer) entered.nextState();
        assertEquals(customDuration, pipe.duration());
        assertEquals(customDuration, pipe.stateDuration());

        TransformationState cur = pipe;
        for (int i = 0; i < 239; i++) {
            cur = TransformationEngine.step(cur, ChamberContext.activeHealthy(customDuration)).nextState();
            assertInstanceOf(TransformationState.PipeTransfer.class, cur);
        }
        cur = TransformationEngine.step(cur, ChamberContext.activeHealthy(customDuration)).nextState();
        assertInstanceOf(TransformationState.ArmInject.class, cur);
    }
}

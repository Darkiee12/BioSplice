package dev.biosplice.domain.eggchamber;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransformationEngineAbortTest {
    private static final UUID PLAYER = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
    private static final TargetMobId TURTLE = new TargetMobId("minecraft:turtle");
    private static final ChamberAnchor ANCHOR = ChamberAnchor.of(
            "minecraft:overworld",
            new BlockCoord(4, 70, 4),
            new BlockCoord(6, 70, 4)
    );

    static Stream<Arguments> activeStatesAndReasons() {
        List<TransformationState> states = List.of(
                new TransformationState.LockIn(PLAYER, TURTLE, ANCHOR, new TickCount(5), CameraBlend.of(0.25f)),
                new TransformationState.Encapsulate(PLAYER, TURTLE, ANCHOR, new TickCount(20), new NormalizedProgress(0.4f), EggBuildProgress.ZERO),
                new TransformationState.BuildEgg(PLAYER, TURTLE, ANCHOR, new TickCount(15), EggBuildProgress.of(0.6f)),
                new TransformationState.SubmergeAndPartialMorph(
                        PLAYER, TURTLE, ANCHOR, new TickCount(40),
                        new PourSubPhase.PoolRiseAndSplash(new TickCount(25), 0.95f, new NormalizedProgress(0.7f)),
                        FluidLevel.of(0.3f), MorphFactor.of(0.25f), new NormalizedProgress(0.5f)
                ),
                new TransformationState.Dissolve(PLAYER, TURTLE, ANCHOR, new TickCount(30), EntityAlpha.of(0.5f), new NormalizedProgress(0.5f)),
                new TransformationState.PipeTransfer(PLAYER, TURTLE, ANCHOR, new TickCount(35), FluidLevel.of(0.5f), ConduitFlowProgress.of(0.5f)),
                new TransformationState.ArmInject(PLAYER, TURTLE, ANCHOR, new TickCount(25), ArmDockProgress.DOCKED, new NormalizedProgress(0.2f)),
                new TransformationState.IncubationDelay(PLAYER, TURTLE, ANCHOR, new TickCount(10), new NormalizedProgress(0.25f), new NormalizedProgress(0.5f), true),
                new TransformationState.HatchComplete(PLAYER, TURTLE, ANCHOR, new TickCount(10), new NormalizedProgress(0.33f), CameraBlend.of(0.33f))
        );
        return states.stream().flatMap(s -> Stream.of(AbortReason.values()).map(r -> Arguments.of(s, r)));
    }

    @ParameterizedTest
    @MethodSource("activeStatesAndReasons")
    void abortFromEveryActiveStateResetsAllResources(TransformationState state, AbortReason reason) {
        StepOutcome outcome = TransformationEngine.abort(state, reason);
        assertInstanceOf(TransformationState.Idle.class, outcome.nextState());
        assertTrue(outcome.effects().stream().anyMatch(e -> e instanceof ChamberEffect.UnhidePlayerEntity));
        assertTrue(outcome.effects().stream().anyMatch(e -> e instanceof ChamberEffect.RestoreCamera));
        assertTrue(outcome.effects().stream().anyMatch(e -> e instanceof ChamberEffect.ReleaseAirlocks));
        assertTrue(outcome.effects().stream().anyMatch(e -> e instanceof ChamberEffect.ResetPodController));
        assertTrue(outcome.effects().stream().anyMatch(e -> e instanceof ChamberEffect.NotifyAbort n && n.reason() == reason));
        assertTrue(outcome.effects().stream().anyMatch(e -> e instanceof ChamberEffect.BroadcastState b && b.state() instanceof TransformationState.Idle));

        boolean expectsEggCleanup = state instanceof TransformationState.ArmInject
                || state instanceof TransformationState.IncubationDelay
                || state instanceof TransformationState.HatchComplete;
        assertEquals(expectsEggCleanup, outcome.effects().stream().anyMatch(e -> e instanceof ChamberEffect.RemoveEggShellBlock));
    }

    @Test
    void contextFailuresTriggerMatchingAbortReasons() {
        TransformationState active = new TransformationState.Dissolve(
                PLAYER, TURTLE, ANCHOR, new TickCount(12), EntityAlpha.of(0.8f), new NormalizedProgress(0.2f)
        );

        StepOutcome broken = TransformationEngine.step(active, new ChamberContext(Optional.empty(), false, true, true, true));
        assertInstanceOf(TransformationState.Idle.class, broken.nextState());
        assertTrue(broken.effects().stream().anyMatch(e -> e instanceof ChamberEffect.NotifyAbort n && n.reason() == AbortReason.MULTIBLOCK_BROKEN));

        StepOutcome disconnected = TransformationEngine.step(active, new ChamberContext(Optional.empty(), true, true, false, true));
        assertTrue(disconnected.effects().stream().anyMatch(e -> e instanceof ChamberEffect.NotifyAbort n && n.reason() == AbortReason.PLAYER_DISCONNECTED));

        StepOutcome died = TransformationEngine.step(active, new ChamberContext(Optional.empty(), true, false, true, true));
        assertTrue(died.effects().stream().anyMatch(e -> e instanceof ChamberEffect.NotifyAbort n && n.reason() == AbortReason.PLAYER_DIED));

        StepOutcome dimChanged = TransformationEngine.step(active, new ChamberContext(Optional.empty(), true, true, true, false));
        assertTrue(dimChanged.effects().stream().anyMatch(e -> e instanceof ChamberEffect.NotifyAbort n && n.reason() == AbortReason.DIMENSION_CHANGED));
    }

    @Test
    void abortOnIdleIsNoOp() {
        StepOutcome outcome = TransformationEngine.abort(TransformationState.Idle.INSTANCE, AbortReason.MANUAL_CANCEL);
        assertInstanceOf(TransformationState.Idle.class, outcome.nextState());
        assertTrue(outcome.effects().isEmpty());
    }
}

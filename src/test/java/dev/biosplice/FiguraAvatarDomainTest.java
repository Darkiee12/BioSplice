package dev.biosplice;

import dev.biosplice.domain.avatar.AvatarContentHash;
import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.domain.avatar.AvatarSourceKind;
import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.domain.avatar.ScaleRatio;
import dev.biosplice.domain.rig.AvatarRigTopology;
import dev.biosplice.domain.rig.RigExecutionPolicy;
import dev.biosplice.domain.target.MorphTarget;
import dev.biosplice.domain.tx.AvatarProbeStateMachine;
import dev.biosplice.domain.tx.MorphTransactionCoordinator;
import dev.biosplice.morph.MorphPhase;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FiguraAvatarDomainTest {
    private static AvatarContentHash sampleHash(byte seed) {
        byte[] bytes = new byte[AvatarContentHash.SHA256_BYTES];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) (seed + i);
        }
        return new AvatarContentHash(bytes);
    }

    @Test
    void avatarRefRejectsPathTraversalAndBlankDisplayLabel() {
        AvatarContentHash hash = sampleHash((byte) 1);
        assertThrows(IllegalArgumentException.class, () ->
                new AvatarRef("../secrets", AvatarSourceKind.HOST_LOCAL_FOLDER, hash, "Fox"));
        assertThrows(IllegalArgumentException.class, () ->
                new AvatarRef("local/star_fox", AvatarSourceKind.HOST_LOCAL_FOLDER, hash, "   "));
    }

    @Test
    void scaleRatioRejectsNaNInfinityAndOutOfBounds() {
        assertThrows(IllegalArgumentException.class, () -> new ScaleRatio(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> new ScaleRatio(Float.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> new ScaleRatio(0.0f));
        assertThrows(IllegalArgumentException.class, () -> new ScaleRatio(10.5f));
        assertEquals(1.0f, ScaleRatio.IDENTITY.value(), 1e-6f);
    }

    @Test
    void avatarContentHashIsDefensivelyCopiedAndOrderSensitive() {
        byte[] raw = new byte[AvatarContentHash.SHA256_BYTES];
        raw[0] = 0x1A;
        raw[1] = 0x2B;
        AvatarContentHash hash = new AvatarContentHash(raw);
        String originalHex = hash.toHex();
        raw[0] = 0x7F;
        assertEquals(originalHex, hash.toHex());
        byte[] leaked = hash.bytes();
        leaked[1] = 0x00;
        assertEquals(originalHex, hash.toHex());
    }

    @Test
    void partialMimicRigRejectsOverlappingOrIncompletePartition() {
        AvatarContentHash hash = sampleHash((byte) 2);
        PartRegionMask mapped = PartRegionMask.of(BodyRegion.HEAD, BodyRegion.TORSO);
        PartRegionMask overlapping = PartRegionMask.of(
                BodyRegion.TORSO, BodyRegion.LEFT_ARM, BodyRegion.RIGHT_ARM, BodyRegion.LEFT_LEG, BodyRegion.RIGHT_LEG
        );
        PartRegionMask incomplete = PartRegionMask.of(BodyRegion.LEFT_ARM, BodyRegion.RIGHT_ARM);
        assertThrows(IllegalArgumentException.class, () ->
                new AvatarRigTopology.PartialMimicRig(hash, mapped, overlapping, false));
        assertThrows(IllegalArgumentException.class, () ->
                new AvatarRigTopology.PartialMimicRig(hash, mapped, incomplete, false));
    }

    @Test
    void rigExecutionPolicyVanillaMimicRigMapsAllSixCoreRegions() {
        AvatarRigTopology.VanillaMimicRig rig = new AvatarRigTopology.VanillaMimicRig(
                sampleHash((byte) 3), PartRegionMask.ALL_CORE, 2
        );
        RigExecutionPolicy policy = RigExecutionPolicy.forTopology(rig);
        assertEquals(RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP, policy.handoffMode());
        assertEquals(PartRegionMask.ALL_CORE, policy.vanillaMaskAllowedToHideDuringMorph());
        assertTrue(policy.canHideVanillaRegionDuringPartialMorph(BodyRegion.LEFT_ARM));
    }

    @Test
    void rigExecutionPolicyPartialMimicRigNeverHidesUnmappedLimbs() {
        PartRegionMask mapped = PartRegionMask.of(BodyRegion.HEAD, BodyRegion.TORSO);
        PartRegionMask unmapped = PartRegionMask.ALL_CORE.subtract(mapped);
        AvatarRigTopology.PartialMimicRig rig = new AvatarRigTopology.PartialMimicRig(
                sampleHash((byte) 4), mapped, unmapped, true
        );
        RigExecutionPolicy policy = RigExecutionPolicy.forTopology(rig);
        assertEquals(RigExecutionPolicy.RenderHandoffMode.HYBRID_MAPPED_THEN_ATOMIC_CORE, policy.handoffMode());
        assertFalse(policy.canHideVanillaRegionDuringPartialMorph(BodyRegion.LEFT_ARM));
        assertTrue(policy.canHideVanillaRegionDuringPartialMorph(BodyRegion.HEAD));
        assertTrue(policy.stagePlan().contains(RigExecutionPolicy.AvatarStageKind.UNMAPPED_CORE_MERGE));
    }

    @Test
    void rigExecutionPolicyCustomLuaRootRigUsesAtomicWholeBodyDissolve() {
        AvatarRigTopology.CustomLuaRootRig rig = new AvatarRigTopology.CustomLuaRootRig(
                sampleHash((byte) 5), 3, true, false
        );
        RigExecutionPolicy policy = RigExecutionPolicy.forTopology(rig);
        assertEquals(RigExecutionPolicy.RenderHandoffMode.ATOMIC_WHOLE_BODY_DISSOLVE, policy.handoffMode());
        assertEquals(PartRegionMask.EMPTY, policy.vanillaMaskAllowedToHideDuringMorph());
        assertFalse(policy.canHideVanillaRegionDuringPartialMorph(BodyRegion.HEAD));
    }

    @Test
    void rigExecutionPolicyUnavailableAvatarForcesImmediateRollback() {
        AvatarRigTopology.UnavailableAvatar unavailable = new AvatarRigTopology.UnavailableAvatar(
                AvatarRigTopology.AvatarFailureReason.AVATAR_NOT_FOUND, "missing-local-folder"
        );
        RigExecutionPolicy policy = RigExecutionPolicy.forTopology(unavailable);
        assertEquals(List.of(RigExecutionPolicy.AvatarStageKind.ROLLBACK_IMMEDIATE), policy.stagePlan());
        assertEquals(RigExecutionPolicy.RenderHandoffMode.VANILLA_ONLY_FALLBACK, policy.handoffMode());
        assertEquals(PartRegionMask.EMPTY, policy.vanillaMaskAllowedToHideDuringMorph());
    }

    @Test
    void transactionCoordinatorIgnoresStaleClientRigReportAfterAbort() {
        MorphTransactionCoordinator coordinator = new MorphTransactionCoordinator(
                new MorphTransactionCoordinator.NoOpAvatarRuntimePort()
        );
        UUID txId = UUID.randomUUID();
        AvatarContentHash hash = sampleHash((byte) 6);
        AvatarRef ref = new AvatarRef("local/falco", AvatarSourceKind.HOST_LOCAL_FOLDER, hash, "Falco");
        MorphTarget.CustomAvatar target = new MorphTarget.CustomAvatar(
                ref, ScaleRatio.IDENTITY, MorphTarget.AvatarPresentationPolicy.STRICT_HASH_MATCH
        );
        coordinator.begin(new MorphTransactionCoordinator.MorphTransactionSnapshot(
                txId, MorphPhase.IDLE, Optional.empty(), ScaleRatio.IDENTITY, false
        ), target);

        assertTrue(coordinator.rollback(txId, MorphTransactionCoordinator.RollbackTrigger.POD_ABORT).isPresent());

        AvatarRigTopology.VanillaMimicRig lateRig = new AvatarRigTopology.VanillaMimicRig(hash, PartRegionMask.ALL_CORE, 0);
        boolean accepted = coordinator.acceptClientRigReport(
                new MorphTransactionCoordinator.ClientRigReport(txId, Optional.of(hash), lateRig)
        );
        assertFalse(accepted);
        assertTrue(coordinator.activePolicy().isEmpty());
    }

    @Test
    void transactionCoordinatorRollbackIsIdempotentAndRestoresFullSnapshot() {
        MorphTransactionCoordinator coordinator = new MorphTransactionCoordinator(
                new MorphTransactionCoordinator.NoOpAvatarRuntimePort()
        );
        UUID txId = UUID.randomUUID();
        AvatarContentHash hash = sampleHash((byte) 7);
        AvatarRef ref = new AvatarRef("local/star_fox", AvatarSourceKind.HOST_LOCAL_FOLDER, hash, "Star Fox");
        MorphTarget.MobSpecies prevTarget = new MorphTarget.MobSpecies(
                new MorphTarget.MobTypeId("minecraft", "fox"), new ScaleRatio(0.75f)
        );
        MorphTarget.CustomAvatar nextTarget = new MorphTarget.CustomAvatar(
                ref, new ScaleRatio(1.1f), MorphTarget.AvatarPresentationPolicy.STRICT_HASH_MATCH
        );
        coordinator.begin(new MorphTransactionCoordinator.MorphTransactionSnapshot(
                txId, MorphPhase.MORPHED, Optional.of(prevTarget), new ScaleRatio(0.75f), true
        ), nextTarget);

        Optional<MorphTransactionCoordinator.RollbackResult> first =
                coordinator.rollback(txId, MorphTransactionCoordinator.RollbackTrigger.CLIENT_DISCONNECT);
        Optional<MorphTransactionCoordinator.RollbackResult> second =
                coordinator.rollback(txId, MorphTransactionCoordinator.RollbackTrigger.TIMEOUT);

        assertTrue(first.isPresent());
        assertEquals(first, second);
        assertEquals(1, coordinator.rollbackExecutions());
        assertEquals(MorphPhase.MORPHED, first.get().restoredPhase());
        assertEquals(Optional.of(prevTarget), first.get().restoredTarget());
        assertEquals(0.75f, first.get().restoredScale().value(), 1e-6f);
        assertTrue(first.get().walkersRestored());
        assertTrue(first.get().avatarHandleCleared());
    }

    @Test
    void noOpAvatarRuntimePortReportsModNotInstalledWithoutFiguraClasses() {
        MorphTransactionCoordinator.NoOpAvatarRuntimePort port =
                new MorphTransactionCoordinator.NoOpAvatarRuntimePort();
        AvatarRef ref = new AvatarRef("local/falco", AvatarSourceKind.HOST_LOCAL_FOLDER, sampleHash((byte) 8), "Falco");
        AvatarRigTopology result = port.inspect(ref);
        assertTrue(result instanceof AvatarRigTopology.UnavailableAvatar);
        AvatarRigTopology.UnavailableAvatar unavailable = (AvatarRigTopology.UnavailableAvatar) result;
        assertEquals(AvatarRigTopology.AvatarFailureReason.MOD_NOT_INSTALLED, unavailable.reason());
    }

    @Test
    void transactionCoordinatorAcceptsMidMorphFaultReportDuringExecutingState() {
        MorphTransactionCoordinator coordinator = new MorphTransactionCoordinator(
                new MorphTransactionCoordinator.NoOpAvatarRuntimePort()
        );
        UUID txId = UUID.randomUUID();
        AvatarContentHash hash = sampleHash((byte) 9);
        AvatarRef ref = new AvatarRef("local/fox_mech", AvatarSourceKind.HOST_LOCAL_FOLDER, hash, "Fox Mech");
        MorphTarget.CustomAvatar target = new MorphTarget.CustomAvatar(
                ref, ScaleRatio.IDENTITY, MorphTarget.AvatarPresentationPolicy.STRICT_HASH_MATCH
        );
        coordinator.begin(new MorphTransactionCoordinator.MorphTransactionSnapshot(
                txId, MorphPhase.IDLE, Optional.empty(), ScaleRatio.IDENTITY, false
        ), target);

        AvatarRigTopology.VanillaMimicRig rig = new AvatarRigTopology.VanillaMimicRig(hash, PartRegionMask.ALL_CORE, 0);
        assertTrue(coordinator.acceptClientRigReport(
                new MorphTransactionCoordinator.ClientRigReport(txId, Optional.of(hash), rig)
        ));
        assertTrue(coordinator.activePolicy().isPresent());

        AvatarRigTopology.UnavailableAvatar midMorphFault = new AvatarRigTopology.UnavailableAvatar(
                AvatarRigTopology.AvatarFailureReason.DISPOSED_MID_MORPH, "avatar-reloaded-or-faulted"
        );
        assertFalse(coordinator.acceptClientRigReport(
                new MorphTransactionCoordinator.ClientRigReport(txId, Optional.empty(), midMorphFault)
        ));
        assertTrue(coordinator.activeTransactionId().isEmpty());
        assertTrue(coordinator.activePolicy().isEmpty());
        assertTrue(coordinator.lastRollback().isPresent());
        assertEquals(
                MorphTransactionCoordinator.RollbackTrigger.AVATAR_DELETED_OR_MISSING,
                coordinator.lastRollback().get().trigger()
        );
    }

    @Test
    void probeStateMachineWaitsThroughAsyncLoadingTicksBeforeReportingReady() {
        AvatarProbeStateMachine machine = new AvatarProbeStateMachine();
        UUID txId = UUID.randomUUID();
        AvatarContentHash hash = sampleHash((byte) 10);
        AvatarRef ref = new AvatarRef("local/sonic", AvatarSourceKind.HOST_LOCAL_FOLDER, hash, "Sonic");

        machine.begin(txId, ref, hash, 5);
        assertTrue(machine.isAwaitingLoad());

        assertEquals(AvatarProbeStateMachine.StepOutcome.ContinueWaiting.INSTANCE,
                machine.poll(AvatarProbeStateMachine.LoadObservation.StillLoading.INSTANCE));
        assertEquals(AvatarProbeStateMachine.StepOutcome.ContinueWaiting.INSTANCE,
                machine.poll(AvatarProbeStateMachine.LoadObservation.StillLoading.INSTANCE));
        assertTrue(machine.isAwaitingLoad());

        AvatarRigTopology.VanillaMimicRig rig = new AvatarRigTopology.VanillaMimicRig(hash, PartRegionMask.ALL_CORE, 0);
        AvatarProbeStateMachine.StepOutcome outcome =
                machine.poll(new AvatarProbeStateMachine.LoadObservation.Ready(rig));
        assertFalse(machine.isAwaitingLoad());
        assertTrue(outcome instanceof AvatarProbeStateMachine.StepOutcome.ReportReady);
        AvatarProbeStateMachine.StepOutcome.ReportReady ready =
                (AvatarProbeStateMachine.StepOutcome.ReportReady) outcome;
        assertEquals(txId, ready.transactionId());
        assertEquals(hash, ready.digest());
        assertEquals(rig, ready.topology());
    }

    @Test
    void probeStateMachineReportsTimeoutAfterMaxWaitTicks() {
        AvatarProbeStateMachine machine = new AvatarProbeStateMachine();
        UUID txId = UUID.randomUUID();
        AvatarContentHash hash = sampleHash((byte) 11);
        AvatarRef ref = new AvatarRef("local/sonic", AvatarSourceKind.HOST_LOCAL_FOLDER, hash, "Sonic");

        machine.begin(txId, ref, hash, 2);
        assertEquals(AvatarProbeStateMachine.StepOutcome.ContinueWaiting.INSTANCE,
                machine.poll(AvatarProbeStateMachine.LoadObservation.StillLoading.INSTANCE));

        AvatarProbeStateMachine.StepOutcome timedOut =
                machine.poll(AvatarProbeStateMachine.LoadObservation.StillLoading.INSTANCE);
        assertFalse(machine.isAwaitingLoad());
        assertTrue(timedOut instanceof AvatarProbeStateMachine.StepOutcome.ReportFailure);
        AvatarProbeStateMachine.StepOutcome.ReportFailure failure =
                (AvatarProbeStateMachine.StepOutcome.ReportFailure) timedOut;
        assertEquals(AvatarRigTopology.AvatarFailureReason.AVATAR_NOT_FOUND, failure.failure().reason());
        assertEquals("avatar-load-timeout", failure.failure().diagnosticCode());
    }

    @Test
    void vanillaVisibilityPlanForcesVanillaVisibleDuringProbeAndEarlyMorphThenHidesAtComplete() {
        AvatarProbeStateMachine.VanillaVisibilityPlan idle =
                AvatarProbeStateMachine.VanillaVisibilityPlan.evaluate(
                        false,
                        false,
                        false,
                        RigExecutionPolicy.RenderHandoffMode.VANILLA_ONLY_FALLBACK,
                        PartRegionMask.EMPTY,
                        PartRegionMask.EMPTY,
                        false,
                        false
                );
        assertEquals(AvatarProbeStateMachine.VanillaVisibilityPlan.Passthrough.INSTANCE, idle);

        AvatarProbeStateMachine.VanillaVisibilityPlan awaitingProbe =
                AvatarProbeStateMachine.VanillaVisibilityPlan.evaluate(
                        true,
                        false,
                        false,
                        RigExecutionPolicy.RenderHandoffMode.ATOMIC_WHOLE_BODY_DISSOLVE,
                        PartRegionMask.ALL_CORE,
                        PartRegionMask.ALL_CORE,
                        false,
                        true
                );
        assertEquals(
                new AvatarProbeStateMachine.VanillaVisibilityPlan.EnforceMask(PartRegionMask.EMPTY, PartRegionMask.ALL_CORE),
                awaitingProbe
        );

        AvatarProbeStateMachine.VanillaVisibilityPlan atomicEarly =
                AvatarProbeStateMachine.VanillaVisibilityPlan.evaluate(
                        false,
                        true,
                        true,
                        RigExecutionPolicy.RenderHandoffMode.ATOMIC_WHOLE_BODY_DISSOLVE,
                        PartRegionMask.EMPTY,
                        PartRegionMask.EMPTY,
                        false,
                        true
                );
        assertEquals(
                new AvatarProbeStateMachine.VanillaVisibilityPlan.EnforceMask(PartRegionMask.EMPTY, PartRegionMask.ALL_CORE),
                atomicEarly
        );

        PartRegionMask limbsOnly = PartRegionMask.of(BodyRegion.LEFT_ARM, BodyRegion.RIGHT_ARM, BodyRegion.LEFT_LEG, BodyRegion.RIGHT_LEG);
        AvatarProbeStateMachine.VanillaVisibilityPlan partialLimbs =
                AvatarProbeStateMachine.VanillaVisibilityPlan.evaluate(
                        false,
                        true,
                        true,
                        RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                        limbsOnly,
                        limbsOnly,
                        false,
                        true
                );
        assertEquals(
                new AvatarProbeStateMachine.VanillaVisibilityPlan.EnforceMask(limbsOnly, PartRegionMask.ALL_CORE),
                partialLimbs
        );

        PartRegionMask legOuterOnly = PartRegionMask.of(BodyRegion.LEFT_LEG);
        AvatarProbeStateMachine.VanillaVisibilityPlan paintingLegOnly =
                AvatarProbeStateMachine.VanillaVisibilityPlan.evaluate(
                        false,
                        true,
                        true,
                        RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                        PartRegionMask.EMPTY,
                        legOuterOnly,
                        false,
                        false
                );
        assertEquals(
                new AvatarProbeStateMachine.VanillaVisibilityPlan.EnforceMask(PartRegionMask.EMPTY, legOuterOnly),
                paintingLegOnly
        );

        AvatarProbeStateMachine.VanillaVisibilityPlan complete =
                AvatarProbeStateMachine.VanillaVisibilityPlan.evaluate(
                        false,
                        true,
                        true,
                        RigExecutionPolicy.RenderHandoffMode.HYBRID_MAPPED_THEN_ATOMIC_CORE,
                        PartRegionMask.of(BodyRegion.HEAD),
                        PartRegionMask.of(BodyRegion.HEAD),
                        true,
                        false
                );
        assertEquals(
                new AvatarProbeStateMachine.VanillaVisibilityPlan.EnforceMask(PartRegionMask.ALL_CORE, PartRegionMask.ALL_CORE),
                complete
        );

        AvatarProbeStateMachine.VanillaVisibilityPlan unhealthy =
                AvatarProbeStateMachine.VanillaVisibilityPlan.evaluate(
                        false,
                        true,
                        false,
                        RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                        PartRegionMask.ALL_CORE,
                        PartRegionMask.ALL_CORE,
                        true,
                        false
                );
        assertEquals(
                new AvatarProbeStateMachine.VanillaVisibilityPlan.EnforceMask(PartRegionMask.EMPTY, PartRegionMask.EMPTY),
                unhealthy
        );
    }
}

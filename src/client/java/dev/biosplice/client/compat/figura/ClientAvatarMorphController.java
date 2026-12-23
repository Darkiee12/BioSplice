package dev.biosplice.client.compat.figura;

import net.minecraft.client.player.LocalPlayer;
import dev.biosplice.client.ClientMobTextureCache;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.domain.avatar.AvatarContentHash;
import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.domain.avatar.ScaleRatio;
import dev.biosplice.domain.rig.AvatarRigTopology;
import dev.biosplice.domain.rig.FiguraStagedAnimationPlan;
import dev.biosplice.domain.rig.RegionVoxelCarveGrid;
import dev.biosplice.domain.rig.RigExecutionPolicy;
import dev.biosplice.domain.tx.AvatarProbeStateMachine;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.morph.RestraintAnchorMapper;
import dev.biosplice.network.AvatarMorphSyncPayload;
import dev.biosplice.network.AvatarRigProbeRequestPayload;
import dev.biosplice.network.AvatarRigReportPayload;
import dev.biosplice.type.UnitInterval;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class ClientAvatarMorphController {
    public record ActiveAvatarState(
            int entityId,
            UUID transactionId,
            AvatarRef avatarRef,
            MorphPhase phase,
            RigExecutionPolicy.RenderHandoffMode handoffMode,
            RigExecutionPolicy.AvatarStageKind stageKind,
            UnitInterval stageProgress,
            PartRegionMask hiddenVanillaMask,
            ScaleRatio targetScale
    ) {
        public boolean isAtomicRevealed() {
            return stageKind == RigExecutionPolicy.AvatarStageKind.COMPLETE
                    || stageKind == RigExecutionPolicy.AvatarStageKind.SHELL_DISSOLVE
                    || stageKind == RigExecutionPolicy.AvatarStageKind.UNMAPPED_CORE_MERGE;
        }
    }

    private sealed interface PendingProbeSubject permits PendingProbeSubject.None, PendingProbeSubject.Entity {
        enum None implements PendingProbeSubject { INSTANCE }
        record Entity(int entityId) implements PendingProbeSubject {}
    }

    private static final Map<Integer, ActiveAvatarState> ACTIVE_BY_ENTITY = new HashMap<>();
    private static final AvatarProbeStateMachine PROBE_MACHINE = new AvatarProbeStateMachine();
    private static PendingProbeSubject pendingProbeSubject = PendingProbeSubject.None.INSTANCE;
    private static int layerAndAvatarSetupDepth = 0;

    private ClientAvatarMorphController() {}

    public static void beginLayerAndAvatarSetup() {
        layerAndAvatarSetupDepth++;
    }

    public static void endLayerAndAvatarSetup() {
        if (layerAndAvatarSetupDepth > 0) {
            layerAndAvatarSetupDepth--;
        }
    }

    public static boolean isInLayerAndAvatarSetup() {
        return layerAndAvatarSetupDepth > 0;
    }

    public static boolean shouldSuppressVanillaModelSubmit(int entityId, UUID playerUuid) {
        return resolveVanillaVisibilityPlan(entityId, playerUuid, false) instanceof
                AvatarProbeStateMachine.VanillaVisibilityPlan.EnforceMask(PartRegionMask hiddenCoreMask, _)
                && hiddenCoreMask.isFullCore();
    }

    public static MorphProportionMath.TargetProportions activeTargetProportions() {
        return activeProfile() instanceof FiguraAvatarRuntimePort.ProfileLookup.Ready(FiguraRigProfileExtractor.FiguraRigProfile profile)
                ? profile.proportions()
                : MorphProportionMath.TargetProportions.IDENTITY;
    }

    public static RestraintAnchorMapper.TargetLimbLayout activeTargetLimbLayout() {
        return activeProfile() instanceof FiguraAvatarRuntimePort.ProfileLookup.Ready(FiguraRigProfileExtractor.FiguraRigProfile profile)
                ? profile.limbLayout()
                : RestraintAnchorMapper.TargetLimbLayout.EMPTY;
    }

    public static FiguraStagedAnimationPlan.AvatarVisualGeometry activeVisualGeometry() {
        return activeProfile() instanceof FiguraAvatarRuntimePort.ProfileLookup.Ready(FiguraRigProfileExtractor.FiguraRigProfile profile)
                ? profile.visualGeometry()
                : FiguraStagedAnimationPlan.AvatarVisualGeometry.UNMEASURED;
    }

    public static FiguraStagedAnimationPlan.RegionHierarchyGates activeRegionHierarchyGates() {
        return activeProfile() instanceof FiguraAvatarRuntimePort.ProfileLookup.Ready(FiguraRigProfileExtractor.FiguraRigProfile profile)
                ? profile.hierarchyGates()
                : FiguraStagedAnimationPlan.RegionHierarchyGates.ALL_INDEPENDENT;
    }

    public static RegionVoxelCarveGrid.AvatarCarveVolumes activeCarveVolumes() {
        return activeProfile() instanceof FiguraAvatarRuntimePort.ProfileLookup.Ready(FiguraRigProfileExtractor.FiguraRigProfile profile)
                ? profile.carveVolumes()
                : RegionVoxelCarveGrid.AvatarCarveVolumes.EMPTY;
    }

    public static PartRegionMask activeMappedCoreRegions() {
        return activeProfile() instanceof FiguraAvatarRuntimePort.ProfileLookup.Ready(FiguraRigProfileExtractor.FiguraRigProfile profile)
                ? profile.mappedCoreRegions()
                : PartRegionMask.EMPTY;
    }

    public static ClientMobTextureCache.FilledPixelsResult activeFilledSkinPixels() {
        return activeProfile() instanceof FiguraAvatarRuntimePort.ProfileLookup.Ready(FiguraRigProfileExtractor.FiguraRigProfile profile)
                && profile.filledSkinPixels().length >= 64 * 64
                ? new ClientMobTextureCache.FilledPixelsResult.Ready(profile.filledSkinPixels())
                : ClientMobTextureCache.FilledPixelsResult.Unavailable.INSTANCE;
    }

    public static Optional<int[]> activePalette() {
        if (activeProfile() instanceof FiguraAvatarRuntimePort.ProfileLookup.Ready(FiguraRigProfileExtractor.FiguraRigProfile profile)
                && profile.palette().length > 0) {
            return Optional.of(profile.palette());
        }
        return Optional.empty();
    }

    private static FiguraAvatarRuntimePort.ProfileLookup activeProfile() {
        return FiguraCompatBootstrap.livePort()
                .map(FiguraAvatarRuntimePort::activeProfile)
                .orElse(FiguraAvatarRuntimePort.ProfileLookup.Absent.INSTANCE);
    }

    public static void handleProbeRequest(AvatarRigProbeRequestPayload payload) {
        PROBE_MACHINE.cancel();
        pendingProbeSubject = PendingProbeSubject.None.INSTANCE;
        Optional<FiguraAvatarRuntimePort> portOpt = FiguraCompatBootstrap.livePort();
        if (portOpt.isEmpty()) {
            AvatarRigTopology unavailable = FiguraCompatBootstrap.activePort().inspect(payload.avatarRef());
            ClientPlayNetworking.send(new AvatarRigReportPayload(payload.transactionId(), Optional.empty(), unavailable));
            return;
        }
        FiguraAvatarRuntimePort port = portOpt.get();
        switch (port.beginStageForProbe(payload.avatarRef())) {
            case FiguraAvatarRuntimePort.StageInitResult.ImmediateFailure(AvatarRigTopology.UnavailableAvatar failure) -> {
                port.releaseActiveHandle();
                ClientPlayNetworking.send(new AvatarRigReportPayload(payload.transactionId(), Optional.empty(), failure));
            }
            case FiguraAvatarRuntimePort.StageInitResult.Staged(AvatarContentHash verifiedDigest) -> {
                Minecraft mc = Minecraft.getInstance();
                if (mc.player instanceof LocalPlayer) {
                    pendingProbeSubject = new PendingProbeSubject.Entity(mc.player.getId());
                }
                PROBE_MACHINE.begin(payload.transactionId(), payload.avatarRef(), verifiedDigest);
                stepActiveProbe(mc, port);
            }
        }
    }

    public static void handleMorphSync(AvatarMorphSyncPayload payload) {
        switch (payload.state()) {
            case AvatarMorphSyncPayload.SyncState.Idle ignored -> {
                ACTIVE_BY_ENTITY.remove(payload.entityId());
                if (isLocalPlayerEntity(payload.entityId())) {
                    PROBE_MACHINE.cancel();
                    pendingProbeSubject = PendingProbeSubject.None.INSTANCE;
                    FiguraCompatBootstrap.activePort().releaseActiveHandle();
                }
            }
            case AvatarMorphSyncPayload.SyncState.Active active -> {
                ActiveAvatarState state = new ActiveAvatarState(
                        payload.entityId(),
                        active.transactionId(),
                        active.avatarRef(),
                        active.phase(),
                        active.handoffMode(),
                        active.stageKind(),
                        active.stageProgress(),
                        active.hiddenVanillaMask(),
                        active.targetScale()
                );
                ACTIVE_BY_ENTITY.put(payload.entityId(), state);
                if (isLocalPlayerEntity(payload.entityId())) {
                    pendingProbeSubject = PendingProbeSubject.None.INSTANCE;
                }
                applyLocalVisibilityIfApplicable(state);
            }
        }
    }

    public static void clientTick(Minecraft client) {
        if (!(client.player instanceof LocalPlayer)) {
            return;
        }
        if (PROBE_MACHINE.isAwaitingLoad()) {
            Optional<FiguraAvatarRuntimePort> portOpt = FiguraCompatBootstrap.livePort();
            if (portOpt.isEmpty()) {
                if (PROBE_MACHINE.lifecycle() instanceof AvatarProbeStateMachine.ProbeLifecycle.AwaitingLoad awaiting) {
                    PROBE_MACHINE.cancel();
                    pendingProbeSubject = PendingProbeSubject.None.INSTANCE;
                    sendProbeReport(
                            awaiting.transactionId(),
                            Optional.empty(),
                            new AvatarRigTopology.UnavailableAvatar(
                                    AvatarRigTopology.AvatarFailureReason.MOD_NOT_INSTALLED,
                                    "no-avatar-runtime"
                            )
                    );
                }
                return;
            }
            stepActiveProbe(client, portOpt.get());
        }
        Optional<ActiveAvatarState> localOpt = stateFor(client.player.getId());
        if (localOpt.isEmpty()) {
            return;
        }
        ActiveAvatarState local = localOpt.get();
        Optional<FiguraAvatarRuntimePort> portOpt = FiguraCompatBootstrap.livePort();
        if (portOpt.isEmpty()) {
            if (local.phase().isTransforming()) {
                onRuntimeFault(client.player.getId(), local.transactionId(), AvatarRigTopology.AvatarFailureReason.MOD_NOT_INSTALLED, "no-avatar-runtime");
            }
            return;
        }
        FiguraAvatarRuntimePort port = portOpt.get();
        if (local.phase() == MorphPhase.MORPHED) {
            port.ensureStagedForActiveMorph(client.player.getUUID(), local.avatarRef());
        } else if (local.phase().isTransforming() && port.detectMidMorphReloadOrFault(client.player.getUUID())) {
            onRuntimeFault(client.player.getId(), local.transactionId(), AvatarRigTopology.AvatarFailureReason.DISPOSED_MID_MORPH, "avatar-reloaded-or-faulted");
            return;
        }
        port.applyStagedAnimation(
                client.player.getUUID(),
                local.handoffMode(),
                local.phase(),
                ClientMorphState.stageProgresses(),
                local.isAtomicRevealed()
        );
    }

    private static void stepActiveProbe(Minecraft client, FiguraAvatarRuntimePort port) {
        if (!(PROBE_MACHINE.lifecycle() instanceof AvatarProbeStateMachine.ProbeLifecycle.AwaitingLoad awaiting)) {
            return;
        }
        AvatarProbeStateMachine.LoadObservation observation =
                port.pollStagedProbe(awaiting.avatarRef(), awaiting.verifiedDigest());
        switch (PROBE_MACHINE.poll(observation)) {
            case AvatarProbeStateMachine.StepOutcome.NoOp _ -> {}
            case AvatarProbeStateMachine.StepOutcome.ContinueWaiting _ -> {
                if (client.player instanceof LocalPlayer) {
                    port.hideForInitialStaging(client.player.getUUID());
                }
            }
            case AvatarProbeStateMachine.StepOutcome.ReportReady(UUID txId, AvatarContentHash digest, AvatarRigTopology topology) -> {
                sendProbeReport(txId, Optional.of(digest), topology);
            }
            case AvatarProbeStateMachine.StepOutcome.ReportFailure(
                    UUID txId,
                    Optional<AvatarContentHash> digest,
                    AvatarRigTopology.UnavailableAvatar failure
            ) -> {
                pendingProbeSubject = PendingProbeSubject.None.INSTANCE;
                port.releaseActiveHandle();
                sendProbeReport(txId, digest, failure);
            }
        }
    }

    private static void sendProbeReport(
            UUID transactionId,
            Optional<AvatarContentHash> digest,
            AvatarRigTopology topology
    ) {
        if (ClientPlayNetworking.canSend(AvatarRigReportPayload.TYPE)) {
            ClientPlayNetworking.send(new AvatarRigReportPayload(transactionId, digest, topology));
        }
    }

    public static void onRuntimeFault(
            int entityId,
            UUID transactionId,
            AvatarRigTopology.AvatarFailureReason reason,
            String diagnosticCode
    ) {
        ACTIVE_BY_ENTITY.remove(entityId);
        PROBE_MACHINE.cancel();
        pendingProbeSubject = PendingProbeSubject.None.INSTANCE;
        FiguraCompatBootstrap.activePort().releaseActiveHandle();
        sendProbeReport(
                transactionId,
                Optional.empty(),
                new AvatarRigTopology.UnavailableAvatar(reason, diagnosticCode)
        );
    }

    public static boolean isCustomAvatarActive(int entityId) {
        return ACTIVE_BY_ENTITY.containsKey(entityId);
    }

    public static boolean renderFirstPersonHand(
            net.minecraft.world.entity.player.Player player,
            net.minecraft.client.model.player.PlayerModel playerModel,
            net.minecraft.client.model.geom.ModelPart arm,
            com.mojang.blaze3d.vertex.PoseStack poseStack,
            net.minecraft.client.renderer.SubmitNodeCollector collector,
            int packedLight,
            float partialTick
    ) {
        Optional<FiguraAvatarRuntimePort> portOpt = FiguraCompatBootstrap.livePort();
        if (portOpt.isEmpty()) {
            return false;
        }
        return portOpt.get().renderFirstPersonHand(
                player.getUUID(),
                poseStack,
                collector,
                player,
                playerModel,
                arm,
                packedLight,
                partialTick
        );
    }

    public static boolean isPendingProbeFor(int entityId) {
        return pendingProbeSubject instanceof PendingProbeSubject.Entity(int pendingId) && pendingId == entityId;
    }

    public static Optional<ActiveAvatarState> stateFor(int entityId) {
        return Optional.ofNullable(ACTIVE_BY_ENTITY.get(entityId));
    }

    public static Optional<String> activeDisplayLabel(int entityId) {
        return stateFor(entityId)
                .filter(state -> state.handoffMode() != RigExecutionPolicy.RenderHandoffMode.ATOMIC_WHOLE_BODY_DISSOLVE
                        || state.isAtomicRevealed())
                .map(state -> state.avatarRef().displayLabel());
    }

    public static AvatarProbeStateMachine.VanillaVisibilityPlan resolveVanillaVisibilityPlan(
            int entityId,
            UUID playerUuid,
            boolean stripOuterLayers
    ) {
        boolean awaitingProbe = isPendingProbeFor(entityId);
        Optional<ActiveAvatarState> stateOpt = stateFor(entityId);
        if (stateOpt.isEmpty()) {
            return AvatarProbeStateMachine.VanillaVisibilityPlan.evaluate(
                    awaitingProbe,
                    false,
                    false,
                    RigExecutionPolicy.RenderHandoffMode.VANILLA_ONLY_FALLBACK,
                    PartRegionMask.EMPTY,
                    PartRegionMask.EMPTY,
                    false,
                    stripOuterLayers
            );
        }
        ActiveAvatarState state = stateOpt.get();
        Optional<FiguraAvatarRuntimePort> portOpt = FiguraCompatBootstrap.livePort();
        boolean healthy = portOpt.isPresent() && portOpt.get().isAvatarHealthyForRender(playerUuid);
        PartRegionMask effectiveHiddenMask = state.hiddenVanillaMask();
        PartRegionMask effectiveOuterMask = state.hiddenVanillaMask();
        if (state.phase() == MorphPhase.MORPHED || state.isAtomicRevealed()) {
            effectiveHiddenMask = PartRegionMask.ALL_CORE;
            effectiveOuterMask = PartRegionMask.ALL_CORE;
        } else if (state.phase().isActivelyMorphing()
                && isLocalPlayerEntity(entityId)
                && portOpt.isPresent()
                && portOpt.get().activeProfile() instanceof FiguraAvatarRuntimePort.ProfileLookup.Ready(FiguraRigProfileExtractor.FiguraRigProfile profile)) {
            MorphProportionMath.TargetProportions targetProps = activeTargetProportions();
            FiguraStagedAnimationPlan.CoreRegionOwners owners = FiguraStagedAnimationPlan.CoreRegionOwners.resolve(
                    profile.mappedCoreRegions(),
                    ClientMorphState.stageProgresses(),
                    profile.visualGeometry(),
                    targetProps.hasSwappableTorso(),
                    targetProps.hasCoreTorso(),
                    profile.hierarchyGates(),
                    profile.carveVolumes()
            );
            effectiveHiddenMask = FiguraStagedAnimationPlan.evaluateVanillaHiddenMask(
                    state.phase(),
                    state.handoffMode(),
                    state.isAtomicRevealed(),
                    owners
            );
            effectiveOuterMask = FiguraStagedAnimationPlan.evaluateVanillaOuterHiddenMask(
                    state.phase(),
                    state.handoffMode(),
                    state.isAtomicRevealed(),
                    owners
            );
        }
        return AvatarProbeStateMachine.VanillaVisibilityPlan.evaluate(
                awaitingProbe,
                true,
                healthy,
                state.handoffMode(),
                effectiveHiddenMask,
                effectiveOuterMask,
                state.isAtomicRevealed(),
                stripOuterLayers
        );
    }

    public static boolean isVanillaRegionHidden(int entityId, UUID playerUuid, BodyRegion region) {
        return switch (resolveVanillaVisibilityPlan(entityId, playerUuid, false)) {
            case AvatarProbeStateMachine.VanillaVisibilityPlan.Passthrough _ -> false;
            case AvatarProbeStateMachine.VanillaVisibilityPlan.EnforceMask(PartRegionMask hiddenCoreMask, _) ->
                    hiddenCoreMask.contains(region);
        };
    }

    public static void reset() {
        ACTIVE_BY_ENTITY.clear();
        PROBE_MACHINE.cancel();
        pendingProbeSubject = PendingProbeSubject.None.INSTANCE;
        FiguraCompatBootstrap.activePort().releaseActiveHandle();
    }

    private static void applyLocalVisibilityIfApplicable(ActiveAvatarState state) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.player instanceof LocalPlayer) || mc.player.getId() != state.entityId()) {
            return;
        }
        FiguraCompatBootstrap.livePort().ifPresent(port -> {
            if (state.phase() == MorphPhase.MORPHED) {
                port.ensureStagedForActiveMorph(mc.player.getUUID(), state.avatarRef());
            }
            port.applyStagedAnimation(
                    mc.player.getUUID(),
                    state.handoffMode(),
                    state.phase(),
                    ClientMorphState.stageProgresses(),
                    state.isAtomicRevealed()
            );
        });
    }

    private static boolean isLocalPlayerEntity(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        return mc.player instanceof LocalPlayer && mc.player.getId() == entityId;
    }
}

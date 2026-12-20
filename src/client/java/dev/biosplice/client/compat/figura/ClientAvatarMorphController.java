package dev.biosplice.client.compat.figura;

import dev.biosplice.domain.avatar.AvatarContentHash;
import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.domain.avatar.ScaleRatio;
import dev.biosplice.domain.rig.AvatarRigTopology;
import dev.biosplice.domain.rig.RigExecutionPolicy;
import dev.biosplice.morph.MorphPhase;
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

    private static final Map<Integer, ActiveAvatarState> ACTIVE_BY_ENTITY = new HashMap<>();

    private ClientAvatarMorphController() {}

    public static void handleProbeRequest(AvatarRigProbeRequestPayload payload) {
        if (payload == null) {
            return;
        }
        Optional<FiguraAvatarRuntimePort> portOpt = FiguraCompatBootstrap.livePort();
        if (portOpt.isEmpty()) {
            AvatarRigTopology unavailable = FiguraCompatBootstrap.activePort().inspect(payload.avatarRef());
            ClientPlayNetworking.send(new AvatarRigReportPayload(payload.transactionId(), Optional.empty(), unavailable));
            return;
        }
        FiguraAvatarRuntimePort port = portOpt.get();
        Optional<AvatarContentHash> freshDigest = port.computeLocalDigest(payload.avatarRef());
        AvatarRigTopology topology = port.inspect(payload.avatarRef());
        ClientPlayNetworking.send(new AvatarRigReportPayload(payload.transactionId(), freshDigest, topology));
    }

    public static void handleMorphSync(AvatarMorphSyncPayload payload) {
        if (payload == null) {
            return;
        }
        switch (payload.state()) {
            case AvatarMorphSyncPayload.SyncState.Idle ignored -> {
                ACTIVE_BY_ENTITY.remove(payload.entityId());
                if (isLocalPlayerEntity(payload.entityId())) {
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
                applyLocalVisibilityIfApplicable(state);
            }
        }
    }

    public static void clientTick(Minecraft client) {
        if (client == null || client.player == null) {
            return;
        }
        ActiveAvatarState local = ACTIVE_BY_ENTITY.get(client.player.getId());
        if (local == null) {
            return;
        }
        Optional<FiguraAvatarRuntimePort> portOpt = FiguraCompatBootstrap.livePort();
        if (portOpt.isEmpty()) {
            onRuntimeFault(client.player.getId(), local.transactionId(), AvatarRigTopology.AvatarFailureReason.MOD_NOT_INSTALLED, "no-avatar-runtime");
            return;
        }
        FiguraAvatarRuntimePort port = portOpt.get();
        if (port.detectMidMorphReloadOrFault(client.player.getUUID())) {
            onRuntimeFault(client.player.getId(), local.transactionId(), AvatarRigTopology.AvatarFailureReason.DISPOSED_MID_MORPH, "avatar-reloaded-or-faulted");
            return;
        }
        port.applyStagedVisibility(
                client.player.getUUID(),
                local.handoffMode(),
                local.hiddenVanillaMask(),
                local.isAtomicRevealed()
        );
    }

    public static void onRuntimeFault(
            int entityId,
            UUID transactionId,
            AvatarRigTopology.AvatarFailureReason reason,
            String diagnosticCode
    ) {
        ACTIVE_BY_ENTITY.remove(entityId);
        FiguraCompatBootstrap.activePort().releaseActiveHandle();
        if (transactionId != null && ClientPlayNetworking.canSend(AvatarRigReportPayload.TYPE)) {
            ClientPlayNetworking.send(new AvatarRigReportPayload(
                    transactionId,
                    Optional.empty(),
                    new AvatarRigTopology.UnavailableAvatar(reason, diagnosticCode)
            ));
        }
    }

    public static boolean isCustomAvatarActive(int entityId) {
        return ACTIVE_BY_ENTITY.containsKey(entityId);
    }

    public static Optional<ActiveAvatarState> stateFor(int entityId) {
        return Optional.ofNullable(ACTIVE_BY_ENTITY.get(entityId));
    }

    public static Optional<String> activeDisplayLabel(int entityId) {
        ActiveAvatarState state = ACTIVE_BY_ENTITY.get(entityId);
        if (state == null) {
            return Optional.empty();
        }
        if (state.handoffMode() == RigExecutionPolicy.RenderHandoffMode.ATOMIC_WHOLE_BODY_DISSOLVE
                && !state.isAtomicRevealed()) {
            return Optional.empty();
        }
        return Optional.of(state.avatarRef().displayLabel());
    }

    public static boolean isVanillaRegionHidden(int entityId, UUID playerUuid, BodyRegion region) {
        ActiveAvatarState state = ACTIVE_BY_ENTITY.get(entityId);
        if (state == null || region == null) {
            return false;
        }
        if (state.handoffMode() == RigExecutionPolicy.RenderHandoffMode.VANILLA_ONLY_FALLBACK) {
            return false;
        }
        Optional<FiguraAvatarRuntimePort> portOpt = FiguraCompatBootstrap.livePort();
        if (portOpt.isEmpty() || !portOpt.get().isAvatarHealthyForRender(playerUuid)) {
            return false;
        }
        if (state.handoffMode() == RigExecutionPolicy.RenderHandoffMode.ATOMIC_WHOLE_BODY_DISSOLVE) {
            return state.isAtomicRevealed();
        }
        return state.hiddenVanillaMask().contains(region);
    }

    public static void reset() {
        ACTIVE_BY_ENTITY.clear();
        FiguraCompatBootstrap.activePort().releaseActiveHandle();
    }

    private static void applyLocalVisibilityIfApplicable(ActiveAvatarState state) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.player.getId() != state.entityId()) {
            return;
        }
        FiguraCompatBootstrap.livePort().ifPresent(port -> port.applyStagedVisibility(
                mc.player.getUUID(),
                state.handoffMode(),
                state.hiddenVanillaMask(),
                state.isAtomicRevealed()
        ));
    }

    private static boolean isLocalPlayerEntity(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player != null && mc.player.getId() == entityId;
    }
}

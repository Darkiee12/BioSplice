package dev.biosplice.client.compat.figura;

import dev.biosplice.domain.avatar.AvatarContentHash;
import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.domain.rig.AvatarRigTopology;
import dev.biosplice.domain.rig.RigExecutionPolicy;
import dev.biosplice.domain.tx.MorphTransactionCoordinator;
import net.minecraft.client.Minecraft;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class FiguraAvatarRuntimePort implements MorphTransactionCoordinator.AvatarRuntimePort {
    private final FiguraReflectionBridge bridge;
    private final Map<Object, Boolean> savedPartVisibility = new IdentityHashMap<>();
    private WeakReference<Object> trackedAvatar = new WeakReference<>(null);

    FiguraAvatarRuntimePort(FiguraReflectionBridge bridge) {
        this.bridge = bridge;
    }

    public Path localAvatarDirectory() {
        return LocalAvatarDiscovery.resolveAvatarsDirectory(bridge.getLocalAvatarDirectory());
    }

    public Optional<AvatarContentHash> computeLocalDigest(AvatarRef ref) {
        return LocalAvatarDiscovery.computeFreshDigest(ref, localAvatarDirectory());
    }

    public boolean stageLocalAvatar(AvatarRef ref) {
        Optional<LocalAvatarDiscovery.DiscoveredAvatar> entry =
                LocalAvatarDiscovery.findByKey(ref.canonicalKey(), localAvatarDirectory());
        return entry.map(found -> bridge.loadLocalAvatar(found.sourcePath())).orElse(false);
    }

    @Override
    public AvatarRigTopology inspect(AvatarRef avatarRef) {
        if (bridge.isPanicEnabled()) {
            return new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.DISPOSED_MID_MORPH,
                    "figura-panic-enabled"
            );
        }
        Optional<AvatarContentHash> localDigest = computeLocalDigest(avatarRef);
        if (localDigest.isEmpty()) {
            return new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.AVATAR_NOT_FOUND,
                    "local-avatar-missing"
            );
        }
        AvatarContentHash digest = localDigest.get();
        if (!avatarRef.matchesDigest(digest)) {
            return new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.DIGEST_MISMATCH,
                    "digest-mismatch"
            );
        }

        Minecraft mc = Minecraft.getInstance();
        UUID ownerUuid = mc != null && mc.player != null ? mc.player.getUUID() : null;
        Object avatar = bridge.getLoadedAvatar(ownerUuid);
        if (avatar == null || !bridge.hasNbt(avatar)) {
            stageLocalAvatar(avatarRef);
            avatar = bridge.getLoadedAvatar(ownerUuid);
        }
        if (avatar == null || !bridge.hasNbt(avatar)) {
            return new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.AVATAR_NOT_FOUND,
                    "avatar-not-loaded"
            );
        }
        if (bridge.hasScriptError(avatar)) {
            return new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.SCRIPT_LOAD_ERROR,
                    "lua-script-error"
            );
        }
        Object root = bridge.getRendererRoot(avatar);
        if (root == null) {
            return new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.PARSE_ERROR,
                    "missing-renderer-root"
            );
        }

        this.trackedAvatar = new WeakReference<>(avatar);
        RigScan scan = new RigScan();
        scanTree(root, true, scan);
        boolean hasLua = bridge.hasLuaScripts(avatar);
        boolean rootHasLuaCallback = bridge.hasPartRenderCallback(root);

        if (scan.nonStandardRootCount > 0 || (hasLua && rootHasLuaCallback)) {
            int roots = Math.max(1, scan.nonStandardRootCount);
            return new AvatarRigTopology.CustomLuaRootRig(
                    digest,
                    roots,
                    hasLua,
                    scan.declaresHudOrWorldParts
            );
        }
        if (scan.mappedRegions.isFullCore()) {
            return new AvatarRigTopology.VanillaMimicRig(
                    digest,
                    scan.mappedRegions,
                    scan.extraSpecialPartCount
            );
        }
        if (!scan.mappedRegions.isEmpty()) {
            PartRegionMask unmappedCore = PartRegionMask.ALL_CORE.subtract(scan.mappedRegions);
            return new AvatarRigTopology.PartialMimicRig(
                    digest,
                    scan.mappedRegions,
                    unmappedCore,
                    hasLua
            );
        }
        return new AvatarRigTopology.UnavailableAvatar(
                AvatarRigTopology.AvatarFailureReason.PARSE_ERROR,
                "no-renderable-parts"
        );
    }

    public boolean isAvatarHealthyForRender(UUID ownerUuid) {
        if (bridge.isPanicEnabled()) {
            return false;
        }
        Object live = bridge.getLoadedAvatar(ownerUuid);
        if (live == null || !bridge.isAvatarLoaded(live) || bridge.hasScriptError(live)) {
            return false;
        }
        Object tracked = trackedAvatar.get();
        return tracked == null || tracked == live;
    }

    public boolean detectMidMorphReloadOrFault(UUID ownerUuid) {
        if (bridge.isPanicEnabled()) {
            return true;
        }
        Object tracked = trackedAvatar.get();
        if (tracked == null) {
            return false;
        }
        Object live = bridge.getLoadedAvatar(ownerUuid);
        return live != tracked || bridge.hasScriptError(live) || !bridge.hasNbt(live);
    }

    public void applyStagedVisibility(
            UUID ownerUuid,
            RigExecutionPolicy.RenderHandoffMode mode,
            PartRegionMask revealedRegions,
            boolean atomicRevealed
    ) {
        Object avatar = bridge.getLoadedAvatar(ownerUuid);
        if (avatar == null || !bridge.isAvatarLoaded(avatar) || bridge.hasScriptError(avatar)) {
            return;
        }
        Object root = bridge.getRendererRoot(avatar);
        if (root == null) {
            return;
        }
        switch (mode) {
            case VANILLA_ONLY_FALLBACK -> restoreSavedVisibility();
            case ATOMIC_WHOLE_BODY_DISSOLVE -> {
                captureInitialVisibility(root);
                if (atomicRevealed) {
                    restoreSavedVisibility();
                } else {
                    bridge.setPartVisible(root, false);
                }
            }
            case PER_REGION_MIMIC_SWAP -> {
                if (atomicRevealed) {
                    restoreSavedVisibility();
                    return;
                }
                applyRegionVisibility(root, revealedRegions, false, true);
            }
            case HYBRID_MAPPED_THEN_ATOMIC_CORE -> {
                if (atomicRevealed) {
                    restoreSavedVisibility();
                    return;
                }
                applyRegionVisibility(root, revealedRegions, true, true);
            }
        }
    }

    private boolean applyRegionVisibility(
            Object part,
            PartRegionMask revealedRegions,
            boolean hideUnmapped,
            boolean isRoot
    ) {
        return switch (bridge.getPartRole(part)) {
            case FiguraReflectionBridge.FiguraPartRole.VanillaMimic mimic -> {
                captureInitialVisibility(part);
                if (revealedRegions.contains(mimic.region())) {
                    Boolean saved = savedPartVisibility.get(part);
                    bridge.setPartVisible(part, saved == null || saved);
                } else {
                    bridge.setPartVisible(part, false);
                }
                yield true;
            }
            case FiguraReflectionBridge.FiguraPartRole.HudOrWorld ignored -> {
                if (hideUnmapped && !isRoot) {
                    captureInitialVisibility(part);
                    bridge.setPartVisible(part, false);
                }
                yield false;
            }
            case FiguraReflectionBridge.FiguraPartRole.NonStandardRoot ignored -> {
                if (hideUnmapped && !isRoot) {
                    captureInitialVisibility(part);
                    bridge.setPartVisible(part, false);
                }
                yield false;
            }
            case FiguraReflectionBridge.FiguraPartRole.Unmapped ignored -> {
                boolean hasMappedDescendant = false;
                for (Object child : bridge.getPartChildren(part)) {
                    if (applyRegionVisibility(child, revealedRegions, hideUnmapped, false)) {
                        hasMappedDescendant = true;
                    }
                }
                if (hideUnmapped && !isRoot && !hasMappedDescendant) {
                    captureInitialVisibility(part);
                    bridge.setPartVisible(part, false);
                }
                yield hasMappedDescendant;
            }
        };
    }

    private void captureInitialVisibility(Object part) {
        savedPartVisibility.computeIfAbsent(part, bridge::getPartVisible);
    }

    private void restoreSavedVisibility() {
        for (Map.Entry<Object, Boolean> entry : savedPartVisibility.entrySet()) {
            bridge.setPartVisible(entry.getKey(), Boolean.TRUE.equals(entry.getValue()));
        }
        savedPartVisibility.clear();
    }

    @Override
    public void releaseActiveHandle() {
        restoreSavedVisibility();
        trackedAvatar = new WeakReference<>(null);
    }

    private void scanTree(Object part, boolean isRoot, RigScan scan) {
        List<Object> children = bridge.getPartChildren(part);
        for (Object child : children) {
            if (bridge.isParentTypePivot(child)) {
                continue;
            }
            switch (bridge.getPartRole(child)) {
                case FiguraReflectionBridge.FiguraPartRole.HudOrWorld ignored -> {
                    scan.declaresHudOrWorldParts = true;
                    scan.nonStandardRootCount++;
                }
                case FiguraReflectionBridge.FiguraPartRole.VanillaMimic mimic -> {
                    BodyRegion region = mimic.region();
                    scan.mappedRegions = scan.mappedRegions.with(region);
                    if (region == BodyRegion.CAPE || region == BodyRegion.ELYTRA) {
                        scan.extraSpecialPartCount++;
                    }
                    scanTree(child, false, scan);
                }
                case FiguraReflectionBridge.FiguraPartRole.NonStandardRoot ignored -> {
                    if (isRoot) {
                        scan.nonStandardRootCount++;
                    }
                    scanTree(child, false, scan);
                }
                case FiguraReflectionBridge.FiguraPartRole.Unmapped ignored -> scanTree(child, false, scan);
            }
        }
    }

    private static final class RigScan {
        PartRegionMask mappedRegions = PartRegionMask.EMPTY;
        int extraSpecialPartCount = 0;
        int nonStandardRootCount = 0;
        boolean declaresHudOrWorldParts = false;
    }
}

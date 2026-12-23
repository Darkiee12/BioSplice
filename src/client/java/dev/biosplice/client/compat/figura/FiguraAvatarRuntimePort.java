package dev.biosplice.client.compat.figura;

import net.minecraft.client.player.LocalPlayer;
import com.mojang.blaze3d.platform.NativeImage;
import dev.biosplice.domain.avatar.AvatarContentHash;
import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.domain.rig.AvatarRigTopology;
import dev.biosplice.domain.rig.FiguraFeatureBfsPlan;
import dev.biosplice.domain.rig.FiguraStagedAnimationPlan;
import dev.biosplice.domain.rig.RigExecutionPolicy;
import dev.biosplice.domain.tx.AvatarProbeStateMachine;
import dev.biosplice.domain.tx.MorphTransactionCoordinator;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.StageProgresses;
import dev.biosplice.type.UnitInterval;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.LivingEntity;

import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class FiguraAvatarRuntimePort implements MorphTransactionCoordinator.AvatarRuntimePort {
    private static final int BFS_TEXTURE_STEPS = 24;

    public sealed interface PreviewStatus permits
            PreviewStatus.Unavailable,
            PreviewStatus.Loading,
            PreviewStatus.Ready,
            PreviewStatus.Failed {
        enum Unavailable implements PreviewStatus { INSTANCE }
        enum Loading implements PreviewStatus { INSTANCE }
        enum Ready implements PreviewStatus { INSTANCE }
        record Failed(String reason) implements PreviewStatus {}
    }

    public sealed interface StageInitResult permits
            StageInitResult.ImmediateFailure,
            StageInitResult.Staged {
        record ImmediateFailure(AvatarRigTopology.UnavailableAvatar failure) implements StageInitResult {}

        record Staged(AvatarContentHash verifiedDigest) implements StageInitResult {}
    }

    sealed interface ProfileLookup permits ProfileLookup.Absent, ProfileLookup.Ready {
        enum Absent implements ProfileLookup { INSTANCE }

        record Ready(FiguraRigProfileExtractor.FiguraRigProfile profile) implements ProfileLookup {}
    }

    private sealed interface StagedHandle permits
            StagedHandle.None,
            StagedHandle.Staging,
            StagedHandle.Loaded {
        enum None implements StagedHandle { INSTANCE }

        record Staging(UUID ownerUuid, AvatarRef avatarRef) implements StagedHandle {}

        record Loaded(UUID ownerUuid, AvatarRef avatarRef, WeakReference<Object> avatarRefObj) implements StagedHandle {}
    }

    private static final class AvatarSession {
        final boolean remote;
        final Map<Object, Boolean> savedPartVisibility = new IdentityHashMap<>();
        StagedHandle stagedHandle = StagedHandle.None.INSTANCE;
        ProfileLookup profile = ProfileLookup.Absent.INSTANCE;
        int lastBfsTextureKey = Integer.MIN_VALUE;
        boolean featureTexturesModified = false;

        AvatarSession(boolean remote) {
            this.remote = remote;
        }
    }

    private final FiguraReflectionBridge bridge;
    private final Map<UUID, AvatarSession> sessions = new java.util.HashMap<>();

    FiguraAvatarRuntimePort(FiguraReflectionBridge bridge) {
        this.bridge = bridge;
    }

    ProfileLookup profileFor(UUID ownerUuid) {
        return sessions.get(ownerUuid) instanceof AvatarSession session
                ? session.profile
                : ProfileLookup.Absent.INSTANCE;
    }

    ProfileLookup activeProfile() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player instanceof LocalPlayer lp
                ? profileFor(lp.getUUID())
                : ProfileLookup.Absent.INSTANCE;
    }

    public Path localAvatarDirectory() {
        return bridge.getLocalAvatarDirectory() instanceof FiguraReflectionBridge.DirLookup.Found(Path dir)
                ? dir
                : LocalAvatarDiscovery.resolveDefaultAvatarsDirectory();
    }

    public Optional<AvatarContentHash> computeLocalDigest(AvatarRef ref) {
        return LocalAvatarDiscovery.computeFreshDigest(ref, localAvatarDirectory());
    }

    public Optional<Path> resolveLocalSourcePath(AvatarRef ref) {
        return LocalAvatarDiscovery.findByKey(ref.canonicalKey(), localAvatarDirectory())
                .map(LocalAvatarDiscovery.DiscoveredAvatar::sourcePath);
    }

    public boolean stageLocalAvatar(AvatarRef ref) {
        Optional<LocalAvatarDiscovery.DiscoveredAvatar> entry =
                LocalAvatarDiscovery.findByKey(ref.canonicalKey(), localAvatarDirectory());
        return entry.map(found -> {
            try {
                return bridge.loadLocalAvatar(LocalAvatarDiscovery.resolveLoadablePath(found.sourcePath()));
            } catch (java.io.IOException ignored) {
                return false;
            }
        }).orElse(false);
    }

    public boolean loadPreviewAvatar(UUID previewUuid, Path sourcePath) {
        try {
            Path loadable = LocalAvatarDiscovery.resolveLoadablePath(sourcePath);
            return bridge.loadPreviewAvatar(previewUuid, loadable);
        } catch (java.io.IOException ignored) {
            return false;
        }
    }

    public void clearPreviewAvatar(UUID previewUuid) {
        bridge.clearPreviewAvatar(previewUuid);
    }

    public PreviewStatus previewAvatarStatus(UUID previewUuid) {
        if (!bridge.supportsGuiPreview() || bridge.isPanicEnabled()) {
            return PreviewStatus.Unavailable.INSTANCE;
        }
        if (!(bridge.getLoadedAvatar(previewUuid) instanceof FiguraReflectionBridge.AvatarLookup.Loaded(Object avatar))
                || !bridge.isAvatarLoaded(avatar)) {
            return PreviewStatus.Loading.INSTANCE;
        }
        if (bridge.hasScriptError(avatar)) {
            return new PreviewStatus.Failed("Script error");
        }
        if (!bridge.hasNbt(avatar)
                || !(bridge.getRendererRoot(avatar) instanceof FiguraReflectionBridge.ObjectLookup.Present)) {
            return new PreviewStatus.Failed("Invalid 3D model");
        }
        return PreviewStatus.Ready.INSTANCE;
    }

    public void bindPreviewEntity(LivingEntity entity) {
        bridge.ensurePreviewEntityBound(entity);
    }

    public int[] extractPreviewPalette(UUID previewUuid) {
        if (bridge.isPanicEnabled()) {
            return new int[0];
        }
        if (!(bridge.getLoadedAvatar(previewUuid) instanceof FiguraReflectionBridge.AvatarLookup.Loaded(Object avatar))
                || !bridge.isAvatarLoaded(avatar)
                || bridge.hasScriptError(avatar)) {
            return new int[0];
        }
        java.util.List<FiguraReflectionBridge.ObjectLookup> textures = bridge.getRendererPrimaryTextures(avatar);
        if (textures.isEmpty()) {
            return new int[0];
        }
        java.util.List<Integer> sampled = new java.util.ArrayList<>(4096);
        for (FiguraReflectionBridge.ObjectLookup lookup : textures) {
            if (!(lookup instanceof FiguraReflectionBridge.ObjectLookup.Present(Object figTex))) {
                continue;
            }
            if (!(bridge.copyTextureImage(figTex) instanceof FiguraReflectionBridge.NativeImageLookup.Present(NativeImage img))) {
                continue;
            }
            try (NativeImage owned = img) {
                int w = owned.getWidth();
                int h = owned.getHeight();
                if (w <= 0 || h <= 0) {
                    continue;
                }
                int total = w * h;
                int step = total > 8192 ? Math.max(1, (int) Math.sqrt(total / 4096.0)) : 1;
                for (int y = 0; y < h; y += step) {
                    for (int x = 0; x < w; x += step) {
                        int argb = owned.getPixel(x, y);
                        if (((argb >>> 24) & 0xFF) >= 128) {
                            sampled.add(argb);
                        }
                    }
                }
            }
        }
        if (sampled.isEmpty()) {
            return new int[0];
        }
        int[] pixels = new int[sampled.size()];
        for (int i = 0; i < sampled.size(); i++) {
            pixels[i] = sampled.get(i);
        }
        return dev.biosplice.morph.TargetPaletteExtractor.extractPalette(pixels);
    }

    public boolean drawPreviewEntity(
            GuiGraphicsExtractor g,
            LivingEntity entity,
            float centerX,
            float centerY,
            float scale,
            float pitch,
            float yaw,
            int x0,
            int y0,
            int x1,
            int y1
    ) {
        return bridge.drawPreviewEntity(g, entity, centerX, centerY, scale, pitch, yaw, x0, y0, x1, y1);
    }

    public boolean renderFirstPersonHand(
            UUID ownerUuid,
            com.mojang.blaze3d.vertex.PoseStack poseStack,
            net.minecraft.client.renderer.SubmitNodeCollector collector,
            net.minecraft.world.entity.player.Player player,
            net.minecraft.client.model.player.PlayerModel playerModel,
            net.minecraft.client.model.geom.ModelPart arm,
            int packedLight,
            float partialTick
    ) {
        if (bridge.isPanicEnabled()) {
            return false;
        }
        return bridge.renderFirstPersonHand(ownerUuid, poseStack, collector, player, playerModel, arm, packedLight, partialTick);
    }

    public StageInitResult beginStageForProbe(AvatarRef avatarRef) {
        if (bridge.isPanicEnabled()) {
            return new StageInitResult.ImmediateFailure(new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.DISPOSED_MID_MORPH,
                    "figura-panic-enabled"
            ));
        }
        Optional<AvatarContentHash> localDigest = computeLocalDigest(avatarRef);
        if (localDigest.isEmpty()) {
            return new StageInitResult.ImmediateFailure(new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.AVATAR_NOT_FOUND,
                    "local-avatar-missing"
            ));
        }
        AvatarContentHash digest = localDigest.get();
        if (!avatarRef.matchesDigest(digest)) {
            return new StageInitResult.ImmediateFailure(new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.DIGEST_MISMATCH,
                    "digest-mismatch"
            ));
        }
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.player instanceof LocalPlayer)) {
            return new StageInitResult.ImmediateFailure(new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.AVATAR_NOT_FOUND,
                    "no-local-player"
            ));
        }
        UUID ownerUuid = mc.player.getUUID();
        if (isAlreadyStagedAndHealthy(ownerUuid, avatarRef)) {
            return new StageInitResult.Staged(digest);
        }
        releaseSession(ownerUuid);
        AvatarSession session = new AvatarSession(false);
        if (!stageLocalAvatar(avatarRef)) {
            return new StageInitResult.ImmediateFailure(new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.AVATAR_NOT_FOUND,
                    "local-avatar-stage-failed"
            ));
        }
        session.stagedHandle = new StagedHandle.Staging(ownerUuid, avatarRef);
        sessions.put(ownerUuid, session);
        return new StageInitResult.Staged(digest);
    }

    public AvatarProbeStateMachine.LoadObservation pollStagedProbe(AvatarRef avatarRef, AvatarContentHash digest) {
        if (bridge.isPanicEnabled()) {
            return new AvatarProbeStateMachine.LoadObservation.Failed(new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.DISPOSED_MID_MORPH,
                    "figura-panic-enabled"
            ));
        }
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.player instanceof LocalPlayer)) {
            return new AvatarProbeStateMachine.LoadObservation.Failed(new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.AVATAR_NOT_FOUND,
                    "no-local-player"
            ));
        }
        if (bridge.getLocalLoadError() instanceof FiguraReflectionBridge.LoadErrorLookup.Error) {
            return new AvatarProbeStateMachine.LoadObservation.Failed(new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.PARSE_ERROR,
                    "local-loader-error"
            ));
        }
        UUID ownerUuid = mc.player.getUUID();
        if (!(bridge.getLoadedAvatar(ownerUuid) instanceof FiguraReflectionBridge.AvatarLookup.Loaded(Object avatar))) {
            return AvatarProbeStateMachine.LoadObservation.StillLoading.INSTANCE;
        }
        if (!bridge.isAvatarLoaded(avatar)) {
            return AvatarProbeStateMachine.LoadObservation.StillLoading.INSTANCE;
        }
        if (bridge.hasScriptError(avatar)) {
            return new AvatarProbeStateMachine.LoadObservation.Failed(new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.SCRIPT_LOAD_ERROR,
                    "lua-script-error"
            ));
        }
        if (!bridge.hasNbt(avatar)) {
            return new AvatarProbeStateMachine.LoadObservation.Failed(new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.PARSE_ERROR,
                    "avatar-nbt-missing"
            ));
        }
        if (!(bridge.getRendererRoot(avatar) instanceof FiguraReflectionBridge.ObjectLookup.Present(Object root))) {
            return new AvatarProbeStateMachine.LoadObservation.Failed(new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.PARSE_ERROR,
                    "missing-renderer-root"
            ));
        }
        FiguraRigProfileExtractor.FiguraRigProfile profile = FiguraRigProfileExtractor.extract(bridge, avatar, root);
        AvatarRigTopology topology = classifyRig(avatar, root, profile, digest);
        if (topology instanceof AvatarRigTopology.UnavailableAvatar unavailable) {
            return new AvatarProbeStateMachine.LoadObservation.Failed(unavailable);
        }
        AvatarSession session = sessions.computeIfAbsent(ownerUuid, ignored -> new AvatarSession(false));
        session.stagedHandle = new StagedHandle.Loaded(ownerUuid, avatarRef, new WeakReference<>(avatar));
        session.profile = new ProfileLookup.Ready(profile);
        session.lastBfsTextureKey = Integer.MIN_VALUE;
        session.featureTexturesModified = false;
        hideRootForInitialStaging(session, root);
        return new AvatarProbeStateMachine.LoadObservation.Ready(topology);
    }

    public void hideForInitialStaging(UUID ownerUuid) {
        if (!(bridge.getLoadedAvatar(ownerUuid) instanceof FiguraReflectionBridge.AvatarLookup.Loaded(Object avatar))
                || !bridge.isAvatarLoaded(avatar)
                || bridge.hasScriptError(avatar)) {
            return;
        }
        if (bridge.getRendererRoot(avatar) instanceof FiguraReflectionBridge.ObjectLookup.Present(Object root)) {
            AvatarSession session = sessions.computeIfAbsent(ownerUuid, ignored -> new AvatarSession(false));
            hideRootForInitialStaging(session, root);
        }
    }

    public void ensureStagedForActiveMorph(UUID ownerUuid, AvatarRef avatarRef) {
        if (isAlreadyStagedAndHealthy(ownerUuid, avatarRef)) {
            return;
        }
        if (sessions.get(ownerUuid) instanceof AvatarSession existing
                && existing.stagedHandle instanceof StagedHandle.Staging(UUID stagedOwner, AvatarRef stagedRef)
                && stagedOwner.equals(ownerUuid)
                && stagedRef.canonicalKey().equals(avatarRef.canonicalKey())
                && stagedRef.contentHash().equals(avatarRef.contentHash())) {
            return;
        }
        Optional<AvatarContentHash> fresh = computeLocalDigest(avatarRef);
        if (fresh.isEmpty() || !avatarRef.matchesDigest(fresh.get())) {
            return;
        }
        releaseSession(ownerUuid);
        AvatarSession session = new AvatarSession(false);
        if (stageLocalAvatar(avatarRef)) {
            session.stagedHandle = new StagedHandle.Staging(ownerUuid, avatarRef);
            sessions.put(ownerUuid, session);
        }
    }

    public void ensureRemoteStaged(UUID ownerUuid, AvatarRef avatarRef, Path unpackedDir) {
        if (bridge.isPanicEnabled()) {
            return;
        }
        if (isAlreadyStagedAndHealthy(ownerUuid, avatarRef)) {
            return;
        }
        if (sessions.get(ownerUuid) instanceof AvatarSession existing
                && existing.stagedHandle instanceof StagedHandle.Staging(UUID stagedOwner, AvatarRef stagedRef)
                && stagedOwner.equals(ownerUuid)
                && stagedRef.canonicalKey().equals(avatarRef.canonicalKey())
                && stagedRef.contentHash().equals(avatarRef.contentHash())) {
            return;
        }
        releaseSession(ownerUuid);
        AvatarSession session = new AvatarSession(true);
        if (bridge.loadPreviewAvatar(ownerUuid, unpackedDir)) {
            session.stagedHandle = new StagedHandle.Staging(ownerUuid, avatarRef);
            sessions.put(ownerUuid, session);
        }
    }

    @Override
    public AvatarRigTopology inspect(AvatarRef avatarRef) {
        return switch (beginStageForProbe(avatarRef)) {
            case StageInitResult.ImmediateFailure(AvatarRigTopology.UnavailableAvatar failure) -> failure;
            case StageInitResult.Staged(AvatarContentHash digest) -> switch (pollStagedProbe(avatarRef, digest)) {
                case AvatarProbeStateMachine.LoadObservation.Ready(AvatarRigTopology topology) -> topology;
                case AvatarProbeStateMachine.LoadObservation.Failed(AvatarRigTopology.UnavailableAvatar failure) -> failure;
                case AvatarProbeStateMachine.LoadObservation.StillLoading _ -> new AvatarRigTopology.UnavailableAvatar(
                        AvatarRigTopology.AvatarFailureReason.AVATAR_NOT_FOUND,
                        "avatar-not-loaded"
                );
            };
        };
    }

    public boolean isAvatarHealthyForRender(UUID ownerUuid) {
        if (bridge.isPanicEnabled()) {
            return false;
        }
        AvatarSession session = sessions.get(ownerUuid);
        if (session != null && session.stagedHandle instanceof StagedHandle.Staging) {
            return false;
        }
        if (!(bridge.getLoadedAvatar(ownerUuid) instanceof FiguraReflectionBridge.AvatarLookup.Loaded(Object live))
                || !bridge.isAvatarLoaded(live)
                || bridge.hasScriptError(live)
                || !bridge.hasNbt(live)) {
            return false;
        }
        if (session != null && session.stagedHandle instanceof StagedHandle.Loaded(_, _, WeakReference<Object> weak)) {
            return !(weak.get() instanceof Object tracked) || tracked == live;
        }
        return true;
    }

    public boolean detectMidMorphReloadOrFault(UUID ownerUuid) {
        if (bridge.isPanicEnabled()) {
            return true;
        }
        if (!(sessions.get(ownerUuid) instanceof AvatarSession session)
                || !(session.stagedHandle instanceof StagedHandle.Loaded(_, _, WeakReference<Object> weak))) {
            return false;
        }
        if (!(weak.get() instanceof Object tracked)) {
            return false;
        }
        return !(bridge.getLoadedAvatar(ownerUuid) instanceof FiguraReflectionBridge.AvatarLookup.Loaded(Object live))
                || live != tracked
                || bridge.hasScriptError(live)
                || !bridge.hasNbt(live);
    }

    public void applyStagedAnimation(
            UUID ownerUuid,
            RigExecutionPolicy.RenderHandoffMode mode,
            MorphPhase phase,
            StageProgresses progresses,
            boolean atomicRevealed
    ) {
        if (!(bridge.getLoadedAvatar(ownerUuid) instanceof FiguraReflectionBridge.AvatarLookup.Loaded(Object avatar))
                || !bridge.isAvatarLoaded(avatar)
                || bridge.hasScriptError(avatar)) {
            return;
        }
        if (!(bridge.getRendererRoot(avatar) instanceof FiguraReflectionBridge.ObjectLookup.Present(Object root))) {
            return;
        }
        AvatarSession session = sessions.computeIfAbsent(ownerUuid, ignored -> new AvatarSession(true));
        if (session.stagedHandle instanceof StagedHandle.Staging(UUID stagedOwner, AvatarRef stagedRef)
                && stagedOwner.equals(ownerUuid)
                && bridge.hasNbt(avatar)) {
            session.stagedHandle = new StagedHandle.Loaded(stagedOwner, stagedRef, new WeakReference<>(avatar));
            if (session.profile instanceof ProfileLookup.Absent) {
                session.profile = new ProfileLookup.Ready(FiguraRigProfileExtractor.extract(bridge, avatar, root));
                session.lastBfsTextureKey = Integer.MIN_VALUE;
                session.featureTexturesModified = false;
            }
        } else if (session.profile instanceof ProfileLookup.Absent && bridge.hasNbt(avatar)) {
            session.profile = new ProfileLookup.Ready(FiguraRigProfileExtractor.extract(bridge, avatar, root));
            session.lastBfsTextureKey = Integer.MIN_VALUE;
            session.featureTexturesModified = false;
        }
        switch (mode) {
            case VANILLA_ONLY_FALLBACK -> restoreSessionState(session);
            case ATOMIC_WHOLE_BODY_DISSOLVE -> {
                captureInitialVisibility(session, root);
                if (phase == MorphPhase.MORPHED || atomicRevealed) {
                    restoreSessionState(session);
                } else {
                    bridge.setPartVisible(root, false);
                }
            }
            case PER_REGION_MIMIC_SWAP, HYBRID_MAPPED_THEN_ATOMIC_CORE -> {
                if (phase == MorphPhase.MORPHED || atomicRevealed) {
                    restoreSessionState(session);
                    return;
                }
                if (!(session.profile instanceof ProfileLookup.Ready(FiguraRigProfileExtractor.FiguraRigProfile profile))) {
                    captureInitialVisibility(session, root);
                    bridge.setPartVisible(root, false);
                    return;
                }
                restoreSinglePartVisibility(session, root);
                boolean hasSwappableTorso = profile.proportions().hasSwappableTorso();
                boolean hasCoreTorso = profile.proportions().hasCoreTorso();
                for (FiguraRigProfileExtractor.ClassifiedNode node : profile.nodes()) {
                    FiguraStagedAnimationPlan.PartVisualState visual = FiguraStagedAnimationPlan.evaluatePart(
                            node.role(),
                            node.inheritsSameCoreParent(),
                            node.chain(),
                            phase,
                            mode,
                            progresses,
                            atomicRevealed,
                            hasSwappableTorso,
                            hasCoreTorso,
                            profile.visualGeometry(),
                            profile.hierarchyGates()
                    );
                    applyNodeVisualState(node, visual);
                }
                applyFeatureBfsTextures(
                        session,
                        profile,
                        progresses.bodyFeatures().value(),
                        progresses.headFeatures().value(),
                        false
                );
            }
        }
    }

    private void applyNodeVisualState(
            FiguraRigProfileExtractor.ClassifiedNode node,
            FiguraStagedAnimationPlan.PartVisualState visual
    ) {
        switch (visual) {
            case FiguraStagedAnimationPlan.PartVisualState.Unchanged _ -> {}
            case FiguraStagedAnimationPlan.PartVisualState.Hidden _ -> {
                bridge.setPartVisible(node.part(), false);
            }
            case FiguraStagedAnimationPlan.PartVisualState.Emerging(UnitInterval alpha, float scaleFactor) -> {
                bridge.setPartVisible(node.part(), node.initialVisible());
                bridge.setPartAlpha(node.part(), new FiguraReflectionBridge.AlphaValue.Custom(alpha.value()));
                FiguraReflectionBridge.Vec3d base = node.initialOffsetScale();
                bridge.setPartOffsetScale(
                        node.part(),
                        base.x() * scaleFactor,
                        base.y() * scaleFactor,
                        base.z() * scaleFactor
                );
            }
            case FiguraStagedAnimationPlan.PartVisualState.FullVisible _ -> {
                bridge.setPartVisible(node.part(), node.initialVisible());
                bridge.setPartAlpha(node.part(), node.initialAlpha());
                FiguraReflectionBridge.Vec3d base = node.initialOffsetScale();
                bridge.setPartOffsetScale(node.part(), base.x(), base.y(), base.z());
            }
        }
    }

    private void applyFeatureBfsTextures(
            AvatarSession session,
            FiguraRigProfileExtractor.FiguraRigProfile profile,
            float bodyFeatureProgress,
            float headFeatureProgress,
            boolean fullyRevealed
    ) {
        if (profile.featureTextures().isEmpty()) {
            return;
        }
        int qBody = fullyRevealed
                ? BFS_TEXTURE_STEPS
                : Math.max(0, Math.min(BFS_TEXTURE_STEPS, Math.round(bodyFeatureProgress * BFS_TEXTURE_STEPS)));
        int qHead = fullyRevealed
                ? BFS_TEXTURE_STEPS
                : Math.max(0, Math.min(BFS_TEXTURE_STEPS, Math.round(headFeatureProgress * BFS_TEXTURE_STEPS)));
        int key = (qBody << 8) | qHead | (fullyRevealed ? (1 << 16) : 0);
        if (key == session.lastBfsTextureKey) {
            return;
        }
        float bodyEff = qBody / (float) BFS_TEXTURE_STEPS;
        float headEff = qHead / (float) BFS_TEXTURE_STEPS;
        for (FiguraRigProfileExtractor.FeatureTextureTarget target : profile.featureTextures()) {
            if (!(bridge.getLiveTextureImage(target.figuraTexture()) instanceof FiguraReflectionBridge.NativeImageLookup.Present(NativeImage live))) {
                continue;
            }
            FiguraFeatureBfsPlan.MaskState.Active plan = target.plan();
            int w = Math.min(live.getWidth(), plan.width());
            int h = Math.min(live.getHeight(), plan.height());
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int resolved = plan.resolvePixelArgb(x, y, bodyEff, headEff, fullyRevealed);
                    live.setPixel(x, y, resolved);
                }
            }
            bridge.markTextureDirty(target.figuraTexture());
        }
        session.lastBfsTextureKey = key;
        session.featureTexturesModified = !fullyRevealed;
    }

    private void restoreSessionState(AvatarSession session) {
        restoreSavedVisibility(session);
        if (session.profile instanceof ProfileLookup.Ready(FiguraRigProfileExtractor.FiguraRigProfile profile)) {
            for (FiguraRigProfileExtractor.ClassifiedNode node : profile.nodes()) {
                if (node.inheritsSameCoreParent()) {
                    continue;
                }
                bridge.setPartVisible(node.part(), node.initialVisible());
                bridge.setPartAlpha(node.part(), node.initialAlpha());
                FiguraReflectionBridge.Vec3d base = node.initialOffsetScale();
                bridge.setPartOffsetScale(node.part(), base.x(), base.y(), base.z());
            }
            if (session.featureTexturesModified) {
                applyFeatureBfsTextures(session, profile, 1.0f, 1.0f, true);
            }
        }
        session.lastBfsTextureKey = Integer.MIN_VALUE;
        session.featureTexturesModified = false;
    }

    private boolean isAlreadyStagedAndHealthy(UUID ownerUuid, AvatarRef avatarRef) {
        if (!(sessions.get(ownerUuid) instanceof AvatarSession session)
                || !(session.stagedHandle instanceof StagedHandle.Loaded(UUID stagedOwner, AvatarRef stagedRef, WeakReference<Object> weak))) {
            return false;
        }
        if (!stagedOwner.equals(ownerUuid)
                || !stagedRef.canonicalKey().equals(avatarRef.canonicalKey())
                || !stagedRef.contentHash().equals(avatarRef.contentHash())) {
            return false;
        }
        return weak.get() instanceof Object tracked
                && bridge.getLoadedAvatar(ownerUuid) instanceof FiguraReflectionBridge.AvatarLookup.Loaded(Object live)
                && live == tracked
                && bridge.isAvatarLoaded(live)
                && !bridge.hasScriptError(live)
                && bridge.hasNbt(live)
                && bridge.getRendererRoot(live) instanceof FiguraReflectionBridge.ObjectLookup.Present;
    }

    private AvatarRigTopology classifyRig(
            Object avatar,
            Object root,
            FiguraRigProfileExtractor.FiguraRigProfile profile,
            AvatarContentHash digest
    ) {
        boolean hasLua = bridge.hasLuaScripts(avatar);
        boolean rootHasLuaCallback = bridge.hasPartRenderCallback(root);

        if (profile.nonStandardRootCount() > 0 || (hasLua && rootHasLuaCallback)) {
            int roots = Math.max(1, profile.nonStandardRootCount());
            return new AvatarRigTopology.CustomLuaRootRig(
                    digest,
                    roots,
                    hasLua,
                    profile.declaresHudOrWorldParts()
            );
        }
        PartRegionMask mapped = profile.mappedCoreRegions();
        if (mapped.isFullCore()) {
            return new AvatarRigTopology.VanillaMimicRig(
                    digest,
                    mapped,
                    profile.extraSpecialPartCount()
            );
        }
        if (!mapped.isEmpty()) {
            PartRegionMask unmappedCore = PartRegionMask.ALL_CORE.subtract(mapped);
            return new AvatarRigTopology.PartialMimicRig(
                    digest,
                    mapped,
                    unmappedCore,
                    hasLua
            );
        }
        if (!profile.nodes().isEmpty()) {
            return new AvatarRigTopology.CustomLuaRootRig(
                    digest,
                    1,
                    hasLua,
                    profile.declaresHudOrWorldParts()
            );
        }
        return new AvatarRigTopology.UnavailableAvatar(
                AvatarRigTopology.AvatarFailureReason.PARSE_ERROR,
                "no-renderable-parts"
        );
    }

    private void hideRootForInitialStaging(AvatarSession session, Object root) {
        captureInitialVisibility(session, root);
        bridge.setPartVisible(root, false);
    }

    private void captureInitialVisibility(AvatarSession session, Object part) {
        session.savedPartVisibility.computeIfAbsent(part, bridge::getPartVisible);
    }

    private void restoreSinglePartVisibility(AvatarSession session, Object part) {
        Boolean saved = session.savedPartVisibility.get(part);
        if (saved instanceof Boolean) {
            bridge.setPartVisible(part, saved);
        }
    }

    private void restoreSavedVisibility(AvatarSession session) {
        for (Map.Entry<Object, Boolean> entry : session.savedPartVisibility.entrySet()) {
            bridge.setPartVisible(entry.getKey(), Boolean.TRUE.equals(entry.getValue()));
        }
        session.savedPartVisibility.clear();
    }

    public void releaseSession(UUID ownerUuid) {
        AvatarSession session = sessions.remove(ownerUuid);
        if (session == null) {
            return;
        }
        restoreSessionState(session);
        session.profile = ProfileLookup.Absent.INSTANCE;
        switch (session.stagedHandle) {
            case StagedHandle.None _ -> {}
            case StagedHandle.Staging(UUID id, _) -> clearBridgeAvatar(id, session.remote);
            case StagedHandle.Loaded(UUID id, _, _) -> clearBridgeAvatar(id, session.remote);
        }
        session.stagedHandle = StagedHandle.None.INSTANCE;
    }

    private void clearBridgeAvatar(UUID ownerUuid, boolean remote) {
        if (remote) {
            bridge.clearPreviewAvatar(ownerUuid);
        } else {
            bridge.clearLocalAvatar(ownerUuid);
        }
    }

    @Override
    public void releaseActiveHandle() {
        for (UUID ownerUuid : new java.util.ArrayList<>(sessions.keySet())) {
            releaseSession(ownerUuid);
        }
    }
}

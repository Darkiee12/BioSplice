package dev.biosplice.client;

import org.jspecify.annotations.Nullable;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.block.CloneVatControllerBlockEntity;
import dev.biosplice.client.compat.figura.ClientPreviewEntityRegistry;
import dev.biosplice.client.compat.figura.FiguraAvatarRuntimePort;
import dev.biosplice.client.compat.figura.FiguraCompatBootstrap;
import dev.biosplice.client.compat.figura.LocalAvatarDiscovery;
import dev.biosplice.client.identity.ClientDisguiseCache;
import dev.biosplice.dna.AvatarTarget;
import dev.biosplice.morph.RestraintRigKinematics;
import dev.biosplice.morph.TargetPaletteExtractor;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.util.BoundedResourceCache;
import dev.biosplice.util.CacheScope;
import dev.biosplice.vat.CloneVatResources;
import dev.biosplice.vat.CloneVatStage;
import dev.biosplice.vat.CloneVatState;
import dev.biosplice.vat.CloneVatTimeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;
import java.util.UUID;

public final class CloneVatControllerRenderer implements BlockEntityRenderer<CloneVatControllerBlockEntity, CloneVatControllerRenderer.VatState> {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");
    private static final Identifier DEFAULT_WIDE_SKIN = Identifier.withDefaultNamespace("textures/entity/player/wide/steve.png");
    private static final Identifier DEFAULT_SLIM_SKIN = Identifier.withDefaultNamespace("textures/entity/player/slim/alex.png");
    private static final int CYLINDER_SEGMENTS = 32;
    private static final float CYLINDER_RADIUS = 2.42f;
    private static final float CYLINDER_HEIGHT = 3.0f;
    private static final int[] BLOOD_PALETTE = new int[]{0xFFEF4444, 0xFFDC2626, 0xFFF87171};
    private static final int[] DNA_PALETTE = new int[]{0xFF22D3EE, 0xFFA855F7, 0xFF38BDF8};

    private record CachedSkinPalette(int[] sourcePixels, int[] palette) {}

    private sealed interface SkinTextureLookup permits SkinTextureLookup.None, SkinTextureLookup.Ready {
        enum None implements SkinTextureLookup { INSTANCE }
        record Ready(Identifier texture) implements SkinTextureLookup {}
    }

    private sealed interface VatAvatarRender permits VatAvatarRender.None, VatAvatarRender.Ready {
        enum None implements VatAvatarRender { INSTANCE }
        record Ready(EntityRenderState renderState, float requestedScale) implements VatAvatarRender {}
    }

    private static final class VatAvatarSession {
        final UUID vatUuid;
        RemotePlayer previewPlayer;
        String loadedAvatarKey;
        int[] extractedPalette;

        VatAvatarSession(UUID vatUuid, RemotePlayer previewPlayer) {
            this.vatUuid = vatUuid;
            this.previewPlayer = previewPlayer;
            this.loadedAvatarKey = "";
            this.extractedPalette = new int[0];
        }
    }

    private static final BoundedResourceCache<String, CachedSkinPalette> SKIN_PALETTE_CACHE =
            new BoundedResourceCache<>(64, CacheScope.CLIENT_SESSION, ignored -> {});

    private static final BoundedResourceCache<UUID, VatAvatarSession> VAT_AVATAR_SESSIONS =
            new BoundedResourceCache<>(32, CacheScope.CLIENT_SESSION, session -> {
                ClientPreviewEntityRegistry.unregister(session.previewPlayer.getId());
                FiguraCompatBootstrap.livePort().ifPresent(port -> port.clearPreviewAvatar(session.vatUuid));
            });

    private static int[] resolveActiveSkinPalette(String skinSource) {
        if (skinSource.isEmpty()) {
            return DNA_PALETTE;
        }
        if (!(ClientDisguiseCache.getSkinPixels(skinSource) instanceof ClientDisguiseCache.SkinPixelsResult.Ready(int[] pixels))
                || pixels.length < 64 * 64) {
            return DNA_PALETTE;
        }
        if (SKIN_PALETTE_CACHE.lookup(skinSource) instanceof BoundedResourceCache.Lookup.Hit<CachedSkinPalette>(CachedSkinPalette cached)
                && cached.sourcePixels() == pixels) {
            return cached.palette();
        }
        int[] extracted = TargetPaletteExtractor.extractPalette(pixels);
        if (extracted.length == 0) {
            return DNA_PALETTE;
        }
        SKIN_PALETTE_CACHE.put(skinSource, new CachedSkinPalette(pixels, extracted));
        return extracted;
    }

    private static int previewEntityIdForVat(UUID vatUuid) {
        return -26000 - Math.floorMod(vatUuid.hashCode(), 3900);
    }

    private static VatAvatarSession ensureVatAvatarSession(UUID vatUuid, ClientLevel level) {
        if (VAT_AVATAR_SESSIONS.lookup(vatUuid) instanceof BoundedResourceCache.Lookup.Hit<VatAvatarSession>(VatAvatarSession existing)) {
            if (existing.previewPlayer.level() != level) {
                ClientPreviewEntityRegistry.unregister(existing.previewPlayer.getId());
                RemotePlayer recreated = new RemotePlayer(level, new GameProfile(vatUuid, "VatSubject"));
                recreated.setId(previewEntityIdForVat(vatUuid));
                existing.previewPlayer = recreated;
                existing.loadedAvatarKey = "";
                existing.extractedPalette = new int[0];
            }
            ClientPreviewEntityRegistry.register(existing.previewPlayer);
            return existing;
        }
        RemotePlayer dummy = new RemotePlayer(level, new GameProfile(vatUuid, "VatSubject"));
        dummy.setId(previewEntityIdForVat(vatUuid));
        VatAvatarSession session = new VatAvatarSession(vatUuid, dummy);
        VAT_AVATAR_SESSIONS.put(vatUuid, session);
        ClientPreviewEntityRegistry.register(dummy);
        return session;
    }

    private static void releaseVatAvatarSession(UUID vatUuid) {
        VAT_AVATAR_SESSIONS.remove(vatUuid);
    }

    public CloneVatControllerRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public VatState createRenderState() {
        return new VatState();
    }

    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    @Override
    public void extractRenderState(
            CloneVatControllerBlockEntity be,
            VatState state,
            float partialTicks,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(be, state, crumblingOverlay);
        state.formed = be.isFormed();
        state.glassTintRgb = be.glassTintRgb();
        state.stage = be.stage();
        state.progressTicks = be.progressTicks();
        state.totalTicks = be.totalTicks();
        state.lysisProgress = be.lysisProgress();
        state.partialTicks = partialTicks;
        state.bones = be.bones();
        state.waterBuckets = be.waterBuckets();
        state.babyMode = be.activeBabyMode();
        state.autoSpin = be.isAutoSpin();
        state.targetYawDegrees = be.targetYawDegrees();
        state.activeSkinSource = be.activeSkinSource();
        state.activeSlim = be.activeSlim();
        state.activeAppearance = be.activeAppearance();
        BlockPos origin = be.getBlockPos();
        BlockPos center = be.centerBasePos();
        state.centerRelX = center.getX() - origin.getX() + 0.5f;
        state.centerRelY = center.getY() - origin.getY() + 1.0f;
        state.centerRelZ = center.getZ() - origin.getZ() + 0.5f;
        state.vatUuid = new UUID(origin.asLong(), 0x42494F53504C4943L);
        state.avatarRender = VatAvatarRender.None.INSTANCE;
        state.activePalette = DNA_PALETTE;

        if (!state.formed || state.stage == CloneVatStage.IDLE) {
            releaseVatAvatarSession(state.vatUuid);
            return;
        }

        switch (state.activeAppearance) {
            case CloneVatState.SubjectAppearance.HumanSkin(String skinSource, _) -> {
                releaseVatAvatarSession(state.vatUuid);
                state.activePalette = resolveActiveSkinPalette(skinSource);
            }
            case CloneVatState.SubjectAppearance.CustomAvatar(AvatarTarget target) -> {
                extractAvatarPreviewState(state, center, target, partialTicks);
            }
        }
    }

    private static void extractAvatarPreviewState(
            VatState state,
            BlockPos center,
            AvatarTarget target,
            float partialTicks
    ) {
        Optional<FiguraAvatarRuntimePort> portOpt = FiguraCompatBootstrap.livePort();
        Minecraft mc = Minecraft.getInstance();
        if (portOpt.isEmpty() || !(mc.level instanceof ClientLevel clientLevel)) {
            return;
        }
        FiguraAvatarRuntimePort port = portOpt.get();
        VatAvatarSession session = ensureVatAvatarSession(state.vatUuid, clientLevel);
        String avatarKey = target.ref().canonicalKey() + ":" + target.ref().contentHash().toHex();
        if (!avatarKey.equals(session.loadedAvatarKey)) {
            session.extractedPalette = new int[0];
            Optional<LocalAvatarDiscovery.DiscoveredAvatar> found =
                    LocalAvatarDiscovery.findByKey(target.ref().canonicalKey(), port.localAvatarDirectory());
            if (found.isPresent() && port.loadPreviewAvatar(state.vatUuid, found.get().sourcePath())) {
                session.loadedAvatarKey = avatarKey;
            }
        }
        if (!(port.previewAvatarStatus(state.vatUuid) instanceof FiguraAvatarRuntimePort.PreviewStatus.Ready)) {
            return;
        }
        if (session.extractedPalette.length == 0) {
            int[] palette = port.extractPreviewPalette(state.vatUuid);
            if (palette.length > 0) {
                session.extractedPalette = palette;
            }
        }
        if (session.extractedPalette.length > 0) {
            state.activePalette = session.extractedPalette;
        }
        RemotePlayer preview = session.previewPlayer;
        port.bindPreviewEntity(preview);
        preview.setPos(center.getX() + 0.5, center.getY() + 1.52, center.getZ() + 0.5);
        preview.setYRot(0.0f);
        preview.yRotO = 0.0f;
        preview.yBodyRot = 0.0f;
        preview.yBodyRotO = 0.0f;
        preview.setYHeadRot(0.0f);
        preview.yHeadRotO = 0.0f;
        preview.setXRot(0.0f);
        preview.xRotO = 0.0f;
        preview.tickCount = (int) (clientLevel.getGameTime() & 0x7FFFFFFFL);
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        EntityRenderState extracted = dispatcher.extractEntity(preview, partialTicks);
        extracted.lightCoords = 0x00F000F0;
        extracted.shadowRadius = 0.0f;
        extracted.nameTag = null;
        state.avatarRender = new VatAvatarRender.Ready(extracted, target.requestedScale().value());
    }

    @Override
    public void submit(VatState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        if (!state.formed) {
            return;
        }
        long now = System.currentTimeMillis();
        float time = (now % 60000L) / 1000.0f;
        boolean hasAnyBones = state.stage.occupiesChamber() || state.bones > 0;
        float boneFraction = state.stage.occupiesChamber()
                ? 1.0f
                : Math.min(1.0f, state.bones / (float) CloneVatResources.REQUIRED_BONES);
        CloneVatTimeline.Frame frame = CloneVatTimeline.evaluate(
                state.progressTicks,
                state.totalTicks,
                hasAnyBones,
                state.stage == CloneVatStage.COMPLETE || state.stage == CloneVatStage.LYSING
        );
        float yawDegrees = state.autoSpin
                ? (state.targetYawDegrees + time * 36.0f) % 360.0f
                : state.targetYawDegrees;
        float clipLocalY = state.stage == CloneVatStage.LYSING
                ? (-0.08f + state.lysisProgress * 2.16f)
                : -10.0f;

        poseStack.pushPose();
        poseStack.translate(state.centerRelX, state.centerRelY, state.centerRelZ);

        collector.order(0).submitCustomGeometry(poseStack, RenderTypes.entityCutout(RIG_TEX), (pose, vc) ->
                renderMetallicCollars(pose, vc, state, frame));

        if (hasAnyBones) {
            poseStack.pushPose();
            poseStack.translate(0.0f, 0.52f, 0.0f);
            ClientRenderMath.rotateYDeg(poseStack, yawDegrees);
            if (state.babyMode) {
                poseStack.scale(0.58f, 0.58f, 0.58f);
            }

            if (state.stage != CloneVatStage.LYSING && frame.fleshWrapProgress() < 0.98f) {
                collector.order(0).submitCustomGeometry(poseStack, RenderTypes.entityCutout(RIG_TEX), (pose, vc) ->
                        renderLegoHumanSkeleton(pose, vc, state.babyMode, boneFraction, time));
            }

            if (state.stage != CloneVatStage.LYSING && frame.fleshWrapProgress() > 0.01f && frame.headSkinProgress() < 0.99f) {
                collector.order(0).submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) ->
                        renderFleshWrap(pose, vc, frame.fleshWrapProgress(), frame.uvFlashIntensity(), state.activeSlim, state.babyMode));
            }

            if (frame.limbsSkinProgress() > 0.01f || state.stage == CloneVatStage.COMPLETE || state.stage == CloneVatStage.LYSING) {
                if (state.avatarRender instanceof VatAvatarRender.Ready(EntityRenderState avatarState, float requestedScale)) {
                    float scaleFactor = state.stage == CloneVatStage.LYSING
                            ? Math.max(0.04f, 1.0f - state.lysisProgress)
                            : (state.stage == CloneVatStage.COMPLETE
                            ? 1.0f
                            : (0.72f + 0.28f * frame.limbsSkinProgress()));
                    float finalScale = Math.max(0.04f, requestedScale * scaleFactor);
                    poseStack.pushPose();
                    poseStack.scale(finalScale, finalScale, finalScale);
                    Minecraft.getInstance().getEntityRenderDispatcher().submit(
                            avatarState,
                            cameraState,
                            0.0,
                            0.0,
                            0.0,
                            poseStack,
                            collector
                    );
                    poseStack.popPose();
                } else if (!(state.activeAppearance instanceof CloneVatState.SubjectAppearance.CustomAvatar)
                        || FiguraCompatBootstrap.livePort().isEmpty()) {
                    if (resolveSkinTexture(state, frame) instanceof SkinTextureLookup.Ready(Identifier skinTex)) {
                        submitTexturedHumanoid(poseStack, collector, skinTex, state.activeSlim, state.babyMode, clipLocalY);
                    }
                }
            }
            poseStack.popPose();
        }

        collector.order(1).submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            renderTransformationRigAndTransmission(pose, vc, state, frame, yawDegrees, time);
            renderBioFluidAndEffects(pose, vc, state, frame, time);
        });

        int glassCol = computeGlassColor(state.glassTintRgb, frame.uvFlashIntensity());
        collector.order(2).submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) ->
                drawCylinderWall(pose, vc, CYLINDER_RADIUS - 0.01f, 0.14f, CYLINDER_HEIGHT - 0.14f, glassCol, true));
        collector.order(3).submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) ->
                drawCylinderWall(pose, vc, CYLINDER_RADIUS, 0.14f, CYLINDER_HEIGHT - 0.14f, glassCol, false));

        poseStack.popPose();
    }

    private static SkinTextureLookup resolveSkinTexture(VatState state, CloneVatTimeline.Frame frame) {
        Identifier fallback = state.activeSlim ? DEFAULT_SLIM_SKIN : DEFAULT_WIDE_SKIN;
        if (state.activeSkinSource.isEmpty()) {
            return (state.stage == CloneVatStage.COMPLETE || state.stage == CloneVatStage.LYSING)
                    ? new SkinTextureLookup.Ready(fallback)
                    : SkinTextureLookup.None.INSTANCE;
        }
        Identifier baseTex = switch (ClientDisguiseCache.getOrDownloadSkinTexture(state.activeSkinSource)) {
            case ClientDisguiseCache.SkinTextureResult.Ready(Identifier tex) -> tex;
            case ClientDisguiseCache.SkinTextureResult.Pending _ -> fallback;
        };
        if (state.stage == CloneVatStage.COMPLETE || state.stage == CloneVatStage.LYSING) {
            return new SkinTextureLookup.Ready(baseTex);
        }
        if (ClientDisguiseCache.getSkinPixels(state.activeSkinSource) instanceof ClientDisguiseCache.SkinPixelsResult.Ready(int[] pixels)
                && pixels.length >= 64 * 64) {
            int[] skinPalette = state.activePalette.length > 0 ? state.activePalette : DNA_PALETTE;
            int frontierColor = skinPalette[0];
            if (DirectionalMorphSkinCache.getOverlayTexture(
                    state.vatUuid,
                    state.activeSkinSource,
                    pixels,
                    frontierColor,
                    frame.limbsSkinProgress(),
                    frame.torsoSkinProgress(),
                    frame.headSkinProgress()
            ) instanceof DirectionalMorphSkinCache.OverlayLookup.Ready(Identifier overlay)) {
                return new SkinTextureLookup.Ready(overlay);
            }
        }
        return new SkinTextureLookup.Ready(baseTex);
    }

    private static void submitTexturedHumanoid(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            Identifier skinTex,
            boolean slim,
            boolean babyMode,
            float clipLocalY
    ) {
        float headScale = babyMode ? 1.25f : 1.0f;
        float hh = 0.258f * headScale;
        float headBottom = 1.44f;
        float headTop = 1.44f + hh * 2.0f;
        collector.order(0).submitCustomGeometry(poseStack, RenderTypes.entityCutout(skinTex), (pose, vc) -> {
            drawClippedUvBox(pose, vc, -hh, headBottom, -hh, hh, headTop, hh, 8, 8, 8, 8, 8, clipLocalY);
            drawClippedUvBox(pose, vc, -0.258f, 0.72f, -0.133f, 0.258f, 1.44f, 0.133f, 20, 20, 8, 12, 4, clipLocalY);
        });

        float armHalfW = slim ? 0.102f : 0.133f;
        int armTexW = slim ? 3 : 4;

        if (clipLocalY < 1.32f + armHalfW) {
            poseStack.pushPose();
            poseStack.translate(-0.25f, 1.32f, 0.0f);
            ClientRenderMath.rotateZDeg(poseStack, -90.0f);
            collector.order(0).submitCustomGeometry(poseStack, RenderTypes.entityCutout(skinTex), (pose, vc) ->
                    drawUvBox(pose, vc, -armHalfW, -0.65f, -0.133f, armHalfW, 0.08f, 0.133f, 44, 20, armTexW, 12, 4));
            poseStack.popPose();

            poseStack.pushPose();
            poseStack.translate(0.25f, 1.32f, 0.0f);
            ClientRenderMath.rotateZDeg(poseStack, 90.0f);
            collector.order(0).submitCustomGeometry(poseStack, RenderTypes.entityCutout(skinTex), (pose, vc) ->
                    drawUvBox(pose, vc, -armHalfW, -0.65f, -0.133f, armHalfW, 0.08f, 0.133f, 36, 52, armTexW, 12, 4));
            poseStack.popPose();
        }

        if (clipLocalY < 0.72f) {
            float legClipLocal = Math.max(-0.72f, clipLocalY - 0.72f);
            poseStack.pushPose();
            poseStack.translate(-0.125f, 0.72f, 0.0f);
            ClientRenderMath.rotateZDeg(poseStack, -10.0f);
            collector.order(0).submitCustomGeometry(poseStack, RenderTypes.entityCutout(skinTex), (pose, vc) ->
                    drawClippedUvBox(pose, vc, -0.133f, -0.72f, -0.133f, 0.133f, 0.0f, 0.133f, 4, 20, 4, 12, 4, legClipLocal));
            poseStack.popPose();

            poseStack.pushPose();
            poseStack.translate(0.125f, 0.72f, 0.0f);
            ClientRenderMath.rotateZDeg(poseStack, 10.0f);
            collector.order(0).submitCustomGeometry(poseStack, RenderTypes.entityCutout(skinTex), (pose, vc) ->
                    drawClippedUvBox(pose, vc, -0.133f, -0.72f, -0.133f, 0.133f, 0.0f, 0.133f, 20, 52, 4, 12, 4, legClipLocal));
            poseStack.popPose();
        }
    }

    private static void renderMetallicCollars(PoseStack.Pose pose, VertexConsumer vc, VatState state, CloneVatTimeline.Frame frame) {
        drawCylinderWall(pose, vc, CYLINDER_RADIUS + 0.02f, 0.0f, 0.16f, 0xFF1E293B, false);
        drawCylinderWall(pose, vc, CYLINDER_RADIUS + 0.02f, CYLINDER_HEIGHT - 0.16f, CYLINDER_HEIGHT, 0xFF1E293B, false);
        int trimCol = state.stage == CloneVatStage.FLESH_GROWTH ? 0xFFEF4444 : 0xFF22D3EE;
        drawCylinderWall(pose, vc, CYLINDER_RADIUS + 0.025f, 0.14f, 0.17f, trimCol, false);
        drawCylinderWall(pose, vc, CYLINDER_RADIUS + 0.025f, CYLINDER_HEIGHT - 0.17f, CYLINDER_HEIGHT - 0.14f, trimCol, false);
        drawBox(pose, vc, -0.65f, 0.0f, -0.65f, 0.65f, 0.12f, 0.65f, 0xFF334155);
        drawBox(pose, vc, -0.56f, 0.12f, -0.56f, 0.56f, 0.15f, 0.56f, trimCol);
    }

    private static void renderTransformationRigAndTransmission(
            PoseStack.Pose pose,
            VertexConsumer vc,
            VatState state,
            CloneVatTimeline.Frame frame,
            float yawDegrees,
            float time
    ) {
        float norm = state.stage == CloneVatStage.COMPLETE
                ? 1.0f
                : (state.stage.isRunning()
                ? Math.max(0.0f, Math.min(1.0f, state.progressTicks / (float) Math.max(1, state.totalTicks)))
                : 0.0f);
        boolean running = state.stage.isRunning();
        boolean retracting = state.stage == CloneVatStage.COMPLETE;

        float extend;
        float latch;
        float tubeSlide;
        float pinDepth;
        float helmetP;
        boolean bloodPulse;
        boolean skinPulse;

        if (!running) {
            extend = 0.22f;
            latch = 0.0f;
            tubeSlide = 0.0f;
            pinDepth = 0.0f;
            helmetP = 0.22f;
            bloodPulse = false;
            skinPulse = false;
        } else if (state.stage == CloneVatStage.SKELETON) {
            float grappleT = smooth01(norm / 0.16f);
            float latchT = smooth01((norm - 0.12f) / 0.09f);
            extend = 0.22f + 0.78f * grappleT;
            latch = latchT;
            tubeSlide = smooth01((norm - 0.19f) / 0.06f) * 0.45f;
            pinDepth = 0.0f;
            helmetP = 0.22f + 0.78f * smooth01(norm / 0.20f);
            bloodPulse = false;
            skinPulse = false;
        } else if (state.stage == CloneVatStage.FLESH_GROWTH) {
            float fleshT = frame.fleshWrapProgress();
            float bloodPrep = smooth01((fleshT - 0.55f) / 0.20f);
            float bloodStrike = smooth01((fleshT - 0.65f) / 0.20f);
            extend = 1.0f;
            latch = 1.0f;
            tubeSlide = 0.45f + 0.55f * bloodPrep;
            pinDepth = 0.88f * bloodStrike;
            helmetP = 1.0f;
            bloodPulse = bloodStrike > 0.25f;
            skinPulse = false;
        } else {
            extend = 1.0f;
            latch = 1.0f;
            tubeSlide = 1.0f;
            pinDepth = 0.88f;
            helmetP = 1.0f;
            bloodPulse = false;
            skinPulse = true;
        }

        boolean injecting = bloodPulse || skinPulse;
        int[] skinPalette = skinPulse && state.activePalette.length > 0 ? state.activePalette : DNA_PALETTE;
        int[] palette = bloodPulse ? BLOOD_PALETTE : skinPalette;
        int skinFluidArgb = 0xEE000000 | (skinPalette[0] & 0x00FFFFFF);
        int fluidArgb = bloodPulse ? 0xEEEF4444 : (skinPulse ? skinFluidArgb : 0xCC38BDF8);
        float pulsePos = (time * 1.15f) % 1.0f;
        int pulseCycle = (int) (time * 1.15f);

        float bodyScale = state.babyMode ? 0.58f : 1.0f;
        float rad = (float) Math.toRadians(yawDegrees);
        float cos = (float) Math.cos(rad);
        float sin = (float) Math.sin(rad);

        float[][] roofMounts = new float[][]{
                {-1.0f, CYLINDER_HEIGHT - 0.04f, -1.0f},
                {1.0f, CYLINDER_HEIGHT - 0.04f, -1.0f},
                {-1.0f, CYLINDER_HEIGHT - 0.04f, 1.0f},
                {1.0f, CYLINDER_HEIGHT - 0.04f, 1.0f}
        };
        float[][] localTargets = new float[][]{
                {-0.8535f, 1.32f, 0.0f},
                {0.8535f, 1.32f, 0.0f},
                {-0.244f, 0.046f, 0.0f},
                {0.244f, 0.046f, 0.0f}
        };

        float clampGrow = state.stage == CloneVatStage.SKELETON ? 0.0f : frame.fleshWrapProgress();
        float armLength = 0.73f * bodyScale;
        float armThickSkel = 0.12f * bodyScale;
        float armThickFull = (state.activeSlim ? 0.204f : 0.266f) * bodyScale;
        float armThickness = armThickSkel + (armThickFull - armThickSkel) * clampGrow;
        float legLength = 0.72f * bodyScale;
        float legThickSkel = 0.12f * bodyScale;
        float legThickFull = 0.266f * bodyScale;
        float legThickness = legThickSkel + (legThickFull - legThickSkel) * clampGrow;
        RestraintRigKinematics.BoxDimensions armDims = RestraintRigKinematics.computeLimbCuffDimensions(armLength, armThickness, true);
        RestraintRigKinematics.BoxDimensions legDims = RestraintRigKinematics.computeLimbCuffDimensions(legLength, legThickness, false);

        for (int i = 0; i < 4; i++) {
            float ax = roofMounts[i][0];
            float ay = roofMounts[i][1];
            float az = roofMounts[i][2];

            float lx = localTargets[i][0] * bodyScale;
            float ly = 0.52f + localTargets[i][1] * bodyScale;
            float lz = localTargets[i][2] * bodyScale;
            float goalX = lx * cos + lz * sin;
            float goalY = ly;
            float goalZ = -lx * sin + lz * cos;

            float stowX = ax * 0.65f;
            float stowY = CYLINDER_HEIGHT - 0.72f;
            float stowZ = az * 0.65f;
            float reach = running ? extend : 0.0f;
            float tx = stowX + (goalX - stowX) * reach;
            float ty = stowY + (goalY - stowY) * reach;
            float tz = stowZ + (goalZ - stowZ) * reach;

            float j1x = ax + (tx - ax) * 0.34f;
            float j1y = ay + (ty - ay) * 0.28f;
            float j1z = az + (tz - az) * 0.34f;
            float j2x = ax + (tx - ax) * 0.68f;
            float j2y = ay + (ty - ay) * 0.64f;
            float j2z = az + (tz - az) * 0.68f;

            RestraintBoxRenderer.renderWallAperture(pose, vc, ax, ay, az, tx, ty, tz, 1.0f, fluidArgb, injecting);
            drawBeam(pose, vc, ax, ay, az, j1x, j1y, j1z, 0.052f, 0xFF334155);
            drawBeam(pose, vc, j1x, j1y, j1z, j2x, j2y, j2z, 0.042f, 0xFF283548);
            drawBeam(pose, vc, j2x, j2y, j2z, tx, ty, tz, 0.034f, 0xFF1E293B);
            drawBox(pose, vc, j1x - 0.068f, j1y - 0.068f, j1z - 0.068f, j1x + 0.068f, j1y + 0.068f, j1z + 0.068f, 0xFF475569);
            drawBox(pose, vc, j2x - 0.058f, j2y - 0.058f, j2z - 0.058f, j2x + 0.058f, j2y + 0.058f, j2z + 0.058f, injecting ? fluidArgb : 0xFF38BDF8);

            boolean isHorizontalLimb = i < 2;
            RestraintRigKinematics.BoxDimensions dims = isHorizontalLimb ? armDims : legDims;
            if (running && extend > 0.25f) {
                RestraintBoxRenderer.renderGrapplingHookAndCuff(
                        pose, vc, ax, ay, az, tx, ty, tz, dims, extend, latch,
                        (1.0f - latch) * 0.85f, 1.0f, fluidArgb, injecting
                );
                if (tubeSlide > 0.01f) {
                    float inwardX = Math.abs(goalX) > 0.01f
                            ? -Math.signum(goalX)
                            : (Math.abs(tx - ax) > 1e-3f ? Math.signum(tx - ax) : 0.0f);
                    RestraintBoxRenderer.renderParallelInjectorTubeAndPin(
                            pose, vc, ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z,
                            tx, ty, tz, tubeSlide, pinDepth,
                            dims.halfX(), dims.halfY(), 1.0f, fluidArgb, injecting,
                            (pulsePos + i * 0.25f) % 1.0f, palette, pulseCycle + i,
                            inwardX, isHorizontalLimb, retracting
                    );
                }
            }
        }

        float headScale = state.babyMode ? 1.25f : 1.0f;
        float headHalf = (0.28f * headScale) * bodyScale;
        float headBotY = 0.52f + 1.44f * bodyScale;
        float headTopY = headBotY + (0.50f * headScale) * bodyScale;
        float stowBotY = CYLINDER_HEIGHT - 0.55f;
        float stowTopY = CYLINDER_HEIGHT - 0.18f;
        float hLerp = running ? smooth01((helmetP - 0.22f) / 0.78f) : 0.0f;
        float curBotY = stowBotY + (headBotY - stowBotY) * hLerp;
        float curTopY = stowTopY + (headTopY - stowTopY) * hLerp;
        RestraintBoxRenderer.renderStasisHelmetAssembly(
                pose, vc,
                CYLINDER_HEIGHT - 0.02f,
                0.0f, curBotY, curTopY, 0.0f,
                headHalf, headHalf,
                helmetP, injecting, injecting,
                pulsePos, palette, pulseCycle,
                pinDepth, retracting
        );
    }

    private static void renderLegoHumanSkeleton(
            PoseStack.Pose pose,
            VertexConsumer vc,
            boolean babyMode,
            float boneFraction,
            float time
    ) {
        int bone = 0xFFE7E2D3;
        int darkBone = 0xFFC8C1AE;
        int socket = 0xFF1E293B;
        float pieces = boneFraction * 20.0f;

        drawLegoBox(pose, vc, -0.31f, 0.0f, -0.07f, -0.19f, 0.07f, 0.12f, darkBone, pieces, 0, time);
        drawLegoBox(pose, vc, 0.19f, 0.0f, -0.07f, 0.31f, 0.07f, 0.12f, darkBone, pieces, 1, time);

        drawLegoBeam(pose, vc, -0.25f, 0.02f, 0.0f, -0.19f, 0.37f, 0.0f, 0.055f, bone, pieces, 2);
        drawLegoBeam(pose, vc, 0.25f, 0.02f, 0.0f, 0.19f, 0.37f, 0.0f, 0.055f, bone, pieces, 3);
        drawLegoBeam(pose, vc, -0.19f, 0.37f, 0.0f, -0.125f, 0.72f, 0.0f, 0.058f, bone, pieces, 4);
        drawLegoBeam(pose, vc, 0.19f, 0.37f, 0.0f, 0.125f, 0.72f, 0.0f, 0.058f, bone, pieces, 5);

        drawLegoBox(pose, vc, -0.20f, 0.72f, -0.09f, 0.20f, 0.83f, 0.09f, darkBone, pieces, 6, time);
        drawLegoBox(pose, vc, -0.055f, 0.74f, -0.06f, 0.055f, 0.96f, 0.06f, darkBone, pieces, 7, time);
        drawLegoBox(pose, vc, -0.055f, 0.96f, -0.06f, 0.055f, 1.17f, 0.06f, darkBone, pieces, 8, time);
        drawLegoBox(pose, vc, -0.055f, 1.17f, -0.06f, 0.055f, 1.38f, 0.06f, darkBone, pieces, 9, time);

        for (int rib = 0; rib < 4; rib++) {
            float ry = 0.96f + rib * 0.105f;
            drawLegoBox(pose, vc, -0.22f, ry, -0.10f, 0.22f, ry + 0.042f, 0.10f, bone, pieces, 10 + rib, time);
        }

        drawLegoBox(pose, vc, -0.52f, 1.27f, -0.05f, -0.22f, 1.37f, 0.05f, bone, pieces, 14, time);
        drawLegoBox(pose, vc, 0.22f, 1.27f, -0.05f, 0.52f, 1.37f, 0.05f, bone, pieces, 15, time);
        drawLegoBox(pose, vc, -0.88f, 1.25f, -0.06f, -0.52f, 1.38f, 0.06f, darkBone, pieces, 16, time);
        drawLegoBox(pose, vc, 0.52f, 1.25f, -0.06f, 0.88f, 1.38f, 0.06f, darkBone, pieces, 17, time);

        drawLegoBox(pose, vc, -0.05f, 1.38f, -0.05f, 0.05f, 1.46f, 0.05f, darkBone, pieces, 18, time);

        if (pieces > 19.0f) {
            float t = smooth01(pieces - 19.0f);
            float drop = (1.0f - t) * 0.28f;
            int skullCol = t < 0.95f ? 0xFFA5F3FC : bone;
            float headScale = babyMode ? 1.25f : 1.0f;
            float hHalf = 0.21f * headScale;
            float hTop = 1.44f + 0.42f * headScale;
            drawBox(pose, vc, -hHalf, 1.44f + drop, -hHalf, hHalf, hTop + drop, hHalf, skullCol);
            drawBox(pose, vc, -0.12f * headScale, 1.59f + drop, hHalf - 0.01f, -0.04f * headScale, 1.67f + drop, hHalf + 0.015f, socket);
            drawBox(pose, vc, 0.04f * headScale, 1.59f + drop, hHalf - 0.01f, 0.12f * headScale, 1.67f + drop, hHalf + 0.015f, socket);
        }
    }

    private static void drawLegoBox(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float x0,
            float y0,
            float z0,
            float x1,
            float y1,
            float z1,
            int argb,
            float pieces,
            int idx,
            float time
    ) {
        if (pieces <= idx) {
            return;
        }
        float t = smooth01(pieces - idx);
        float drop = (1.0f - t) * 0.24f;
        int col = t < 0.92f ? 0xFFA5F3FC : argb;
        drawBox(pose, vc, x0, y0 + drop, z0, x1, y1 + drop, z1, col);
    }

    private static void drawLegoBeam(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float x0,
            float y0,
            float z0,
            float x1,
            float y1,
            float z1,
            float radius,
            int argb,
            float pieces,
            int idx
    ) {
        if (pieces <= idx) {
            return;
        }
        float t = smooth01(pieces - idx);
        float drop = (1.0f - t) * 0.24f;
        int col = t < 0.92f ? 0xFFA5F3FC : argb;
        drawBeam(pose, vc, x0, y0 + drop, z0, x1, y1 + drop, z1, radius, col);
    }

    private static float smooth01(float v) {
        float c = Math.max(0.0f, Math.min(1.0f, v));
        return c * c * (3.0f - 2.0f * c);
    }

    private static void renderFleshWrap(PoseStack.Pose pose, VertexConsumer vc, float wrap, float uvFlash, boolean slim, boolean babyMode) {
        int alpha = Math.min(248, (int) (90 + 158 * wrap));
        int r = Math.min(255, (int) (178 + uvFlash * 77));
        int g = Math.min(255, (int) (34 + uvFlash * 190));
        int b = Math.min(255, (int) (38 + uvFlash * 210));
        int fleshCol = (alpha << 24) | (r << 16) | (g << 8) | b;

        float expand = 0.55f + 0.45f * wrap;
        float armThick = (slim ? 0.095f : 0.12f) * expand;
        float headScale = babyMode ? 1.25f : 1.0f;
        float hHalf = 0.245f * expand * headScale;

        drawBox(pose, vc, -0.245f * expand, 0.72f, -0.125f * expand, 0.245f * expand, 1.44f, 0.125f * expand, fleshCol);
        drawBox(pose, vc, -0.89f, 1.32f - armThick, -armThick, -0.24f, 1.32f + armThick, armThick, fleshCol);
        drawBox(pose, vc, 0.24f, 1.32f - armThick, -armThick, 0.89f, 1.32f + armThick, armThick, fleshCol);
        drawBeam(pose, vc, -0.125f, 0.72f, 0.0f, -0.25f, 0.01f, 0.0f, 0.115f * expand, fleshCol);
        drawBeam(pose, vc, 0.125f, 0.72f, 0.0f, 0.25f, 0.01f, 0.0f, 0.115f * expand, fleshCol);
        if (wrap > 0.35f) {
            float headGrow = Math.min(1.0f, (wrap - 0.35f) / 0.65f);
            float hh = hHalf * (0.85f + 0.15f * headGrow);
            drawBox(pose, vc, -hh, 1.44f, -hh, hh, 1.44f + hh * 2.0f, hh, fleshCol);
        }
    }

    private static void renderBioFluidAndEffects(PoseStack.Pose pose, VertexConsumer vc, VatState state, CloneVatTimeline.Frame frame, float time) {
        float fillFrac = state.stage.isBusy() || state.stage == CloneVatStage.COMPLETE
                ? (state.stage == CloneVatStage.LYSING ? Math.max(0.08f, 0.92f * (1.0f - state.lysisProgress * 0.75f)) : 0.92f)
                : Math.min(0.85f, (state.waterBuckets / (float) CloneVatResources.REQUIRED_WATER_BUCKETS) * 0.85f);
        if (fillFrac > 0.02f) {
            int fluidRgb = state.stage == CloneVatStage.FLESH_GROWTH ? 0x991B1B : 0x0EA5E9;
            int fluidCol = (0x34 << 24) | fluidRgb;
            drawCylinderWall(pose, vc, CYLINDER_RADIUS - 0.12f, 0.12f, 0.12f + (CYLINDER_HEIGHT - 0.24f) * fillFrac, fluidCol, false);
            for (int b = 0; b < 8; b++) {
                float angle = (float) (b * (Math.PI * 2.0 / 8.0) + time * 0.6f);
                float by = 0.2f + ((time * 0.55f + b * 0.37f) % (CYLINDER_HEIGHT * fillFrac - 0.3f));
                float br = 0.55f + 0.35f * (float) Math.sin(b * 2.1f);
                float bx = (float) Math.cos(angle) * br;
                float bz = (float) Math.sin(angle) * br;
                drawBox(pose, vc, bx - 0.03f, by - 0.03f, bz - 0.03f, bx + 0.03f, by + 0.03f, bz + 0.03f, 0x88E0F2FE);
            }
        }
        if (state.stage.isRunning()) {
            float ringY = 0.2f + frame.printerRingHeight() * (CYLINDER_HEIGHT - 0.4f);
            int ringCol = state.stage == CloneVatStage.FLESH_GROWTH ? 0xAAEF4444 : 0xAA38BDF8;
            drawCylinderWall(pose, vc, CYLINDER_RADIUS - 0.07f, ringY - 0.04f, ringY + 0.04f, ringCol, false);
        } else if (state.stage == CloneVatStage.LYSING) {
            float bodyScale = state.babyMode ? 0.58f : 1.0f;
            float clipLocalY = -0.08f + state.lysisProgress * 2.16f;
            float ringY = Math.max(0.18f, Math.min(CYLINDER_HEIGHT - 0.18f, 0.52f + clipLocalY * bodyScale));
            drawCylinderWall(pose, vc, CYLINDER_RADIUS - 0.08f, ringY - 0.055f, ringY + 0.055f, 0xCC06B6D4, false);
            drawCylinderWall(pose, vc, CYLINDER_RADIUS - 0.16f, ringY - 0.028f, ringY + 0.028f, 0xFF67E8F9, false);
            drawCylinderWall(pose, vc, CYLINDER_RADIUS - 0.16f, ringY - 0.028f, ringY + 0.028f, 0xFF67E8F9, true);
            for (int k = 0; k < 12; k++) {
                float a = (float) (k * (Math.PI * 2.0 / 12.0) + time * 3.5f);
                float r = 0.32f + 0.48f * (float) Math.abs(Math.sin(k * 1.7f + time * 2.0f));
                float px = (float) Math.cos(a) * r;
                float pz = (float) Math.sin(a) * r;
                float py = Math.max(0.18f, ringY - 0.06f - ((time * 1.8f + k * 0.19f) % 0.42f));
                drawBox(pose, vc, px - 0.026f, py - 0.026f, pz - 0.026f, px + 0.026f, py + 0.026f, pz + 0.026f, 0xDD67E8F9);
            }
        }
    }

    private static int computeGlassColor(int tintRgb, float uvFlash) {
        int baseR = (tintRgb >>> 16) & 0xFF;
        int baseG = (tintRgb >>> 8) & 0xFF;
        int baseB = tintRgb & 0xFF;
        int r = Math.min(255, (int) (baseR + (255 - baseR) * uvFlash * 0.7f));
        int g = Math.min(255, (int) (baseG + (255 - baseG) * uvFlash * 0.7f));
        int b = Math.min(255, (int) (baseB + (255 - baseB) * uvFlash * 0.7f));
        int alpha = Math.min(170, (int) (72 + uvFlash * 68));
        return (alpha << 24) | (r << 16) | (g << 8) | b;
    }

    private static void drawCylinderWall(PoseStack.Pose pose, VertexConsumer vc, float radius, float y0, float y1, int argb, boolean inward) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int light = 0x00F000F0;
        for (int i = 0; i < CYLINDER_SEGMENTS; i++) {
            double a0 = (i * Math.PI * 2.0) / CYLINDER_SEGMENTS;
            double a1 = ((i + 1) * Math.PI * 2.0) / CYLINDER_SEGMENTS;
            float c0 = (float) Math.cos(a0);
            float s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1);
            float s1 = (float) Math.sin(a1);
            float x0 = c0 * radius;
            float z0 = s0 * radius;
            float x1 = c1 * radius;
            float z1 = s1 * radius;
            float nx = (c0 + c1) * 0.5f;
            float nz = (s0 + s1) * 0.5f;
            if (inward) {
                quad(pose, vc, x0, y0, z0, x1, y0, z1, x1, y1, z1, x0, y1, z0, r, g, b, a, light, -nx, 0.0f, -nz);
            } else {
                quad(pose, vc, x1, y0, z1, x0, y0, z0, x0, y1, z0, x1, y1, z1, r, g, b, a, light, nx, 0.0f, nz);
            }
        }
    }

    private static void drawBeam(PoseStack.Pose pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, float half, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int light = 0x00F000F0;
        quad(pose, vc, x0 - half, y0, z0 + half, x0 + half, y0, z0 + half, x1 + half, y1, z1 + half, x1 - half, y1, z1 + half, r, g, b, a, light, 0, 0, 1);
        quad(pose, vc, x0 + half, y0, z0 - half, x0 - half, y0, z0 - half, x1 - half, y1, z1 - half, x1 + half, y1, z1 - half, r, g, b, a, light, 0, 0, -1);
        quad(pose, vc, x0 - half, y0, z0 - half, x0 - half, y0, z0 + half, x1 - half, y1, z1 + half, x1 - half, y1, z1 - half, r, g, b, a, light, -1, 0, 0);
        quad(pose, vc, x0 + half, y0, z0 + half, x0 + half, y0, z0 - half, x1 + half, y1, z1 - half, x1 + half, y1, z1 + half, r, g, b, a, light, 1, 0, 0);
    }

    private static void drawClippedUvBox(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            int u, int v, int w, int h, int d,
            float clipMinY
    ) {
        if (y1 <= clipMinY + 0.002f) {
            return;
        }
        float clampedY0 = Math.max(y0, clipMinY);
        float fullH = Math.max(0.001f, y1 - y0);
        float keptFrac = Math.max(0.0f, Math.min(1.0f, (y1 - clampedY0) / fullH));
        drawUvBoxSlice(pose, vc, x0, clampedY0, z0, x1, y1, z1, u, v, w, h, d, keptFrac);
    }

    private static void drawUvBox(PoseStack.Pose pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int u, int v, int w, int h, int d) {
        drawUvBoxSlice(pose, vc, x0, y0, z0, x1, y1, z1, u, v, w, h, d, 1.0f);
    }

    private static void drawUvBoxSlice(PoseStack.Pose pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int u, int v, int w, int h, int d, float heightFrac) {
        int light = 0x00F000F0;
        float fu0 = u / 64.0f;
        float fv0 = v / 64.0f;
        float fu1 = (u + w) / 64.0f;
        float fv1 = (v + h * heightFrac) / 64.0f;
        float bu0 = (u + w + d) / 64.0f;
        float bu1 = (u + w + d + w) / 64.0f;
        float su0 = (u - d) / 64.0f;
        float su1 = u / 64.0f;
        float tu0 = u / 64.0f;
        float tv0 = (v - d) / 64.0f;
        float tu1 = (u + w) / 64.0f;
        float tv1 = v / 64.0f;

        uvQuad(pose, vc, x0, y0, z1, fu0, fv1, x1, y0, z1, fu1, fv1, x1, y1, z1, fu1, fv0, x0, y1, z1, fu0, fv0, light, 0, 0, 1);
        uvQuad(pose, vc, x1, y0, z0, bu0, fv1, x0, y0, z0, bu1, fv1, x0, y1, z0, bu1, fv0, x1, y1, z0, bu0, fv0, light, 0, 0, -1);
        uvQuad(pose, vc, x0, y0, z0, su0, fv1, x0, y0, z1, su1, fv1, x0, y1, z1, su1, fv0, x0, y1, z0, su0, fv0, light, -1, 0, 0);
        uvQuad(pose, vc, x1, y0, z1, fu1, fv1, x1, y0, z0, bu0, fv1, x1, y1, z0, bu0, fv0, x1, y1, z1, fu1, fv0, light, 1, 0, 0);
        uvQuad(pose, vc, x0, y1, z0, tu0, tv0, x0, y1, z1, tu0, tv1, x1, y1, z1, tu1, tv1, x1, y1, z0, tu1, tv0, light, 0, 1, 0);
        uvQuad(pose, vc, x0, y0, z0, tu0, tv0, x1, y0, z0, tu1, tv0, x1, y0, z1, tu1, tv1, x0, y0, z1, tu0, tv1, light, 0, -1, 0);
    }

    private static void uvQuad(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float x0, float y0, float z0, float u0, float v0,
            float x1, float y1, float z1, float u1, float v1,
            float x2, float y2, float z2, float u2, float v2,
            float x3, float y3, float z3, float u3, float v3,
            int light,
            float nx, float ny, float nz
    ) {
        vc.addVertex(pose, x0, y0, z0).setColor(255, 255, 255, 255).setUv(u0, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x1, y1, z1).setColor(255, 255, 255, 255).setUv(u1, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x2, y2, z2).setColor(255, 255, 255, 255).setUv(u2, v2).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x3, y3, z3).setColor(255, 255, 255, 255).setUv(u3, v3).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }

    private static void drawBox(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            int argb
    ) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int light = 0x00F000F0;

        quad(pose, vc, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, r, g, b, a, light, 0, 1, 0);
        quad(pose, vc, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r, g, b, a, light, 0, -1, 0);
        quad(pose, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b, a, light, 0, 0, 1);
        quad(pose, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b, a, light, 0, 0, -1);
        quad(pose, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, b, a, light, -1, 0, 0);
        quad(pose, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r, g, b, a, light, 1, 0, 0);
    }

    private static void quad(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            int r, int g, int b, int a,
            int light,
            float nx, float ny, float nz
    ) {
        vc.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setUv(0f, 0f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setUv(1f, 0f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x2, y2, z2).setColor(r, g, b, a).setUv(1f, 1f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x3, y3, z3).setColor(r, g, b, a).setUv(0f, 1f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }

    public static final class VatState extends BlockEntityRenderState {
        public boolean formed;
        public int glassTintRgb = 0x38BDF8;
        public CloneVatStage stage = CloneVatStage.IDLE;
        public int progressTicks;
        public int totalTicks = CloneVatResources.DEFAULT_DURATION_TICKS;
        public float lysisProgress;
        public float partialTicks;
        public int bones;
        public int waterBuckets;
        public boolean babyMode;
        public boolean autoSpin;
        public int targetYawDegrees;
        public String activeSkinSource = "";
        public boolean activeSlim;
        public CloneVatState.SubjectAppearance activeAppearance = CloneVatState.SubjectAppearance.EMPTY;
        public VatAvatarRender avatarRender = VatAvatarRender.None.INSTANCE;
        public int[] activePalette = DNA_PALETTE;
        public float centerRelX;
        public float centerRelY;
        public float centerRelZ;
        public UUID vatUuid = new UUID(0L, 0L);
    }
}

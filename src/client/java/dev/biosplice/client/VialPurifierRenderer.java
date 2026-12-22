package dev.biosplice.client;

import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.block.VialPurifierAnimation;
import dev.biosplice.block.VialPurifierBlockEntity;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public final class VialPurifierRenderer implements BlockEntityRenderer<VialPurifierBlockEntity, VialPurifierRenderer.PurifierState> {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");

    public VialPurifierRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public PurifierState createRenderState() {
        return new PurifierState();
    }

    @Override
    public void extractRenderState(
            VialPurifierBlockEntity be,
            PurifierState state,
            float partialTicks,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(be, state, crumblingOverlay);
        state.purifying = be.isPurifying();
        state.progress01 = be.visualProgress(partialTicks);
        state.hasDirty = be.getDirtyCount() > 0 || VialPurifierBlockEntity.isPurifiableVial(be.getItem(0));
        state.hasClean = be.getCleanCount() > 0 || be.getItem(2).is(BioSpliceRegistries.EMPTY_VIAL);
        state.waterLevel = be.getWaterLevel();
        state.dirtyRgb = be.getInputLiquidColor();
    }

    @Override
    public void submit(PurifierState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        if (!state.purifying && !state.hasDirty && !state.hasClean && state.waterLevel <= 0) {
            return;
        }
        float timeSeconds = (System.currentTimeMillis() % 60000L) / 1000.0f;
        VialPurifierAnimation.Frame frame = VialPurifierAnimation.evaluate(
                state.purifying,
                state.progress01,
                state.hasDirty,
                state.hasClean,
                state.waterLevel,
                state.dirtyRgb,
                timeSeconds
        );

        poseStack.pushPose();
        poseStack.translate(0.5, 0.0, 0.5);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            drawBasinWater(pose, vc, frame, timeSeconds);
            drawNozzleAndJet(pose, vc, frame, timeSeconds);
            if (frame.hasVial()) {
                drawScanAndPolish(pose, vc, frame);
            }
        });

        if (frame.hasVial()) {
            poseStack.pushPose();
            poseStack.translate(0.0, 0.385, 0.0);
            if (Math.abs(frame.wobbleAngleDeg()) > 0.01f) {
                ClientRenderMath.rotateZDeg(poseStack, frame.wobbleAngleDeg());
            }
            poseStack.translate(0.0, -0.385, 0.0);
            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) ->
                    drawChamberVial(pose, vc, frame, timeSeconds));
            poseStack.popPose();
        }
        poseStack.popPose();
    }

    private static void drawBasinWater(PoseStack.Pose pose, VertexConsumer vc, VialPurifierAnimation.Frame frame, float timeSeconds) {
        if (frame.waterFill() <= 0.01f) {
            return;
        }
        float waterH = 0.014f + frame.waterFill() * 0.044f;
        float ripple = frame.waterJetAlpha() > 0.05f ? (float) Math.sin(timeSeconds * 16.0) * 0.004f : 0.0f;
        drawBox(pose, vc, -0.285f, 0.376f, -0.285f, 0.285f, 0.376f + waterH + ripple, 0.285f, 0x6E38BDF8);
        drawBox(pose, vc, -0.280f, 0.372f + waterH + ripple, -0.280f, 0.280f, 0.380f + waterH + ripple, 0.280f, 0x99A5F3FC);
    }

    private static void drawNozzleAndJet(PoseStack.Pose pose, VertexConsumer vc, VialPurifierAnimation.Frame frame, float timeSeconds) {
        drawBox(pose, vc, -0.055f, 0.855f, -0.055f, 0.055f, 0.875f, 0.055f, 0xFF475569);
        drawBox(pose, vc, -0.026f, 0.832f, -0.026f, 0.026f, 0.855f, 0.026f, 0xFF94A3B8);
        if (frame.waterJetAlpha() <= 0.01f) {
            return;
        }
        int jetAlpha = Math.max(16, Math.min(220, Math.round(frame.waterJetAlpha() * 205.0f)));
        int jetArgb = (jetAlpha << 24) | 0x38BDF8;
        int coreArgb = (Math.min(240, jetAlpha + 30) << 24) | 0xE0F2FE;
        float pulse = 0.003f * (float) Math.sin(timeSeconds * 28.0);
        drawBox(pose, vc, -0.019f - pulse, 0.44f, -0.019f - pulse, 0.019f + pulse, 0.832f, 0.019f + pulse, jetArgb);
        drawBox(pose, vc, -0.009f, 0.44f, -0.009f, 0.009f, 0.832f, 0.009f, coreArgb);

        int bubbleAlpha = Math.max(20, Math.min(210, Math.round(frame.waterJetAlpha() * 190.0f)));
        int bubbleArgb = (bubbleAlpha << 24) | 0xBAE6FD;
        for (int i = 0; i < 3; i++) {
            float phase = (timeSeconds * 1.45f + i * 0.333f) % 1.0f;
            float angle = timeSeconds * 3.8f + i * 2.094f;
            float rad = 0.075f + (i % 2) * 0.045f;
            float bx = (float) Math.cos(angle) * rad;
            float bz = (float) Math.sin(angle) * rad;
            float by = 0.42f + phase * 0.34f;
            float r = 0.014f * (1.0f - phase * 0.35f);
            drawBox(pose, vc, bx - r, by - r, bz - r, bx + r, by + r, bz + r, bubbleArgb);
        }
    }

    private static void drawChamberVial(PoseStack.Pose pose, VertexConsumer vc, VialPurifierAnimation.Frame frame, float timeSeconds) {
        drawBox(pose, vc, -0.115f, 0.378f, -0.115f, 0.115f, 0.408f, 0.115f, 0xFF1E293B);
        drawBox(pose, vc, -0.105f, 0.408f, -0.105f, 0.105f, 0.418f, 0.105f, 0xFF334155);

        float vialBottom = 0.418f;
        float vialBodyTop = 0.728f;
        if (frame.liquidFill() > 0.01f) {
            float liquidTop = vialBottom + frame.liquidFill() * (vialBodyTop - vialBottom - 0.012f);
            float ripple = frame.waterJetAlpha() > 0.05f ? (float) Math.sin(timeSeconds * 22.0) * 0.005f : 0.0f;
            drawBox(pose, vc, -0.078f, vialBottom + 0.004f, -0.078f, 0.078f, liquidTop + ripple, 0.078f, frame.liquidArgb());
            int topArgb = brightenRgb(frame.liquidArgb() & 0x00FFFFFF) | 0xF0000000;
            drawBox(pose, vc, -0.076f, Math.max(vialBottom + 0.004f, liquidTop - 0.010f), -0.076f,
                    0.076f, liquidTop + 0.006f + ripple, 0.076f, topArgb);
        }

        drawBox(pose, vc, -0.095f, vialBottom, -0.095f, 0.095f, vialBodyTop, 0.095f, frame.glassArgb());
        drawBox(pose, vc, -0.054f, vialBodyTop, -0.054f, 0.054f, 0.772f, 0.054f, frame.glassArgb());

        float capBase = 0.768f + frame.capLift();
        drawBox(pose, vc, -0.068f, capBase, -0.068f, 0.068f, capBase + 0.036f, 0.068f, 0xFF94A3B8);
    }

    private static void drawScanAndPolish(PoseStack.Pose pose, VertexConsumer vc, VialPurifierAnimation.Frame frame) {
        if (frame.scanRingAlpha() > 0.01f) {
            int ringAlpha = Math.max(24, Math.min(235, Math.round(frame.scanRingAlpha() * 215.0f)));
            int beamAlpha = Math.max(12, Math.min(110, Math.round(frame.scanRingAlpha() * 88.0f)));
            int ringArgb = (ringAlpha << 24) | 0x22D3EE;
            int beamArgb = (beamAlpha << 24) | 0x38BDF8;
            float y = frame.scanRingY();
            drawBox(pose, vc, -0.175f, y - 0.012f, -0.175f, 0.175f, y + 0.012f, 0.175f, ringArgb);
            drawBox(pose, vc, -0.145f, y + 0.012f, -0.145f, 0.145f, 0.855f, 0.145f, beamArgb);
        }
        if (frame.polishGleamAlpha() > 0.01f) {
            int gleamAlpha = Math.max(18, Math.min(220, Math.round(frame.polishGleamAlpha() * 185.0f)));
            int gleamArgb = (gleamAlpha << 24) | 0xE0F2FE;
            float expand = 0.115f + (1.0f - frame.polishGleamAlpha()) * 0.055f;
            drawBox(pose, vc, -expand, 0.56f, -expand, expand, 0.59f, expand, gleamArgb);
        }
    }

    private static int brightenRgb(int rgb) {
        int r = Math.min(255, ((rgb >> 16) & 0xFF) + 55);
        int g = Math.min(255, ((rgb >> 8) & 0xFF) + 55);
        int b = Math.min(255, (rgb & 0xFF) + 55);
        return (r << 16) | (g << 8) | b;
    }

    private static void drawBox(PoseStack.Pose pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int argb) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        quad(pose, vc, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b, a, 0, 0, 1);
        quad(pose, vc, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b, a, 0, 0, -1);
        quad(pose, vc, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, b, a, -1, 0, 0);
        quad(pose, vc, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r, g, b, a, 1, 0, 0);
        quad(pose, vc, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, r, g, b, a, 0, 1, 0);
        quad(pose, vc, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r, g, b, a, 0, -1, 0);
    }

    private static void quad(
            PoseStack.Pose pose, VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            int r, int g, int b, int a,
            float nx, float ny, float nz
    ) {
        int light = 0xF000F0;
        vc.addVertex(pose, x0, y0, z0).setColor(r, g, b, a).setUv(0, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setUv(1, 0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x2, y2, z2).setColor(r, g, b, a).setUv(1, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
        vc.addVertex(pose, x3, y3, z3).setColor(r, g, b, a).setUv(0, 1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, nx, ny, nz);
    }

    public static final class PurifierState extends BlockEntityRenderState {
        boolean purifying;
        float progress01;
        boolean hasDirty;
        boolean hasClean;
        int waterLevel;
        int dirtyRgb = VialPurifierAnimation.DIRTY_RESIDUE_RGB;
    }
}

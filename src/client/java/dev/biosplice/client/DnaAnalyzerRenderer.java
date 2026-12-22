package dev.biosplice.client;

import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.block.DnaAnalyzerBlockEntity;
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

public final class DnaAnalyzerRenderer implements BlockEntityRenderer<DnaAnalyzerBlockEntity, DnaAnalyzerRenderer.AnalyzerState> {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");

    public DnaAnalyzerRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public AnalyzerState createRenderState() {
        return new AnalyzerState();
    }

    @Override
    public void extractRenderState(
            DnaAnalyzerBlockEntity be,
            AnalyzerState state,
            float partialTicks,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(be, state, crumblingOverlay);
        state.hasVial = be.hasVial();
        state.purity = be.currentPurity();
        state.fillRatio = be.visualFillRatio();
        state.liquidColor = be.liquidColor();
        state.processing = be.isProcessing();
        state.hasOverheadPipe = be.hasOverheadPipe();
    }

    @Override
    public void submit(AnalyzerState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        if (!state.hasVial && !state.hasOverheadPipe) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(0.5, 1.0, 0.5);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            int rgb = state.liquidColor & 0x00FFFFFF;
            int liquidArgb = rgb | 0xF2000000;
            int brightTopArgb = brighten(rgb) | 0xFA000000;

            if (state.hasOverheadPipe) {
                drawBox(pose, vc, -0.11f, 0.94f, -0.11f, 0.11f, 1.02f, 0.11f, 0xFF1E293B);
                int buretteLiquid = state.processing ? liquidArgb : 0xCC38BDF8;
                drawBox(pose, vc, -0.036f, 0.83f, -0.036f, 0.036f, 0.94f, 0.036f, buretteLiquid);
                drawBox(pose, vc, -0.068f, 0.80f, -0.068f, 0.068f, 0.83f, 0.068f, 0xFF475569);
                drawBox(pose, vc, -0.025f, 0.74f, -0.025f, 0.025f, 0.80f, 0.025f, 0xFF94A3B8);
                drawBox(pose, vc, -0.055f, 0.82f, -0.055f, 0.055f, 0.94f, 0.055f, 0x44A5F3FC);
            }

            if (!state.hasVial) {
                return;
            }
            drawBox(pose, vc, -0.14f, 0.01f, -0.14f, 0.14f, 0.05f, 0.14f, 0xFF1E293B);

            float fill = state.fillRatio;
            if (fill <= 0.0f && state.purity > 0) {
                fill = Math.max(0.08f, Math.min(1.0f, state.purity / 100.0f));
            } else if (fill <= 0.0f && state.processing) {
                fill = 0.08f;
            }
            float liquidTop = 0.06f + fill * 0.41f;
            long now = System.currentTimeMillis();
            if (fill > 0.005f) {
                drawBox(pose, vc, -0.092f, 0.058f, -0.092f, 0.092f, liquidTop, 0.092f, liquidArgb);
                float ripple = state.processing ? (float) Math.sin(now * 0.018) * 0.006f : 0.0f;
                drawBox(pose, vc, -0.090f, Math.max(0.06f, liquidTop - 0.016f), -0.090f,
                        0.090f, liquidTop + 0.006f + ripple, 0.090f, brightTopArgb);
            }

            if (state.processing && state.hasOverheadPipe) {
                float fallSpan = Math.max(0.16f, 0.74f - liquidTop);
                for (int i = 0; i < 2; i++) {
                    float phase = ((now + i * 260L) % 520L) / 520.0f;
                    float ease = phase * phase;
                    float dropY = 0.74f - ease * fallSpan;
                    float dropR = 0.022f + (1.0f - phase) * 0.008f;
                    float dropH = 0.028f + phase * 0.022f;
                    drawBox(pose, vc, -dropR, dropY - dropH, -dropR, dropR, dropY + dropH * 0.5f, dropR, liquidArgb);
                }
                float meniscusPulse = (float) Math.sin(now * 0.02) * 0.014f;
                drawBox(pose, vc, -0.055f - meniscusPulse, liquidTop - 0.004f, -0.055f - meniscusPulse,
                        0.055f + meniscusPulse, liquidTop + 0.014f, 0.055f + meniscusPulse, brightTopArgb);
            }

            drawBox(pose, vc, -0.115f, 0.05f, -0.115f, 0.115f, 0.49f, 0.115f, 0x44A5F3FC);
            drawBox(pose, vc, -0.065f, 0.49f, -0.065f, 0.065f, 0.56f, 0.065f, 0x66CBD5E1);
            if (!state.hasOverheadPipe) {
                drawBox(pose, vc, -0.085f, 0.56f, -0.085f, 0.085f, 0.61f, 0.085f, 0xFF94A3B8);
            } else {
                drawBox(pose, vc, -0.08f, 0.55f, -0.08f, 0.08f, 0.575f, 0.08f, 0xFF64748B);
            }
        });
        poseStack.popPose();
    }

    private static int brighten(int rgb) {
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

    public static final class AnalyzerState extends BlockEntityRenderState {
        boolean hasVial;
        int purity;
        float fillRatio;
        int liquidColor = 0xFF22D3EE;
        boolean processing;
        boolean hasOverheadPipe;
    }
}

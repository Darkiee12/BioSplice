package dev.biosplice.client;

import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.block.DnaSplicerBlockEntity;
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

public final class DnaSplicerRenderer implements BlockEntityRenderer<DnaSplicerBlockEntity, DnaSplicerRenderer.SplicerState> {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");

    public DnaSplicerRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public SplicerState createRenderState() {
        return new SplicerState();
    }

    @Override
    public void extractRenderState(
            DnaSplicerBlockEntity be,
            SplicerState state,
            float partialTicks,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(be, state, crumblingOverlay);
        state.hasSource = be.clientHasSource();
        state.hasTarget = be.clientHasTarget();
        state.hasOutput = be.clientHasOutput();
        state.sourceColor = be.clientSourceColor();
        state.targetColor = be.clientTargetColor();
        state.splicing = be.isSplicing();
    }

    @Override
    public void submit(SplicerState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        long now = System.currentTimeMillis();
        poseStack.pushPose();
        poseStack.translate(0.5, 0.44, 0.5);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            drawBox(pose, vc, -0.05f, 0.0f, -0.05f, 0.05f, 0.42f, 0.05f, 0xFF1E293B);

            float speed = state.splicing ? 0.012f : 0.0018f;
            double angle = now * speed;
            float orbitR = state.splicing ? 0.16f : 0.19f;

            if (state.hasSource) {
                float sx = (float) Math.cos(angle) * orbitR;
                float sz = (float) Math.sin(angle) * orbitR;
                drawMiniVial(pose, vc, sx, 0.05f, sz, state.sourceColor);
            }
            if (state.hasTarget) {
                float tx = (float) Math.cos(angle + Math.PI) * orbitR;
                float tz = (float) Math.sin(angle + Math.PI) * orbitR;
                drawMiniVial(pose, vc, tx, 0.05f, tz, state.targetColor);
            }
            if (state.hasOutput) {
                float bob = (float) Math.sin(now * 0.005) * 0.02f;
                drawMiniVial(pose, vc, 0.0f, 0.08f + bob, 0.0f, 0xFF38BDF8);
            }

            if (state.splicing) {
                drawBox(pose, vc, -0.025f, 0.02f, -0.025f, 0.025f, 0.40f, 0.025f, 0xCC67E8F9);
                for (int i = 0; i < 6; i++) {
                    float y = 0.05f + i * 0.055f;
                    double a = now * 0.014 + i * 0.9;
                    float hx = (float) Math.cos(a) * 0.09f;
                    float hz = (float) Math.sin(a) * 0.09f;
                    int col1 = (state.sourceColor & 0x00FFFFFF) | 0xEE000000;
                    int col2 = (state.targetColor & 0x00FFFFFF) | 0xEE000000;
                    drawBox(pose, vc, hx - 0.02f, y, hz - 0.02f, hx + 0.02f, y + 0.03f, hz + 0.02f, col1);
                    drawBox(pose, vc, -hx - 0.02f, y, -hz - 0.02f, -hx + 0.02f, y + 0.03f, -hz + 0.02f, col2);
                }
            }
        });
        poseStack.popPose();
    }

    private static void drawMiniVial(PoseStack.Pose pose, VertexConsumer vc, float cx, float y0, float cz, int color) {
        int fluid = (color & 0x00FFFFFF) | 0xDD000000;
        drawBox(pose, vc, cx - 0.055f, y0, cz - 0.055f, cx + 0.055f, y0 + 0.24f, cz + 0.055f, 0x66A5F3FC);
        drawBox(pose, vc, cx - 0.042f, y0 + 0.02f, cz - 0.042f, cx + 0.042f, y0 + 0.19f, cz + 0.042f, fluid);
        drawBox(pose, vc, cx - 0.04f, y0 + 0.24f, cz - 0.04f, cx + 0.04f, y0 + 0.28f, cz + 0.04f, 0xFF94A3B8);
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

    public static final class SplicerState extends BlockEntityRenderState {
        boolean hasSource;
        boolean hasTarget;
        boolean hasOutput;
        int sourceColor = 0xFF22D3EE;
        int targetColor = 0xFF4ADE80;
        boolean splicing;
    }
}

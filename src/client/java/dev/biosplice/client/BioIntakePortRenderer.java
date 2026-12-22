package dev.biosplice.client;

import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import dev.biosplice.block.BioIntakePortBlockEntity;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public final class BioIntakePortRenderer implements BlockEntityRenderer<BioIntakePortBlockEntity, BioIntakePortRenderer.GrinderState> {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");
    private final ItemModelResolver itemModelResolver;

    public BioIntakePortRenderer(BlockEntityRendererProvider.Context context) {
        this.itemModelResolver = context.itemModelResolver();
    }

    @Override
    public GrinderState createRenderState() {
        return new GrinderState();
    }

    @Override
    public void extractRenderState(
            BioIntakePortBlockEntity be,
            GrinderState state,
            float partialTicks,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(be, state, crumblingOverlay);
        ItemStack buffer = be.getDisplayBuffer();
        state.hasItem = !buffer.isEmpty();
        state.grinding = be.isGrinding();
        state.liquidColor = be.getLiquidColor();
        state.itemState.clear();
        if (state.hasItem) {
            this.itemModelResolver.updateForTopItem(
                    state.itemState,
                    buffer,
                    ItemDisplayContext.FIXED,
                    be.getLevel(),
                    null,
                    (int) be.getBlockPos().asLong()
            );
        }
    }

    @Override
    public void submit(GrinderState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        long now = System.currentTimeMillis();
        float press = 0.0f;
        if (state.grinding) {
            float phase = (now % 1000L) / 1000.0f;
            if (phase < 0.55f) {
                float t = phase / 0.55f;
                press = t * t;
            } else if (phase < 0.72f) {
                press = 1.0f;
            } else {
                float t = (phase - 0.72f) / 0.28f;
                press = 1.0f - t;
            }
        }

        if (state.hasItem && !state.itemState.isEmpty()) {
            float squash = Math.max(0.0f, (press - 0.30f) / 0.70f);
            float scaleY = 0.44f * (1.0f - squash * 0.78f);
            float scaleXZ = 0.44f * (1.0f + squash * 0.24f);
            float itemY = 0.22f + scaleY * 0.32f;

            poseStack.pushPose();
            poseStack.translate(0.5, itemY, 0.5);
            float rotDeg = state.grinding ? (now % 6000L) * 0.03f : (now % 8000L) * 0.045f;
            ClientRenderMath.rotateYDeg(poseStack, rotDeg);
            poseStack.scale(scaleXZ, scaleY, scaleXZ);
            state.itemState.submit(poseStack, collector, 0xF000F0, OverlayTexture.NO_OVERLAY, 0);
            poseStack.popPose();
        }

        float plateBottom = 0.68f - press * 0.43f;
        float plateTop = plateBottom + 0.075f;
        float poolHeight = state.grinding ? (0.025f + press * 0.095f) : (state.hasItem ? 0.02f : 0.0f);
        int fluidArgb = (state.liquidColor & 0x00FFFFFF) | 0xCC000000;

        poseStack.pushPose();
        poseStack.translate(0.5, 0.0, 0.5);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            drawBox(pose, vc, -0.075f, plateTop, -0.075f, 0.075f, 0.83f, 0.075f, 0xFF94A3B8);
            drawBox(pose, vc, -0.11f, 0.74f, -0.11f, 0.11f, 0.83f, 0.11f, 0xFF475569);
            drawBox(pose, vc, -0.31f, plateBottom, -0.31f, 0.31f, plateTop, 0.31f, 0xFF1E293B);
            drawBox(pose, vc, -0.32f, plateBottom + 0.015f, -0.32f, 0.32f, plateBottom + 0.035f, 0.32f,
                    state.grinding ? 0xFF22D3EE : 0xFF334155);
            drawBox(pose, vc, -0.26f, plateBottom - 0.015f, -0.26f, 0.26f, plateBottom, 0.26f, 0xFF64748B);

            if (poolHeight > 0.005f) {
                drawBox(pose, vc, -0.34f, 0.19f, -0.34f, 0.34f, 0.19f + poolHeight, 0.34f, fluidArgb);
            }
        });
        poseStack.popPose();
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

    public static final class GrinderState extends BlockEntityRenderState {
        final ItemStackRenderState itemState = new ItemStackRenderState();
        boolean hasItem;
        boolean grinding;
        int liquidColor = 0xFF22D3EE;
    }
}

package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.block.TissueAutoclaveBlockEntity;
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
import org.joml.Matrix4f;

public final class TissueAutoclaveRenderer implements BlockEntityRenderer<TissueAutoclaveBlockEntity, TissueAutoclaveRenderer.AutoclaveState> {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");
    private final ItemModelResolver itemModelResolver;

    public TissueAutoclaveRenderer(BlockEntityRendererProvider.Context context) {
        this.itemModelResolver = context.itemModelResolver();
    }

    @Override
    public AutoclaveState createRenderState() {
        return new AutoclaveState();
    }

    @Override
    public void extractRenderState(
            TissueAutoclaveBlockEntity be,
            AutoclaveState state,
            float partialTicks,
            Vec3 cameraPos,
            ModelFeatureRenderer.CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(be, state, crumblingOverlay);
        ItemStack raw = be.getItem(0);
        ItemStack out = be.getItem(1);
        state.hasRaw = !raw.isEmpty();
        state.hasOutput = !out.isEmpty();
        state.sterilizing = be.isSterilizing();
        state.rawItemState.clear();
        state.outputItemState.clear();
        int seed = (int) be.getBlockPos().asLong();
        if (state.hasRaw) {
            this.itemModelResolver.updateForTopItem(
                    state.rawItemState,
                    raw,
                    ItemDisplayContext.FIXED,
                    be.getLevel(),
                    null,
                    seed
            );
        }
        if (state.hasOutput) {
            this.itemModelResolver.updateForTopItem(
                    state.outputItemState,
                    out,
                    ItemDisplayContext.FIXED,
                    be.getLevel(),
                    null,
                    seed + 1
            );
        }
    }

    @Override
    public void submit(AutoclaveState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        if (!state.hasRaw && !state.hasOutput) {
            return;
        }
        long now = System.currentTimeMillis();
        float bob = (float) Math.sin((now % 2400L) / 2400.0 * Math.PI * 2.0) * 0.018f;
        float rotDeg = (now % 6000L) * 0.06f;

        if (state.hasRaw && !state.rawItemState.isEmpty()) {
            poseStack.pushPose();
            double xOffset = state.hasOutput ? 0.38 : 0.5;
            poseStack.translate(xOffset, 0.44 + (state.sterilizing ? bob : 0.0f), 0.5);
            poseStack.mulPose(new Matrix4f().rotationY((float) Math.toRadians(rotDeg)));
            poseStack.scale(0.46f, 0.46f, 0.46f);
            state.rawItemState.submit(poseStack, collector, 0xF000F0, OverlayTexture.NO_OVERLAY, 0);
            poseStack.popPose();
        }

        if (state.hasOutput && !state.outputItemState.isEmpty()) {
            poseStack.pushPose();
            double xOffset = state.hasRaw ? 0.64 : 0.5;
            poseStack.translate(xOffset, 0.42 + bob * 0.6f, 0.5);
            poseStack.mulPose(new Matrix4f().rotationY((float) Math.toRadians(-rotDeg * 0.8f)));
            poseStack.scale(0.40f, 0.40f, 0.40f);
            state.outputItemState.submit(poseStack, collector, 0xF000F0, OverlayTexture.NO_OVERLAY, 0);
            poseStack.popPose();
        }

        if (state.sterilizing) {
            float scanPhase = (now % 1400L) / 1400.0f;
            float scanY = 0.28f + (float) (0.5 - 0.5 * Math.cos(scanPhase * Math.PI * 2.0)) * 0.42f;
            poseStack.pushPose();
            poseStack.translate(0.5, 0.0, 0.5);
            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
                drawBox(pose, vc, -0.32f, scanY, -0.32f, 0.32f, scanY + 0.025f, 0.32f, 0x6622D3EE);
                drawBox(pose, vc, -0.28f, 0.255f, -0.28f, 0.28f, 0.275f, 0.28f, 0x8838BDF8);
            });
            poseStack.popPose();
        }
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

    public static final class AutoclaveState extends BlockEntityRenderState {
        final ItemStackRenderState rawItemState = new ItemStackRenderState();
        final ItemStackRenderState outputItemState = new ItemStackRenderState();
        boolean hasRaw;
        boolean hasOutput;
        boolean sterilizing;
    }
}

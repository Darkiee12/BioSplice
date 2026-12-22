package dev.biosplice.client;

import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.biosplice.block.SampleExtractorBlock;
import dev.biosplice.block.SampleExtractorBlockEntity;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public final class SampleExtractorRenderer implements BlockEntityRenderer<SampleExtractorBlockEntity, SampleExtractorRenderer.ExtractorState> {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");

    public SampleExtractorRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public ExtractorState createRenderState() {
        return new ExtractorState();
    }

    @Override
    public void extractRenderState(
            SampleExtractorBlockEntity be,
            ExtractorState state,
            float partialTicks,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(be, state, crumblingOverlay);
        state.emptyVials = be.emptyVialCount();
        state.filledVials = be.filledVialCount();
        state.facing = be.getBlockState().hasProperty(SampleExtractorBlock.FACING)
                ? be.getBlockState().getValue(SampleExtractorBlock.FACING)
                : Direction.NORTH;
    }

    @Override
    public void submit(ExtractorState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        int filled = Math.min(SampleExtractorBlockEntity.MAX_VIAL_CAPACITY, Math.max(0, state.filledVials));
        int empty = Math.min(SampleExtractorBlockEntity.MAX_VIAL_CAPACITY - filled, Math.max(0, state.emptyVials));
        int total = filled + empty;

        poseStack.pushPose();
        poseStack.translate(0.5, 0.0, 0.5);
        float rotDeg = switch (state.facing) {
            case NORTH -> 0.0f;
            case SOUTH -> 180.0f;
            case WEST -> 90.0f;
            case EAST -> -90.0f;
            default -> 0.0f;
        };
        if (rotDeg != 0.0f) {
            ClientRenderMath.rotateYDeg(poseStack, rotDeg);
        }

        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            drawBox(pose, vc, -0.31f, 0.188f, -0.34f, 0.31f, 0.225f, 0.17f, 0xFF1E293B);
            drawBox(pose, vc, -0.29f, 0.225f, -0.32f, 0.29f, 0.236f, 0.15f, 0xFF334155);

            for (int col = 0; col < 4; col++) {
                float cx = -0.21f + col * 0.14f;
                drawBox(pose, vc, cx - 0.014f, 0.65f, -0.10f, cx + 0.014f, 0.695f, -0.072f, 0xFF64748B);
            }

            for (int idx = 0; idx < total; idx++) {
                int col = idx % 4;
                int row = idx / 4;
                float cx = -0.21f + col * 0.14f;
                float cz = -0.265f + row * 0.125f;
                boolean isFilled = idx < filled;

                drawBox(pose, vc, cx - 0.038f, 0.236f, cz - 0.038f, cx + 0.038f, 0.56f, cz + 0.038f,
                        isFilled ? 0x88CCFBF1 : 0x70E2E8F0);
                if (isFilled) {
                    drawBox(pose, vc, cx - 0.026f, 0.25f, cz - 0.026f, cx + 0.026f, 0.505f, cz + 0.026f, 0xEE9333EA);
                }
                drawBox(pose, vc, cx - 0.030f, 0.56f, cz - 0.030f, cx + 0.030f, 0.605f, cz + 0.030f,
                        isFilled ? 0xFF22D3EE : 0xFF94A3B8);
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

    public static final class ExtractorState extends BlockEntityRenderState {
        int emptyVials;
        int filledVials;
        Direction facing = Direction.NORTH;
    }
}

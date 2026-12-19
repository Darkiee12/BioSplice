package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.block.BioFusionControllerBlock;
import dev.biosplice.block.BioFusionControllerBlockEntity;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

public final class BioFusionControllerRenderer implements BlockEntityRenderer<BioFusionControllerBlockEntity, BioFusionControllerRenderer.FusionState> {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");

    public BioFusionControllerRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public FusionState createRenderState() {
        return new FusionState();
    }

    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 64;
    }

    @Override
    public void extractRenderState(
            BioFusionControllerBlockEntity be,
            FusionState state,
            float partialTicks,
            Vec3 cameraPos,
            ModelFeatureRenderer.CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(be, state, crumblingOverlay);
        state.structureValid = be.isStructureValid();
        state.stage = be.getStage();
        state.stageTicks = be.getStageTicks();
        state.colorA = be.getColorA();
        state.colorB = be.getColorB();
        Direction front = be.getFrontDirection();
        state.front = front != null ? front : Direction.NORTH;
        BlockPos core = be.getCoreFloorPos();
        if (core != null) {
            state.hasCore = true;
            state.coreRelX = core.getX() - be.getBlockPos().getX() + 0.5f;
            state.coreRelY = core.getY() - be.getBlockPos().getY() + 1.0f;
            state.coreRelZ = core.getZ() - be.getBlockPos().getZ() + 0.5f;
        } else {
            state.hasCore = false;
        }
        BlockPos left = be.getLeftBayPos();
        BlockPos right = be.getRightBayPos();
        if (left != null && right != null) {
            state.hasBays = true;
            state.leftRelX = left.getX() - be.getBlockPos().getX() + 0.5f;
            state.leftRelY = left.getY() - be.getBlockPos().getY();
            state.leftRelZ = left.getZ() - be.getBlockPos().getZ() + 0.5f;
            state.rightRelX = right.getX() - be.getBlockPos().getX() + 0.5f;
            state.rightRelY = right.getY() - be.getBlockPos().getY();
            state.rightRelZ = right.getZ() - be.getBlockPos().getZ() + 0.5f;
        } else {
            state.hasBays = false;
        }
    }

    @Override
    public void submit(FusionState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        if (!state.structureValid || !state.hasCore) {
            return;
        }
        long now = System.currentTimeMillis();
        float time = (now % 60000L) / 1000.0f;
        float cx = state.coreRelX;
        float cy = state.coreRelY;
        float cz = state.coreRelZ;
        int colA = 0xCC000000 | (state.colorA & 0xFFFFFF);
        int colB = 0xCC000000 | (state.colorB & 0xFFFFFF);

        poseStack.pushPose();
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            int padColor = state.stage == BioFusionControllerBlockEntity.STAGE_IDLE ? 0x6622D3EE : 0xCC67E8F9;
            drawBox(pose, vc, cx - 0.42f, cy + 0.005f, cz - 0.42f, cx + 0.42f, cy + 0.03f, cz + 0.42f, padColor);

            if (state.stage == BioFusionControllerBlockEntity.STAGE_HELIX_EXTRACTION
                    || state.stage == BioFusionControllerBlockEntity.STAGE_CONVERGENCE_PULL) {
                int rungs = 18;
                float spin = time * (state.stage == BioFusionControllerBlockEntity.STAGE_CONVERGENCE_PULL ? 5.2f : 2.8f);
                for (int i = 0; i < rungs; i++) {
                    float y = cy + 0.08f + (i / (float) rungs) * 2.05f;
                    float a = spin + i * 0.55f;
                    float r = state.stage == BioFusionControllerBlockEntity.STAGE_CONVERGENCE_PULL ? 0.34f : 0.28f;
                    float x1 = cx + (float) Math.cos(a) * r;
                    float z1 = cz + (float) Math.sin(a) * r;
                    float x2 = cx - (float) Math.cos(a) * r;
                    float z2 = cz - (float) Math.sin(a) * r;
                    drawBox(pose, vc, x1 - 0.045f, y - 0.045f, z1 - 0.045f, x1 + 0.045f, y + 0.045f, z1 + 0.045f, colA);
                    drawBox(pose, vc, x2 - 0.045f, y - 0.045f, z2 - 0.045f, x2 + 0.045f, y + 0.045f, z2 + 0.045f, colB);
                }
            }

            if (state.stage == BioFusionControllerBlockEntity.STAGE_CONVERGENCE_PULL && state.hasBays) {
                float beamY = cy + 1.05f;
                drawBeam(pose, vc, state.leftRelX, beamY, state.leftRelZ, cx, beamY, cz, 0.045f, colA);
                drawBeam(pose, vc, state.rightRelX, beamY, state.rightRelZ, cx, beamY, cz, 0.045f, colB);
            }

            if (state.stage == BioFusionControllerBlockEntity.STAGE_SYNTHESIS_FLASH) {
                float p = Math.min(1.0f, (state.stageTicks - BioFusionControllerBlockEntity.CONVERGENCE_END) / 90.0f);
                float beamRadius = Math.max(0.08f, 0.32f * (1.0f - p * 0.55f));
                drawBox(pose, vc, cx - beamRadius, cy, cz - beamRadius, cx + beamRadius, cy + 3.6f, cz + beamRadius, 0xBB67E8F9);

                float ringR = 0.5f + p * 2.4f;
                int segs = 20;
                for (int i = 0; i < segs; i++) {
                    double a0 = (i / (double) segs) * Math.PI * 2.0;
                    double a1 = ((i + 1) / (double) segs) * Math.PI * 2.0;
                    float x0 = cx + (float) Math.cos(a0) * ringR;
                    float z0 = cz + (float) Math.sin(a0) * ringR;
                    float x1 = cx + (float) Math.cos(a1) * ringR;
                    float z1 = cz + (float) Math.sin(a1) * ringR;
                    drawBeam(pose, vc, x0, cy + 0.45f, z0, x1, cy + 0.45f, z1, 0.05f, i % 2 == 0 ? colA : colB);
                }
            }
        });
        poseStack.popPose();
    }

    private static void drawBeam(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float halfW,
            int argb
    ) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.001f) {
            return;
        }
        int steps = Math.max(2, Math.min(14, (int) Math.ceil(len * 4.0f)));
        for (int i = 0; i < steps; i++) {
            float t = (i + 0.5f) / steps;
            float px = x0 + dx * t;
            float py = y0 + dy * t;
            float pz = z0 + dz * t;
            drawBox(pose, vc, px - halfW, py - halfW, pz - halfW, px + halfW, py + halfW, pz + halfW, argb);
        }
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

    public static final class FusionState extends BlockEntityRenderState {
        public boolean structureValid;
        public boolean hasCore;
        public boolean hasBays;
        public int stage;
        public int stageTicks;
        public int colorA = 0x22D3EE;
        public int colorB = 0xF472B6;
        public Direction front = Direction.NORTH;
        public float coreRelX;
        public float coreRelY;
        public float coreRelZ;
        public float leftRelX;
        public float leftRelY;
        public float leftRelZ;
        public float rightRelX;
        public float rightRelY;
        public float rightRelZ;
    }
}

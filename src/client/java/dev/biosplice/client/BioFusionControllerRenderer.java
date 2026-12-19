package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.block.BioFusionControllerBlockEntity;
import dev.biosplice.block.BioFusionStructureValidator;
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

import java.util.List;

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
        state.partialTicks = partialTicks;
        state.donorInLeftBay = be.isDonorInLeftBay();
        state.recipientColor = be.getRecipientColor();
        state.donorColor = be.getDonorColor();
        Direction front = be.getFrontDirection();
        state.front = front != null ? front : Direction.NORTH;

        BioFusionStructureValidator.LayoutMatch layout = be.getOrComputeLayout();
        BlockPos origin = be.getBlockPos();
        BlockPos left = layout.leftBayPos();
        BlockPos right = layout.rightBayPos();
        state.leftRelX = left.getX() - origin.getX() + 0.5f;
        state.leftRelY = left.getY() - origin.getY();
        state.leftRelZ = left.getZ() - origin.getZ() + 0.5f;
        state.rightRelX = right.getX() - origin.getX() + 0.5f;
        state.rightRelY = right.getY() - origin.getY();
        state.rightRelZ = right.getZ() - origin.getZ() + 0.5f;

        List<BlockPos> lArms = layout.leftArms();
        List<BlockPos> rArms = layout.rightArms();
        if (lArms.size() == 2 && rArms.size() == 2) {
            state.armX[0] = lArms.get(0).getX() - origin.getX() + 0.5f;
            state.armZ[0] = lArms.get(0).getZ() - origin.getZ() + 0.5f;
            state.armX[1] = lArms.get(1).getX() - origin.getX() + 0.5f;
            state.armZ[1] = lArms.get(1).getZ() - origin.getZ() + 0.5f;
            state.armX[2] = rArms.get(0).getX() - origin.getX() + 0.5f;
            state.armZ[2] = rArms.get(0).getZ() - origin.getZ() + 0.5f;
            state.armX[3] = rArms.get(1).getX() - origin.getX() + 0.5f;
            state.armZ[3] = rArms.get(1).getZ() - origin.getZ() + 0.5f;
            state.armY = lArms.get(0).getY() - origin.getY() + 0.55f;
            state.hasArms = true;
        } else {
            state.hasArms = false;
        }
    }

    @Override
    public void submit(FusionState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        if (!state.structureValid) {
            return;
        }
        long now = System.currentTimeMillis();
        float time = (now % 60000L) / 1000.0f;
        int colRec = 0xCC000000 | (state.recipientColor & 0xFFFFFF);
        int colDon = 0xCC000000 | (state.donorColor & 0xFFFFFF);
        float donX = state.donorInLeftBay ? state.leftRelX : state.rightRelX;
        float donY = state.donorInLeftBay ? state.leftRelY : state.rightRelY;
        float donZ = state.donorInLeftBay ? state.leftRelZ : state.rightRelZ;
        float recX = state.donorInLeftBay ? state.rightRelX : state.leftRelX;
        float recY = state.donorInLeftBay ? state.rightRelY : state.leftRelY;
        float recZ = state.donorInLeftBay ? state.rightRelZ : state.leftRelZ;

        poseStack.pushPose();
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            renderBayPads(pose, vc, state);
            if (state.stage == BioFusionControllerBlockEntity.STAGE_IDLE) {
                return;
            }
            float armExtend = computeArmExtension(state);
            if (state.hasArms && armExtend > 0.01f) {
                renderRestraintArms(pose, vc, state, armExtend);
            }
            renderStasisHelmets(pose, vc, state, donX, donY, donZ, recX, recY, recZ, colDon, colRec);
            if (state.stage == BioFusionControllerBlockEntity.STAGE_DONOR_EXTRACTION) {
                renderExtractionHelix(pose, vc, donX, donY, donZ, time, colDon);
            }
            if (state.stage == BioFusionControllerBlockEntity.STAGE_CONDUIT_TRANSFER) {
                renderConduitTransfer(pose, vc, donX, donY, donZ, recX, recY, recZ, time, colDon);
            }
            if (state.stage == BioFusionControllerBlockEntity.STAGE_SYNTHESIS_FLASH) {
                renderSynthesisFlash(pose, vc, recX, recY, recZ, state.stageTicks, colRec, colDon);
            }
        });
        poseStack.popPose();
    }

    private static float computeArmExtension(FusionState state) {
        float t = state.stageTicks + state.partialTicks;
        if (state.stage == BioFusionControllerBlockEntity.STAGE_DUAL_LOCK) {
            float p = Math.min(1.0f, t / Math.max(1.0f, BioFusionControllerBlockEntity.LOCK_END * 0.7f));
            return 1.0f - (1.0f - p) * (1.0f - p) * (1.0f - p);
        }
        if (state.stage == BioFusionControllerBlockEntity.STAGE_DECOMPRESSION) {
            float p = Math.min(1.0f, Math.max(0.0f, (t - BioFusionControllerBlockEntity.SYNTHESIS_END) / 45.0f));
            return Math.max(0.0f, 1.0f - p);
        }
        return 1.0f;
    }

    private static void renderBayPads(PoseStack.Pose pose, VertexConsumer vc, FusionState state) {
        int padColor = state.stage == BioFusionControllerBlockEntity.STAGE_IDLE ? 0x5522D3EE : 0xBB67E8F9;
        drawBox(pose, vc, state.leftRelX - 0.42f, state.leftRelY + 0.005f, state.leftRelZ - 0.42f,
                state.leftRelX + 0.42f, state.leftRelY + 0.03f, state.leftRelZ + 0.42f, padColor);
        drawBox(pose, vc, state.rightRelX - 0.42f, state.rightRelY + 0.005f, state.rightRelZ - 0.42f,
                state.rightRelX + 0.42f, state.rightRelY + 0.03f, state.rightRelZ + 0.42f, padColor);
    }

    private static void renderRestraintArms(PoseStack.Pose pose, VertexConsumer vc, FusionState state, float extend) {
        int armColor = 0xCC38BDF8;
        float targetY = state.armY + 0.35f;
        for (int i = 0; i < 4; i++) {
            float bayX = i < 2 ? state.leftRelX : state.rightRelX;
            float bayZ = i < 2 ? state.leftRelZ : state.rightRelZ;
            float dx = bayX - state.armX[i];
            float dz = bayZ - state.armZ[i];
            float tipX = state.armX[i] + dx * (0.62f * extend);
            float tipZ = state.armZ[i] + dz * (0.62f * extend);
            drawBeam(pose, vc, state.armX[i], state.armY, state.armZ[i], tipX, targetY, tipZ, 0.045f, armColor);
            drawBox(pose, vc, tipX - 0.07f, targetY - 0.07f, tipZ - 0.07f, tipX + 0.07f, targetY + 0.07f, tipZ + 0.07f, 0xEE67E8F9);
        }
    }

    private static void renderStasisHelmets(
            PoseStack.Pose pose, VertexConsumer vc, FusionState state,
            float donX, float donY, float donZ,
            float recX, float recY, float recZ,
            int colDon, int colRec
    ) {
        float donTop = donY + 2.55f;
        float recTop = recY + 2.55f;
        int donBeam = state.stage == BioFusionControllerBlockEntity.STAGE_DONOR_EXTRACTION ? colDon : 0x8838BDF8;
        int recBeam = state.stage >= BioFusionControllerBlockEntity.STAGE_CONDUIT_TRANSFER ? colRec : 0x8838BDF8;
        if (state.stage < BioFusionControllerBlockEntity.STAGE_SYNTHESIS_FLASH) {
            drawBeam(pose, vc, donX, donTop, donZ, donX, donY + 1.05f, donZ, 0.055f, donBeam);
        }
        drawBeam(pose, vc, recX, recTop, recZ, recX, recY + 1.05f, recZ, 0.055f, recBeam);
    }

    private static void renderExtractionHelix(
            PoseStack.Pose pose, VertexConsumer vc,
            float cx, float cy, float cz,
            float time, int colDon
    ) {
        int rungs = 16;
        float spin = time * 4.4f;
        for (int i = 0; i < rungs; i++) {
            float y = cy + 0.15f + (i / (float) rungs) * 2.25f;
            float a = spin + i * 0.55f;
            float r = 0.34f * (1.0f - (i / (float) rungs) * 0.35f);
            float x1 = cx + (float) Math.cos(a) * r;
            float z1 = cz + (float) Math.sin(a) * r;
            float x2 = cx - (float) Math.cos(a) * r;
            float z2 = cz - (float) Math.sin(a) * r;
            drawBox(pose, vc, x1 - 0.045f, y - 0.045f, z1 - 0.045f, x1 + 0.045f, y + 0.045f, z1 + 0.045f, colDon);
            drawBox(pose, vc, x2 - 0.045f, y - 0.045f, z2 - 0.045f, x2 + 0.045f, y + 0.045f, z2 + 0.045f, 0xCC67E8F9);
        }
    }

    private static void renderConduitTransfer(
            PoseStack.Pose pose, VertexConsumer vc,
            float donX, float donY, float donZ,
            float recX, float recY, float recZ,
            float time, int colDon
    ) {
        float bridgeY = donY + 4.5f;
        float helmetTopY = donY + 2.65f;
        drawBeam(pose, vc, donX, helmetTopY, donZ, donX, bridgeY, donZ, 0.05f, colDon);
        drawBeam(pose, vc, donX, bridgeY, donZ, recX, bridgeY, recZ, 0.055f, colDon);
        drawBeam(pose, vc, recX, bridgeY, recZ, recX, helmetTopY, recZ, 0.05f, colDon);

        for (int pIdx = 0; pIdx < 4; pIdx++) {
            float frac = ((time * 0.85f) + pIdx * 0.25f) % 1.0f;
            float px;
            float py;
            float pz;
            if (frac < 0.22f) {
                float u = frac / 0.22f;
                px = donX;
                py = helmetTopY + (bridgeY - helmetTopY) * u;
                pz = donZ;
            } else if (frac < 0.78f) {
                float u = (frac - 0.22f) / 0.56f;
                px = donX + (recX - donX) * u;
                py = bridgeY;
                pz = donZ + (recZ - donZ) * u;
            } else {
                float u = (frac - 0.78f) / 0.22f;
                px = recX;
                py = bridgeY + (helmetTopY - bridgeY) * u;
                pz = recZ;
            }
            drawBox(pose, vc, px - 0.11f, py - 0.11f, pz - 0.11f, px + 0.11f, py + 0.11f, pz + 0.11f, 0xFF67E8F9);
        }
    }

    private static void renderSynthesisFlash(
            PoseStack.Pose pose, VertexConsumer vc,
            float cx, float cy, float cz,
            int stageTicks, int colRec, int colDon
    ) {
        float p = Math.min(1.0f, Math.max(0.0f, (stageTicks - BioFusionControllerBlockEntity.TRANSFER_END) / 90.0f));
        float beamRadius = Math.max(0.08f, 0.34f * (1.0f - p * 0.55f));
        drawBox(pose, vc, cx - beamRadius, cy, cz - beamRadius, cx + beamRadius, cy + 2.75f, cz + beamRadius, 0xBB67E8F9);

        float ringR = 0.35f + p * 1.05f;
        int segs = 18;
        for (int i = 0; i < segs; i++) {
            double a0 = (i / (double) segs) * Math.PI * 2.0;
            double a1 = ((i + 1) / (double) segs) * Math.PI * 2.0;
            float x0 = cx + (float) Math.cos(a0) * ringR;
            float z0 = cz + (float) Math.sin(a0) * ringR;
            float x1 = cx + (float) Math.cos(a1) * ringR;
            float z1 = cz + (float) Math.sin(a1) * ringR;
            drawBeam(pose, vc, x0, cy + 0.45f, z0, x1, cy + 0.45f, z1, 0.045f, i % 2 == 0 ? colRec : colDon);
        }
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
        public boolean hasArms;
        public boolean donorInLeftBay;
        public int stage;
        public int stageTicks;
        public float partialTicks;
        public int recipientColor = 0x22D3EE;
        public int donorColor = 0xF472B6;
        public Direction front = Direction.NORTH;
        public float leftRelX;
        public float leftRelY;
        public float leftRelZ;
        public float rightRelX;
        public float rightRelY;
        public float rightRelZ;
        public float armY;
        public final float[] armX = new float[4];
        public final float[] armZ = new float[4];
    }
}

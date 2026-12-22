package dev.biosplice.client;

import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.block.BioFusionControllerBlockEntity;
import dev.biosplice.block.BioFusionStructureValidator;
import dev.biosplice.block.FusionStage;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.morph.RestraintRigKinematics;
import dev.biosplice.morph.TargetPaletteExtractor;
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
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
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
        return 96;
    }

    @Override
    public void extractRenderState(
            BioFusionControllerBlockEntity be,
            FusionState state,
            float partialTicks,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(be, state, crumblingOverlay);
        state.structureValid = be.isStructureValid();
        state.stage = be.getStage();
        state.stageTicks = be.getStageTicks();
        state.lockEnd = be.getLockEnd();
        state.dissolutionEnd = be.getDissolutionEnd();
        state.transferEnd = be.getTransferEnd();
        state.totalTicks = be.getTotalTicks();
        state.partialTicks = partialTicks;
        state.donorInLeftBay = be.isDonorInLeftBay();
        state.recipientColor = be.getRecipientColor();
        state.donorColor = be.getDonorColor();
        state.donorPalette = be.getDonorPalette();

        BlockPos origin = be.getBlockPos();
        state.airGapOffsets.clear();
        for (BlockPos gap : be.getAirGaps()) {
            state.airGapOffsets.add(new float[]{
                    gap.getX() - origin.getX(),
                    gap.getY() - origin.getY(),
                    gap.getZ() - origin.getZ()
            });
        }

        BioFusionStructureValidator.LayoutMatch layout = be.getOrComputeLayout();
        BlockPos left = layout.leftBayPos();
        BlockPos right = layout.rightBayPos();
        state.leftRelX = left.getX() - origin.getX() + 0.5f;
        state.leftRelY = left.getY() - origin.getY();
        state.leftRelZ = left.getZ() - origin.getZ() + 0.5f;
        state.rightRelX = right.getX() - origin.getX() + 0.5f;
        state.rightRelY = right.getY() - origin.getY();
        state.rightRelZ = right.getZ() - origin.getZ() + 0.5f;
        state.leftHelmetRelY = layout.leftHelmetPos().getY() - origin.getY() + 0.55f;
        state.rightHelmetRelY = layout.rightHelmetPos().getY() - origin.getY() + 0.55f;

        state.conduitPath.clear();
        BlockPos donHelmetPos = state.donorInLeftBay ? layout.leftHelmetPos() : layout.rightHelmetPos();
        BlockPos recHelmetPos = state.donorInLeftBay ? layout.rightHelmetPos() : layout.leftHelmetPos();
        List<BlockPos> orderedConduit = BioFusionControllerBlockEntity.orderConduitBridge(
                layout.conduitBridge(), donHelmetPos, recHelmetPos);
        if (!orderedConduit.isEmpty()) {
            state.conduitPath.add(new float[]{
                    donHelmetPos.getX() - origin.getX() + 0.5f,
                    donHelmetPos.getY() - origin.getY() + 0.55f,
                    donHelmetPos.getZ() - origin.getZ() + 0.5f
            });
            for (BlockPos p : orderedConduit) {
                state.conduitPath.add(new float[]{
                        p.getX() - origin.getX() + 0.5f,
                        p.getY() - origin.getY() + 0.5f,
                        p.getZ() - origin.getZ() + 0.5f
                });
            }
            state.conduitPath.add(new float[]{
                    recHelmetPos.getX() - origin.getX() + 0.5f,
                    recHelmetPos.getY() - origin.getY() + 0.55f,
                    recHelmetPos.getZ() - origin.getZ() + 0.5f
            });
        }
        if (!layout.conduitBridge().isEmpty()) {
            float sumY = 0.0f;
            for (BlockPos p : layout.conduitBridge()) {
                sumY += (p.getY() - origin.getY() + 0.5f);
            }
            state.bridgeRelY = sumY / layout.conduitBridge().size();
        } else {
            state.bridgeRelY = Math.max(state.leftHelmetRelY, state.rightHelmetRelY) + 1.85f;
        }

        state.leftArms.clear();
        for (BlockPos p : layout.leftArms()) {
            state.leftArms.add(new float[]{
                    p.getX() - origin.getX() + 0.5f,
                    p.getY() - origin.getY() + 0.55f,
                    p.getZ() - origin.getZ() + 0.5f
            });
        }
        state.rightArms.clear();
        for (BlockPos p : layout.rightArms()) {
            state.rightArms.add(new float[]{
                    p.getX() - origin.getX() + 0.5f,
                    p.getY() - origin.getY() + 0.55f,
                    p.getZ() - origin.getZ() + 0.5f
            });
        }
    }

    @Override
    public void submit(FusionState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        long now = System.currentTimeMillis();
        float time = (now % 60000L) / 1000.0f;

        if (!state.structureValid) {
            if (state.airGapOffsets.isEmpty()) {
                return;
            }
            poseStack.pushPose();
            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) ->
                    renderAirGapHighlights(pose, vc, state.airGapOffsets, time));
            poseStack.popPose();
            return;
        }

        int colRec = 0xCC000000 | (state.recipientColor & 0xFFFFFF);
        int colDon = 0xCC000000 | (state.donorColor & 0xFFFFFF);
        float donX = state.donorInLeftBay ? state.leftRelX : state.rightRelX;
        float donY = state.donorInLeftBay ? state.leftRelY : state.rightRelY;
        float donZ = state.donorInLeftBay ? state.leftRelZ : state.rightRelZ;
        float donHelmetY = state.donorInLeftBay ? state.leftHelmetRelY : state.rightHelmetRelY;
        float recX = state.donorInLeftBay ? state.rightRelX : state.leftRelX;
        float recY = state.donorInLeftBay ? state.rightRelY : state.leftRelY;
        float recZ = state.donorInLeftBay ? state.rightRelZ : state.leftRelZ;
        float recHelmetY = state.donorInLeftBay ? state.rightHelmetRelY : state.leftHelmetRelY;

        poseStack.pushPose();
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            renderBayPads(pose, vc, state);
            if (!state.stage.isActive()) {
                return;
            }
            RestraintRigKinematics.ArmRigState rig = RestraintRigKinematics.evaluateFusionRig(
                    state.stage, state.stageTicks + state.partialTicks, state.lockEnd, state.totalTicks);
            if (rig.preScanProgress() > 0.005f && rig.preScanProgress() < 0.995f) {
                RestraintBoxRenderer.renderFullRoomBlueScan(
                        pose, vc, state.leftRelX, state.leftRelY + 0.05f, state.leftHelmetRelY + 0.25f, state.leftRelZ, 1.35f, 1.35f, rig.preScanProgress(), 1.0f);
                RestraintBoxRenderer.renderFullRoomBlueScan(
                        pose, vc, state.rightRelX, state.rightRelY + 0.05f, state.rightHelmetRelY + 0.25f, state.rightRelZ, 1.35f, 1.35f, rig.preScanProgress(), 1.0f);
            }
            if (rig.boxExtend() > 0.01f) {
                renderRestraintArms(pose, vc, state, rig, colDon, colRec);
            }
            renderStasisHelmets(pose, vc, state, donX, donY, donZ, donHelmetY, recX, recY, recZ, recHelmetY, colDon, colRec);
            if (state.stage == FusionStage.DONOR_DISSOLUTION) {
                float frac = Math.min(1.0f, Math.max(0.0f,
                        (state.stageTicks - state.lockEnd) / (float) Math.max(1, state.dissolutionEnd - state.lockEnd)));
                renderUpwardDissolutionHelix(pose, vc, donX, donY, donZ, donHelmetY, frac, time, state.donorPalette);
            }
            if (state.stage == FusionStage.CONDUIT_TRANSFER) {
                renderConduitTransfer(pose, vc, state.conduitPath, donX, donZ, donHelmetY, recX, recZ, recHelmetY, state.bridgeRelY, time, state.donorPalette);
            }
            if (state.stage == FusionStage.LIVE_GRAFTING) {
                float frac = Math.min(1.0f, Math.max(0.0f,
                        (state.stageTicks - state.transferEnd) / (float) Math.max(1, state.totalTicks - state.transferEnd)));
                renderLiveGraftingAura(pose, vc, recX, recY, recZ, frac, time, colRec, colDon);
            }
        });
        poseStack.popPose();
    }

    private static void renderAirGapHighlights(PoseStack.Pose pose, VertexConsumer vc, List<float[]> gaps, float time) {
        int alpha = 95 + (int) (Math.abs(Math.sin(time * 5.0f)) * 95.0f);
        int argb = (alpha << 24) | 0xFF2222;
        for (float[] g : gaps) {
            drawBox(pose, vc, g[0] + 0.06f, g[1] + 0.06f, g[2] + 0.06f,
                    g[0] + 0.94f, g[1] + 0.94f, g[2] + 0.94f, argb);
        }
    }

    private static void renderBayPads(PoseStack.Pose pose, VertexConsumer vc, FusionState state) {
        int padColor = !state.stage.isActive() ? 0x5522D3EE : 0xBB67E8F9;
        drawBox(pose, vc, state.leftRelX - 0.42f, state.leftRelY + 0.005f, state.leftRelZ - 0.42f,
                state.leftRelX + 0.42f, state.leftRelY + 0.03f, state.leftRelZ + 0.42f, padColor);
        drawBox(pose, vc, state.rightRelX - 0.42f, state.rightRelY + 0.005f, state.rightRelZ - 0.42f,
                state.rightRelX + 0.42f, state.rightRelY + 0.03f, state.rightRelZ + 0.42f, padColor);
    }

    private static void renderRestraintArms(
            PoseStack.Pose pose,
            VertexConsumer vc,
            FusionState state,
            RestraintRigKinematics.ArmRigState rig,
            int colDon,
            int colRec
    ) {
        boolean injecting = state.stage.isInjecting();
        int leftFluid = state.donorInLeftBay ? colDon : colRec;
        int rightFluid = state.donorInLeftBay ? colRec : colDon;
        RestraintRigKinematics.BoxDimensions dims = RestraintRigKinematics.computeBoxDimensions(
                RestraintRigKinematics.ClampArchetype.HUMANOID_ARM, 0.6f, 1.8f, false);
        for (float[] arm : state.leftArms) {
            drawSingleArm(pose, vc, arm[0], arm[1], arm[2], state.leftRelX, state.leftRelZ, rig, dims, leftFluid, injecting);
        }
        for (float[] arm : state.rightArms) {
            drawSingleArm(pose, vc, arm[0], arm[1], arm[2], state.rightRelX, state.rightRelZ, rig, dims, rightFluid, injecting);
        }
    }

    private static void drawSingleArm(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float ax, float ay, float az,
            float bayX, float bayZ,
            RestraintRigKinematics.ArmRigState rig,
            RestraintRigKinematics.BoxDimensions dims,
            int fluidArgb,
            boolean injecting
    ) {
        float extend = rig.boxExtend();
        float targetY = ay + 0.35f;
        float tipX = ax + (bayX - ax) * (0.62f * extend);
        float tipZ = az + (bayZ - az) * (0.62f * extend);
        float j1x = ax + (tipX - ax) * 0.35f;
        float j1y = ay + (targetY - ay) * 0.35f + 0.08f;
        float j1z = az + (tipZ - az) * 0.35f;
        float j2x = ax + (tipX - ax) * 0.70f;
        float j2y = ay + (targetY - ay) * 0.70f + 0.04f;
        float j2z = az + (tipZ - az) * 0.70f;
        RestraintBoxRenderer.renderWallAperture(
                pose, vc, ax, ay, az, bayX, targetY, bayZ, rig.apertureOpen(), fluidArgb, injecting && extend > 0.55f
        );
        if (extend > 0.02f) {
            drawBeam(pose, vc, ax, ay, az, j1x, j1y, j1z, 0.052f, 0xFF334155);
            drawBeam(pose, vc, j1x, j1y, j1z, j2x, j2y, j2z, 0.042f, 0xFF283548);
            drawBeam(pose, vc, j2x, j2y, j2z, tipX, targetY, tipZ, 0.034f, 0xFF1E293B);
            float reachDist = (float) Math.hypot(tipX - ax, tipZ - az);
            if (reachDist > 2.5f) {
                int collars = Math.min(8, (int) (reachDist / 1.8f));
                for (int c = 1; c <= collars; c++) {
                    float u = c / (float) (collars + 1);
                    float cx = ax + (tipX - ax) * u;
                    float cy = ay + (targetY - ay) * u + (float) Math.sin(u * Math.PI) * 0.07f;
                    float cz = az + (tipZ - az) * u;
                    drawBox(pose, vc, cx - 0.068f, cy - 0.068f, cz - 0.068f, cx + 0.068f, cy + 0.068f, cz + 0.068f, 0xFF475569);
                }
            }
            RestraintBoxRenderer.renderGrapplingHookAndCuff(
                    pose, vc, ax, ay, az, tipX, targetY, tipZ, dims, extend, rig.boxLatch(),
                    rig.hookSpread(), 1.0f, fluidArgb, injecting && extend > 0.75f);
        }
        if (extend > 0.85f && (rig.tubeSlide() > 0.01f || rig.pinDepth() > 0.01f)) {
            float dx = tipX - ax;
            float inferredInwardX = Math.abs(dx) > 1e-3f ? Math.signum(dx) : 0.0f;
            RestraintBoxRenderer.renderParallelInjectorTubeAndPin(
                    pose, vc, ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z,
                    tipX, targetY, tipZ, rig.tubeSlide(), rig.pinDepth(),
                    dims.halfX(), dims.halfY(), 1.0f, fluidArgb, injecting,
                    0.0f, new int[0], 0, inferredInwardX, true, rig.retracting()
            );
        }
    }

    private static void renderStasisHelmets(
            PoseStack.Pose pose, VertexConsumer vc, FusionState state,
            float donX, float donY, float donZ, float donHelmetY,
            float recX, float recY, float recZ, float recHelmetY,
            int colDon, int colRec
    ) {
        int donBeam = state.stage == FusionStage.DONOR_DISSOLUTION ? colDon : 0x8838BDF8;
        int recBeam = state.stage.isTransferringOrGrafting() ? colRec : 0x8838BDF8;
        if (state.stage != FusionStage.LIVE_GRAFTING) {
            drawBeam(pose, vc, donX, donHelmetY, donZ, donX, donY + 1.05f, donZ, 0.055f, donBeam);
        }
        drawBeam(pose, vc, recX, recHelmetY, recZ, recX, recY + 1.05f, recZ, 0.055f, recBeam);
    }

    private static void renderUpwardDissolutionHelix(
            PoseStack.Pose pose, VertexConsumer vc,
            float cx, float cy, float cz, float helmetY,
            float frac, float time, int[] palette
    ) {
        int rungs = 16;
        float spin = time * 4.8f;
        float spanY = Math.max(1.8f, helmetY - cy);
        float riseOffset = (time * 0.9f) % 1.0f;
        for (int i = 0; i < rungs; i++) {
            float u = ((i / (float) rungs) + riseOffset) % 1.0f;
            float y = cy + 0.12f + u * spanY;
            float a = spin + i * 0.55f;
            float r = (0.44f - u * 0.14f) * (1.0f - frac * 0.15f);
            float x1 = cx + (float) Math.cos(a) * r;
            float z1 = cz + (float) Math.sin(a) * r;
            float x2 = cx - (float) Math.cos(a) * r;
            float z2 = cz - (float) Math.sin(a) * r;
            int col1 = 0xCC000000 | (TargetPaletteExtractor.colorAt(palette, i) & 0xFFFFFF);
            int col2 = 0xCC000000 | (TargetPaletteExtractor.colorAt(palette, i + 1) & 0xFFFFFF);
            drawBox(pose, vc, x1 - 0.048f, y - 0.048f, z1 - 0.048f, x1 + 0.048f, y + 0.048f, z1 + 0.048f, col1);
            drawBox(pose, vc, x2 - 0.048f, y - 0.048f, z2 - 0.048f, x2 + 0.048f, y + 0.048f, z2 + 0.048f, col2);
        }
    }

    private static void renderConduitTransfer(
            PoseStack.Pose pose, VertexConsumer vc,
            List<float[]> conduitPath,
            float donX, float donZ, float donHelmetY,
            float recX, float recZ, float recHelmetY,
            float bridgeY, float time, int[] palette
    ) {
        int beamCol = 0xAA000000 | (TargetPaletteExtractor.colorAt(palette, 0) & 0xFFFFFF);
        if (conduitPath != null && conduitPath.size() >= 2) {
            int segCount = conduitPath.size() - 1;
            float[] cumLen = new float[conduitPath.size()];
            float totalLen = 0.0f;
            for (int i = 0; i < segCount; i++) {
                float[] a = conduitPath.get(i);
                float[] b = conduitPath.get(i + 1);
                drawBeam(pose, vc, a[0], a[1], a[2], b[0], b[1], b[2], 0.055f, beamCol);
                float dx = b[0] - a[0];
                float dy = b[1] - a[1];
                float dz = b[2] - a[2];
                totalLen += (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                cumLen[i + 1] = totalLen;
            }
            if (!BioSpliceConfig.get().enableLiquidPulses || totalLen < 0.001f) {
                return;
            }
            for (int pIdx = 0; pIdx < 6; pIdx++) {
                float frac = ((time * 0.85f) + pIdx * (1.0f / 6.0f)) % 1.0f;
                float targetDist = frac * totalLen;
                int seg = 0;
                while (seg < segCount - 1 && cumLen[seg + 1] < targetDist) {
                    seg++;
                }
                float segStart = cumLen[seg];
                float segLen = Math.max(0.001f, cumLen[seg + 1] - segStart);
                float u = Math.max(0.0f, Math.min(1.0f, (targetDist - segStart) / segLen));
                float[] a = conduitPath.get(seg);
                float[] b = conduitPath.get(seg + 1);
                float px = a[0] + (b[0] - a[0]) * u;
                float py = a[1] + (b[1] - a[1]) * u;
                float pz = a[2] + (b[2] - a[2]) * u;
                int pulseCol = 0xFF000000 | (TargetPaletteExtractor.colorAt(palette, pIdx) & 0xFFFFFF);
                drawBox(pose, vc, px - 0.11f, py - 0.11f, pz - 0.11f, px + 0.11f, py + 0.11f, pz + 0.11f, pulseCol);
            }
            return;
        }

        drawBeam(pose, vc, donX, donHelmetY, donZ, donX, bridgeY, donZ, 0.05f, beamCol);
        drawBeam(pose, vc, donX, bridgeY, donZ, recX, bridgeY, recZ, 0.055f, beamCol);
        drawBeam(pose, vc, recX, bridgeY, recZ, recX, recHelmetY, recZ, 0.05f, beamCol);

        if (!BioSpliceConfig.get().enableLiquidPulses) {
            return;
        }
        for (int pIdx = 0; pIdx < 6; pIdx++) {
            float frac = ((time * 0.85f) + pIdx * (1.0f / 6.0f)) % 1.0f;
            float px;
            float py;
            float pz;
            if (frac < 0.22f) {
                float u = frac / 0.22f;
                px = donX;
                py = donHelmetY + (bridgeY - donHelmetY) * u;
                pz = donZ;
            } else if (frac < 0.78f) {
                float u = (frac - 0.22f) / 0.56f;
                px = donX + (recX - donX) * u;
                py = bridgeY;
                pz = donZ + (recZ - donZ) * u;
            } else {
                float u = (frac - 0.78f) / 0.22f;
                px = recX;
                py = bridgeY + (recHelmetY - bridgeY) * u;
                pz = recZ;
            }
            int pulseCol = 0xFF000000 | (TargetPaletteExtractor.colorAt(palette, pIdx) & 0xFFFFFF);
            drawBox(pose, vc, px - 0.11f, py - 0.11f, pz - 0.11f, px + 0.11f, py + 0.11f, pz + 0.11f, pulseCol);
        }
    }

    private static void renderLiveGraftingAura(
            PoseStack.Pose pose, VertexConsumer vc,
            float cx, float cy, float cz,
            float frac, float time, int colRec, int colDon
    ) {
        float beamRadius = Math.max(0.08f, 0.28f * (1.0f - frac * 0.55f));
        drawBox(pose, vc, cx - beamRadius, cy, cz - beamRadius, cx + beamRadius, cy + 2.45f, cz + beamRadius, 0x7767E8F9);

        float ringR = 0.42f + frac * 0.78f;
        float ringY = cy + 0.25f + frac * 1.65f;
        int segs = 16;
        for (int i = 0; i < segs; i++) {
            double a0 = time * 1.8 + (i / (double) segs) * Math.PI * 2.0;
            double a1 = time * 1.8 + ((i + 1) / (double) segs) * Math.PI * 2.0;
            float x0 = cx + (float) Math.cos(a0) * ringR;
            float z0 = cz + (float) Math.sin(a0) * ringR;
            float x1 = cx + (float) Math.cos(a1) * ringR;
            float z1 = cz + (float) Math.sin(a1) * ringR;
            drawBeam(pose, vc, x0, ringY, z0, x1, ringY, z1, 0.04f, i % 2 == 0 ? colRec : colDon);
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
        int steps = Math.max(2, Math.min(18, (int) Math.ceil(len * 4.0f)));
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
        public boolean donorInLeftBay;
        public FusionStage stage = FusionStage.IDLE;
        public int stageTicks;
        public int lockEnd = BioFusionControllerBlockEntity.BASE_LOCK_TICKS;
        public int dissolutionEnd = BioFusionControllerBlockEntity.BASE_LOCK_TICKS + BioFusionControllerBlockEntity.BASE_DISSOLUTION_TICKS;
        public int transferEnd = BioFusionControllerBlockEntity.BASE_LOCK_TICKS + BioFusionControllerBlockEntity.BASE_DISSOLUTION_TICKS + BioFusionControllerBlockEntity.BASE_TRANSFER_TICKS;
        public int totalTicks = BioFusionControllerBlockEntity.BASE_LOCK_TICKS + BioFusionControllerBlockEntity.BASE_DISSOLUTION_TICKS + BioFusionControllerBlockEntity.BASE_TRANSFER_TICKS + BioFusionControllerBlockEntity.BASE_GRAFTING_TICKS;
        public float partialTicks;
        public int recipientColor = 0x22D3EE;
        public int donorColor = 0xF472B6;
        public int[] donorPalette = new int[]{0xFFF472B6, 0xFF38BDF8, 0xFFA855F7};
        public float leftRelX;
        public float leftRelY;
        public float leftRelZ;
        public float rightRelX;
        public float rightRelY;
        public float rightRelZ;
        public float leftHelmetRelY;
        public float rightHelmetRelY;
        public float bridgeRelY;
        public final List<float[]> leftArms = new ArrayList<>();
        public final List<float[]> rightArms = new ArrayList<>();
        public final List<float[]> airGapOffsets = new ArrayList<>();
        public final List<float[]> conduitPath = new ArrayList<>();
    }
}

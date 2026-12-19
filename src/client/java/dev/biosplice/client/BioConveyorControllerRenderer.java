package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.block.BioConveyorControllerBlock;
import dev.biosplice.block.BioConveyorControllerBlockEntity;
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

public final class BioConveyorControllerRenderer implements BlockEntityRenderer<BioConveyorControllerBlockEntity, BioConveyorControllerRenderer.ConveyorState> {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");

    public BioConveyorControllerRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public ConveyorState createRenderState() {
        return new ConveyorState();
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
            BioConveyorControllerBlockEntity be,
            ConveyorState state,
            float partialTicks,
            Vec3 cameraPos,
            ModelFeatureRenderer.CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(be, state, crumblingOverlay);
        state.structureValid = be.isStructureValid();
        state.stage = be.getStage();
        state.progress = be.getProgressRatio();
        state.squeezeProgress = be.getSqueezeProgress();
        state.accentColor = be.getAccentColor();
        state.facing = be.getBlockState().hasProperty(BioConveyorControllerBlock.FACING)
                ? be.getBlockState().getValue(BioConveyorControllerBlock.FACING)
                : Direction.NORTH;
        state.origin = be.getBlockPos();
        state.subjectRelX = (float) (be.getClientSubjectX() - be.getBlockPos().getX());
        state.subjectRelY = (float) (be.getClientSubjectY() - be.getBlockPos().getY());
        state.subjectRelZ = (float) (be.getClientSubjectZ() - be.getBlockPos().getZ());
        BlockPos left = be.getLeftArmPos();
        BlockPos right = be.getRightArmPos();
        if (left != null) {
            state.hasArms = true;
            state.leftArmX = left.getX() - be.getBlockPos().getX() + 0.5f;
            state.leftArmY = left.getY() - be.getBlockPos().getY() + 0.88f;
            state.leftArmZ = left.getZ() - be.getBlockPos().getZ() + 0.5f;
        } else {
            state.hasArms = false;
        }
        if (right != null) {
            state.rightArmX = right.getX() - be.getBlockPos().getX() + 0.5f;
            state.rightArmY = right.getY() - be.getBlockPos().getY() + 0.88f;
            state.rightArmZ = right.getZ() - be.getBlockPos().getZ() + 0.5f;
        } else {
            state.hasArms = false;
        }
    }

    @Override
    public void submit(ConveyorState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        if (!state.structureValid) {
            return;
        }
        Direction back = state.facing.getOpposite();
        float bx = back.getStepX();
        float bz = back.getStepZ();
        float px = state.facing.getClockWise().getStepX();
        float pz = state.facing.getClockWise().getStepZ();
        long now = System.currentTimeMillis();
        boolean active = state.stage != BioConveyorControllerBlockEntity.STAGE_IDLE;

        poseStack.pushPose();
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            float speed = active ? 0.0045f : 0.0012f;
            float offset = (now * speed) % 1.0f;
            int chevronColor = active ? 0xDD22D3EE : 0x7738BDF8;
            for (int i = 0; i < 6; i++) {
                float dist = 4.85f - ((i * 0.62f + offset * 0.62f) % 3.6f);
                if (dist < 1.35f || dist > 4.65f) {
                    continue;
                }
                float cx = 0.5f + bx * dist;
                float cz = 0.5f + bz * dist;
                drawOrientedBar(pose, vc, cx, 0.265f, cz, px * 0.30f, pz * 0.30f, bx * 0.045f, bz * 0.045f, 0.012f, chevronColor);
            }

            if (active && state.hasArms && (state.stage == BioConveyorControllerBlockEntity.STAGE_BEAM
                    || state.stage == BioConveyorControllerBlockEntity.STAGE_DISSOLVING)) {
                float pulse = 0.030f + 0.010f * (float) Math.sin(now * 0.025);
                int beamOuter = (state.accentColor & 0x00FFFFFF) | 0x99000000;
                int beamCore = 0xEECCFBFF;
                drawBeam(pose, vc, state.leftArmX, state.leftArmY, state.leftArmZ,
                        state.subjectRelX, state.subjectRelY, state.subjectRelZ, pulse, beamOuter);
                drawBeam(pose, vc, state.leftArmX, state.leftArmY, state.leftArmZ,
                        state.subjectRelX, state.subjectRelY, state.subjectRelZ, pulse * 0.45f, beamCore);
                drawBeam(pose, vc, state.rightArmX, state.rightArmY, state.rightArmZ,
                        state.subjectRelX, state.subjectRelY, state.subjectRelZ, pulse, beamOuter);
                drawBeam(pose, vc, state.rightArmX, state.rightArmY, state.rightArmZ,
                        state.subjectRelX, state.subjectRelY, state.subjectRelZ, pulse * 0.45f, beamCore);
            }

            float boothX = 0.5f + bx;
            float boothZ = 0.5f + bz;
            float portalX = 0.5f + bx * 1.98f;
            float portalZ = 0.5f + bz * 1.98f;
            int archColor = active ? 0xEE22D3EE : 0xAA0EA5E9;
            drawOrientedBar(pose, vc, portalX - px * 0.62f, 1.12f, portalZ - pz * 0.62f, px * 0.032f, pz * 0.032f, bx * 0.032f, bz * 0.032f, 0.86f, archColor);
            drawOrientedBar(pose, vc, portalX + px * 0.62f, 1.12f, portalZ + pz * 0.62f, px * 0.032f, pz * 0.032f, bx * 0.032f, bz * 0.032f, 0.86f, archColor);
            drawOrientedBar(pose, vc, portalX, 1.96f, portalZ, px * 0.65f, pz * 0.65f, bx * 0.032f, bz * 0.032f, 0.032f, archColor);

            int emitterColor = active ? 0xEE38BDF8 : 0x990EA5E9;
            drawOrientedBar(pose, vc, boothX, 1.96f, boothZ, px * 0.24f, pz * 0.24f, bx * 0.24f, bz * 0.24f, 0.055f, 0xEE0F172A);
            drawOrientedBar(pose, vc, boothX, 1.90f, boothZ, px * 0.16f, pz * 0.16f, bx * 0.16f, bz * 0.16f, 0.025f, emitterColor);

            float sq = state.squeezeProgress;
            float wallOff = 0.92f;
            float plateOff = 0.80f - 0.56f * sq;
            float lx = boothX - px * plateOff;
            float lz = boothZ - pz * plateOff;
            float rx = boothX + px * plateOff;
            float rz = boothZ + pz * plateOff;
            float lWallX = boothX - px * wallOff;
            float lWallZ = boothZ - pz * wallOff;
            float rWallX = boothX + px * wallOff;
            float rWallZ = boothZ + pz * wallOff;
            drawOrientedBar(pose, vc, lWallX, 1.05f, lWallZ, px * 0.07f, pz * 0.07f, bx * 0.22f, bz * 0.22f, 0.42f, 0xFF0F172A);
            drawOrientedBar(pose, vc, rWallX, 1.05f, rWallZ, px * 0.07f, pz * 0.07f, bx * 0.22f, bz * 0.22f, 0.42f, 0xFF0F172A);
            drawBeam(pose, vc, lWallX, 0.72f, lWallZ, lx, 0.72f, lz, 0.055f, 0xFF64748B);
            drawBeam(pose, vc, lWallX, 1.38f, lWallZ, lx, 1.38f, lz, 0.055f, 0xFF64748B);
            drawBeam(pose, vc, rWallX, 0.72f, rWallZ, rx, 0.72f, rz, 0.055f, 0xFF64748B);
            drawBeam(pose, vc, rWallX, 1.38f, rWallZ, rx, 1.38f, rz, 0.055f, 0xFF64748B);
            drawOrientedBar(pose, vc, lx, 1.05f, lz, px * 0.055f, pz * 0.055f, bx * 0.36f, bz * 0.36f, 0.62f, 0xEE1E293B);
            drawOrientedBar(pose, vc, rx, 1.05f, rz, px * 0.055f, pz * 0.055f, bx * 0.36f, bz * 0.36f, 0.62f, 0xEE1E293B);
            float glowOff = Math.max(0.18f, plateOff - 0.055f);
            int plateGlow = sq > 0.01f ? 0xEE22D3EE : 0x770EA5E9;
            drawOrientedBar(pose, vc, boothX - px * glowOff, 1.05f, boothZ - pz * glowOff, px * 0.016f, pz * 0.016f, bx * 0.32f, bz * 0.32f, 0.54f, plateGlow);
            drawOrientedBar(pose, vc, boothX + px * glowOff, 1.05f, boothZ + pz * glowOff, px * 0.016f, pz * 0.016f, bx * 0.32f, bz * 0.32f, 0.54f, plateGlow);

            if (state.stage == BioConveyorControllerBlockEntity.STAGE_BEAM) {
                drawBeam(pose, vc, boothX, 1.90f, boothZ, boothX, 0.26f, boothZ, 0.055f, 0x6622D3EE);
                drawBeam(pose, vc, boothX, 1.90f, boothZ, boothX, 0.26f, boothZ, 0.024f, 0xCCECFEFF);
            } else if (state.stage == BioConveyorControllerBlockEntity.STAGE_DISSOLVING) {
                float scanY = 0.30f + 1.55f * (0.5f + 0.5f * (float) Math.sin(now * 0.008));
                int fieldArgb = (state.accentColor & 0x00FFFFFF) | 0x38000000;
                int ringArgb = 0xCC67E8F9;
                drawBeam(pose, vc, boothX, 1.90f, boothZ, boothX, 0.26f, boothZ, 0.12f, 0x8810B981);
                drawBeam(pose, vc, boothX, 1.90f, boothZ, boothX, 0.26f, boothZ, 0.052f, 0xEEECFEFF);
                drawBox(pose, vc, boothX - 0.44f, 0.26f, boothZ - 0.44f, boothX + 0.44f, 1.90f, boothZ + 0.44f, fieldArgb);
                drawBox(pose, vc, boothX - 0.46f, scanY - 0.035f, boothZ - 0.46f, boothX + 0.46f, scanY + 0.035f, boothZ + 0.46f, ringArgb);
            }
        });
        poseStack.popPose();
    }

    private static void drawOrientedBar(
            PoseStack.Pose pose, VertexConsumer vc,
            float cx, float cy, float cz,
            float halfWx, float halfWz,
            float halfLx, float halfLz,
            float halfH, int argb
    ) {
        float x0 = cx - Math.abs(halfWx) - Math.abs(halfLx);
        float x1 = cx + Math.abs(halfWx) + Math.abs(halfLx);
        float z0 = cz - Math.abs(halfWz) - Math.abs(halfLz);
        float z1 = cz + Math.abs(halfWz) + Math.abs(halfLz);
        drawBox(pose, vc, x0, cy - halfH, z0, x1, cy + halfH, z1, argb);
    }

    private static void drawBeam(
            PoseStack.Pose pose, VertexConsumer vc,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float radius, int argb
    ) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        float dx = x1 - x0;
        float dy = y1 - y0;
        float dz = z1 - z0;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.001f) {
            return;
        }
        float ux = dx / len;
        float uy = dy / len;
        float uz = dz / len;
        float refX = Math.abs(uy) < 0.9f ? 0.0f : 1.0f;
        float refY = Math.abs(uy) < 0.9f ? 1.0f : 0.0f;
        float refZ = 0.0f;
        float sx = uy * refZ - uz * refY;
        float sy = uz * refX - ux * refZ;
        float sz = ux * refY - uy * refX;
        float slen = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
        sx = (sx / slen) * radius;
        sy = (sy / slen) * radius;
        sz = (sz / slen) * radius;
        float tx = (uy * sz - uz * sy);
        float ty = (uz * sx - ux * sz);
        float tz = (ux * sy - uy * sx);
        float tlen = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
        tx = (tx / tlen) * radius;
        ty = (ty / tlen) * radius;
        tz = (tz / tlen) * radius;

        quad(pose, vc, x0 - sx, y0 - sy, z0 - sz, x0 + sx, y0 + sy, z0 + sz,
                x1 + sx, y1 + sy, z1 + sz, x1 - sx, y1 - sy, z1 - sz, r, g, b, a, 0, 1, 0);
        quad(pose, vc, x0 + sx, y0 + sy, z0 + sz, x0 - sx, y0 - sy, z0 - sz,
                x1 - sx, y1 - sy, z1 - sz, x1 + sx, y1 + sy, z1 + sz, r, g, b, a, 0, -1, 0);
        quad(pose, vc, x0 - tx, y0 - ty, z0 - tz, x0 + tx, y0 + ty, z0 + tz,
                x1 + tx, y1 + ty, z1 + tz, x1 - tx, y1 - ty, z1 - tz, r, g, b, a, 1, 0, 0);
        quad(pose, vc, x0 + tx, y0 + ty, z0 + tz, x0 - tx, y0 - ty, z0 - tz,
                x1 - tx, y1 - ty, z1 - tz, x1 + tx, y1 + ty, z1 + tz, r, g, b, a, -1, 0, 0);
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

    public static final class ConveyorState extends BlockEntityRenderState {
        boolean structureValid;
        int stage;
        float progress;
        float squeezeProgress;
        int accentColor = 0xFF22D3EE;
        Direction facing = Direction.NORTH;
        BlockPos origin = BlockPos.ZERO;
        float subjectRelX;
        float subjectRelY;
        float subjectRelZ;
        boolean hasArms;
        float leftArmX;
        float leftArmY;
        float leftArmZ;
        float rightArmX;
        float rightArmY;
        float rightArmZ;
    }
}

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
        state.largeBooth = be.isLargeBooth();
        state.stage = be.getStage();
        state.progress = be.getProgressRatio();
        state.squeezeProgress = be.getSqueezeProgress();
        state.accentColor = be.getAccentColor();
        state.facing = be.getBlockState().hasProperty(BioConveyorControllerBlock.FACING)
                ? be.getBlockState().getValue(BioConveyorControllerBlock.FACING)
                : Direction.NORTH;
        state.trackDir = be.getTrackDirection() != null ? be.getTrackDirection() : state.facing.getOpposite();
        state.origin = be.getBlockPos();
        BlockPos boothCore = be.getBoothCorePos() != null
                ? be.getBoothCorePos()
                : be.getBlockPos().relative(state.trackDir, 1);
        state.boothRelX = boothCore.getX() - be.getBlockPos().getX() + 0.5f;
        state.boothRelY = boothCore.getY() - be.getBlockPos().getY();
        state.boothRelZ = boothCore.getZ() - be.getBlockPos().getZ() + 0.5f;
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
        Direction trackDir = state.trackDir != null ? state.trackDir : state.facing.getOpposite();
        float tx = trackDir.getStepX();
        float tz = trackDir.getStepZ();
        float sx = trackDir.getClockWise().getStepX();
        float sz = trackDir.getClockWise().getStepZ();
        long now = System.currentTimeMillis();
        boolean active = state.stage != BioConveyorControllerBlockEntity.STAGE_IDLE;

        float boothX = state.boothRelX;
        float boothY = state.boothRelY;
        float boothZ = state.boothRelZ;

        poseStack.pushPose();
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            float speed = active ? 0.0045f : 0.0014f;
            float offset = (now * speed) % 1.0f;
            int chevronColor = active ? 0xEE22D3EE : 0xAA38BDF8;
            for (int i = 0; i < 6; i++) {
                float dist = 3.95f - ((i * 0.62f + offset * 0.62f) % 3.6f);
                if (dist < 0.45f || dist > 3.75f) {
                    continue;
                }
                float cx = boothX + tx * dist;
                float cz = boothZ + tz * dist;
                float tipX = cx - tx * 0.14f;
                float tipZ = cz - tz * 0.14f;
                float leftWingX = cx + sx * 0.28f + tx * 0.10f;
                float leftWingZ = cz + sz * 0.28f + tz * 0.10f;
                float rightWingX = cx - sx * 0.28f + tx * 0.10f;
                float rightWingZ = cz - sz * 0.28f + tz * 0.10f;
                drawBeam(pose, vc, leftWingX, boothY + 0.272f, leftWingZ, tipX, boothY + 0.272f, tipZ, 0.028f, chevronColor);
                drawBeam(pose, vc, rightWingX, boothY + 0.272f, rightWingZ, tipX, boothY + 0.272f, tipZ, 0.028f, chevronColor);
            }

            float railStart = 1.55f;
            float railEnd = 4.25f;
            float railMid = (railStart + railEnd) * 0.5f;
            float railHalfLen = (railEnd - railStart) * 0.5f;
            float railCenterX = boothX + tx * railMid;
            float railCenterZ = boothZ + tz * railMid;
            int edgeGlow = active ? 0xDD22D3EE : 0x990EA5E9;
            int barrierGlass = active ? 0x4822D3EE : 0x2C38BDF8;
            for (int side : new int[]{-1, 1}) {
                float sideOff = side * 0.54f;
                float rx = railCenterX + sx * sideOff;
                float rz = railCenterZ + sz * sideOff;
                drawOrientedBar(pose, vc, rx, boothY + 0.29f, rz, sx * 0.025f, sz * 0.025f, tx * railHalfLen, tz * railHalfLen, 0.025f, edgeGlow);
                drawOrientedBar(pose, vc, rx, boothY + 0.64f, rz, sx * 0.016f, sz * 0.016f, tx * railHalfLen, tz * railHalfLen, 0.30f, barrierGlass);
                drawOrientedBar(pose, vc, rx, boothY + 0.96f, rz, sx * 0.032f, sz * 0.032f, tx * railHalfLen, tz * railHalfLen, 0.028f, 0xFF0F172A);
                drawOrientedBar(pose, vc, rx, boothY + 0.99f, rz, sx * 0.020f, sz * 0.020f, tx * railHalfLen, tz * railHalfLen, 0.012f, edgeGlow);
                for (float pDist : new float[]{1.68f, 2.52f, 3.36f, 4.18f}) {
                    float px = boothX + tx * pDist + sx * sideOff;
                    float pz = boothZ + tz * pDist + sz * sideOff;
                    drawOrientedBar(pose, vc, px, boothY + 0.62f, pz, sx * 0.048f, sz * 0.048f, tx * 0.048f, tz * 0.048f, 0.36f, 0xFF0F172A);
                    drawOrientedBar(pose, vc, px, boothY + 0.99f, pz, sx * 0.055f, sz * 0.055f, tx * 0.055f, tz * 0.055f, 0.022f, edgeGlow);
                }
            }

            int padGlow = active ? 0xEE22D3EE : 0x9938BDF8;
            drawOrientedBar(pose, vc, boothX, boothY + 0.258f, boothZ, sx * 0.42f, sz * 0.42f, tx * 0.42f, tz * 0.42f, 0.008f, padGlow);
            drawOrientedBar(pose, vc, boothX, boothY + 0.264f, boothZ, sx * 0.26f, sz * 0.26f, tx * 0.26f, tz * 0.26f, 0.008f, 0xFF0F172A);

            if (state.largeBooth) {
                float stair1X = boothX + tx * 4.62f;
                float stair1Z = boothZ + tz * 4.62f;
                float stair2X = boothX + tx * 4.96f;
                float stair2Z = boothZ + tz * 4.96f;
                drawOrientedBar(pose, vc, stair1X, boothY + 0.14f, stair1Z, sx * 0.56f, sz * 0.56f, tx * 0.18f, tz * 0.18f, 0.14f, 0xFF0F172A);
                drawOrientedBar(pose, vc, stair1X, boothY + 0.285f, stair1Z, sx * 0.44f, sz * 0.44f, tx * 0.05f, tz * 0.05f, 0.014f, 0xCC22D3EE);
                drawOrientedBar(pose, vc, stair2X, boothY + 0.07f, stair2Z, sx * 0.56f, sz * 0.56f, tx * 0.16f, tz * 0.16f, 0.07f, 0xFF1E293B);
                drawOrientedBar(pose, vc, stair2X, boothY + 0.145f, stair2Z, sx * 0.44f, sz * 0.44f, tx * 0.05f, tz * 0.05f, 0.014f, 0xAA38BDF8);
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

            float portalDist = state.largeBooth ? 1.50f : 0.98f;
            float portalHalfW = state.largeBooth ? 1.50f : 0.62f;
            float portalTopY = state.largeBooth ? (boothY + 2.98f) : (boothY + 1.96f);
            float portalMidY = (boothY + 0.26f + portalTopY) * 0.5f;
            float portalHalfH = (portalTopY - (boothY + 0.26f)) * 0.5f;
            float portalX = boothX + tx * portalDist;
            float portalZ = boothZ + tz * portalDist;
            int archColor = active ? 0xFF22D3EE : 0xCC0EA5E9;
            float archThick = state.largeBooth ? 0.052f : 0.036f;
            float frameThick = state.largeBooth ? 0.11f : 0.075f;
            drawOrientedBar(pose, vc, portalX - sx * (portalHalfW + 0.05f), portalMidY, portalZ - sz * (portalHalfW + 0.05f),
                    sx * frameThick, sz * frameThick, tx * frameThick, tz * frameThick, portalHalfH + 0.04f, 0xFF0F172A);
            drawOrientedBar(pose, vc, portalX + sx * (portalHalfW + 0.05f), portalMidY, portalZ + sz * (portalHalfW + 0.05f),
                    sx * frameThick, sz * frameThick, tx * frameThick, tz * frameThick, portalHalfH + 0.04f, 0xFF0F172A);
            drawOrientedBar(pose, vc, portalX, portalTopY + 0.05f, portalZ,
                    sx * (portalHalfW + frameThick + 0.06f), sz * (portalHalfW + frameThick + 0.06f), tx * frameThick, tz * frameThick, frameThick, 0xFF0F172A);
            drawOrientedBar(pose, vc, portalX - sx * portalHalfW, portalMidY, portalZ - sz * portalHalfW,
                    sx * archThick, sz * archThick, tx * archThick, tz * archThick, portalHalfH, archColor);
            drawOrientedBar(pose, vc, portalX + sx * portalHalfW, portalMidY, portalZ + sz * portalHalfW,
                    sx * archThick, sz * archThick, tx * archThick, tz * archThick, portalHalfH, archColor);
            drawOrientedBar(pose, vc, portalX, portalTopY, portalZ,
                    sx * (portalHalfW + archThick), sz * (portalHalfW + archThick), tx * archThick, tz * archThick, archThick, archColor);
            float braceLen = state.largeBooth ? 0.42f : 0.22f;
            drawBeam(pose, vc,
                    portalX - sx * portalHalfW, portalTopY - braceLen, portalZ - sz * portalHalfW,
                    portalX - sx * (portalHalfW - braceLen), portalTopY, portalZ - sz * (portalHalfW - braceLen),
                    0.038f, archColor);
            drawBeam(pose, vc,
                    portalX + sx * portalHalfW, portalTopY - braceLen, portalZ + sz * portalHalfW,
                    portalX + sx * (portalHalfW - braceLen), portalTopY, portalZ + sz * (portalHalfW - braceLen),
                    0.038f, archColor);
            float sweepFrac = 0.5f + 0.5f * (float) Math.sin(now * (active ? 0.006 : 0.002));
            float scanLineY = (boothY + 0.34f) + (portalTopY - (boothY + 0.42f)) * sweepFrac;
            drawBeam(pose, vc,
                    portalX - sx * (portalHalfW - 0.06f), scanLineY, portalZ - sz * (portalHalfW - 0.06f),
                    portalX + sx * (portalHalfW - 0.06f), scanLineY, portalZ + sz * (portalHalfW - 0.06f),
                    active ? 0.022f : 0.012f, active ? 0xCC67E8F9 : 0x5522D3EE);

            float ceilY = state.largeBooth ? (boothY + 2.96f) : (boothY + 1.96f);
            int emitterColor = active ? 0xFF67E8F9 : 0xCC0EA5E9;
            drawOrientedBar(pose, vc, boothX, ceilY, boothZ, sx * 0.48f, sz * 0.48f, tx * 0.48f, tz * 0.48f, 0.06f, 0xFF0F172A);
            drawOrientedBar(pose, vc, boothX, ceilY - 0.055f, boothZ, sx * 0.36f, sz * 0.36f, tx * 0.36f, tz * 0.36f, 0.025f, 0xCC164E63);
            drawOrientedBar(pose, vc, boothX, ceilY - 0.085f, boothZ, sx * 0.22f, sz * 0.22f, tx * 0.22f, tz * 0.22f, 0.028f, emitterColor);

            float sq = state.squeezeProgress;
            float wallOff = state.largeBooth ? 1.42f : 0.92f;
            float plateOff = state.largeBooth ? (1.14f - 0.88f * sq) : (0.80f - 0.56f * sq);
            float pressMidY = state.largeBooth ? (boothY + 1.22f) : (boothY + 1.05f);
            float pressHalfH = state.largeBooth ? 0.72f : 0.62f;
            float rodLowY = pressMidY - pressHalfH * 0.52f;
            float rodHighY = pressMidY + pressHalfH * 0.52f;
            float lx = boothX - sx * plateOff;
            float lz = boothZ - sz * plateOff;
            float rx = boothX + sx * plateOff;
            float rz = boothZ + sz * plateOff;
            float lWallX = boothX - sx * wallOff;
            float lWallZ = boothZ - sz * wallOff;
            float rWallX = boothX + sx * wallOff;
            float rWallZ = boothZ + sz * wallOff;
            drawOrientedBar(pose, vc, lWallX, pressMidY, lWallZ, sx * 0.08f, sz * 0.08f, tx * 0.28f, tz * 0.28f, pressHalfH * 0.72f, 0xFF0F172A);
            drawOrientedBar(pose, vc, rWallX, pressMidY, rWallZ, sx * 0.08f, sz * 0.08f, tx * 0.28f, tz * 0.28f, pressHalfH * 0.72f, 0xFF0F172A);
            drawBeam(pose, vc, lWallX, rodLowY, lWallZ, lx, rodLowY, lz, 0.062f, 0xFF64748B);
            drawBeam(pose, vc, lWallX, rodHighY, lWallZ, lx, rodHighY, lz, 0.062f, 0xFF64748B);
            drawBeam(pose, vc, rWallX, rodLowY, rWallZ, rx, rodLowY, rz, 0.062f, 0xFF64748B);
            drawBeam(pose, vc, rWallX, rodHighY, rWallZ, rx, rodHighY, rz, 0.062f, 0xFF64748B);
            drawOrientedBar(pose, vc, lx, pressMidY, lz, sx * 0.06f, sz * 0.06f, tx * 0.40f, tz * 0.40f, pressHalfH, 0xEE1E293B);
            drawOrientedBar(pose, vc, rx, pressMidY, rz, sx * 0.06f, sz * 0.06f, tx * 0.40f, tz * 0.40f, pressHalfH, 0xEE1E293B);
            float glowOff = Math.max(0.18f, plateOff - 0.06f);
            int plateGlow = sq > 0.01f ? 0xEE22D3EE : 0x880EA5E9;
            drawOrientedBar(pose, vc, boothX - sx * glowOff, pressMidY, boothZ - sz * glowOff, sx * 0.018f, sz * 0.018f, tx * 0.36f, tz * 0.36f, pressHalfH * 0.88f, plateGlow);
            drawOrientedBar(pose, vc, boothX + sx * glowOff, pressMidY, boothZ + sz * glowOff, sx * 0.018f, sz * 0.018f, tx * 0.36f, tz * 0.36f, pressHalfH * 0.88f, plateGlow);

            float beamTopY = ceilY - 0.06f;
            float beamBotY = boothY + 0.26f;
            if (state.stage == BioConveyorControllerBlockEntity.STAGE_BEAM) {
                drawBeam(pose, vc, boothX, beamTopY, boothZ, boothX, beamBotY, boothZ, 0.065f, 0x6622D3EE);
                drawBeam(pose, vc, boothX, beamTopY, boothZ, boothX, beamBotY, boothZ, 0.028f, 0xCCECFEFF);
            } else if (state.stage == BioConveyorControllerBlockEntity.STAGE_DISSOLVING) {
                float spanY = Math.max(0.5f, beamTopY - beamBotY - 0.08f);
                float scanY = beamBotY + 0.04f + spanY * (0.5f + 0.5f * (float) Math.sin(now * 0.008));
                int fieldArgb = (state.accentColor & 0x00FFFFFF) | 0x38000000;
                int ringArgb = 0xCC67E8F9;
                float fieldHalf = state.largeBooth ? 0.56f : 0.44f;
                drawBeam(pose, vc, boothX, beamTopY, boothZ, boothX, beamBotY, boothZ, 0.14f, 0x8810B981);
                drawBeam(pose, vc, boothX, beamTopY, boothZ, boothX, beamBotY, boothZ, 0.058f, 0xEEECFEFF);
                drawBox(pose, vc, boothX - fieldHalf, beamBotY, boothZ - fieldHalf, boothX + fieldHalf, beamTopY, boothZ + fieldHalf, fieldArgb);
                drawBox(pose, vc, boothX - fieldHalf - 0.02f, scanY - 0.035f, boothZ - fieldHalf - 0.02f, boothX + fieldHalf + 0.02f, scanY + 0.035f, boothZ + fieldHalf + 0.02f, ringArgb);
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
        boolean largeBooth;
        int stage;
        float progress;
        float squeezeProgress;
        int accentColor = 0xFF22D3EE;
        Direction facing = Direction.NORTH;
        Direction trackDir = Direction.SOUTH;
        BlockPos origin = BlockPos.ZERO;
        float boothRelX;
        float boothRelY;
        float boothRelZ;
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

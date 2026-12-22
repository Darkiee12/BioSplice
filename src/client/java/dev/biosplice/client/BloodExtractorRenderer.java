package dev.biosplice.client;

import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.block.BioPipeBlock;
import dev.biosplice.block.BloodExtractorBlock;
import dev.biosplice.block.BloodExtractorBlockEntity;
import dev.biosplice.block.CloneVatControllerBlock;
import dev.biosplice.block.CloneVatIntakeBlock;
import dev.biosplice.block.LabCasingBlock;
import dev.biosplice.block.PerfusionReservoirBlock;
import dev.biosplice.block.PerfusionTubingBlock;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerModel;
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
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

public final class BloodExtractorRenderer implements BlockEntityRenderer<BloodExtractorBlockEntity, BloodExtractorRenderer.ExtractorState> {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");

    private sealed interface ArmSkinState permits ArmSkinState.Hidden, ArmSkinState.Visible {
        enum Hidden implements ArmSkinState { INSTANCE }
        record Visible(Identifier texture, boolean slimArm, boolean showSleeve, float hurtProgress) implements ArmSkinState {}
    }

    private final PlayerModel classicModel;
    private final PlayerModel slimModel;

    public BloodExtractorRenderer(BlockEntityRendererProvider.Context context) {
        this.classicModel = new PlayerModel(context.bakeLayer(ModelLayers.PLAYER), false);
        this.slimModel = new PlayerModel(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
    }

    @Override
    public ExtractorState createRenderState() {
        return new ExtractorState();
    }

    @Override
    public void extractRenderState(
            BloodExtractorBlockEntity be,
            ExtractorState state,
            float partialTicks,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(be, state, crumblingOverlay);
        state.hasVial = be.hasVial();
        state.purity = be.currentPurity();
        state.locked = be.isLocked();
        state.facing = be.getBlockState().hasProperty(BloodExtractorBlock.FACING)
                ? be.getBlockState().getValue(BloodExtractorBlock.FACING)
                : Direction.NORTH;
        state.rearConnected = isRearAttached(be, state.facing);
        Minecraft mc = Minecraft.getInstance();
        boolean showArm = state.locked
                && ClientMorphState.isBloodExtractorLocked()
                && mc.player instanceof LocalPlayer
                && mc.options instanceof Options opts
                && opts.getCameraType().isFirstPerson()
                && be.getBlockPos().distToCenterSqr(mc.player.position()) < 6.25;
        if (showArm && mc.player instanceof LocalPlayer lp && mc.options instanceof Options opts) {
            PlayerSkin skin = lp.getSkin();
            float hurt = lp.hurtTime > 0
                    ? lp.hurtTime / (float) Math.max(1, lp.hurtDuration)
                    : 0.0f;
            state.armSkin = new ArmSkinState.Visible(
                    skin.body().texturePath(),
                    skin.model() == PlayerModelType.SLIM,
                    opts.isModelPartEnabled(PlayerModelPart.RIGHT_SLEEVE),
                    hurt
            );
        } else {
            state.armSkin = ArmSkinState.Hidden.INSTANCE;
        }
    }

    private static boolean isRearAttached(BloodExtractorBlockEntity be, Direction facing) {
        if (!(be.getLevel() instanceof Level lvl)) {
            return false;
        }
        Block rear = lvl.getBlockState(be.getBlockPos().relative(facing.getOpposite())).getBlock();
        return rear instanceof PerfusionTubingBlock
                || rear instanceof BioPipeBlock
                || rear instanceof PerfusionReservoirBlock
                || rear instanceof CloneVatControllerBlock
                || rear instanceof CloneVatIntakeBlock
                || rear instanceof LabCasingBlock;
    }

    @Override
    public void submit(ExtractorState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        poseStack.pushPose();
        poseStack.translate(0.5, 0.0, 0.5);
        float yDeg = switch (state.facing) {
            case SOUTH -> 180.0f;
            case WEST -> 90.0f;
            case EAST -> 270.0f;
            default -> 0.0f;
        };
            ClientRenderMath.rotateYDeg(poseStack, yDeg);
            long now = System.currentTimeMillis();
            float pulse = state.locked ? (float) Math.abs(Math.sin(now / 220.0)) : 0.0f;

            if (state.armSkin instanceof ArmSkinState.Visible(Identifier skinTex, boolean slimArm, boolean showSleeve, float hurtProgress)) {
                PlayerModel model = slimArm ? this.slimModel : this.classicModel;
                model.rightArm.resetPose();
                model.rightArm.setPos(0.0f, 0.0f, 0.0f);
                model.rightArm.visible = true;
                model.rightSleeve.resetPose();
                model.rightSleeve.visible = showSleeve;

                float flinch = hurtProgress > 0.0f
                        ? (float) Math.sin(hurtProgress * Math.PI) * 0.014f
                        : 0.0f;
                float tremble = (float) Math.sin(now / 55.0) * 0.004f;
                poseStack.pushPose();
                poseStack.translate(tremble, 1.135f + flinch, -0.46f);
                ClientRenderMath.rotateXDeg(poseStack, 92.0f);
                poseStack.scale(0.92f, 1.05f, 0.72f);
                poseStack.translate(slimArm ? 0.03125f : 0.0625f, 0.0f, 0.0f);
                collector.submitModelPart(
                        model.rightArm,
                        poseStack,
                        RenderTypes.entityTranslucent(skinTex),
                        state.lightCoords,
                        OverlayTexture.NO_OVERLAY,
                        null
                );
                poseStack.popPose();
            }

            collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
                drawBox(pose, vc, -0.22f, 0.77f, 0.19f, 0.22f, 0.80f, 0.24f, state.locked ? 0xCCEF4444 : 0x9922D3EE);
                drawBox(pose, vc, -0.055f, 0.75f, -0.075f, 0.055f, 0.82f, 0.035f, 0xFF334155);
                drawBox(pose, vc, -0.022f, 0.70f, -0.042f, 0.022f, 0.75f, 0.002f, state.locked ? 0xFFEE2222 : 0xFF94A3B8);

                if (state.hasVial) {
                    drawBox(pose, vc, -0.11f, 0.25f, -0.13f, 0.11f, 0.30f, 0.09f, 0xFF1E293B);
                    drawBox(pose, vc, -0.09f, 0.30f, -0.11f, 0.09f, 0.315f, 0.07f, 0xAA22D3EE);
                    if (state.purity > 0) {
                        float fillRatio = Math.max(0.06f, Math.min(1.0f, state.purity / 100.0f));
                        float liquidTop = 0.325f + fillRatio * 0.295f;
                        drawBox(pose, vc, -0.064f, 0.325f, -0.084f, 0.064f, liquidTop, 0.044f, 0xEEEF4444);
                    }
                    drawBox(pose, vc, -0.084f, 0.315f, -0.104f, 0.084f, 0.64f, 0.064f, 0x55E0F2FE);
                    drawBox(pose, vc, -0.052f, 0.64f, -0.072f, 0.052f, 0.685f, 0.032f, 0xFF475569);
                    drawBox(pose, vc, -0.066f, 0.685f, -0.086f, 0.066f, 0.715f, 0.046f, 0xFF94A3B8);
                    if (state.locked) {
                        float dropPhase = ((now % 620L) / 620.0f);
                        float dropY = 0.69f - dropPhase * 0.28f;
                        drawBox(pose, vc, -0.014f, dropY - 0.025f, -0.034f, 0.014f, dropY, -0.006f, 0xFFEE2222);
                    }
                } else {
                    drawBox(pose, vc, -0.095f, 0.25f, -0.115f, 0.095f, 0.33f, 0.075f, 0xFF1E293B);
                    drawBox(pose, vc, -0.125f, 0.33f, -0.145f, 0.125f, 0.42f, 0.105f, 0x55E0F2FE);
                    drawBox(pose, vc, -0.135f, 0.415f, -0.155f, 0.135f, 0.435f, 0.115f, 0xFF334155);
                    if (state.locked) {
                        float poolH = 0.35f + pulse * 0.045f;
                        drawBox(pose, vc, -0.10f, 0.335f, -0.12f, 0.10f, poolH, 0.08f, 0xEEEF4444);
                        for (int i = 0; i < 2; i++) {
                            float phase = (((now + i * 320L) % 640L) / 640.0f);
                            float dropY = 0.695f - phase * phase * 0.31f;
                            drawBox(pose, vc, -0.016f, dropY - 0.032f, -0.036f, 0.016f, dropY, -0.004f, 0xFFEE2222);
                        }
                    } else if (state.rearConnected) {
                        drawBox(pose, vc, -0.085f, 0.335f, -0.105f, 0.085f, 0.355f, 0.065f, 0x77B91C1C);
                    }
                    drawBox(pose, vc, -0.055f, 0.445f, 0.08f, 0.055f, 0.555f, 0.48f, 0x66E0F2FE);
                    int drainCore = state.locked ? 0xEEEF4444 : (state.rearConnected ? 0x66DC2626 : 0x4464748B);
                    drawBox(pose, vc, -0.030f, 0.470f, 0.08f, 0.030f, 0.530f, 0.48f, drainCore);
                    if (state.locked) {
                        float flowZ = 0.10f + ((now % 520L) / 520.0f) * 0.34f;
                        drawBox(pose, vc, -0.036f, 0.464f, flowZ, 0.036f, 0.536f, flowZ + 0.06f, 0xFFFF3333);
                    }
                    drawBox(pose, vc, -0.045f, 0.33f, 0.05f, 0.045f, 0.50f, 0.11f, 0x55E0F2FE);
                    drawBox(pose, vc, -0.025f, 0.35f, 0.065f, 0.025f, 0.50f, 0.095f, drainCore);
                }

                drawBox(pose, vc, -0.245f, 0.255f, -0.355f, 0.245f, 0.805f, -0.340f, 0x28B8F2FF);

                if (state.rearConnected) {
                    drawBox(pose, vc, -0.145f, 0.355f, 0.48f, 0.145f, 0.645f, 0.54f, 0xFF334155);
                    drawBox(pose, vc, -0.115f, 0.385f, 0.495f, 0.115f, 0.615f, 0.555f, state.locked ? 0xEEEF4444 : 0xAA22D3EE);
                }

                drawBox(pose, vc, -0.20f, 0.94f, -0.40f, 0.20f, 1.00f, 0.14f, 0xFF1E293B);
                drawBox(pose, vc, -0.15f, 1.00f, -0.38f, 0.15f, 1.025f, 0.12f, 0xFF334155);
                drawBox(pose, vc, -0.21f, 0.955f, -0.40f, -0.185f, 0.99f, 0.14f, 0xCC22D3EE);
                drawBox(pose, vc, 0.185f, 0.955f, -0.40f, 0.21f, 0.99f, 0.14f, 0xCC22D3EE);

                float clampClose = state.locked ? 0.0f : 0.065f;
                drawBox(pose, vc, -0.18f - clampClose, 1.01f, -0.32f, -0.135f - clampClose, 1.18f, -0.24f, 0xFF475569);
                drawBox(pose, vc, 0.135f + clampClose, 1.01f, -0.32f, 0.18f + clampClose, 1.18f, -0.24f, 0xFF475569);
                drawBox(pose, vc, -0.17f - clampClose, 1.16f, -0.32f, 0.17f + clampClose, 1.195f, -0.24f, state.locked ? 0xDD22D3EE : 0xFF334155);

                drawBox(pose, vc, -0.18f - clampClose, 1.01f, -0.04f, -0.135f - clampClose, 1.18f, 0.04f, 0xFF475569);
                drawBox(pose, vc, 0.135f + clampClose, 1.01f, -0.04f, 0.18f + clampClose, 1.18f, 0.04f, 0xFF475569);
                drawBox(pose, vc, -0.17f - clampClose, 1.16f, -0.04f, 0.17f + clampClose, 1.195f, 0.04f, state.locked ? 0xDD22D3EE : 0xFF334155);

                drawBox(pose, vc, -0.265f, 0.94f, -0.18f, -0.20f, 1.36f, -0.10f, 0xFF1E293B);
                drawBox(pose, vc, -0.23f, 1.30f, -0.18f, 0.05f, 1.36f, -0.10f, 0xFF334155);
                drawBox(pose, vc, -0.275f, 1.31f, -0.185f, -0.19f, 1.35f, -0.095f, 0xDD22D3EE);

                float drop = state.locked ? 0.08f + pulse * 0.035f : 0.0f;
                float barrelBottom = 1.18f - drop;
                float barrelTop = 1.31f - drop;
                drawBox(pose, vc, -0.042f, barrelBottom, -0.182f, 0.042f, barrelTop, -0.098f, 0x66E0F2FE);
                if (state.locked) {
                    drawBox(pose, vc, -0.028f, barrelBottom + 0.01f, -0.168f, 0.028f, barrelTop - 0.015f, -0.112f, 0xEEEF4444);
                }
                drawBox(pose, vc, -0.011f, barrelBottom - 0.11f, -0.151f, 0.011f, barrelBottom, -0.129f, state.locked ? 0xFFEF4444 : 0xFFCBD5E1);

                int tubeShell = 0x55E0F2FE;
                int tubeCore = state.locked ? 0xEEEF4444 : 0x4494A3B8;
                drawBox(pose, vc, -0.020f, barrelTop, -0.160f, 0.020f, 1.41f, -0.120f, tubeShell);
                drawBox(pose, vc, -0.011f, barrelTop, -0.151f, 0.011f, 1.40f, -0.129f, tubeCore);
                drawBox(pose, vc, -0.020f, 1.37f, -0.160f, 0.020f, 1.41f, 0.00f, tubeShell);
                drawBox(pose, vc, -0.011f, 1.38f, -0.151f, 0.011f, 1.40f, -0.01f, tubeCore);
                drawBox(pose, vc, -0.020f, 0.82f, -0.040f, 0.020f, 1.41f, 0.00f, tubeShell);
                drawBox(pose, vc, -0.011f, 0.82f, -0.031f, 0.011f, 1.40f, -0.009f, tubeCore);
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
        boolean hasVial;
        int purity;
        boolean locked;
        boolean rearConnected;
        Direction facing = Direction.NORTH;
        ArmSkinState armSkin = ArmSkinState.Hidden.INSTANCE;
    }
}

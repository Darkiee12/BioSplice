package dev.biosplice.client;

import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.block.BloodExtractorBlock;
import dev.biosplice.block.BloodExtractorBlockEntity;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.Minecraft;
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
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public final class BloodExtractorRenderer implements BlockEntityRenderer<BloodExtractorBlockEntity, BloodExtractorRenderer.ExtractorState> {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");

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
        Minecraft mc = Minecraft.getInstance();
        boolean showArm = state.locked
                && ClientMorphState.isBloodExtractorLocked()
                && mc.player instanceof LocalPlayer
                && mc.options != null
                && mc.options.getCameraType().isFirstPerson()
                && be.getBlockPos().distToCenterSqr(mc.player.position()) < 6.25;
        state.showFirstPersonArm = showArm;
        if (showArm && mc.player instanceof LocalPlayer) {
            PlayerSkin skin = mc.player.getSkin();
            state.playerSkin = skin.body().texturePath();
            state.slimArm = skin.model() == PlayerModelType.SLIM;
            state.showSleeve = mc.options.isModelPartEnabled(PlayerModelPart.RIGHT_SLEEVE);
            state.hurtProgress = mc.player.hurtTime > 0
                    ? mc.player.hurtTime / (float) Math.max(1, mc.player.hurtDuration)
                    : 0.0f;
        } else {
            state.playerSkin = null;
            state.hurtProgress = 0.0f;
        }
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

        if (state.showFirstPersonArm && state.playerSkin != null) {
            PlayerModel model = state.slimArm ? this.slimModel : this.classicModel;
            model.rightArm.resetPose();
            model.rightArm.setPos(0.0f, 0.0f, 0.0f);
            model.rightArm.visible = true;
            model.rightSleeve.resetPose();
            model.rightSleeve.visible = state.showSleeve;

            float flinch = state.hurtProgress > 0.0f
                    ? (float) Math.sin(state.hurtProgress * Math.PI) * 0.014f
                    : 0.0f;
            float tremble = (float) Math.sin(now / 55.0) * 0.004f;
            poseStack.pushPose();
            poseStack.translate(tremble, 1.155f + flinch, -0.50f);
            ClientRenderMath.rotateXDeg(poseStack, 92.0f);
            poseStack.scale(0.92f, 1.05f, 0.72f);
            poseStack.translate(state.slimArm ? 0.03125f : 0.0625f, 0.0f, 0.0f);
            collector.submitModelPart(
                    model.rightArm,
                    poseStack,
                    RenderTypes.entityTranslucent(state.playerSkin),
                    state.lightCoords,
                    OverlayTexture.NO_OVERLAY,
                    null
            );
            poseStack.popPose();
        }

        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            drawBox(pose, vc, -0.22f, 0.96f, -0.44f, 0.22f, 1.04f, 0.10f, 0xFF1E293B);
            drawBox(pose, vc, -0.17f, 1.04f, -0.42f, 0.17f, 1.07f, 0.08f, 0xFF334155);
            drawBox(pose, vc, -0.23f, 0.98f, -0.44f, -0.20f, 1.02f, 0.10f, 0xCC22D3EE);
            drawBox(pose, vc, 0.20f, 0.98f, -0.44f, 0.23f, 1.02f, 0.10f, 0xCC22D3EE);

            float clampClose = state.locked ? 0.0f : 0.07f;
            drawBox(pose, vc, -0.20f - clampClose, 1.05f, -0.35f, -0.15f - clampClose, 1.23f, -0.27f, 0xFF475569);
            drawBox(pose, vc, 0.15f + clampClose, 1.05f, -0.35f, 0.20f + clampClose, 1.23f, -0.27f, 0xFF475569);
            drawBox(pose, vc, -0.19f - clampClose, 1.21f, -0.35f, 0.19f + clampClose, 1.25f, -0.27f, state.locked ? 0xDD22D3EE : 0xFF334155);

            drawBox(pose, vc, -0.20f - clampClose, 1.05f, -0.05f, -0.15f - clampClose, 1.23f, 0.03f, 0xFF475569);
            drawBox(pose, vc, 0.15f + clampClose, 1.05f, -0.05f, 0.20f + clampClose, 1.23f, 0.03f, 0xFF475569);
            drawBox(pose, vc, -0.19f - clampClose, 1.21f, -0.05f, 0.19f + clampClose, 1.25f, 0.03f, state.locked ? 0xDD22D3EE : 0xFF334155);

            drawBox(pose, vc, -0.28f, 0.98f, -0.20f, -0.21f, 1.46f, -0.12f, 0xFF1E293B);
            drawBox(pose, vc, -0.24f, 1.40f, -0.20f, 0.05f, 1.46f, -0.12f, 0xFF334155);
            drawBox(pose, vc, -0.29f, 1.41f, -0.205f, -0.20f, 1.45f, -0.115f, 0xDD22D3EE);

            float drop = state.locked ? 0.09f + pulse * 0.04f : 0.0f;
            float barrelBottom = 1.25f - drop;
            float barrelTop = 1.40f - drop;
            drawBox(pose, vc, -0.045f, barrelBottom, -0.205f, 0.045f, barrelTop, -0.115f, 0x66E0F2FE);
            if (state.locked) {
                drawBox(pose, vc, -0.030f, barrelBottom + 0.01f, -0.190f, 0.030f, barrelTop - 0.02f, -0.130f, 0xEEEF4444);
            }
            drawBox(pose, vc, -0.012f, barrelBottom - 0.12f, -0.172f, 0.012f, barrelBottom, -0.148f, state.locked ? 0xFFEF4444 : 0xFFCBD5E1);

            int tubeShell = 0x55E0F2FE;
            int tubeCore = state.locked ? 0xEEEF4444 : 0x4494A3B8;
            drawBox(pose, vc, -0.022f, barrelTop, -0.182f, 0.022f, 1.56f, -0.138f, tubeShell);
            drawBox(pose, vc, -0.012f, barrelTop, -0.172f, 0.012f, 1.55f, -0.148f, tubeCore);

            drawBox(pose, vc, -0.022f, 1.52f, -0.182f, 0.022f, 1.564f, 0.362f, tubeShell);
            drawBox(pose, vc, -0.012f, 1.53f, -0.172f, 0.012f, 1.554f, 0.352f, tubeCore);

            float downBottom = state.hasVial ? 1.46f : 1.12f;
            drawBox(pose, vc, -0.022f, downBottom, 0.318f, 0.022f, 1.56f, 0.362f, tubeShell);
            drawBox(pose, vc, -0.012f, downBottom, 0.328f, 0.012f, 1.55f, 0.352f, tubeCore);

            if (state.hasVial) {
                drawBox(pose, vc, -0.12f, 0.98f, 0.23f, 0.12f, 1.04f, 0.45f, 0xFF1E293B);
                if (state.purity > 0) {
                    float fillRatio = Math.max(0.06f, Math.min(1.0f, state.purity / 100.0f));
                    float liquidTop = 1.06f + fillRatio * 0.34f;
                    drawBox(pose, vc, -0.072f, 1.06f, 0.268f, 0.072f, liquidTop, 0.412f, 0xEEEF4444);
                }
                drawBox(pose, vc, -0.092f, 1.04f, 0.248f, 0.092f, 1.42f, 0.432f, 0x55E0F2FE);
                drawBox(pose, vc, -0.058f, 1.42f, 0.282f, 0.058f, 1.47f, 0.398f, 0xFF475569);
                drawBox(pose, vc, -0.072f, 1.47f, 0.268f, 0.072f, 1.50f, 0.412f, 0xFF94A3B8);
            } else {
                drawBox(pose, vc, -0.10f, 0.98f, 0.26f, 0.10f, 1.14f, 0.44f, 0xFF1E293B);
                drawBox(pose, vc, -0.06f, 1.14f, 0.30f, 0.06f, 1.18f, 0.38f, state.locked ? 0xEEEF4444 : 0xFF64748B);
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
        boolean hasVial;
        int purity;
        boolean locked;
        Direction facing = Direction.NORTH;
        boolean showFirstPersonArm;
        @Nullable Identifier playerSkin;
        boolean slimArm;
        boolean showSleeve;
        float hurtProgress;
    }
}

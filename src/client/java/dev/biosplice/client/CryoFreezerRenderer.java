package dev.biosplice.client;

import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.block.CryoFreezerBlock;
import dev.biosplice.block.CryoFreezerBlockEntity;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.MobDnaProfile;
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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public final class CryoFreezerRenderer implements BlockEntityRenderer<CryoFreezerBlockEntity, CryoFreezerRenderer.CryoState> {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");

    public CryoFreezerRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public CryoState createRenderState() {
        return new CryoState();
    }

    @Override
    public void extractRenderState(
            CryoFreezerBlockEntity be,
            CryoState state,
            float partialTicks,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(be, state, crumblingOverlay);
        state.chilled = be.isChilled();
        state.facing = be.getBlockState().hasProperty(CryoFreezerBlock.FACING)
                ? be.getBlockState().getValue(CryoFreezerBlock.FACING)
                : Direction.NORTH;
        for (int i = 0; i < CryoFreezerBlockEntity.MAX_VIALS; i++) {
            ItemStack s = be.getItem(i);
            if (s.is(BioSpliceRegistries.DNA_VIAL)) {
                DnaVialComponent c = s.get(BioSpliceRegistries.DNA_VIAL_COMPONENT);
                state.hasVial[i] = true;
                if (!(c instanceof DnaVialComponent)) {
                    state.vialColors[i] = 0xFF38BDF8;
                } else if (c.isHuman()) {
                    state.vialColors[i] = 0xFFEF4444;
                } else {
                    state.vialColors[i] = MobDnaProfile.byId(c.mobId()).map(MobDnaProfile::accentColor).orElse(0xFF38BDF8);
                }
            } else {
                state.hasVial[i] = false;
            }
        }
    }

    @Override
    public void submit(CryoState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        poseStack.pushPose();
        poseStack.translate(0.5, 0.0, 0.5);
        float yaw = switch (state.facing) {
            case SOUTH -> 180.0f;
            case WEST -> 90.0f;
            case EAST -> -90.0f;
            default -> 0.0f;
        };
        ClientRenderMath.rotateYDeg(poseStack, yaw);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            if (state.chilled) {
                drawBox(pose, vc, -0.30f, 0.14f, -0.34f, 0.30f, 0.84f, 0.28f, 0x2267E8F9);
            }
            for (int row = 0; row < 3; row++) {
                float shelfY = 0.20f + row * 0.22f;
                drawBox(pose, vc, -0.29f, shelfY - 0.015f, -0.24f, 0.29f, shelfY, 0.20f, 0xFF334155);
                for (int col = 0; col < 3; col++) {
                    int idx = (2 - row) * 3 + col;
                    if (!state.hasVial[idx]) continue;
                    float vx = (col - 1) * 0.16f;
                    int fluid = (state.vialColors[idx] & 0x00FFFFFF) | 0xDD000000;
                    drawBox(pose, vc, vx - 0.042f, shelfY, -0.14f, vx + 0.042f, shelfY + 0.15f, -0.056f, 0x66BAE6FD);
                    drawBox(pose, vc, vx - 0.032f, shelfY + 0.015f, -0.13f, vx + 0.032f, shelfY + 0.12f, -0.066f, fluid);
                    drawBox(pose, vc, vx - 0.03f, shelfY + 0.15f, -0.128f, vx + 0.03f, shelfY + 0.175f, -0.068f, 0xFF94A3B8);
                }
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

    public static final class CryoState extends BlockEntityRenderState {
        boolean chilled;
        Direction facing = Direction.NORTH;
        final boolean[] hasVial = new boolean[CryoFreezerBlockEntity.MAX_VIALS];
        final int[] vialColors = new int[CryoFreezerBlockEntity.MAX_VIALS];
    }
}

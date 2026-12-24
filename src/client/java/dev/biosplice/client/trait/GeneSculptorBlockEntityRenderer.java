package dev.biosplice.client.trait;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.block.GeneSculptorBlockEntity;
import dev.biosplice.domain.trait.ChamberColorPalette;
import dev.biosplice.domain.trait.ReagentDockState;
import dev.biosplice.domain.trait.TraitChamberState;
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
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.util.List;

@NullMarked
public final class GeneSculptorBlockEntityRenderer
        implements BlockEntityRenderer<GeneSculptorBlockEntity, GeneSculptorBlockEntityRenderer.DockRenderState> {
    private static final Identifier RIG_TEX = BioSpliceRegistries.id("textures/entity/stasis_rig.png");

    public GeneSculptorBlockEntityRenderer(BlockEntityRendererProvider.Context context) {}

    @Override
    public DockRenderState createRenderState() {
        return new DockRenderState();
    }

    @Override
    public void extractRenderState(
            GeneSculptorBlockEntity be,
            DockRenderState state,
            float partialTicks,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(be, state, crumblingOverlay);
        state.dockState = be.dockState();
        state.phase = be.chamberPhase();
        state.controllerPos = be.getBlockPos().immutable();
        state.feedPipes = be.feedPipes();
        state.fluidRgb = state.dockState.fluidRgb();
        state.fluidLevel01 = switch (state.dockState) {
            case ReagentDockState.DnaVial ignored -> be.physicalVialFluidLevel01();
            case ReagentDockState.MilkBucket ignored -> be.milkPurgeFluidLevel01();
            case ReagentDockState.Empty ignored -> 0.0f;
            case ReagentDockState.EmptyBucket ignored -> 0.0f;
        };
    }

    @Override
    public void submit(
            DockRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState
    ) {
        boolean pumping = state.phase == TraitChamberState.Phase.TRAINING || state.phase == TraitChamberState.Phase.PURGING;
        boolean hasDockItem = !(state.dockState instanceof ReagentDockState.Empty);
        int rgb = state.fluidRgb & 0xFFFFFF;
        int ringCol = hasDockItem ? (0xFF000000 | rgb) : 0xFF334155;
        float tSec = (System.currentTimeMillis() % 100000L) / 1000.0f;

        poseStack.pushPose();
        poseStack.translate(0.5, 0.0, 0.5);
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(RIG_TEX), (pose, vc) -> {
            drawBox(pose, vc, -0.22f, 1.00f, -0.22f, 0.22f, 1.045f, 0.22f, 0xFF1E293B);
            drawBox(pose, vc, -0.17f, 1.045f, -0.17f, 0.17f, 1.06f, 0.17f, ringCol);

            switch (state.dockState) {
                case ReagentDockState.DnaVial ignored -> {
                    drawBox(pose, vc, -0.11f, 1.06f, -0.11f, 0.11f, 1.09f, 0.11f, 0xFF94A3B8);
                    drawBox(pose, vc, -0.10f, 1.09f, -0.10f, 0.10f, 1.44f, 0.10f, 0x66B8E6F5);
                    drawBox(pose, vc, -0.11f, 1.44f, -0.11f, 0.11f, 1.47f, 0.11f, 0xFF94A3B8);
                    if (state.fluidLevel01 > 0.01f) {
                        float topY = 1.095f + 0.34f * Math.max(0.0f, Math.min(1.0f, state.fluidLevel01));
                        drawBox(pose, vc, -0.075f, 1.095f, -0.075f, 0.075f, topY, 0.075f, 0xEE000000 | rgb);
                    }
                }
                case ReagentDockState.MilkBucket ignored -> {
                    drawBox(pose, vc, -0.14f, 1.06f, -0.14f, 0.14f, 1.36f, 0.14f, 0xFFCBD5E1);
                    drawBox(pose, vc, -0.155f, 1.34f, -0.155f, 0.155f, 1.38f, 0.155f, 0xFF64748B);
                    if (state.fluidLevel01 > 0.01f) {
                        float topY = 1.08f + 0.27f * Math.max(0.0f, Math.min(1.0f, state.fluidLevel01));
                        drawBox(pose, vc, -0.115f, 1.08f, -0.115f, 0.115f, topY, 0.115f, 0xFFF2EFE6);
                    }
                }
                case ReagentDockState.EmptyBucket ignored -> {
                    drawBox(pose, vc, -0.14f, 1.06f, -0.14f, 0.14f, 1.36f, 0.14f, 0xFF94A3B8);
                    drawBox(pose, vc, -0.155f, 1.34f, -0.155f, 0.155f, 1.38f, 0.155f, 0xFF475569);
                    drawBox(pose, vc, -0.11f, 1.35f, -0.11f, 0.11f, 1.385f, 0.11f, 0xFF0F172A);
                }
                case ReagentDockState.Empty ignored -> {}
            }

            if (hasDockItem || !state.feedPipes.isEmpty()) {
                drawBox(pose, vc, -0.065f, 1.44f, -0.065f, 0.065f, 1.50f, 0.065f, 0xFF475569);
                drawBox(pose, vc, -0.045f, 1.50f, -0.045f, 0.045f, 2.02f, 0.045f, 0x7794A3B8);
                if (pumping) {
                    drawBox(pose, vc, -0.025f, 1.47f, -0.025f, 0.025f, 2.02f, 0.025f, 0xBB000000 | rgb);
                    float pulseY = 1.48f + ((tSec * 1.4f) % 1.0f) * 0.50f;
                    drawBox(pose, vc, -0.04f, pulseY, -0.04f, 0.04f, pulseY + 0.08f, 0.04f, 0xFF000000 | rgb);
                }
            }

            if (pumping && !state.feedPipes.isEmpty()) {
                int count = state.feedPipes.size();
                for (int i = 0; i < count; i++) {
                    BlockPos p = state.feedPipes.get(i);
                    float dx = p.getX() - state.controllerPos.getX();
                    float dy = p.getY() - state.controllerPos.getY();
                    float dz = p.getZ() - state.controllerPos.getZ();
                    float wave = (float) Math.sin((tSec * 6.0f) - i * 0.85f);
                    float r = wave > 0.35f ? 0.13f : 0.085f;
                    int col = (wave > 0.35f ? 0xEE000000 : 0x99000000) | rgb;
                    drawBox(pose, vc, dx - r, dy + 0.5f - r, dz - r, dx + r, dy + 0.5f + r, dz + r, col);
                }
            }
        });
        poseStack.popPose();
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

    public static final class DockRenderState extends BlockEntityRenderState {
        public ReagentDockState dockState = ReagentDockState.Empty.INSTANCE;
        public TraitChamberState.Phase phase = TraitChamberState.Phase.IDLE;
        public float fluidLevel01 = 0.0f;
        public int fluidRgb = ChamberColorPalette.SCAN_CYAN;
        public BlockPos controllerPos = BlockPos.ZERO;
        public List<BlockPos> feedPipes = List.of();
    }
}

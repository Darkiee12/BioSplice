package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.biosplice.block.LabMonitorBlock;
import dev.biosplice.block.LabMonitorBlockEntity;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public final class LabMonitorRenderer implements BlockEntityRenderer<LabMonitorBlockEntity, LabMonitorRenderer.MonitorState> {
    private final Font font;

    public LabMonitorRenderer(BlockEntityRendererProvider.Context context) {
        this.font = context.font();
    }

    @Override
    public MonitorState createRenderState() {
        return new MonitorState();
    }

    @Override
    public void extractRenderState(
            LabMonitorBlockEntity be,
            MonitorState state,
            float partialTicks,
            Vec3 cameraPos,
            ModelFeatureRenderer.CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(be, state, crumblingOverlay);
        state.facing = be.getBlockState().hasProperty(LabMonitorBlock.FACING)
                ? be.getBlockState().getValue(LabMonitorBlock.FACING)
                : Direction.SOUTH;
        state.mode = be.mode();
        state.leftLabel = be.leftLabel();
        state.rightLabel = be.rightLabel();
        state.statusLine = be.statusLine();
        state.primaryPercent = be.primaryPercent();
        state.secondaryPercent = be.secondaryPercent();
        state.fluidPercent = be.fluidPercent();
    }

    @Override
    public void submit(MonitorState state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState cameraState) {
        poseStack.pushPose();
        poseStack.translate(0.5, 0.5, 0.5);
        float yaw = switch (state.facing) {
            case NORTH -> 180.0f;
            case SOUTH -> 0.0f;
            case WEST -> -90.0f;
            case EAST -> 90.0f;
            default -> 0.0f;
        };
        poseStack.mulPose(new Matrix4f().rotate(Axis.YP.rotationDegrees(yaw)));
        poseStack.translate(0.0, 0.34, 0.506);
        poseStack.scale(0.0085f, -0.0085f, 0.0085f);

        int fullBright = 0xF000F0;
        drawRect(poseStack, collector, -48, -4, 48, 78, 0xEE071420, fullBright);
        drawRect(poseStack, collector, -48, -4, 48, -2, 0xFF22D3EE, fullBright);
        drawRect(poseStack, collector, -48, 76, 48, 78, 0xFF22D3EE, fullBright);

        if ("POD".equals(state.mode)) {
            drawCentered(poseStack, collector, "BioSplice Pod", 0, 1, 0xFF67E8F9, fullBright);
            drawRect(poseStack, collector, -44, 12, -6, 30, 0xCC0E2A3A, fullBright);
            drawRect(poseStack, collector, 6, 12, 44, 30, 0xCC13322A, fullBright);
            drawCentered(poseStack, collector, trim(state.leftLabel, 8), -25, 17, 0xFFFDE047, fullBright);
            drawCentered(poseStack, collector, "->", 0, 17, 0xFF22D3EE, fullBright);
            drawCentered(poseStack, collector, trim(state.rightLabel, 8), 25, 17, 0xFF4ADE80, fullBright);

            drawCentered(poseStack, collector, trim(state.statusLine, 15), 0, 34, 0xFFFFFFFF, fullBright);
            drawCentered(poseStack, collector, state.primaryPercent + "% | Purity " + state.secondaryPercent + "%", 0, 45, 0xFF22D3EE, fullBright);
            drawBar(poseStack, collector, -42, 56, 42, 63, state.primaryPercent, 0xFF22D3EE, fullBright);
            drawBar(poseStack, collector, -42, 67, 42, 72, state.fluidPercent, 0xFF06B6D4, fullBright);
        } else if ("ANALYZER".equals(state.mode)) {
            drawCentered(poseStack, collector, "DNA Extract", 0, 1, 0xFF67E8F9, fullBright);
            drawCentered(poseStack, collector, trim(state.leftLabel, 13), 0, 14, 0xFFFFFFFF, fullBright);
            String stageText = "BABY_LOCKED".equals(state.rightLabel) ? "Baby (Perm)" : ("ADULT".equals(state.rightLabel) ? "Adult" : ("BABY".equals(state.rightLabel) ? "Baby" : state.rightLabel));
            drawCentered(poseStack, collector, trim(stageText, 13), 0, 25, 0xFFFACC15, fullBright);
            int purityCol = state.primaryPercent >= 90 ? 0xFF4ADE80 : (state.primaryPercent >= 60 ? 0xFFFACC15 : 0xFFF87171);
            drawBar(poseStack, collector, -42, 39, 42, 47, state.primaryPercent, purityCol, fullBright);
            drawCentered(poseStack, collector, "Purity: " + state.primaryPercent + "%", 0, 50, purityCol, fullBright);
            drawBar(poseStack, collector, -42, 62, 42, 68, state.secondaryPercent, 0xFF38BDF8, fullBright);
        } else {
            drawCentered(poseStack, collector, "Lab Monitor", 0, 14, 0xFF67E8F9, fullBright);
            drawCentered(poseStack, collector, "Link via Pipe", 0, 34, 0xFF94A3B8, fullBright);
        }

        poseStack.popPose();
    }

    private void drawRect(PoseStack ps, SubmitNodeCollector collector, float x0, float y0, float x1, float y1, int argb, int light) {
        collector.submitTextBackground(ps, x0, y0, x1, y1, argb, Font.DisplayMode.NORMAL, light);
    }

    private void drawBar(PoseStack ps, SubmitNodeCollector collector, float x0, float y0, float x1, float y1, int pct, int fillArgb, int light) {
        drawRect(ps, collector, x0, y0, x1, y1, 0xFF1E293B, light);
        float clamped = Math.max(0.0f, Math.min(1.0f, pct / 100.0f));
        if (clamped > 0.01f) {
            drawRect(ps, collector, x0, y0, x0 + (x1 - x0) * clamped, y1, fillArgb, light);
        }
    }

    private void drawCentered(PoseStack ps, SubmitNodeCollector collector, String text, float cx, float y, int color, int light) {
        var seq = Component.literal(text).getVisualOrderText();
        float x = cx - (font.width(seq) / 2.0f);
        collector.submitText(ps, x, y, seq, false, Font.DisplayMode.NORMAL, light, color, 0, 0);
    }

    private static String trim(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    public static final class MonitorState extends BlockEntityRenderState {
        Direction facing = Direction.SOUTH;
        String mode = "NONE";
        String leftLabel = "Empty";
        String rightLabel = "Empty";
        String statusLine = "Link Machine";
        int primaryPercent;
        int secondaryPercent;
        int fluidPercent;
    }
}

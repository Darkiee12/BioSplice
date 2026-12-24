package dev.biosplice.client;

import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.biosplice.block.LabMonitorBlock;
import dev.biosplice.block.LabMonitorBlockEntity;
import dev.biosplice.morph.LabMonitorTelemetry;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;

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
    public int getViewDistance() {
        return 32;
    }

    @Override
    public void extractRenderState(
            LabMonitorBlockEntity be,
            MonitorState state,
            float partialTicks,
            Vec3 cameraPos,
            ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay
    ) {
        BlockEntityRenderState.extractBase(be, state, crumblingOverlay);
        state.facing = be.getBlockState().hasProperty(LabMonitorBlock.FACING)
                ? be.getBlockState().getValue(LabMonitorBlock.FACING)
                : Direction.SOUTH;
        state.mode = be.mode();
        state.leftLabel = be.leftLabel();
        state.rightLabel = be.rightLabel();
        state.statusLine = be.statusLine();
        state.detailLine = be.detailLine();
        state.subDetailLine = be.subDetailLine();
        state.trafficLight = be.trafficLight();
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
        ClientRenderMath.rotateYDeg(poseStack, yaw);
        poseStack.translate(0.0, 0.34, 0.506);
        poseStack.scale(0.0085f, -0.0085f, 0.0085f);

        int fullBright = 0xF000F0;
        drawRect(poseStack, collector, -48, -4, 48, 78, 0.0f, 0xEE071420, fullBright);
        drawRect(poseStack, collector, -48, -4, 48, -2, 0.25f, 0xFF22D3EE, fullBright);
        drawRect(poseStack, collector, -48, 76, 48, 78, 0.25f, 0xFF22D3EE, fullBright);

        if ("ARM".equals(state.mode) || "HELMET".equals(state.mode)) {
            String title = "ARM".equals(state.mode) ? "Articulated Arm" : "Stasis Rig";
            drawCentered(poseStack, collector, title, 0, 0, 0xFF67E8F9, fullBright);
            drawTrafficLight(poseStack, collector, -44, 12, state.trafficLight, fullBright);
            int lightCol = state.trafficLight.argb();
            drawLeft(poseStack, collector, trim(state.statusLine, 12), -24, 13, lightCol, fullBright);
            drawWrapped(poseStack, collector, state.detailLine, -24, 24, 68, 3, 0xFFE2E8F0, fullBright);
            if (!state.subDetailLine.isEmpty()) {
                drawLeft(poseStack, collector, trim(state.subDetailLine, 16), -42, 56, 0xFF94A3B8, fullBright);
            }
            drawBar(poseStack, collector, -42, 67, 42, 72, state.primaryPercent, lightCol, fullBright);
        } else if ("POD".equals(state.mode)) {
            drawCentered(poseStack, collector, "Chamber Ctrl", 0, 1, 0xFF67E8F9, fullBright);
            drawRect(poseStack, collector, -44, 11, -6, 25, 0.25f, 0xCC0E2A3A, fullBright);
            drawRect(poseStack, collector, 6, 11, 44, 25, 0.25f, 0xCC13322A, fullBright);
            drawCentered(poseStack, collector, trim(state.leftLabel, 8), -25, 14, 0xFFFDE047, fullBright);
            drawCentered(poseStack, collector, "->", 0, 14, 0xFF22D3EE, fullBright);
            drawCentered(poseStack, collector, trim(state.rightLabel, 8), 25, 14, 0xFF4ADE80, fullBright);

            drawCentered(poseStack, collector, trim(state.statusLine, 18), 0, 27, 0xFFFFFFFF, fullBright);
            drawBiometricEcgAndHelix(poseStack, collector, state.rightLabel, state.primaryPercent / 100.0f, fullBright);
            drawBar(poseStack, collector, -42, 60, 42, 65, state.primaryPercent, 0xFF22D3EE, fullBright);
            drawBar(poseStack, collector, -42, 68, 42, 72, state.fluidPercent, 0xFF06B6D4, fullBright);
        } else if ("TRAIT".equals(state.mode)) {
            drawCentered(poseStack, collector, "Trait Ctrl", 0, 1, 0xFF67E8F9, fullBright);
            drawCentered(poseStack, collector, trim(state.leftLabel, 14), 0, 14, 0xFFFFFFFF, fullBright);
            drawCentered(poseStack, collector, trim(state.rightLabel, 14), 0, 25, 0xFFFACC15, fullBright);
            drawCentered(poseStack, collector, trim(state.statusLine, 16), 0, 38, 0xFF38BDF8, fullBright);
            drawBar(poseStack, collector, -42, 50, 42, 58, state.primaryPercent, 0xFF22D3EE, fullBright);
            drawCentered(poseStack, collector, state.primaryPercent + "%", 0, 61, 0xFFE2E8F0, fullBright);
        } else if ("ANALYZER".equals(state.mode)) {
            drawCentered(poseStack, collector, "Genome Extr.", 0, 1, 0xFF67E8F9, fullBright);
            drawCentered(poseStack, collector, trim(state.leftLabel, 13), 0, 14, 0xFFFFFFFF, fullBright);
            String stageText = "BABY_LOCKED".equals(state.rightLabel) ? "Baby (Perm)" : ("ADULT".equals(state.rightLabel) ? "Adult" : ("BABY".equals(state.rightLabel) ? "Baby" : state.rightLabel));
            drawCentered(poseStack, collector, trim(stageText, 13), 0, 25, 0xFFFACC15, fullBright);
            int purityCol = state.primaryPercent >= 90 ? 0xFF4ADE80 : (state.primaryPercent >= 60 ? 0xFFFACC15 : 0xFFF87171);
            drawBar(poseStack, collector, -42, 39, 42, 47, state.primaryPercent, purityCol, fullBright);
            drawCentered(poseStack, collector, "Purity: " + state.primaryPercent + "%", 0, 50, purityCol, fullBright);
            drawBar(poseStack, collector, -42, 62, 42, 68, state.secondaryPercent, 0xFF38BDF8, fullBright);
        } else {
            drawCentered(poseStack, collector, "Telemetry", 0, 14, 0xFF67E8F9, fullBright);
            drawCentered(poseStack, collector, "Link Conduit", 0, 34, 0xFF94A3B8, fullBright);
        }

        poseStack.popPose();
    }

    private void drawRect(PoseStack ps, SubmitNodeCollector collector, float x0, float y0, float x1, float y1, float zLayer, int argb, int light) {
        ps.pushPose();
        ps.translate(0.0f, 0.0f, zLayer);
        collector.submitTextBackground(ps, x0, y0, x1, y1, argb, Font.DisplayMode.NORMAL, light);
        ps.popPose();
    }

    private void drawBar(PoseStack ps, SubmitNodeCollector collector, float x0, float y0, float x1, float y1, int pct, int fillArgb, int light) {
        drawRect(ps, collector, x0, y0, x1, y1, 0.25f, 0xFF1E293B, light);
        float clamped = Math.max(0.0f, Math.min(1.0f, pct / 100.0f));
        if (clamped > 0.01f) {
            drawRect(ps, collector, x0, y0, x0 + (x1 - x0) * clamped, y1, 0.50f, fillArgb, light);
        }
    }

    private void drawTrafficLight(PoseStack ps, SubmitNodeCollector collector, float x, float y, LabMonitorTelemetry.TrafficLight active, int light) {
        drawRect(ps, collector, x, y, x + 16, y + 40, 0.25f, 0xFF0F172A, light);
        drawRect(ps, collector, x + 1, y + 1, x + 15, y + 39, 0.50f, 0xFF1E293B, light);
        int redCol = active == LabMonitorTelemetry.TrafficLight.RED ? 0xFFEF4444 : 0xFF3F1D1D;
        int yelCol = active == LabMonitorTelemetry.TrafficLight.YELLOW ? 0xFFFACC15 : 0xFF3F3515;
        int grnCol = active == LabMonitorTelemetry.TrafficLight.GREEN ? 0xFF22C55E : 0xFF143522;
        drawRect(ps, collector, x + 3, y + 3, x + 13, y + 13, 0.75f, redCol, light);
        drawRect(ps, collector, x + 3, y + 15, x + 13, y + 25, 0.75f, yelCol, light);
        drawRect(ps, collector, x + 3, y + 27, x + 13, y + 37, 0.75f, grnCol, light);
    }

    private void drawLeft(PoseStack ps, SubmitNodeCollector collector, String text, float x, float y, int color, int light) {
        var seq = Component.literal(text).getVisualOrderText();
        ps.pushPose();
        ps.translate(0.0f, 0.0f, 1.0f);
        collector.submitText(ps, x, y, seq, false, Font.DisplayMode.NORMAL, light, color, 0, 0);
        ps.popPose();
    }

    private void drawWrapped(PoseStack ps, SubmitNodeCollector collector, String text, float x, float y, int maxWidth, int maxLines, int color, int light) {
        if (text.isEmpty()) {
            return;
        }
        List<FormattedCharSequence> lines = font.split(Component.literal(text), maxWidth);
        int count = Math.min(maxLines, lines.size());
        ps.pushPose();
        ps.translate(0.0f, 0.0f, 1.0f);
        for (int i = 0; i < count; i++) {
            collector.submitText(ps, x, y + i * 9.5f, lines.get(i), false, Font.DisplayMode.NORMAL, light, color, 0, 0);
        }
        ps.popPose();
    }

    private void drawCentered(PoseStack ps, SubmitNodeCollector collector, String text, float cx, float y, int color, int light) {
        var seq = Component.literal(text).getVisualOrderText();
        float x = cx - (font.width(seq) / 2.0f);
        ps.pushPose();
        ps.translate(0.0f, 0.0f, 1.0f);
        collector.submitText(ps, x, y, seq, false, Font.DisplayMode.NORMAL, light, color, 0, 0);
        ps.popPose();
    }

    private void drawBiometricEcgAndHelix(PoseStack ps, SubmitNodeCollector collector, String targetLabel, float morphProgress, int light) {
        dev.biosplice.morph.PodTransformationFxPlan.EcgArchetype ecg =
                dev.biosplice.morph.PodTransformationFxPlan.classifyEcg(targetLabel);
        float timeSec = (System.currentTimeMillis() % 60000L) / 1000.0f;
        int bpm = Math.round(dev.biosplice.morph.PodTransformationFxPlan.blendedBpm(ecg, morphProgress));
        drawRect(ps, collector, -42, 37, 16, 57, 0.25f, 0xCC04101B, light);
        drawRect(ps, collector, 20, 37, 42, 57, 0.25f, 0xCC04101B, light);

        int traceCol = ecg.traceArgb();
        int samples = 24;
        for (int i = 0; i < samples; i++) {
            float sx = -40.0f + (i * 54.0f / (samples - 1));
            float t = timeSec - ((samples - 1 - i) * 0.055f);
            float v = dev.biosplice.morph.PodTransformationFxPlan.sampleEcgVoltage(ecg, morphProgress, t);
            float sy = 50.0f - v * 9.5f;
            drawRect(ps, collector, sx, sy, sx + 1.8f, sy + 1.6f, 0.55f, traceCol, light);
        }
        drawLeft(ps, collector, bpm + " BPM", -40, 38, traceCol, light);

        for (int i = 0; i < 8; i++) {
            float y = 39.0f + i * 2.1f;
            float angle = timeSec * 2.8f + i * 0.72f;
            float dx = (float) Math.sin(angle) * 7.5f;
            float cx = 31.0f;
            drawRect(ps, collector, cx - Math.abs(dx), y + 0.5f, cx + Math.abs(dx), y + 1.1f, 0.45f, 0x6638BDF8, light);
            drawRect(ps, collector, cx + dx - 1.2f, y, cx + dx + 1.2f, y + 1.6f, 0.65f, 0xFF22D3EE, light);
            drawRect(ps, collector, cx - dx - 1.2f, y, cx - dx + 1.2f, y + 1.6f, 0.65f, 0xFF4ADE80, light);
        }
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
        String detailLine = "";
        String subDetailLine = "";
        LabMonitorTelemetry.TrafficLight trafficLight = LabMonitorTelemetry.TrafficLight.GREEN;
        int primaryPercent;
        int secondaryPercent;
        int fluidPercent;
    }
}

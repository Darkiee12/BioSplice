package dev.biosplice.client.screen;

import net.minecraft.client.multiplayer.ClientLevel;
import dev.biosplice.block.LabCameraMath;
import dev.biosplice.block.LabMonitorBlockEntity;
import dev.biosplice.client.ClientCctvController;
import dev.biosplice.client.ClientMobTextureCache;
import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.morph.TransformStage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;
import java.util.Locale;

@SuppressWarnings("NullAway.Init")
public class LabMonitorScreen extends Screen {
    private sealed interface MonitorLookup permits MonitorLookup.Offline, MonitorLookup.Connected {
        enum Offline implements MonitorLookup { INSTANCE }
        record Connected(LabMonitorBlockEntity monitor) implements MonitorLookup {}
    }

    private sealed interface PreviewVial permits PreviewVial.None, PreviewVial.Ready {
        enum None implements PreviewVial { INSTANCE }
        record Ready(DnaVialComponent dna) implements PreviewVial {}
    }

    private final BlockPos monitorPos;
    private final List<LabCameraMath.CameraEntry> cameras;
    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private String feedbackMessage = "";
    private boolean traitLogTab = false;
    private final dev.biosplice.client.screen.trait.LogTerminalPanel traitLogPanel = new dev.biosplice.client.screen.trait.LogTerminalPanel();

    public LabMonitorScreen(BlockPos monitorPos, List<LabCameraMath.CameraEntry> cameras) {
        super(Component.literal("Lab Console Monitor"));
        this.monitorPos = monitorPos;
        this.cameras = List.copyOf(cameras);
    }

    @Override
    protected void init() {
        this.panelW = Math.max(300, this.width - 24);
        this.panelH = Math.max(200, this.height - 24);
        this.panelX = (this.width - this.panelW) / 2;
        this.panelY = (this.height - this.panelH) / 2;

        int camAreaX = panelX + 12;
        int camAreaW = panelW - 86;
        int camY = panelY + panelH - 28;
        int count = cameras.size();
        if (count > 0) {
            int gap = 3;
            int maxCols = Math.min(count, 4);
            int rows = (count + maxCols - 1) / maxCols;
            int btnH = rows > 1 ? 15 : 18;
            int startY = rows > 1 ? panelY + panelH - 40 : camY;
            int btnW = Math.max(36, (camAreaW - (maxCols - 1) * gap) / maxCols);
            for (int i = 0; i < count; i++) {
                int idx = i;
                LabCameraMath.CameraEntry cam = cameras.get(i);
                int col = i % maxCols;
                int row = i / maxCols;
                int bx = camAreaX + col * (btnW + gap);
                int by = startY + row * (btnH + 2);
                Button btn = Button.builder(Component.literal(cam.label()), b -> {
                            if (!ClientCctvController.enterFeed(monitorPos, cameras, idx)) {
                                feedbackMessage = "Camera offline or player under attack";
                            }
                        })
                        .bounds(bx, by, btnW, btnH)
                        .tooltip(Tooltip.create(Component.literal(
                                cam.label() + " (" + cam.facing().getSerializedName().toUpperCase(Locale.ROOT)
                                        + ") at " + cam.pos().getX() + ", " + cam.pos().getY() + ", " + cam.pos().getZ())))
                        .build();
                addRenderableWidget(btn);
            }
        }

        addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose())
                .bounds(panelX + panelW - 68, panelY + panelH - 28, 56, 18)
                .build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, 0xAA040A12);
        g.fill(panelX, panelY, panelX + panelW, panelY + panelH, 0xF0081422);
        g.fill(panelX, panelY, panelX + panelW, panelY + 2, 0xFF22D3EE);
        g.fill(panelX, panelY + panelH - 2, panelX + panelW, panelY + panelH, 0xFF22D3EE);
        g.outline(panelX, panelY, panelW, panelH, 0xFF155E75);

        MonitorLookup lookup = resolveMonitor();
        String title = "Lab Console Monitor";
        g.text(font, title, panelX + 12, panelY + 8, 0xFF67E8F9);
        int maxBadgeW = Math.max(80, panelW - 32 - font.width(title));

        switch (lookup) {
            case MonitorLookup.Offline _ -> {
                String badge = fitText("OFFLINE", maxBadgeW);
                g.text(font, badge, panelX + panelW - 12 - font.width(badge), panelY + 8, 0xFF4ADE80);
                renderUnlinkedBody(g);
            }
            case MonitorLookup.Connected(LabMonitorBlockEntity monitor) -> {
                int badgeColor = monitor.isPodRunning() ? 0xFF38BDF8 : 0xFF4ADE80;
                String badge = fitText(monitor.statusLine(), maxBadgeW);
                g.text(font, badge, panelX + panelW - 12 - font.width(badge), panelY + 8, badgeColor);
                switch (monitor.mode()) {
                    case "ARM" -> renderRigTelemetryBody(g, monitor, "Articulated Arm");
                    case "HELMET" -> renderRigTelemetryBody(g, monitor, "Overhead Stasis Rig");
                    case "POD" -> renderPodBody(g, monitor, mouseX, mouseY);
                    case "ANALYZER" -> renderAnalyzerBody(g, monitor);
                    case "TRAIT" -> renderTraitBody(g, monitor, mouseX, mouseY);
                    default -> renderUnlinkedBody(g);
                }
            }
        }

        int footerLineY = cameras.size() > 4 ? panelY + panelH - 46 : panelY + panelH - 36;
        g.fill(panelX + 10, footerLineY, panelX + panelW - 10, footerLineY + 1, 0x6622D3EE);
        if (!feedbackMessage.isEmpty()) {
            g.centeredText(font, feedbackMessage, panelX + panelW / 2, footerLineY - 10, 0xFFF87171);
        }
        if (cameras.isEmpty()
                && lookup instanceof MonitorLookup.Connected(LabMonitorBlockEntity monitor)
                && monitor.linkMode().supportsAssemblyCameras()) {
            g.text(font, "No Optical Cameras attached", panelX + 12, panelY + panelH - 23, 0xFF64748B);
        }

        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    private void renderUnlinkedBody(GuiGraphicsExtractor g) {
        g.centeredText(font, "No Linked Lab Unit", panelX + panelW / 2, panelY + 76, 0xFF94A3B8);
        g.centeredText(font, "Link to a Chamber, Trait Controller, or Extractor via Fluid Conduit.", panelX + panelW / 2, panelY + 92, 0xFF64748B);
    }

    private void renderRigTelemetryBody(GuiGraphicsExtractor g, LabMonitorBlockEntity monitor, String title) {
        int cardX = panelX + 16;
        int cardY = panelY + 28;
        int cardW = panelW - 32;
        int cardH = cameras.size() > 4 ? 118 : 128;
        dev.biosplice.morph.LabMonitorTelemetry.TrafficLight light = monitor.trafficLight();
        int accent = light.argb();
        g.fill(cardX, cardY, cardX + cardW, cardY + cardH, 0xCC0A1828);
        g.outline(cardX, cardY, cardW, cardH, accent);

        g.text(font, title, cardX + 12, cardY + 10, 0xFF67E8F9);

        int lx = cardX + 14;
        int ly = cardY + 28;
        g.fill(lx, ly, lx + 24, ly + 66, 0xFF0F172A);
        g.outline(lx, ly, 24, 66, 0xFF334155);
        g.fill(lx + 4, ly + 4, lx + 20, ly + 20, light == dev.biosplice.morph.LabMonitorTelemetry.TrafficLight.RED ? 0xFFEF4444 : 0xFF3F1D1D);
        g.fill(lx + 4, ly + 25, lx + 20, ly + 41, light == dev.biosplice.morph.LabMonitorTelemetry.TrafficLight.YELLOW ? 0xFFFACC15 : 0xFF3F3515);
        g.fill(lx + 4, ly + 46, lx + 20, ly + 62, light == dev.biosplice.morph.LabMonitorTelemetry.TrafficLight.GREEN ? 0xFF22C55E : 0xFF143522);

        int tx = lx + 34;
        int tw = cardW - 58;
        g.text(font, monitor.statusLine(), tx, ly + 2, accent);
        var wrapped = font.split(net.minecraft.network.chat.Component.literal(monitor.detailLine()), tw);
        for (int i = 0; i < Math.min(3, wrapped.size()); i++) {
            g.text(font, wrapped.get(i), tx, ly + 18 + i * 11, 0xFFE2E8F0);
        }
        if (!monitor.subDetailLine().isEmpty()) {
            g.text(font, fitText(monitor.subDetailLine(), tw), tx, ly + 54, 0xFF94A3B8);
        }
        drawProgressBar(g, cardX + 14, cardY + cardH - 18, cardW - 28, 8, monitor.primaryPercent(), accent);
    }

    private void renderPodBody(GuiGraphicsExtractor g, LabMonitorBlockEntity monitor, int mouseX, int mouseY) {
        boolean running = monitor.isPodRunning();
        int cardTop = panelY + 24;
        int footerLineY = cameras.size() > 4 ? panelY + panelH - 46 : panelY + panelH - 36;
        int availH = footerLineY - cardTop - 6;
        int stripH = running ? 44 : 0;
        int cardH = running ? Math.max(82, availH - stripH - 5) : Math.max(108, availH);
        int sideW = (panelW - 88) / 2;
        int leftX = panelX + 12;
        int rightX = panelX + panelW - 12 - sideW;
        int midX = leftX + sideW + 6;
        int midW = rightX - midX - 6;

        g.fill(leftX, cardTop, leftX + sideW, cardTop + cardH, running ? 0xCC0D2840 : 0xCC0B1E30);
        g.outline(leftX, cardTop, sideW, cardH, running ? 0xFF38BDF8 : 0xFF1E3A5F);

        g.fill(rightX, cardTop, rightX + sideW, cardTop + cardH, 0xCC0B2620);
        g.outline(rightX, cardTop, sideW, cardH, 0xFF15803D);

        String leftHeader = running ? "LIVE SUBJECT" : "ORIGIN DNA";
        g.centeredText(font, leftHeader, leftX + sideW / 2, cardTop + 5, running ? 0xFF38BDF8 : 0xFFFDE047);
        g.centeredText(font, "TARGET DNA", rightX + sideW / 2, cardTop + 5, 0xFF4ADE80);

        PreviewVial srcDna = buildPreviewVial(monitor.sourceMobId(), monitor.sourceVariant(), monitor.sourceIsBaby());
        PreviewVial dstDna = buildPreviewVial(monitor.targetMobId(), monitor.targetVariant(), monitor.targetIsBaby());

        int entityTop = cardTop + 16;
        int entityBottom = cardTop + cardH - 18;

        PreviewVial leftDisplayDna = (running && dstDna instanceof PreviewVial.Ready && monitor.torsoPercent() >= 55)
                ? dstDna
                : srcDna;
        renderPreviewEntity(g, leftDisplayDna, leftX + 6, entityTop, leftX + sideW - 6, entityBottom, mouseX, mouseY);
        renderPreviewEntity(g, dstDna, rightX + 6, entityTop, rightX + sideW - 6, entityBottom, mouseX, mouseY);

        g.centeredText(font, fitText(monitor.leftLabel(), sideW - 10), leftX + sideW / 2, cardTop + cardH - 13, running ? 0xFFE0F2FE : 0xFFFDE047);
        g.centeredText(font, fitText(monitor.rightLabel(), sideW - 10), rightX + sideW / 2, cardTop + cardH - 13, 0xFF4ADE80);

        int centerX = midX + midW / 2;
        int overall = monitor.primaryPercent();
        int purity = monitor.secondaryPercent();
        int purityCol = purity >= 90 ? 0xFF4ADE80 : (purity >= 60 ? 0xFFFACC15 : 0xFFF87171);

        int topSlotY = cardTop + 10;
        g.centeredText(font, "->", centerX, topSlotY, 0xFF22D3EE);
        g.centeredText(font, overall + "%", centerX, topSlotY + 12, 0xFFFFFFFF);
        drawProgressBar(g, midX + 2, topSlotY + 23, midW - 4, 6, overall, 0xFF22D3EE);

        int purityY = cardTop + cardH / 2 + 2;
        g.centeredText(font, "Purity " + purity + "%", centerX, purityY, purityCol);

        int fluidY = cardTop + cardH - 22;
        g.centeredText(font, "Fluid", centerX, fluidY, 0xFF94A3B8);
        drawProgressBar(g, midX + 2, fluidY + 10, midW - 4, 5, monitor.fluidPercent(), 0xFF06B6D4);

        if (running) {
            int stripX = leftX;
            int stripY = cardTop + cardH + 5;
            int stripW = panelW - 24;
            g.fill(stripX, stripY, stripX + stripW, stripY + stripH, 0xCC091828);
            g.outline(stripX, stripY, stripW, stripH, 0xFF155E75);

            TransformStage stage = parseStage(monitor.stageName());
            String rawTargetId = monitor.targetMobId();
            String targetPath = rawTargetId.contains(":")
                    ? rawTargetId.substring(rawTargetId.indexOf(':') + 1)
                    : rawTargetId;
            String stageTitle = (stage == TransformStage.HEAD && dev.biosplice.morph.MorphProportionMath.isFusedBodySpecies(targetPath))
                    ? "Fusing Cranium"
                    : stage.displayLabel();
            g.text(font, fitText("Phase: " + stageTitle, stripW - 48), stripX + 8, stripY + 5, 0xFF67E8F9);
            String pctText = overall + "%";
            g.text(font, pctText, stripX + stripW - 8 - font.width(pctText), stripY + 5, 0xFFE0F2FE);

            int colGap = 12;
            int colW = (stripW - 16 - colGap) / 2;
            int col1X = stripX + 8;
            int col2X = col1X + colW + colGap;
            int row1Y = stripY + 18;
            int row2Y = stripY + 30;
            drawMiniStageBar(g, "Scale", monitor.scalePercent(), col1X, row1Y, colW, stage == TransformStage.SCALE);
            drawMiniStageBar(g, "Limbs", monitor.limbsPercent(), col2X, row1Y, colW, stage == TransformStage.LIMBS);
            drawMiniStageBar(g, "Torso", monitor.torsoPercent(), col1X, row2Y, colW, stage == TransformStage.TORSO || stage == TransformStage.BODY_FEATURES);
            drawMiniStageBar(g, "Head", monitor.headPercent(), col2X, row2Y, colW, stage == TransformStage.HEAD || stage == TransformStage.HEAD_FEATURES);
        }
    }

    private void renderTraitBody(GuiGraphicsExtractor g, LabMonitorBlockEntity monitor, int mouseX, int mouseY) {
        int footerLineY = cameras.size() > 4 ? panelY + panelH - 46 : panelY + panelH - 36;
        int bodyX = panelX + 10;
        int bodyY = panelY + 38;
        int bodyW = panelW - 20;
        int bodyH = Math.max(96, footerLineY - bodyY - 4);

        int tabY = panelY + 22;
        int tab1X = panelX + 12;
        int tab2X = tab1X + 76;
        g.fill(tab1X, tabY, tab1X + 72, tabY + 13, !traitLogTab ? 0xFF075985 : 0xFF131D2E);
        g.outline(tab1X, tabY, 72, 13, !traitLogTab ? 0xFF38BDF8 : 0xFF334155);
        g.text(font, "Telemetry", tab1X + 12, tabY + 3, !traitLogTab ? 0xFFFFFFFF : 0xFF94A3B8);
        g.fill(tab2X, tabY, tab2X + 52, tabY + 13, traitLogTab ? 0xFF075985 : 0xFF131D2E);
        g.outline(tab2X, tabY, 52, 13, traitLogTab ? 0xFF38BDF8 : 0xFF334155);
        g.text(font, "Log", tab2X + 17, tabY + 3, traitLogTab ? 0xFFFFFFFF : 0xFF94A3B8);

        java.util.Optional<BlockPos> linkedPos = monitor.linkedTraitPos();
        if (linkedPos.isPresent()) {
            BlockPos pos = linkedPos.get();
            dev.biosplice.domain.trait.ChamberLogBuffer log = dev.biosplice.client.trait.ClientChamberCache.getLog(pos);
            if (traitLogTab) {
                traitLogPanel.render(g, font, bodyX, bodyY, bodyW, bodyH, log, mouseX, mouseY);
                return;
            }
            dev.biosplice.network.ChamberStateSyncS2CPayload cached = dev.biosplice.client.trait.ClientChamberCache.getState(pos);
            if (cached != null) {
                dev.biosplice.client.screen.trait.TelemetryPanel.renderInBounds(g, font, bodyX, bodyY, bodyW, bodyH, cached, log, mouseX, mouseY);
                return;
            }
        }

        int cx = panelX + panelW / 2;
        g.centeredText(font, "Trait Controller", cx, panelY + 46, 0xFF67E8F9);
        int statusCol = monitor.primaryPercent() > 0 ? 0xFF38BDF8 : (monitor.secondaryPercent() >= 100 ? 0xFF4ADE80 : 0xFFFACC15);
        String stateText = monitor.primaryPercent() > 0
                ? monitor.statusLine()
                : (monitor.secondaryPercent() >= 100 ? "Ready" : "Unlocked");
        g.centeredText(font, stateText, cx, panelY + 64, statusCol);
        int barW = Math.min(200, panelW - 60);
        int bx = cx - barW / 2;
        drawProgressBar(g, bx, panelY + 88, barW, 8, monitor.primaryPercent(), 0xFF22D3EE);
        g.centeredText(font, monitor.primaryPercent() + "%", cx, panelY + 102, 0xFFE2E8F0);
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        if (resolveMonitor() instanceof MonitorLookup.Connected(LabMonitorBlockEntity monitor) && "TRAIT".equals(monitor.mode())) {
            double mx = event.x();
            double my = event.y();
            int tabY = panelY + 22;
            int tab1X = panelX + 12;
            int tab2X = tab1X + 76;
            if (mx >= tab1X && mx <= tab1X + 72 && my >= tabY && my <= tabY + 13) {
                traitLogTab = false;
                return true;
            }
            if (mx >= tab2X && mx <= tab2X + 52 && my >= tabY && my <= tabY + 13) {
                traitLogTab = true;
                return true;
            }
            int footerLineY = cameras.size() > 4 ? panelY + panelH - 46 : panelY + panelH - 36;
            int bodyX = panelX + 10;
            int bodyY = panelY + 38;
            int bodyW = panelW - 20;
            int bodyH = Math.max(96, footerLineY - bodyY - 4);
            if (traitLogTab && traitLogPanel.mouseClicked(bodyX, bodyY, bodyW, bodyH, mx, my)) {
                return true;
            }
            if (!traitLogTab && monitor.linkedTraitPos().isPresent()
                    && dev.biosplice.client.screen.trait.TelemetryPanel.mouseClickedInBounds(bodyX, bodyY, bodyW, bodyH, monitor.linkedTraitPos().get(), mx, my)) {
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double deltaX, double deltaY) {
        if (traitLogTab && resolveMonitor() instanceof MonitorLookup.Connected(LabMonitorBlockEntity monitor) && "TRAIT".equals(monitor.mode())) {
            return traitLogPanel.mouseScrolled(deltaY);
        }
        return super.mouseScrolled(mx, my, deltaX, deltaY);
    }

    private void renderAnalyzerBody(GuiGraphicsExtractor g, LabMonitorBlockEntity monitor) {
        int cx = panelX + panelW / 2;
        g.centeredText(font, "DNA Extractor Feed", cx, panelY + 36, 0xFF67E8F9);
        g.centeredText(font, monitor.leftLabel(), cx, panelY + 54, 0xFFFFFFFF);
        g.centeredText(font, "Maturity: " + monitor.rightLabel(), cx, panelY + 70, 0xFFFACC15);
        int barW = Math.min(200, panelW - 60);
        int bx = cx - barW / 2;
        g.text(font, "Purity: " + monitor.primaryPercent() + "%", bx, panelY + 90, 0xFF4ADE80);
        drawProgressBar(g, bx, panelY + 101, barW, 8, monitor.primaryPercent(), 0xFF4ADE80);
        g.text(font, "Sequencing: " + monitor.secondaryPercent() + "%", bx, panelY + 118, 0xFF38BDF8);
        drawProgressBar(g, bx, panelY + 129, barW, 8, monitor.secondaryPercent(), 0xFF38BDF8);
    }

    private void drawMiniStageBar(GuiGraphicsExtractor g, String label, int pct, int x, int y, int w, boolean active) {
        int labelW = 36;
        int col = active ? 0xFF38BDF8 : (pct >= 100 ? 0xFF4ADE80 : 0xFF94A3B8);
        g.text(font, label, x, y, col);
        drawProgressBar(g, x + labelW, y + 2, Math.max(20, w - labelW), 5, pct, active ? 0xFF38BDF8 : 0xFF4ADE80);
    }

    private void drawProgressBar(GuiGraphicsExtractor g, int x, int y, int w, int h, int pct, int fillColor) {
        g.fill(x, y, x + w, y + h, 0xFF1E293B);
        int clamped = Math.max(0, Math.min(100, pct));
        int fillW = (w * clamped) / 100;
        if (fillW > 0) {
            g.fill(x, y, x + fillW, y + h, fillColor);
        }
    }

    private void renderPreviewEntity(
            GuiGraphicsExtractor g,
            PreviewVial previewVial,
            int x0,
            int y0,
            int x1,
            int y1,
            int mouseX,
            int mouseY
    ) {
        if (!(previewVial instanceof PreviewVial.Ready(DnaVialComponent dna))) {
            return;
        }
        if (!(ClientMobTextureCache.getPreviewEntity(dna) instanceof ClientMobTextureCache.PreviewEntityResult.Ready(LivingEntity entity))) {
            return;
        }
        int boxH = Math.max(24, y1 - y0);
        float bbH = Math.max(0.35f, entity.getBbHeight());
        float bbW = Math.max(0.35f, entity.getBbWidth());
        float maxDim = Math.max(bbH, bbW * 1.15f);
        int scale = Math.round((boxH * 0.56f) / maxDim);
        scale = Math.max(11, Math.min(34, scale));
        if (dna.isHuman() && dna.isBaby()) {
            scale = Math.max(10, (int) (scale * 0.72f));
        }
        InventoryScreen.extractEntityInInventoryFollowsMouse(
                g, x0, y0, x1, y1, scale, 0.0625f, (float) mouseX, (float) mouseY, entity
        );
    }

    private static PreviewVial buildPreviewVial(String mobId, String variant, boolean isBaby) {
        if (mobId.isEmpty()) {
            return PreviewVial.None.INSTANCE;
        }
        Identifier id = Identifier.tryParse(mobId);
        if (!(id instanceof Identifier)) {
            return PreviewVial.None.INSTANCE;
        }
        DnaLifeStage stage = DnaVialComponent.HUMAN_DNA_ID.equals(id)
                ? (isBaby ? DnaLifeStage.BABY : DnaLifeStage.HUMAN)
                : (isBaby ? DnaLifeStage.BABY : DnaLifeStage.ADULT);
        return new PreviewVial.Ready(new DnaVialComponent(id, 100.0, 100, variant, stage, 0L, "", new CompoundTag()));
    }

    private static TransformStage parseStage(String name) {
        if (name.isEmpty()) {
            return TransformStage.IDLE;
        }
        try {
            return TransformStage.valueOf(name);
        } catch (IllegalArgumentException ignored) {
            return TransformStage.IDLE;
        }
    }

    private MonitorLookup resolveMonitor() {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.level instanceof ClientLevel)) {
            return MonitorLookup.Offline.INSTANCE;
        }
        BlockEntity be = mc.level.getBlockEntity(monitorPos);
        return be instanceof LabMonitorBlockEntity monitor
                ? new MonitorLookup.Connected(monitor)
                : MonitorLookup.Offline.INSTANCE;
    }

    private String fitText(String text, int maxW) {
        if (font.width(text) <= maxW) {
            return text;
        }
        String ellipsis = "...";
        int ellW = font.width(ellipsis);
        return font.plainSubstrByWidth(text, Math.max(12, maxW - ellW)) + ellipsis;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

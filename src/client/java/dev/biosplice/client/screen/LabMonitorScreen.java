package dev.biosplice.client.screen;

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

public class LabMonitorScreen extends Screen {
    private final BlockPos monitorPos;
    private final List<LabCameraMath.CameraEntry> cameras;
    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private String feedbackMessage = "";

    public LabMonitorScreen(BlockPos monitorPos, List<LabCameraMath.CameraEntry> cameras) {
        super(Component.literal("Lab Console Monitor"));
        this.monitorPos = monitorPos;
        this.cameras = cameras == null ? List.of() : List.copyOf(cameras);
    }

    @Override
    protected void init() {
        this.panelW = Math.min(360, Math.max(260, this.width - 32));
        this.panelH = Math.min(232, Math.max(188, this.height - 24));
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

        LabMonitorBlockEntity monitor = resolveMonitor();
        String mode = monitor != null ? monitor.mode() : "NONE";
        String status = monitor != null ? monitor.statusLine() : "OFFLINE";

        g.text(font, "Lab Console Monitor", panelX + 12, panelY + 8, 0xFF67E8F9);
        int badgeColor = monitor != null && monitor.isPodRunning() ? 0xFF38BDF8 : 0xFF4ADE80;
        String badge = fitText(status, 110);
        g.text(font, badge, panelX + panelW - 12 - font.width(badge), panelY + 8, badgeColor);

        if ("POD".equals(mode) && monitor != null) {
            renderPodBody(g, monitor, mouseX, mouseY);
        } else if ("ANALYZER".equals(mode) && monitor != null) {
            renderAnalyzerBody(g, monitor);
        } else {
            g.centeredText(font, "No Linked BioSplice Machine", panelX + panelW / 2, panelY + 76, 0xFF94A3B8);
            g.centeredText(font, "Connect to a Pod Controller or DNA Extractor via Bio-Pipes.", panelX + panelW / 2, panelY + 92, 0xFF64748B);
        }

        int footerLineY = cameras.size() > 4 ? panelY + panelH - 46 : panelY + panelH - 36;
        g.fill(panelX + 10, footerLineY, panelX + panelW - 10, footerLineY + 1, 0x6622D3EE);
        if (!feedbackMessage.isEmpty()) {
            g.centeredText(font, feedbackMessage, panelX + panelW / 2, footerLineY - 10, 0xFFF87171);
        }
        if (cameras.isEmpty()) {
            g.text(font, "No Lab Cameras in range (16 blocks)", panelX + 12, panelY + panelH - 23, 0xFF64748B);
        }

        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    private void renderPodBody(GuiGraphicsExtractor g, LabMonitorBlockEntity monitor, int mouseX, int mouseY) {
        int cardTop = panelY + 24;
        int cardH = cameras.size() > 4 ? 128 : 138;
        int sideW = (panelW - 88) / 2;
        int leftX = panelX + 12;
        int rightX = panelX + panelW - 12 - sideW;
        int midX = leftX + sideW + 6;
        int midW = rightX - midX - 6;

        boolean running = monitor.isPodRunning();
        g.fill(leftX, cardTop, leftX + sideW, cardTop + cardH, running ? 0xCC0D2840 : 0xCC0B1E30);
        g.outline(leftX, cardTop, sideW, cardH, running ? 0xFF38BDF8 : 0xFF1E3A5F);

        g.fill(rightX, cardTop, rightX + sideW, cardTop + cardH, 0xCC0B2620);
        g.outline(rightX, cardTop, sideW, cardH, 0xFF15803D);

        String leftHeader = running ? "LIVE SUBJECT (X)" : "SOURCE DNA (X)";
        g.centeredText(font, leftHeader, leftX + sideW / 2, cardTop + 5, running ? 0xFF38BDF8 : 0xFFFDE047);
        g.centeredText(font, "TARGET DNA (Y)", rightX + sideW / 2, cardTop + 5, 0xFF4ADE80);

        DnaVialComponent srcDna = buildPreviewVial(monitor.sourceMobId(), monitor.sourceVariant(), monitor.sourceIsBaby());
        DnaVialComponent dstDna = buildPreviewVial(monitor.targetMobId(), monitor.targetVariant(), monitor.targetIsBaby());

        int entityTop = cardTop + 16;
        int entityBottom = running ? cardTop + 74 : cardTop + cardH - 22;

        DnaVialComponent leftDisplayDna = srcDna;
        if (running && dstDna != null && monitor.torsoPercent() >= 55) {
            leftDisplayDna = dstDna;
        }
        renderPreviewEntity(g, leftDisplayDna, leftX + 6, entityTop, leftX + sideW - 6, entityBottom, mouseX, mouseY);
        renderPreviewEntity(g, dstDna, rightX + 6, cardTop + 16, rightX + sideW - 6, cardTop + cardH - 22, mouseX, mouseY);

        if (running) {
            TransformStage stage = parseStage(monitor.stageName());
            String stageText = "STAGE: " + stage.name();
            g.centeredText(font, fitText(stageText, sideW - 8), leftX + sideW / 2, entityBottom + 2, 0xFF67E8F9);
            int barX = leftX + 8;
            int barW = sideW - 16;
            int barY = entityBottom + 13;
            drawMiniStageBar(g, "Scale", monitor.scalePercent(), barX, barY, barW, stage == TransformStage.SCALE);
            drawMiniStageBar(g, "Limbs", monitor.limbsPercent(), barX, barY + 11, barW, stage == TransformStage.LIMBS);
            drawMiniStageBar(g, "Torso", monitor.torsoPercent(), barX, barY + 22, barW, stage == TransformStage.TORSO);
            drawMiniStageBar(g, "Head", monitor.headPercent(), barX, barY + 33, barW, stage == TransformStage.HEAD);
        } else {
            g.centeredText(font, fitText(monitor.leftLabel(), sideW - 10), leftX + sideW / 2, cardTop + cardH - 15, 0xFFFDE047);
        }

        g.centeredText(font, fitText(monitor.rightLabel(), sideW - 10), rightX + sideW / 2, cardTop + cardH - 15, 0xFF4ADE80);

        int centerX = midX + midW / 2;
        g.centeredText(font, "->", centerX, cardTop + 34, 0xFF22D3EE);
        int overall = monitor.primaryPercent();
        g.centeredText(font, overall + "%", centerX, cardTop + 48, 0xFFFFFFFF);
        drawProgressBar(g, midX + 2, cardTop + 60, midW - 4, 7, overall, 0xFF22D3EE);

        g.centeredText(font, "Purity", centerX, cardTop + 76, 0xFF94A3B8);
        int purity = monitor.secondaryPercent();
        int purityCol = purity >= 90 ? 0xFF4ADE80 : (purity >= 60 ? 0xFFFACC15 : 0xFFF87171);
        g.centeredText(font, purity + "%", centerX, cardTop + 86, purityCol);

        g.centeredText(font, "Fluid", centerX, cardTop + 102, 0xFF94A3B8);
        drawProgressBar(g, midX + 2, cardTop + 113, midW - 4, 6, monitor.fluidPercent(), 0xFF06B6D4);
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
        int labelW = 34;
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
            DnaVialComponent dna,
            int x0,
            int y0,
            int x1,
            int y1,
            int mouseX,
            int mouseY
    ) {
        if (dna == null) {
            return;
        }
        LivingEntity entity = ClientMobTextureCache.getPreviewEntity(dna);
        if (entity == null) {
            return;
        }
        int boxH = Math.max(24, y1 - y0);
        int scale = Math.max(12, Math.min(26, boxH / 3));
        if (dna.isHuman() && dna.isBaby()) {
            scale = Math.max(10, (int) (scale * 0.7f));
        }
        InventoryScreen.extractEntityInInventoryFollowsMouse(
                g, x0, y0, x1, y1, scale, 0.0625f, (float) mouseX, (float) mouseY, entity
        );
    }

    private static DnaVialComponent buildPreviewVial(String mobId, String variant, boolean isBaby) {
        if (mobId == null || mobId.isEmpty()) {
            return null;
        }
        Identifier id = Identifier.tryParse(mobId);
        if (id == null) {
            return null;
        }
        DnaLifeStage stage = DnaVialComponent.HUMAN_DNA_ID.equals(id)
                ? (isBaby ? DnaLifeStage.BABY : DnaLifeStage.HUMAN)
                : (isBaby ? DnaLifeStage.BABY : DnaLifeStage.ADULT);
        return new DnaVialComponent(id, 100.0, 100, variant == null ? "" : variant, stage, 0L, "", new CompoundTag());
    }

    private static TransformStage parseStage(String name) {
        if (name == null || name.isEmpty()) {
            return TransformStage.IDLE;
        }
        try {
            return TransformStage.valueOf(name);
        } catch (IllegalArgumentException ignored) {
            return TransformStage.IDLE;
        }
    }

    private LabMonitorBlockEntity resolveMonitor() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || monitorPos == null) {
            return null;
        }
        BlockEntity be = mc.level.getBlockEntity(monitorPos);
        return be instanceof LabMonitorBlockEntity monitor ? monitor : null;
    }

    private String fitText(String text, int maxW) {
        if (text == null) {
            return "";
        }
        if (font.width(text) <= maxW) {
            return text;
        }
        return font.plainSubstrByWidth(text, Math.max(12, maxW - 4));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

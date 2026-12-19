package dev.biosplice.client.screen;

import dev.biosplice.block.DnaAnalyzerBlockEntity;
import dev.biosplice.menu.DnaAnalyzerMenu;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

public class DnaAnalyzerScreen extends AbstractContainerScreen<DnaAnalyzerMenu> {
    private static final Identifier BG = BioSpliceRegistries.id("textures/gui/dna_analyzer.png");
    private static final Identifier ARROW_BG = BioSpliceRegistries.id("textures/gui/dna_arrow_bg.png");
    private static final Identifier ARROW_FILL = BioSpliceRegistries.id("textures/gui/dna_arrow_fill.png");

    public DnaAnalyzerScreen(DnaAnalyzerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 176, 168);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos;
        int y = topPos;
        g.blit(RenderPipelines.GUI_TEXTURED, BG, x, y, 0, 0, imageWidth, imageHeight, imageWidth, imageHeight);
        g.text(font, "DNA Extractor", x + 10, y + 5, 0xFF67E8F9);

        g.text(font, "Age", x + 10, y + 40, 0xFFFACC15);

        int ax = x + 60;
        int ay = y + 35;
        int aw = 52;
        int ah = 18;
        g.blit(RenderPipelines.GUI_TEXTURED, ARROW_BG, ax, ay, 0, 0, aw, ah, aw, ah);
        int fillW = (aw * menu.progressPercent()) / 100;
        if (fillW > 0) {
            g.blit(RenderPipelines.GUI_TEXTURED, ARROW_FILL, ax, ay, 0, 0, fillW, ah, aw, ah);
        }

        int purity = menu.purity();
        int purityCol = purity >= 90 ? 0xFF4ADE80 : (purity >= 60 ? 0xFFFACC15 : 0xFFF87171);

        int gx = x + 150;
        int gy = y + 21;
        int gw = 14;
        int gh = 36;
        int fillH = (gh * Math.min(100, Math.max(0, purity))) / 100;
        if (fillH > 0) {
            int top = gy + gh - fillH;
            int liquidCol = (purityCol & 0x00FFFFFF) | 0xDD000000;
            g.fill(gx, top, gx + gw, gy + gh, liquidCol);
            g.fill(gx + 1, top, gx + 4, gy + gh, 0x55FFFFFF);
            long t = System.currentTimeMillis() / 110L;
            if (menu.progressPercent() > 0) {
                int by = gy + gh - 2 - (int) (t % Math.max(4, fillH));
                g.fill(gx + 6, by, gx + 8, by + 2, 0xDDE0F2FE);
            }
        }
        g.centeredText(font, purity + "%", gx + gw / 2, y + 60, purityCol);

        String status;
        int statusCol;
        if (!menu.assemblyValid()) {
            status = "Build 3x2 Frame + Grinder Above";
            statusCol = 0xFFF87171;
        } else if (!menu.hasVial()) {
            status = "Insert Empty Bio-Vial";
            statusCol = 0xFFFACC15;
        } else {
            String mob = DnaAnalyzerBlockEntity.mobNameFromCode(menu.mobCode());
            String stage = switch (menu.stageCode()) {
                case 1 -> "Baby";
                case 2 -> "Baby (Permanent)";
                case 3 -> "Player";
                default -> "";
            };
            status = stage.isEmpty() || "Empty".equals(mob) || "Player".equals(mob)
                    ? mob + " — Purity: " + purity + "%"
                    : mob + " — " + stage;
            statusCol = 0xFFE2E8F0;
        }
        g.centeredText(font, status, x + imageWidth / 2, y + 72, statusCol);
    }
}

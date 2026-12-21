package dev.biosplice.client.screen;

import dev.biosplice.menu.DnaSplicerMenu;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

public class DnaSplicerScreen extends AbstractContainerScreen<DnaSplicerMenu> {
    private static final Identifier BG = BioSpliceRegistries.id("textures/gui/dna_splicer.png");
    private static final Identifier ARROW_BG = BioSpliceRegistries.id("textures/gui/dna_arrow_bg.png");
    private static final Identifier ARROW_FILL = BioSpliceRegistries.id("textures/gui/dna_arrow_fill.png");

    public DnaSplicerScreen(DnaSplicerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 176, 168);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos;
        int y = topPos;
        g.blit(RenderPipelines.GUI_TEXTURED, BG, x, y, 0, 0, imageWidth, imageHeight, imageWidth, imageHeight);
        g.text(font, "DNA Fusion Splicer", x + 10, y + 5, 0xFF67E8F9);

        g.text(font, "Origin", x + 52, y + 22, 0xFFFDE047);
        g.text(font, "Target", x + 52, y + 54, 0xFF4ADE80);
        g.text(font, "Splice", x + 107, y + 22, 0xFF67E8F9);
        g.text(font, "Dirty", x + 139, y + 22, 0xFF94A3B8);

        int ax = x + 52;
        int ay = y + 34;
        int aw = 52;
        int ah = 18;
        g.blit(RenderPipelines.GUI_TEXTURED, ARROW_BG, ax, ay, 0, 0, aw, ah, aw, ah);
        int fillW = (aw * menu.progressPercent()) / 100;
        if (fillW > 0) {
            g.blit(RenderPipelines.GUI_TEXTURED, ARROW_FILL, ax, ay, 0, 0, fillW, ah, aw, ah);
        }

        int purity = menu.combinedPurity();
        if (purity > 0) {
            int col = purity >= 90 ? 0xFF4ADE80 : (purity >= 60 ? 0xFFFACC15 : 0xFFF87171);
            g.centeredText(font, "Splice Purity: " + purity + "%", x + imageWidth / 2, y + 72, col);
        } else {
            g.centeredText(font, "Insert Origin & Target", x + imageWidth / 2, y + 72, 0xFF94A3B8);
        }
    }
}

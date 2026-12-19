package dev.biosplice.client.screen;

import dev.biosplice.menu.VialPurifierMenu;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

public class VialPurifierScreen extends AbstractContainerScreen<VialPurifierMenu> {
    private static final Identifier BG = BioSpliceRegistries.id("textures/gui/vial_purifier.png");
    private static final Identifier WASH_BG = BioSpliceRegistries.id("textures/gui/uv_wash_bg.png");
    private static final Identifier WASH_FILL = BioSpliceRegistries.id("textures/gui/uv_wash_fill.png");

    public VialPurifierScreen(VialPurifierMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 176, 168);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos;
        int y = topPos;
        g.blit(RenderPipelines.GUI_TEXTURED, BG, x, y, 0, 0, imageWidth, imageHeight, imageWidth, imageHeight);
        g.text(font, "Vial Purifier", x + 10, y + 5, 0xFF67E8F9);

        g.centeredText(font, "Dirty", x + 42, y + 22, 0xFF94A3B8);
        g.centeredText(font, "Clean", x + 134, y + 22, 0xFF4ADE80);
        g.text(font, "Water", x + 42, y + 60, 0xFF38BDF8);

        int ax = x + 62;
        int ay = y + 33;
        int aw = 52;
        int ah = 14;
        g.blit(RenderPipelines.GUI_TEXTURED, WASH_BG, ax, ay, 0, 0, aw, ah, aw, ah);
        int fillW = (aw * menu.progressPercent()) / 100;
        if (fillW > 0) {
            g.blit(RenderPipelines.GUI_TEXTURED, WASH_FILL, ax, ay, 0, 0, fillW, ah, aw, ah);
            int beamX = ax + (int) ((System.currentTimeMillis() / 18L) % aw);
            g.fill(beamX, y + 31, beamX + 2, y + 48, 0x99E0F2FE);
        }

        int water = menu.waterPercent();
        g.text(font, "H\u2082O: " + water + "%", x + 102, y + 60, water > 0 ? 0xFF38BDF8 : 0xFFF87171);
        int barW = (160 * water) / 100;
        if (barW > 0) {
            g.fill(x + 8, y + 76, x + 8 + barW, y + 81, 0xDD06B6D4);
            g.fill(x + 8, y + 76, x + 8 + barW, y + 78, 0x9967E8F9);
        }
    }
}

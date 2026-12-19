package dev.biosplice.client.screen;

import dev.biosplice.menu.CryoFreezerMenu;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

public class CryoFreezerScreen extends AbstractContainerScreen<CryoFreezerMenu> {
    private static final Identifier BG = BioSpliceRegistries.id("textures/gui/cryo_freezer.png");

    public CryoFreezerScreen(CryoFreezerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 176, 168);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos;
        int y = topPos;
        g.blit(RenderPipelines.GUI_TEXTURED, BG, x, y, 0, 0, imageWidth, imageHeight, imageWidth, imageHeight);
        g.text(font, "Cryo-Freezer", x + 10, y + 5, 0xFF7DD3FC);

        g.text(font, "Coolant", x + 112, y + 24, 0xFF7DD3FC);
        g.text(font, "Vials: " + menu.storedCount() + "/9", x + 98, y + 63, 0xFF94A3B8);

        int bx = x + 154;
        int by = y + 20;
        int bw = 10;
        int bh = 54;
        int fillH = (bh * menu.coolantPercent()) / 100;
        if (fillH > 0) {
            int top = by + bh - fillH;
            g.fill(bx, top, bx + bw, by + bh, 0xDD38BDF8);
            g.fill(bx + 1, top, bx + 4, by + bh, 0x88E0F2FE);
        }
    }
}

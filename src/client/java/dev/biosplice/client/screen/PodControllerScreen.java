package dev.biosplice.client.screen;

import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.client.ClientMobTextureCache;
import dev.biosplice.dna.SplicedVialComponent;
import dev.biosplice.menu.PodControllerMenu;
import dev.biosplice.network.PodStartPayload;
import dev.biosplice.registry.BioSpliceRegistries;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public class PodControllerScreen extends AbstractContainerScreen<PodControllerMenu> {
    private static final Identifier BG = BioSpliceRegistries.id("textures/gui/pod_controller.png");
    private static final Identifier ARROW_BG = BioSpliceRegistries.id("textures/gui/dna_arrow_bg.png");
    private static final Identifier ARROW_FILL = BioSpliceRegistries.id("textures/gui/dna_arrow_fill.png");

    private int btnX;
    private int btnY;
    private int btnW;
    private int btnH;

    public PodControllerScreen(PodControllerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 176, 196);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    protected void init() {
        super.init();
        this.btnW = 112;
        this.btnH = 16;
        this.btnX = leftPos + (imageWidth - btnW) / 2;
        this.btnY = topPos + 93;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        if (mx >= btnX && mx <= btnX + btnW && my >= btnY && my <= btnY + btnH) {
            ClientPlayNetworking.send(new PodStartPayload(menu.podPos()));
            onClose();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos;
        int y = topPos;
        g.blit(RenderPipelines.GUI_TEXTURED, BG, x, y, 0, 0, imageWidth, imageHeight, imageWidth, imageHeight);
        g.text(font, "Pod Controller", x + 10, y + 5, 0xFF67E8F9);

        ItemStack spliced = menu.splicedVialStack();
        SplicedVialComponent comp = spliced.is(BioSpliceRegistries.SPLICED_DNA_VIAL)
                ? spliced.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT)
                : null;

        int leftPodX = x + 8;
        int rightPodX = x + 114;
        int podY = y + 19;
        int podW = 42;
        int podH = 48;

        String leftLabel = "";
        String rightLabel = "";

        if (comp != null) {
            leftLabel = comp.source().displayLabel();
            rightLabel = comp.target().displayLabel();
            LivingEntity srcEnt = ClientMobTextureCache.getPreviewEntity(comp.source().mobId(), comp.source().isBaby(), comp.source().variant());
            LivingEntity dstEnt = ClientMobTextureCache.getPreviewEntity(comp.target().mobId(), comp.target().isBaby(), comp.target().variant());
            int srcScale = (comp.source().isHuman() && comp.source().isBaby()) ? 11 : 17;
            int dstScale = (comp.target().isHuman() && comp.target().isBaby()) ? 11 : 17;
            if (srcEnt != null) {
                InventoryScreen.extractEntityInInventoryFollowsMouse(
                        g, leftPodX + 2, podY + 5, leftPodX + podW - 2, podY + podH - 5,
                        srcScale, 0.0625f, (float) mouseX, (float) mouseY, srcEnt
                );
            }
            if (dstEnt != null) {
                InventoryScreen.extractEntityInInventoryFollowsMouse(
                        g, rightPodX + 2, podY + 5, rightPodX + podW - 2, podY + podH - 5,
                        dstScale, 0.0625f, (float) mouseX, (float) mouseY, dstEnt
                );
            }
        }

        if (!leftLabel.isEmpty()) {
            String trimmed = fitText(leftLabel, 38);
            g.centeredText(font, trimmed, leftPodX + podW / 2, y + 69, 0xFF7DD3FC);
        }
        if (!rightLabel.isEmpty()) {
            String trimmed = fitText(rightLabel, 38);
            g.centeredText(font, trimmed, rightPodX + podW / 2, y + 69, 0xFF4ADE80);
        }

        int ax = x + 56;
        int ay = y + 21;
        int aw = 52;
        int ah = 18;
        g.blit(RenderPipelines.GUI_TEXTURED, ARROW_BG, ax, ay, 0, 0, aw, ah, aw, ah);
        int fillW = (aw * menu.progressPercent()) / 100;
        if (fillW > 0) {
            g.blit(RenderPipelines.GUI_TEXTURED, ARROW_FILL, ax, ay, 0, 0, fillW, ah, aw, ah);
        }

        int gx = x + 161;
        int gy = y + 19;
        int gw = 8;
        int gh = 48;
        int fh = (gh * menu.fluidPercent()) / 100;
        if (fh > 0) {
            int top = gy + gh - fh;
            g.fill(gx, top, gx + gw, gy + gh, 0xDD06B6D4);
            g.fill(gx + 1, top, gx + 3, gy + gh, 0xAA67E8F9);
            long t = System.currentTimeMillis() / 90L;
            for (int i = 0; i < 3; i++) {
                int by = gy + gh - 2 - (int) ((t + i * 17L) % Math.max(4, fh));
                int bx = gx + 1 + ((i * 3) % 5);
                if (by >= top) {
                    g.fill(bx, by, bx + 2, by + 2, 0xCCE0F2FE);
                }
            }
        }

        String status = TransformationPodBlockEntity.statusFromCode(menu.statusCode());
        int purity = menu.purity();
        String statusLine = purity > 0 && menu.statusCode() <= 1
                ? status + " — Purity: " + purity + "%"
                : status;
        int statusCol = menu.statusCode() == 1 ? 0xFF4ADE80
                : (menu.statusCode() >= 8 && menu.statusCode() <= 12 ? 0xFF38BDF8
                : (menu.statusCode() == 0 ? 0xFF94A3B8 : 0xFFF87171));
        g.centeredText(font, fitText(statusLine, 152), x + imageWidth / 2, y + 81, statusCol);

        boolean hovered = mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;
        int btnBg = hovered ? 0xFF0E7490 : 0xFF0B4666;
        int btnBorder = hovered ? 0xFF67E8F9 : 0xFF22D3EE;
        g.fill(btnX, btnY, btnX + btnW, btnY + btnH, btnBg);
        g.fill(btnX + 1, btnY + 1, btnX + btnW - 1, btnY + 2, hovered ? 0x88E0F2FE : 0x4467E8F9);
        g.outline(btnX, btnY, btnW, btnH, btnBorder);
        g.centeredText(font, "Start Sequence", btnX + btnW / 2, btnY + 4, 0xFFFFFFFF);
    }

    private String fitText(String text, int maxW) {
        if (font.width(text) <= maxW) {
            return text;
        }
        return font.plainSubstrByWidth(text, Math.max(12, maxW - 4));
    }
}

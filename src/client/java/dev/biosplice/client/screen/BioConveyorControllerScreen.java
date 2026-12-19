package dev.biosplice.client.screen;

import dev.biosplice.block.BioConveyorControllerBlockEntity;
import dev.biosplice.menu.BioConveyorControllerMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public class BioConveyorControllerScreen extends AbstractContainerScreen<BioConveyorControllerMenu> {
    public BioConveyorControllerScreen(BioConveyorControllerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 176, 178);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos;
        int y = topPos;

        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF0A0F1A);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, 0xFF334155);
        g.fill(x + 2, y + 2, x + imageWidth - 2, y + imageHeight - 2, 0xFF1E293B);
        g.fill(x + 3, y + 3, x + imageWidth - 3, y + imageHeight - 3, 0xFF243044);

        drawRivet(g, x + 4, y + 4);
        drawRivet(g, x + imageWidth - 6, y + 4);
        drawRivet(g, x + 4, y + imageHeight - 6);
        drawRivet(g, x + imageWidth - 6, y + imageHeight - 6);

        g.fill(x + 14, y + 4, x + imageWidth - 14, y + 16, 0xFF0F172A);
        g.fill(x + 15, y + 5, x + imageWidth - 15, y + 15, 0xFF162032);
        g.fill(x + 16, y + 15, x + imageWidth - 16, y + 16, 0xFF0891B2);
        g.centeredText(font, "Bio-Dissolution", x + imageWidth / 2, y + 6, 0xFF67E8F9);

        drawVialIcon(g, x + 31, y + 20);

        g.fill(x + 16, y + 32, x + 54, y + 70, 0xFF38BDF8);
        for (int i = 0; i < BioConveyorControllerBlockEntity.INPUT_SLOTS; i++) {
            int sx = x + 17 + (i % 2) * 18;
            int sy = y + 33 + (i / 2) * 18;
            drawRecessedSlot(g, sx, sy, 0xFF0E7490, 0xFF15293A);
        }

        int badgeX = x + 114;
        int badgeY = y + 17;
        g.fill(badgeX, badgeY, badgeX + 30, badgeY + 7, 0xFF38BDF8);
        g.fill(badgeX + 1, badgeY + 1, badgeX + 29, badgeY + 7, 0xFF0F2536);
        g.centeredText(font, "RNG%", badgeX + 15, badgeY - 1, 0xFF67E8F9);

        g.fill(x + 92, y + 23, x + 166, y + 79, 0xFF22C55E);
        for (int i = 0; i < BioConveyorControllerBlockEntity.OUTPUT_SLOTS; i++) {
            int sx = x + 93 + (i % 4) * 18;
            int sy = y + 24 + (i / 4) * 18;
            drawRecessedSlot(g, sx, sy, 0xFF15803D, 0xFF142B24);
        }

        drawDnaProgressArrow(g, x + 57, y + 45, menu.progressPercent(), menu.stageCode());

        g.fill(x + 4, y + 81, x + imageWidth - 4, y + 93, 0xFF0F172A);
        g.fill(x + 5, y + 82, x + imageWidth - 5, y + 92, 0xFF172133);
        g.fill(x + 2, y + 84, x + 4, y + 90, 0xFF22D3EE);
        g.fill(x + imageWidth - 4, y + 84, x + imageWidth - 2, y + 90, 0xFF22C55E);

        int pct = menu.progressPercent();
        String status;
        int statusColor;
        int ledColor;
        int struct = menu.structureCode();
        if (struct != BioConveyorControllerBlockEntity.STRUCT_VALID) {
            status = switch (struct) {
                case BioConveyorControllerBlockEntity.STRUCT_NO_BOOTH_CORE -> "NO BOOTH CORE";
                case BioConveyorControllerBlockEntity.STRUCT_NO_BOOTH_WALLS -> "SEAL BOOTH";
                case BioConveyorControllerBlockEntity.STRUCT_NO_BELT -> "NEED 3x BELT";
                case BioConveyorControllerBlockEntity.STRUCT_NO_GATE -> "NO INTAKE GATE";
                case BioConveyorControllerBlockEntity.STRUCT_NO_ARMS -> "NEED 2x EMITTERS";
                default -> "INCOMPLETE";
            };
            statusColor = 0xFFF87171;
            ledColor = 0xFFEF4444;
        } else {
            int stage = menu.stageCode();
            if (stage == BioConveyorControllerBlockEntity.STAGE_CONVEYING) {
                status = "CONVEYING " + pct + "%";
                statusColor = 0xFF38BDF8;
                ledColor = 0xFF38BDF8;
            } else if (stage == BioConveyorControllerBlockEntity.STAGE_BEAM) {
                status = "SQUEEZING " + pct + "%";
                statusColor = 0xFF22D3EE;
                ledColor = 0xFF22D3EE;
            } else if (stage == BioConveyorControllerBlockEntity.STAGE_DISSOLVING) {
                status = "DISSOLVING " + pct + "%";
                statusColor = 0xFF4ADE80;
                ledColor = 0xFF4ADE80;
            } else if (menu.inputVialCount() <= 0) {
                status = "INSERT VIALS";
                statusColor = 0xFFFBBF24;
                ledColor = 0xFFF59E0B;
            } else {
                status = "READY";
                statusColor = 0xFF4ADE80;
                ledColor = 0xFF22C55E;
            }
        }

        g.fill(x + 9, y + 85, x + 13, y + 89, (ledColor & 0x00FFFFFF) | 0x55000000);
        g.fill(x + 10, y + 86, x + 12, y + 88, ledColor);
        g.text(font, status, x + 16, y + 83, statusColor);

        if (struct == BioConveyorControllerBlockEntity.STRUCT_VALID && menu.inputVialCount() > 0) {
            String vials = "x" + menu.inputVialCount();
            g.text(font, vials, x + imageWidth - 9 - font.width(vials), y + 83, 0xFF94A3B8);
        }

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                drawRecessedSlot(g, x + 7 + col * 18, y + 95 + row * 18, 0xFF334155, 0xFF141C2B);
            }
        }
        g.fill(x + 68, y + 150, x + 108, y + 151, 0xFF334155);
        for (int col = 0; col < 9; col++) {
            drawRecessedSlot(g, x + 7 + col * 18, y + 153, 0xFF334155, 0xFF141C2B);
        }
    }

    private static void drawRivet(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x, y, x + 2, y + 2, 0xFF0F172A);
        g.fill(x, y, x + 1, y + 1, 0xFF64748B);
    }

    private static void drawVialIcon(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x + 1, y, x + 7, y + 1, 0xFF94A3B8);
        g.fill(x + 2, y + 1, x + 6, y + 2, 0xFFCBD5E1);
        g.fill(x + 1, y + 2, x + 7, y + 10, 0xFF64748B);
        g.fill(x + 2, y + 2, x + 6, y + 9, 0xFF1E293B);
        g.fill(x + 2, y + 5, x + 6, y + 9, 0xFF22D3EE);
        g.fill(x + 3, y + 3, x + 4, y + 8, 0x99E0F2FE);
    }

    private static void drawDnaProgressArrow(GuiGraphicsExtractor g, int x, int y, int pct, int stage) {
        int shaftW = 22;
        g.fill(x, y + 3, x + shaftW, y + 11, 0xFF111A2B);
        for (int i = 0; i < 6; i++) {
            int hx = x + shaftW + i;
            int half = 6 - i;
            g.fill(hx, y + 7 - half, hx + 1, y + 7 + half, 0xFF111A2B);
        }

        int totalW = 28;
        int fillW = pct > 0 ? Math.max(2, (totalW * pct) / 100) : 0;
        long now = System.currentTimeMillis();
        for (int dx = 0; dx < totalW; dx++) {
            int colX = x + dx;
            int topY;
            int botY;
            if (dx < shaftW) {
                topY = y + 4;
                botY = y + 10;
            } else {
                int half = Math.max(1, 5 - (dx - shaftW));
                topY = y + 7 - half;
                botY = y + 7 + half;
            }
            boolean lit = dx < fillW;
            if (lit) {
                float t = dx / (float) totalW;
                int r = (int) (34 + t * (74 - 34));
                int gr = (int) (211 + t * (222 - 211));
                int b = (int) (238 + t * (128 - 238));
                int col = 0xFF000000 | (r << 16) | (gr << 8) | b;
                g.fill(colX, topY, colX + 1, botY, col);
            } else {
                g.fill(colX, topY, colX + 1, botY, 0xFF1E293B);
            }
            if (dx < shaftW - 1) {
                double phase = dx * 0.55 - (stage != BioConveyorControllerBlockEntity.STAGE_IDLE ? now * 0.008 : 0.0);
                int w1 = y + 7 + (int) Math.round(Math.sin(phase) * 2.0);
                int w2 = y + 7 - (int) Math.round(Math.sin(phase) * 2.0);
                int strandCol = lit ? 0xFFECFEFF : 0xFF334155;
                g.fill(colX, w1, colX + 1, w1 + 1, strandCol);
                g.fill(colX, w2, colX + 1, w2 + 1, strandCol);
            }
        }
    }

    private static void drawRecessedSlot(GuiGraphicsExtractor g, int x, int y, int accent, int bg) {
        g.fill(x, y, x + 18, y + 18, 0xFF0B1120);
        g.fill(x + 1, y + 1, x + 17, y + 17, bg);
        g.fill(x + 1, y + 16, x + 17, y + 17, accent);
        g.fill(x + 16, y + 1, x + 17, y + 17, accent);
    }
}

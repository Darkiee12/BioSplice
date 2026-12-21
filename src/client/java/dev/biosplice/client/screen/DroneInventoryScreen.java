package dev.biosplice.client.screen;

import dev.biosplice.drone.DroneInventoryLayout;
import dev.biosplice.drone.DroneMissionState;
import dev.biosplice.menu.DroneInventoryMenu;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

public final class DroneInventoryScreen extends AbstractContainerScreen<DroneInventoryMenu> {
    private static final ItemStack GHOST_VIAL = new ItemStack(BioSpliceRegistries.SPLICED_DNA_VIAL);
    private static final ItemStack GHOST_SLOWNESS = PotionContents.createItemStack(Items.POTION, Potions.SLOWNESS);

    public DroneInventoryScreen(DroneInventoryMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 176, 198);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos;
        int y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xEE0B1726);
        g.outline(x, y, imageWidth, imageHeight, 0xFF22D3EE);
        g.fill(x + 2, y + 2, x + imageWidth - 2, y + 18, 0xFF10253B);
        g.text(font, "Lab Assist Drone", x + 10, y + 6, 0xFF67E8F9);

        DroneMissionState.WireState ws = DroneMissionState.WireState.fromId(menu.wireStateId());
        String statusText = switch (ws) {
            case IDLE -> "Standby";
            case SEARCHING -> "Scanning";
            case APPROACHING -> "Intercepting";
            case CAPTURING -> "Stasis Lock";
            case TRANSPORTING -> "Transporting";
            case INJECTING -> "Injecting";
            case RETRACTING -> "Retracting";
            case EXITING -> "Sealing Pod";
            case LOADING_VIAL -> "Loading Vial";
            case RETURNING -> "Docking";
        };
        g.text(font, statusText, x + imageWidth - font.width(statusText) - 10, y + 6, 0xFF4ADE80);

        g.text(font, "Vial", x + 17, y + 23, 0xFF94A3B8);
        int vialSlotIdx = DroneInventoryLayout.SlotSection.VIAL.startIndex();
        int vx = x + 17;
        int vy = y + 40;
        g.fill(vx, vy, vx + 18, vy + 18, 0xFF16273B);
        g.outline(vx, vy, 18, 18, 0xFF22D3EE);
        if (!menu.getSlot(vialSlotIdx).hasItem()) {
            g.item(GHOST_VIAL, vx + 1, vy + 1);
            g.fill(vx + 1, vy + 1, vx + 17, vy + 17, 0x990B1726);
        }

        g.text(font, "Slowness Potions", x + 78, y + 23, 0xFF94A3B8);
        int potionStart = DroneInventoryLayout.SlotSection.POTION.startIndex();
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 4; col++) {
                int sx = x + 78 + col * 18;
                int sy = y + 32 + row * 18;
                g.fill(sx, sy, sx + 18, sy + 18, 0xFF16273B);
                g.outline(sx, sy, 18, 18, 0xFF334155);
                int idx = potionStart + row * 4 + col;
                if (!menu.getSlot(idx).hasItem()) {
                    g.item(GHOST_SLOWNESS, sx + 1, sy + 1);
                    g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0x990B1726);
                }
            }
        }

        g.text(font, "Recovered Gear", x + 8, y + 74, 0xFFF59E0B);
        for (int col = 0; col < DroneInventoryLayout.SlotSection.CARGO_HOLD.slotCount(); col++) {
            int sx = x + 7 + col * 18;
            int sy = y + 84;
            g.fill(sx, sy, sx + 18, sy + 18, 0xFF132033);
            g.outline(sx, sy, 18, 18, 0xFF475569);
        }

        g.fill(x + 7, y + 111, x + 169, y + 188, 0xFF0E1D30);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                int sx = x + 7 + col * 18;
                int sy = y + 111 + row * 18;
                g.outline(sx, sy, 18, 18, 0xFF27374D);
            }
        }
        for (int col = 0; col < 9; col++) {
            int sx = x + 7 + col * 18;
            int sy = y + 169;
            g.outline(sx, sy, 18, 18, 0xFF334155);
        }
    }
}

package dev.biosplice.client.screen;

import dev.biosplice.client.screen.trait.LogTerminalPanel;
import dev.biosplice.client.screen.trait.PostAnalyzePanel;
import dev.biosplice.client.screen.trait.PreAnalyzePanel;
import dev.biosplice.client.screen.trait.TelemetryPanel;
import dev.biosplice.client.trait.ClientChamberCache;
import dev.biosplice.domain.trait.ChamberColorPalette;
import dev.biosplice.domain.trait.ChamberLogBuffer;
import dev.biosplice.domain.trait.TraitChamberState;
import dev.biosplice.domain.trait.TraitChamberUiLayout;
import dev.biosplice.menu.TraitSplicerMenu;
import dev.biosplice.network.ChamberStateSyncS2CPayload;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Optional;

public final class TraitSplicerScreen extends AbstractContainerScreen<TraitSplicerMenu> {
    private static final int PANEL_W = TraitChamberUiLayout.PANEL_W;
    private static final int PANEL_H = TraitChamberUiLayout.PANEL_H;
    private static final int HEADER_H = TraitChamberUiLayout.HEADER_H;
    private static final int BODY_H = TraitChamberUiLayout.BODY_H;

    private boolean logTabActive = false;
    private final PostAnalyzePanel postAnalyzePanel = new PostAnalyzePanel();
    private final LogTerminalPanel logTerminalPanel = new LogTerminalPanel();

    public TraitSplicerScreen(TraitSplicerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, PANEL_W, PANEL_H);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    public BlockPos controllerPos() {
        return menu.controllerPos();
    }

    private ChamberStateSyncS2CPayload resolveState() {
        BlockPos pos = menu.controllerPos();
        ChamberStateSyncS2CPayload cached = ClientChamberCache.getState(pos);
        if (cached != null) {
            return cached;
        }
        return new ChamberStateSyncS2CPayload(
                pos, menu.phase(), menu.progressPercent(), 100,
                Optional.empty(), "", menu.chamberValid(), menu.isSlotLocked(),
                Optional.empty(), Optional.empty(), false,
                ChamberColorPalette.SCAN_CYAN, List.of(), false, false, false, 0
        );
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int x = leftPos;
        int y = topPos;
        double mx = event.x();
        double my = event.y();
        BlockPos pos = menu.controllerPos();

        if (hit(mx, my, x + 278, y + 4, 62, 14)) {
            logTabActive = false;
            menu.setVialSlotVisible(resolveState().phase() == TraitChamberState.Phase.ANALYZED_READY);
            return true;
        }
        if (hit(mx, my, x + 344, y + 4, 66, 14)) {
            logTabActive = true;
            menu.setVialSlotVisible(false);
            ClientChamberCache.clearUnread(pos);
            return true;
        }

        ChamberStateSyncS2CPayload state = resolveState();
        int bodyY = y + HEADER_H;
        if (logTabActive) {
            if (logTerminalPanel.mouseClicked(x, bodyY, PANEL_W, BODY_H, mx, my)) {
                return true;
            }
        } else {
            boolean handled = switch (state.phase()) {
                case IDLE -> PreAnalyzePanel.mouseClicked(x, bodyY, PANEL_W, BODY_H, pos, state, mx, my);
                case ANALYZED_READY -> postAnalyzePanel.mouseClicked(x, y, pos, state, menu.vialStack().is(Items.MILK_BUCKET), mx, my);
                case ANALYZING, TRAINING, PURGING, ABORTING -> TelemetryPanel.mouseClicked(x, y, pos, mx, my);
            };
            if (handled) {
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double deltaX, double deltaY) {
        int x = leftPos;
        if (logTabActive) {
            return logTerminalPanel.mouseScrolled(deltaY);
        }
        if (resolveState().phase() == TraitChamberState.Phase.ANALYZED_READY
                && postAnalyzePanel.mouseScrolled(x, topPos, mx, my, deltaY)) {
            return true;
        }
        return super.mouseScrolled(mx, my, deltaX, deltaY);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos;
        int y = topPos;
        BlockPos pos = menu.controllerPos();
        ChamberStateSyncS2CPayload state = resolveState();
        menu.setVialSlotVisible(!logTabActive && state.phase() == TraitChamberState.Phase.ANALYZED_READY);
        ChamberLogBuffer logBuffer = ClientChamberCache.getLog(pos);

        g.fill(x, y, x + PANEL_W, y + PANEL_H, 0xF20A111D);
        g.outline(x, y, PANEL_W, PANEL_H, 0xFF22D3EE);
        g.fill(x + 1, y + 1, x + PANEL_W - 1, y + HEADER_H, 0xFF101C2E);
        g.text(font, "Trait Chamber Controller", x + 10, y + 7, 0xFF67E8F9);

        String badge = state.phase() == TraitChamberState.Phase.IDLE && state.subjectUuid().isPresent()
                ? "DETECTED"
                : state.phase().badge();
        int badgeCol = switch (state.phase()) {
            case ANALYZED_READY -> 0xFF34D399;
            case ANALYZING, TRAINING, PURGING -> 0xFF38BDF8;
            case ABORTING -> 0xFFF87171;
            case IDLE -> state.subjectUuid().isPresent() ? 0xFFFBBF24 : 0xFF94A3B8;
        };
        g.text(font, "[" + badge + "]", x + 154, y + 7, badgeCol);

        drawTab(g, x + 278, y + 4, 62, 14, "Chamber", !logTabActive, 0);
        int unread = logTabActive ? 0 : ClientChamberCache.unreadAlerts(pos);
        drawTab(g, x + 344, y + 4, 66, 14, unread > 0 ? "Log (" + unread + ")" : "Log", logTabActive, unread);

        int bodyY = y + HEADER_H;
        @Nullable List<Component> hoverTip = null;
        if (logTabActive) {
            logTerminalPanel.render(g, font, x, bodyY, PANEL_W, BODY_H, logBuffer, mouseX, mouseY);
        } else {
            switch (state.phase()) {
                case IDLE -> PreAnalyzePanel.render(g, font, x, bodyY, PANEL_W, BODY_H, state, mouseX, mouseY);
                case ANALYZED_READY -> hoverTip = postAnalyzePanel.render(g, font, x, y, state, menu.vialStack().is(Items.MILK_BUCKET), mouseX, mouseY);
                case ANALYZING, TRAINING, PURGING, ABORTING -> TelemetryPanel.render(g, font, x, y, state, logBuffer, menu.vialStack().is(Items.MILK_BUCKET), mouseX, mouseY);
            }
        }

        TraitChamberUiLayout.Rect inv = TraitChamberUiLayout.PLAYER_INVENTORY_BOX;
        g.fill(x + inv.x(), y + inv.y(), x + inv.right(), y + inv.bottom(), 0x660F172A);
        g.outline(x + inv.x(), y + inv.y(), inv.w(), inv.h(), 0xFF1E293B);

        if (hoverTip != null && !hoverTip.isEmpty()) {
            g.setComponentTooltipForNextFrame(this.font, hoverTip, mouseX, mouseY);
        }
    }

    private void drawTab(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean active, int unread) {
        g.fill(x, y, x + w, y + h, active ? 0xFF075985 : 0xFF131D2E);
        g.outline(x, y, w, h, active ? 0xFF38BDF8 : (unread > 0 ? 0xFFFBBF24 : 0xFF334155));
        g.text(font, label, x + (w - font.width(label)) / 2, y + 3, active ? 0xFFFFFFFF : (unread > 0 ? 0xFFFBBF24 : 0xFF94A3B8));
    }

    private static boolean hit(double mx, double my, int bx, int by, int bw, int bh) {
        return mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
    }
}

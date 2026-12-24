package dev.biosplice.client.screen.trait;

import dev.biosplice.domain.trait.ChamberLogBuffer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;

public final class LogTerminalPanel {
    private static final String[] FILTERS = {"ALL", "INFO", "WARN", "ERR"};

    private int activeFilter = 0;
    private boolean followTail = true;
    private int scrollOffset = 0;

    public void render(
            GuiGraphicsExtractor g,
            Font font,
            int x,
            int y,
            int w,
            int h,
            ChamberLogBuffer buffer,
            int mouseX,
            int mouseY
    ) {
        g.fill(x + 6, y + 4, x + w - 6, y + h - 4, 0xFF0F1419);
        g.outline(x + 6, y + 4, w - 12, h - 8, 0xFF1E3A5F);

        int fx = x + 12;
        for (int i = 0; i < FILTERS.length; i++) {
            boolean active = activeFilter == i;
            boolean hov = hit(mouseX, mouseY, fx, y + 8, 40, 14);
            g.fill(fx, y + 8, fx + 40, y + 22, active ? 0xFF075985 : (hov ? 0xFF1E293B : 0xFF131B26));
            g.outline(fx, y + 8, 40, 14, active ? 0xFF38BDF8 : 0xFF334155);
            g.text(font, FILTERS[i], fx + (40 - font.width(FILTERS[i])) / 2, y + 11, active ? 0xFFFFFFFF : 0xFF94A3B8);
            fx += 44;
        }

        int followX = x + w - 68;
        g.fill(followX, y + 8, followX + 56, y + 22, followTail ? 0xFF14532D : 0xFF1E293B);
        g.outline(followX, y + 8, 56, 14, followTail ? 0xFF34D399 : 0xFF475569);
        String fLabel = followTail ? "Follow: ON" : "Follow";
        g.text(font, fLabel, followX + (56 - font.width(fLabel)) / 2, y + 11, followTail ? 0xFF4ADE80 : 0xFF94A3B8);

        List<ChamberLogBuffer.LogEntry> filtered = filterEntries(buffer.snapshot());
        int lineH = 11;
        int maxLines = Math.max(1, (h - 36) / lineH);
        int maxScroll = Math.max(0, filtered.size() - maxLines);
        if (followTail) {
            scrollOffset = maxScroll;
        } else {
            scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset));
        }

        if (filtered.isEmpty()) {
            g.text(font, "No chamber events recorded yet.", x + 14, y + 32, 0xFF64748B);
            return;
        }

        for (int i = 0; i < maxLines && (i + scrollOffset) < filtered.size(); i++) {
            ChamberLogBuffer.LogEntry entry = filtered.get(i + scrollOffset);
            int ly = y + 28 + i * lineH;
            String ts = entry.formattedTimestamp();
            String lvl = String.format("%-4s", entry.severity().tag());
            g.text(font, ts, x + 12, ly, 0xFF64748B);
            int lvlX = x + 12 + font.width("D99 23:59:59 ") + 2;
            g.text(font, "| " + lvl + " | ", lvlX, ly, entry.severity().colorArgb());
            int msgX = lvlX + font.width("| WARN | ");
            int availW = Math.max(40, (x + w - 12) - msgX);
            g.text(font, font.plainSubstrByWidth(entry.message(), availW), msgX, ly, 0xFFE2E8F0);
        }
    }

    public boolean mouseClicked(int x, int y, int w, int h, double mx, double my) {
        int fx = x + 12;
        for (int i = 0; i < FILTERS.length; i++) {
            if (hit(mx, my, fx, y + 8, 40, 14)) {
                activeFilter = i;
                return true;
            }
            fx += 44;
        }
        int followX = x + w - 68;
        if (hit(mx, my, followX, y + 8, 56, 14)) {
            followTail = !followTail;
            return true;
        }
        return false;
    }

    public boolean mouseScrolled(double deltaY) {
        followTail = false;
        scrollOffset = Math.max(0, scrollOffset + (deltaY > 0 ? -1 : 1));
        return true;
    }

    private List<ChamberLogBuffer.LogEntry> filterEntries(List<ChamberLogBuffer.LogEntry> all) {
        if (activeFilter == 0) {
            return all;
        }
        List<ChamberLogBuffer.LogEntry> out = new ArrayList<>();
        for (ChamberLogBuffer.LogEntry e : all) {
            boolean match = switch (activeFilter) {
                case 1 -> e.severity() == ChamberLogBuffer.Severity.INFO || e.severity() == ChamberLogBuffer.Severity.OK;
                case 2 -> e.severity() == ChamberLogBuffer.Severity.WARN;
                case 3 -> e.severity() == ChamberLogBuffer.Severity.ERR;
                default -> true;
            };
            if (match) out.add(e);
        }
        return out;
    }

    private static boolean hit(double mx, double my, int bx, int by, int bw, int bh) {
        return mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
    }
}

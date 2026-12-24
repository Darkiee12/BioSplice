package dev.biosplice.client.screen.trait;

import dev.biosplice.domain.trait.ChamberLogBuffer;
import dev.biosplice.domain.trait.TraitDefinition;
import dev.biosplice.domain.trait.TraitRegistry;
import dev.biosplice.network.ChamberAbortC2SPayload;
import dev.biosplice.network.ChamberStateSyncS2CPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;

import java.util.List;

public final class TelemetryPanel {
    private TelemetryPanel() {}

    public static void render(
            GuiGraphicsExtractor g,
            Font font,
            int x,
            int y,
            int w,
            int h,
            ChamberStateSyncS2CPayload state,
            ChamberLogBuffer logBuffer,
            int mouseX,
            int mouseY
    ) {
        SubjectViewportWidget.renderSubjectAndBrain(
                g, font, x + 8, y + 6, 124, h - 12,
                state.subjectUuid(), state.subjectName(), state.subjectSpineHorizontal(),
                state.phase(), state.fluidColorRgb(), mouseX, mouseY
        );

        int rx = x + 140;
        int rw = w - 148;
        g.fill(rx, y + 6, rx + rw, y + h - 6, 0xFF0E1726);
        g.outline(rx, y + 6, rw, h - 12, 0xFF1E3A5F);

        int pct = state.totalTicks() > 0 ? Math.min(100, (state.elapsedTicks() * 100) / state.totalTicks()) : 0;
        int etaSec = Math.max(0, (state.totalTicks() - state.elapsedTicks() + 19) / 20);
        g.text(font, state.phase().label() + "  (" + pct + "%)", rx + 10, y + 14, 0xFF67E8F9);
        g.text(font, "ETA: " + etaSec + "s", rx + rw - 10 - font.width("ETA: " + etaSec + "s"), y + 14, 0xFF94A3B8);

        int barX = rx + 10;
        int barY = y + 28;
        int barW = rw - 20;
        g.fill(barX, barY, barX + barW, barY + 8, 0xFF1E293B);
        int fillW = (barW * pct) / 100;
        int fluidArgb = 0xFF000000 | (state.fluidColorRgb() & 0xFFFFFF);
        if (fillW > 0) {
            g.fill(barX, barY, barX + fillW, barY + 8, fluidArgb);
        }

        String activeTrait = state.activeTraitId()
                .map(id -> TraitRegistry.instance().getTrait(id).map(TraitDefinition::displayNameText).orElse(id.getPath()))
                .orElse("DNA & Neural Scan");
        g.fill(rx + 10, y + 43, rx + 20, y + 53, fluidArgb);
        g.outline(rx + 10, y + 43, 10, 10, 0xFFFFFFFF);
        g.text(font, "Active: " + activeTrait, rx + 25, y + 44, 0xFFE2E8F0);

        g.fill(rx + 10, y + 60, rx + rw - 10, y + h - 34, 0xFF0F1419);
        g.outline(rx + 10, y + 60, rw - 20, h - 94, 0xFF1E293B);
        List<ChamberLogBuffer.LogEntry> snap = logBuffer.snapshot();
        int maxLines = Math.max(1, (h - 102) / 11);
        int start = Math.max(0, snap.size() - maxLines);
        for (int i = start; i < snap.size(); i++) {
            ChamberLogBuffer.LogEntry e = snap.get(i);
            int ly = y + 64 + (i - start) * 11;
            g.text(font, font.plainSubstrByWidth(e.formattedLine(), rw - 28), rx + 14, ly, e.severity().colorArgb());
        }

        int bx = rx + rw - 88;
        int by = y + h - 28;
        boolean hov = hit(mouseX, mouseY, bx, by, 78, 18);
        g.fill(bx, by, bx + 78, by + 18, hov ? 0xFF991B1B : 0xFF7F1D1D);
        g.outline(bx, by, 78, 18, 0xFFF87171);
        g.text(font, "Abort", bx + (78 - font.width("Abort")) / 2, by + 5, 0xFFFFFFFF);
    }

    public static boolean mouseClicked(int x, int y, int w, int h, BlockPos pos, double mx, double my) {
        int bx = x + w - 96;
        int by = y + h - 28;
        if (hit(mx, my, bx, by, 78, 18)) {
            ClientPlayNetworking.send(new ChamberAbortC2SPayload(pos, false));
            return true;
        }
        return false;
    }

    private static boolean hit(double mx, double my, int bx, int by, int bw, int bh) {
        return mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
    }
}

package dev.biosplice.client.screen.trait;

import dev.biosplice.domain.trait.TraitChamberState;
import dev.biosplice.network.ChamberStartAnalyzeC2SPayload;
import dev.biosplice.network.ChamberStateSyncS2CPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;

public final class PreAnalyzePanel {
    private PreAnalyzePanel() {}

    public static void render(
            GuiGraphicsExtractor g,
            Font font,
            int x,
            int y,
            int w,
            int h,
            ChamberStateSyncS2CPayload state,
            int mouseX,
            int mouseY
    ) {
        SubjectViewportWidget.renderSubjectAndBrain(
                g, font, x + 8, y + 6, 132, h - 12,
                state.subjectUuid(), state.subjectName(), state.subjectSpineHorizontal(),
                state.phase(), state.fluidColorRgb(), mouseX, mouseY
        );

        int rx = x + 150;
        int rw = w - 158;
        g.fill(rx, y + 6, rx + rw, y + h - 6, 0xFF0E1726);

        boolean hasSubject = state.subjectUuid().isPresent();
        String statusLine = !state.chamberValid()
                ? "Complete chamber structure first"
                : (hasSubject ? state.subjectName() : "Waiting for a subject to enter");
        g.text(font, font.plainSubstrByWidth(statusLine, rw - 20), rx + 10, y + 16, hasSubject && state.chamberValid() ? 0xFFF8FAFC : 0xFFFBBF24);

        boolean canAnalyze = state.chamberValid() && hasSubject && state.phase() == TraitChamberState.Phase.IDLE;
        int bx = rx + 10;
        int by = y + h - 32;
        int bw = 128;
        int bh = 20;
        boolean hovered = hit(mouseX, mouseY, bx, by, bw, bh);
        int bg = canAnalyze ? (hovered ? 0xFF0369A1 : 0xFF075985) : 0xFF1E293B;
        g.fill(bx, by, bx + bw, by + bh, bg);
        String label = "Analyze Subject";
        g.text(font, label, bx + (bw - font.width(label)) / 2, by + 6, canAnalyze ? 0xFFFFFFFF : 0xFF64748B);
    }

    public static boolean mouseClicked(
            int x,
            int y,
            int w,
            int h,
            BlockPos pos,
            ChamberStateSyncS2CPayload state,
            double mx,
            double my
    ) {
        boolean canAnalyze = state.chamberValid() && state.subjectUuid().isPresent() && state.phase() == TraitChamberState.Phase.IDLE;
        int bx = x + 160;
        int by = y + h - 32;
        if (canAnalyze && hit(mx, my, bx, by, 128, 20)) {
            ClientPlayNetworking.send(new ChamberStartAnalyzeC2SPayload(pos));
            return true;
        }
        return false;
    }

    private static boolean hit(double mx, double my, int bx, int by, int bw, int bh) {
        return mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
    }
}

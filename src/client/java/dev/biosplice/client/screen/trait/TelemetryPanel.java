package dev.biosplice.client.screen.trait;

import dev.biosplice.domain.trait.ChamberLogBuffer;
import dev.biosplice.domain.trait.TraitChamberState;
import dev.biosplice.domain.trait.TraitChamberUiLayout;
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
            ChamberStateSyncS2CPayload state,
            ChamberLogBuffer logBuffer,
            boolean hasMilkBucket,
            int mouseX,
            int mouseY
    ) {
        TraitChamberUiLayout.Rect subjBox = TraitChamberUiLayout.LEFT_SUBJECT_BOX;
        SubjectViewportWidget.renderSubjectAndBrain(
                g, font, x + subjBox.x(), y + subjBox.y(), subjBox.w(), subjBox.h(),
                state.subjectUuid(), state.subjectName(), state.subjectSpineHorizontal(),
                state.phase(), state.fluidColorRgb(), mouseX, mouseY
        );

        float progress01 = state.totalTicks() > 0 ? Math.min(1.0f, (float) state.elapsedTicks() / state.totalTicks()) : 0.0f;
        boolean hasVial = state.activeMobId().isPresent();
        TransferConduitWidget.render(
                g, x, y, state.phase(), state.fluidColorRgb(),
                hasVial, hasMilkBucket || state.phase() == TraitChamberState.Phase.PURGING, true,
                progress01
        );

        TraitChamberUiLayout.Rect mobBox = TraitChamberUiLayout.LEFT_MOB_REAGENT_BOX;
        g.fill(x + mobBox.x(), y + mobBox.y(), x + mobBox.right(), y + mobBox.bottom(), 0xFF0E1726);
        g.outline(x + mobBox.x(), y + mobBox.y(), mobBox.w(), mobBox.h(), 0xFF1E3A5F);
        g.text(font, "Reagent Feed", x + mobBox.x() + 5, y + mobBox.y() + 3, 0xFF67E8F9);

        TraitChamberUiLayout.Rect slotFrame = TraitChamberUiLayout.SLOT0_FRAME;
        g.fill(x + slotFrame.x(), y + slotFrame.y(), x + slotFrame.right(), y + slotFrame.bottom(), 0xFF0A101B);
        g.outline(x + slotFrame.x(), y + slotFrame.y(), slotFrame.w(), slotFrame.h(), 0xFFF87171);

        TraitChamberUiLayout.Rect previewBox = TraitChamberUiLayout.MOB_PREVIEW_BOX;
        if (hasVial) {
            SubjectViewportWidget.renderMobPreview(
                    g, font, x + previewBox.x(), y + previewBox.y(), previewBox.w(), previewBox.h(),
                    state.activeMobId(), state.activeMobBaby(), mouseX, mouseY
            );
        } else if (state.phase() == TraitChamberState.Phase.PURGING || hasMilkBucket) {
            g.text(font, "Purging", x + previewBox.x() + 2, y + previewBox.y() + 10, 0xFFF2EFE6);
            g.text(font, "Milk Flush", x + previewBox.x() + 2, y + previewBox.y() + 21, 0xFF94A3B8);
        } else {
            g.text(font, state.phase().label(), x + previewBox.x() + 2, y + previewBox.y() + 14, 0xFF64748B);
        }

        int rx = x + TraitChamberUiLayout.EXISTING_TRAITS_PANEL.x();
        int ry = y + TraitChamberUiLayout.EXISTING_TRAITS_PANEL.y();
        int rw = TraitChamberUiLayout.MOB_TRAITS_PANEL.right() - TraitChamberUiLayout.EXISTING_TRAITS_PANEL.x();
        int rh = TraitChamberUiLayout.EXISTING_TRAITS_PANEL.h();
        renderTelemetryCard(g, font, rx, ry, rw, rh, state, logBuffer, mouseX, mouseY);
    }

    public static void renderInBounds(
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
        renderTelemetryCard(g, font, x + 140, y + 6, w - 148, h - 12, state, logBuffer, mouseX, mouseY);
    }

    private static void renderTelemetryCard(
            GuiGraphicsExtractor g, Font font, int rx, int ry, int rw, int rh,
            ChamberStateSyncS2CPayload state, ChamberLogBuffer logBuffer, int mouseX, int mouseY
    ) {
        g.fill(rx, ry, rx + rw, ry + rh, 0xFF0E1726);
        g.outline(rx, ry, rw, rh, 0xFF1E3A5F);

        int pct = state.totalTicks() > 0 ? Math.min(100, (state.elapsedTicks() * 100) / state.totalTicks()) : 0;
        int etaSec = Math.max(0, (state.totalTicks() - state.elapsedTicks() + 19) / 20);
        g.text(font, state.phase().label() + "  (" + pct + "%)", rx + 10, ry + 8, 0xFF67E8F9);
        g.text(font, "ETA: " + etaSec + "s", rx + rw - 10 - font.width("ETA: " + etaSec + "s"), ry + 8, 0xFF94A3B8);

        int barX = rx + 10;
        int barY = ry + 20;
        int barW = rw - 20;
        g.fill(barX, barY, barX + barW, barY + 8, 0xFF1E293B);
        int fillW = (barW * pct) / 100;
        int fluidArgb = 0xFF000000 | (state.fluidColorRgb() & 0xFFFFFF);
        if (fillW > 0) {
            g.fill(barX, barY, barX + fillW, barY + 8, fluidArgb);
        }

        String activeTrait = state.activeTraitId()
                .map(id -> TraitRegistry.instance().getTrait(id).map(TraitDefinition::displayNameText).orElse(id.getPath()))
                .orElse(state.phase() == TraitChamberState.Phase.PURGING ? "Milk Flush Purge" : "DNA & Neural Scan");
        g.fill(rx + 10, ry + 34, rx + 20, ry + 44, fluidArgb);
        g.outline(rx + 10, ry + 34, 10, 10, 0xFFFFFFFF);
        g.text(font, "Active: " + activeTrait, rx + 25, ry + 35, 0xFFE2E8F0);

        int logH = rh - 76;
        g.fill(rx + 10, ry + 50, rx + rw - 10, ry + 50 + logH, 0xFF0F1419);
        g.outline(rx + 10, ry + 50, rw - 20, logH, 0xFF1E293B);
        List<ChamberLogBuffer.LogEntry> snap = logBuffer.snapshot();
        int maxLines = Math.max(1, (logH - 6) / 11);
        int start = Math.max(0, snap.size() - maxLines);
        for (int i = start; i < snap.size(); i++) {
            ChamberLogBuffer.LogEntry e = snap.get(i);
            int ly = ry + 54 + (i - start) * 11;
            g.text(font, font.plainSubstrByWidth(e.formattedLine(), rw - 28), rx + 14, ly, e.severity().colorArgb());
        }

        int bx = rx + rw - 88;
        int by = ry + rh - 22;
        boolean hov = hit(mouseX, mouseY, bx, by, 78, 16);
        g.fill(bx, by, bx + 78, by + 16, hov ? 0xFF991B1B : 0xFF7F1D1D);
        g.outline(bx, by, 78, 16, 0xFFF87171);
        g.text(font, "Abort", bx + (78 - font.width("Abort")) / 2, by + 4, 0xFFFFFFFF);
    }

    public static boolean mouseClicked(int x, int y, BlockPos pos, double mx, double my) {
        int rx = x + TraitChamberUiLayout.EXISTING_TRAITS_PANEL.x();
        int ry = y + TraitChamberUiLayout.EXISTING_TRAITS_PANEL.y();
        int rw = TraitChamberUiLayout.MOB_TRAITS_PANEL.right() - TraitChamberUiLayout.EXISTING_TRAITS_PANEL.x();
        int rh = TraitChamberUiLayout.EXISTING_TRAITS_PANEL.h();
        if (hit(mx, my, rx + rw - 88, ry + rh - 22, 78, 16)) {
            ClientPlayNetworking.send(new ChamberAbortC2SPayload(pos, false));
            return true;
        }
        return false;
    }

    public static boolean mouseClickedInBounds(int x, int y, int w, int h, BlockPos pos, double mx, double my) {
        int rx = x + 140;
        int ry = y + 6;
        int rw = w - 148;
        int rh = h - 12;
        if (hit(mx, my, rx + rw - 88, ry + rh - 22, 78, 16)) {
            ClientPlayNetworking.send(new ChamberAbortC2SPayload(pos, false));
            return true;
        }
        return false;
    }

    private static boolean hit(double mx, double my, int bx, int by, int bw, int bh) {
        return mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
    }
}

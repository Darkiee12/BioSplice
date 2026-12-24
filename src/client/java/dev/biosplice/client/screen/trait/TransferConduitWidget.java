package dev.biosplice.client.screen.trait;

import dev.biosplice.domain.trait.ReagentDockState;
import dev.biosplice.domain.trait.TraitChamberState;
import dev.biosplice.domain.trait.TraitChamberTimelineMath;
import dev.biosplice.domain.trait.TraitChamberUiLayout;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class TransferConduitWidget {
    private TransferConduitWidget() {}

    public static void render(
            GuiGraphicsExtractor g,
            int screenX,
            int screenY,
            TraitChamberState.Phase phase,
            int fluidRgb,
            boolean hasReagent,
            boolean hasMilkBucket,
            boolean traitSelected,
            float progress01
    ) {
        TraitChamberUiLayout.Rect box = TraitChamberUiLayout.TRANSFER_CONDUIT;
        int x = screenX + box.x();
        int y = screenY + box.y();
        int w = box.w();
        int h = box.h();

        int tubeX = x + (w - 10) / 2;
        int tubeW = 10;
        int tubeY = y + 2;
        int tubeH = h - 4;

        g.fill(tubeX - 2, y, tubeX + tubeW + 2, y + 3, 0xFF334155);
        g.fill(tubeX - 2, y + h - 3, tubeX + tubeW + 2, y + h, 0xFF334155);
        g.fill(tubeX, tubeY, tubeX + tubeW, tubeY + tubeH, 0xFF07101C);

        float speed = TraitChamberTimelineMath.conduitFlowSpeed(phase, hasReagent || hasMilkBucket, traitSelected);
        boolean active = Math.abs(speed) > 0.01f;
        int rgb = (phase == TraitChamberState.Phase.PURGING || (hasMilkBucket && !hasReagent))
                ? ReagentDockState.MILK_FLUID_RGB
                : (fluidRgb & 0xFFFFFF);

        int borderCol = active ? (0xCC000000 | rgb) : 0xFF1E3A5F;
        g.outline(tubeX, tubeY, tubeW, tubeH, borderCol);

        if (active) {
            int fillAlpha = phase == TraitChamberState.Phase.TRAINING || phase == TraitChamberState.Phase.PURGING
                    ? 0x66000000
                    : 0x33000000;
            g.fill(tubeX + 1, tubeY + 1, tubeX + tubeW - 1, tubeY + tubeH - 1, fillAlpha | rgb);

            float tSec = (System.currentTimeMillis() % 100000L) / 1000.0f;
            int innerH = Math.max(4, tubeH - 4);
            int pulseCol = 0xFF000000 | rgb;
            for (int i = 0; i < 3; i++) {
                float phaseOffset = (tSec * Math.abs(speed) * 1.35f + i / 3.0f) % 1.0f;
                float normY = speed > 0.0f ? (1.0f - phaseOffset) : phaseOffset;
                int py = tubeY + 2 + Math.round(normY * (innerH - 3));
                int px = tubeX + 2 + (i % 2 == 0 ? 1 : 3);
                g.fill(px, py, px + 3, py + 3, pulseCol);
            }

            int chevronCol = 0xDD000000 | rgb;
            int midX = tubeX + tubeW / 2;
            int midY = tubeY + tubeH / 2;
            if (speed > 0.0f) {
                g.fill(midX - 1, midY - 2, midX + 1, midY - 1, chevronCol);
                g.fill(midX - 2, midY - 1, midX + 2, midY, chevronCol);
            } else {
                g.fill(midX - 2, midY, midX + 2, midY + 1, chevronCol);
                g.fill(midX - 1, midY + 1, midX + 1, midY + 2, chevronCol);
            }
        } else if (phase == TraitChamberState.Phase.ANALYZING) {
            int scanY = tubeY + 2 + Math.round(Math.max(0.0f, Math.min(1.0f, progress01)) * Math.max(1, tubeH - 5));
            g.fill(tubeX + 1, scanY, tubeX + tubeW - 1, scanY + 2, 0xCC38BDF8);
        }
    }
}

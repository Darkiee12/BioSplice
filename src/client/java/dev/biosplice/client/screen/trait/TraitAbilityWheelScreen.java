package dev.biosplice.client.screen.trait;

import dev.biosplice.client.trait.ClientTraitAbilityWheel;
import dev.biosplice.domain.trait.RadialWheelMath;
import dev.biosplice.domain.trait.TraitDefinition;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;

@SuppressWarnings("NullAway.Init")
public final class TraitAbilityWheelScreen extends Screen {
    private static final double DEADZONE_RADIUS = 16.0;
    private static final double RING_RADIUS = 58.0;
    private static final long HOLD_SELECT_MS = 180L;

    private final List<TraitDefinition> abilities;
    private final long openedAtMs;
    private int hoveredIndex = -1;
    private boolean toggleMode = false;
    private boolean prevKeyDown = true;

    public TraitAbilityWheelScreen(List<TraitDefinition> abilities) {
        super(Component.literal("Trait Ability Wheel"));
        this.abilities = List.copyOf(abilities);
        this.openedAtMs = System.currentTimeMillis();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        boolean down = ClientTraitAbilityWheel.isKeyDown();
        if (!toggleMode) {
            if (!down) {
                if ((System.currentTimeMillis() - openedAtMs) >= HOLD_SELECT_MS || hoveredIndex >= 0) {
                    commitAndClose();
                } else {
                    toggleMode = true;
                }
            }
        } else if (down && !prevKeyDown) {
            commitAndClose();
        }
        prevKeyDown = down;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!toggleMode && ClientTraitAbilityWheel.isOpenSkillsBoundToMouseButton(event.button())) {
            return true;
        }
        int cx = this.width / 2;
        int cy = this.height / 2;
        int idx = RadialWheelMath.sliceIndexForCursor(event.x() - cx, event.y() - cy, abilities.size(), DEADZONE_RADIUS);
        if (idx >= 0 && idx < abilities.size()) {
            ClientTraitAbilityWheel.selectTrait(abilities.get(idx).id());
            onClose();
            return true;
        }
        onClose();
        return true;
    }

    private void commitAndClose() {
        if (hoveredIndex >= 0 && hoveredIndex < abilities.size()) {
            ClientTraitAbilityWheel.selectTrait(abilities.get(hoveredIndex).id());
        }
        onClose();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int cx = this.width / 2;
        int cy = this.height / 2;
        int count = abilities.size();
        hoveredIndex = RadialWheelMath.sliceIndexForCursor(mouseX - cx, mouseY - cy, count, DEADZONE_RADIUS);

        g.fill(0, 0, this.width, this.height, 0x44040A12);

        int hubR = 26;
        g.fill(cx - hubR, cy - hubR, cx + hubR, cy + hubR, 0xDD070E1A);
        g.outline(cx - hubR, cy - hubR, hubR * 2, hubR * 2, 0xFF155E75);

        Identifier currentSelected = ClientTraitAbilityWheel.selectedTraitId();
        for (int i = 0; i < count; i++) {
            TraitDefinition def = abilities.get(i);
            double angle = RadialWheelMath.sliceCenterAngleRad(i, count);
            int sx = cx + (int) Math.round(Math.cos(angle) * RING_RADIUS);
            int sy = cy + (int) Math.round(Math.sin(angle) * RING_RADIUS);
            boolean hovered = i == hoveredIndex;
            boolean equipped = def.id().equals(currentSelected);
            float cd = ClientTraitAbilityWheel.cooldownRemaining01(def.id());

            int box = hovered ? 30 : 26;
            int half = box / 2;
            int bg = hovered ? 0xEE0C4A6E : (equipped ? 0xDD10241A : 0xCC0A111D);
            int border = hovered ? 0xFF67E8F9 : (equipped ? 0xFF34D399 : 0xFF1E3A5F);

            if (hovered) {
                int steps = 10;
                for (int s = 1; s <= steps; s++) {
                    double t = (double) s / steps;
                    int px = cx + (int) Math.round((sx - cx) * t);
                    int py = cy + (int) Math.round((sy - cy) * t);
                    g.fill(px - 1, py - 1, px + 1, py + 1, 0x8822D3EE);
                }
            }

            g.fill(sx - half, sy - half, sx + half, sy + half, bg);
            g.outline(sx - half, sy - half, box, box, border);
            TraitIconRenderer.render(g, def.icon(), sx - 8, sy - 8, 16);

            if (cd > 0.0f) {
                int coverH = Math.max(1, Math.round((box - 2) * cd));
                g.fill(sx - half + 1, sy + half - 1 - coverH, sx + half - 1, sy + half - 1, 0x99040A12);
                long sec = (ClientTraitAbilityWheel.cooldownRemainingMs(def.id()) + 999L) / 1000L;
                g.centeredText(this.font, sec + "s", sx, sy - 4, 0xFFFBBF24);
            }
        }

        TraitDefinition focused = (hoveredIndex >= 0 && hoveredIndex < count)
                ? abilities.get(hoveredIndex)
                : abilities.stream().filter(d -> d.id().equals(currentSelected)).findFirst().orElse(null);

        if (focused != null) {
            String name = focused.displayNameText();
            g.centeredText(this.font, name, cx, cy - 10, 0xFF67E8F9);
            long remMs = ClientTraitAbilityWheel.cooldownRemainingMs(focused.id());
            String sub = remMs > 0L ? String.format("CD %.1fs", remMs / 1000.0) : "READY";
            g.centeredText(this.font, sub, cx, cy + 2, remMs > 0L ? 0xFFFBBF24 : 0xFF34D399);
        } else {
            g.centeredText(this.font, "SKILLS", cx, cy - 4, 0xFF94A3B8);
        }

        String hint = toggleMode
                ? "Click a skill or press [" + ClientTraitAbilityWheel.boundKeyLabel() + "] to close"
                : "Release [" + ClientTraitAbilityWheel.boundKeyLabel() + "] or click to select";
        g.centeredText(this.font, hint, cx, cy + (int) RING_RADIUS + 26, 0xFF94A3B8);
    }
}

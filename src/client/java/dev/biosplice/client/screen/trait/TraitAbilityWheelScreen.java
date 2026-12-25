package dev.biosplice.client.screen.trait;

import com.mojang.blaze3d.platform.InputConstants;
import dev.biosplice.client.trait.ClientTraitAbilityWheel;
import dev.biosplice.domain.trait.RadialWheelMath;
import dev.biosplice.domain.trait.TraitDefinition;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;

@SuppressWarnings("NullAway.Init")
public final class TraitAbilityWheelScreen extends Screen {
    private static final double DEADZONE_RADIUS = 16.0;
    private static final double RING_RADIUS = 56.0;
    private static final int TILE_SIZE = 28;
    private static final long HOLD_SELECT_MS = 180L;

    private final List<TraitDefinition> abilities;
    private final long openedAtMs;
    private int focusedIndex = -1;
    private boolean keyboardNavigation = false;
    private boolean toggleMode = false;
    private boolean prevKeyDown = true;
    private int lastMouseX = Integer.MIN_VALUE;
    private int lastMouseY = Integer.MIN_VALUE;

    public TraitAbilityWheelScreen(List<TraitDefinition> abilities) {
        super(Component.literal("Skills"));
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
                handleHoldRelease();
            }
        } else if (down && !prevKeyDown) {
            commitAndClose();
        }
        prevKeyDown = down;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
            commitAndClose();
            return true;
        }
        if (abilities.isEmpty()) {
            return super.keyPressed(event);
        }
        int step = switch (key) {
            case InputConstants.KEY_RIGHT, InputConstants.KEY_DOWN -> 1;
            case InputConstants.KEY_LEFT, InputConstants.KEY_UP -> -1;
            default -> 0;
        };
        if (step != 0) {
            keyboardNavigation = true;
            if (focusedIndex < 0) {
                focusedIndex = currentEquippedIndex();
            } else {
                focusedIndex = Math.floorMod(focusedIndex + step, abilities.size());
            }
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (!toggleMode && ClientTraitAbilityWheel.isOpenSkillsBoundToKey(event.key())) {
            handleHoldRelease();
            return true;
        }
        return super.keyReleased(event);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (!toggleMode && ClientTraitAbilityWheel.isOpenSkillsBoundToMouseButton(event.button())) {
            int cx = this.width / 2;
            int cy = this.height / 2;
            int idx = RadialWheelMath.sliceIndexForCursor(event.x() - cx, event.y() - cy, abilities.size(), DEADZONE_RADIUS);
            if (idx >= 0) {
                focusedIndex = idx;
            }
            handleHoldRelease();
            return true;
        }
        return super.mouseReleased(event);
    }

    private void handleHoldRelease() {
        prevKeyDown = false;
        if (focusedIndex >= 0 || (System.currentTimeMillis() - openedAtMs) >= HOLD_SELECT_MS) {
            commitAndClose();
        } else {
            toggleMode = true;
        }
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
        if (keyboardNavigation && focusedIndex >= 0 && focusedIndex < abilities.size()) {
            commitAndClose();
            return true;
        }
        onClose();
        return true;
    }

    private int currentEquippedIndex() {
        if (ClientTraitAbilityWheel.selectedTrait() instanceof ClientTraitAbilityWheel.SelectedTrait.Selected(Identifier current)) {
            for (int i = 0; i < abilities.size(); i++) {
                if (abilities.get(i).id().equals(current)) {
                    return i;
                }
            }
        }
        return 0;
    }

    private void commitAndClose() {
        if (focusedIndex >= 0 && focusedIndex < abilities.size()) {
            ClientTraitAbilityWheel.selectTrait(abilities.get(focusedIndex).id());
        }
        onClose();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int cx = this.width / 2;
        int cy = this.height / 2;
        int count = abilities.size();

        if (lastMouseX == Integer.MIN_VALUE) {
            lastMouseX = mouseX;
            lastMouseY = mouseY;
        }
        boolean mouseMoved = Math.abs(mouseX - lastMouseX) > 2 || Math.abs(mouseY - lastMouseY) > 2;
        if (mouseMoved) {
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            int cursorIdx = RadialWheelMath.sliceIndexForCursor(mouseX - cx, mouseY - cy, count, DEADZONE_RADIUS);
            if (cursorIdx >= 0 || !keyboardNavigation) {
                keyboardNavigation = false;
                focusedIndex = cursorIdx;
            }
        } else if (!keyboardNavigation) {
            focusedIndex = RadialWheelMath.sliceIndexForCursor(mouseX - cx, mouseY - cy, count, DEADZONE_RADIUS);
        }

        g.fill(0, 0, this.width, this.height, 0x55000000);

        ClientTraitAbilityWheel.SelectedTrait currentSelected = ClientTraitAbilityWheel.selectedTrait();
        int half = TILE_SIZE / 2;
        for (int i = 0; i < count; i++) {
            TraitDefinition def = abilities.get(i);
            double angle = RadialWheelMath.sliceCenterAngleRad(i, count);
            int sx = cx + (int) Math.round(Math.cos(angle) * RING_RADIUS);
            int sy = cy + (int) Math.round(Math.sin(angle) * RING_RADIUS);
            boolean focused = i == focusedIndex;
            boolean equipped = currentSelected instanceof ClientTraitAbilityWheel.SelectedTrait.Selected(Identifier selectedId)
                    && def.id().equals(selectedId);
            float cd = ClientTraitAbilityWheel.cooldownRemaining01(def.id());

            int bg = focused ? 0xEE1E3A5F : (equipped ? 0xDD13241D : 0xCC0B1220);
            g.fill(sx - half, sy - half, sx + half, sy + half, bg);
            if (focused) {
                g.outline(sx - half, sy - half, TILE_SIZE, TILE_SIZE, 0xFF38BDF8);
            } else if (equipped) {
                g.outline(sx - half, sy - half, TILE_SIZE, TILE_SIZE, 0xFF34D399);
            }
            TraitIconRenderer.render(g, def.icon(), sx - 8, sy - 8, 16);

            if (cd > 0.0f) {
                int coverH = Math.max(1, Math.round((TILE_SIZE - 2) * cd));
                g.fill(sx - half + 1, sy + half - 1 - coverH, sx + half - 1, sy + half - 1, 0x99040A12);
                long sec = (ClientTraitAbilityWheel.cooldownRemainingMs(def.id()) + 999L) / 1000L;
                g.centeredText(this.font, sec + "s", sx, sy - 4, 0xFFFBBF24);
            }
        }

        TraitDefinition focused = (focusedIndex >= 0 && focusedIndex < count)
                ? abilities.get(focusedIndex)
                : abilities.stream().filter(d -> d.id().equals(currentSelected)).findFirst().orElse(null);

        if (focused != null) {
            long remMs = ClientTraitAbilityWheel.cooldownRemainingMs(focused.id());
            if (remMs > 0L) {
                g.centeredText(this.font, focused.displayNameText(), cx, cy - 9, 0xFFF8FAFC);
                g.centeredText(this.font, String.format("%.1fs", remMs / 1000.0), cx, cy + 2, 0xFFFBBF24);
            } else {
                g.centeredText(this.font, focused.displayNameText(), cx, cy - 4, 0xFFF8FAFC);
            }
        }
    }
}

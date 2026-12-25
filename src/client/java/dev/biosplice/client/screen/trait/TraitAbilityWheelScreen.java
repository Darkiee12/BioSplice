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
    private static final double DEADZONE_RADIUS = 20.0;
    private static final double MIN_RING_RADIUS = 56.0;
    private static final int TILE_SIZE = 28;
    private static final int MIN_TILE_GAP = 10;
    private static final long HOLD_SELECT_MS = 180L;
    private static final int PAGER_BTN_W = 14;
    private static final int PAGER_BTN_H = 12;
    private static final int PAGER_HALF_SPAN = 24;
    private static final int PAGER_Y_OFFSET = 14;

    private sealed interface DisplayedAbility permits DisplayedAbility.None, DisplayedAbility.Shown {
        enum None implements DisplayedAbility { INSTANCE }
        record Shown(TraitDefinition definition) implements DisplayedAbility {}
    }

    private enum PagerHit {
        NONE,
        PREV,
        NEXT
    }

    private final List<TraitDefinition> abilities;
    private final int totalPages;
    private final long openedAtMs;
    private int currentPage;
    private int focusedIndex = -1;
    private boolean keyboardNavigation = false;
    private boolean toggleMode = false;
    private boolean prevKeyDown = true;
    private int lastMouseX = Integer.MIN_VALUE;
    private int lastMouseY = Integer.MIN_VALUE;

    public TraitAbilityWheelScreen(List<TraitDefinition> abilities) {
        super(Component.literal("Skills"));
        this.abilities = List.copyOf(abilities);
        this.totalPages = RadialWheelMath.pageCount(this.abilities.size());
        this.currentPage = RadialWheelMath.pageForIndex(currentEquippedIndex());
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
        if (totalPages > 1) {
            if (key == InputConstants.KEY_Q || key == InputConstants.KEY_PAGEUP) {
                stepPage(-1);
                return true;
            }
            if (key == InputConstants.KEY_E || key == InputConstants.KEY_PAGEDOWN || key == InputConstants.KEY_TAB) {
                stepPage(1);
                return true;
            }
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
            currentPage = RadialWheelMath.pageForIndex(focusedIndex);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (totalPages > 1 && scrollY != 0.0) {
            stepPage(scrollY < 0.0 ? 1 : -1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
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
            int idx = globalIndexForCursor(event.x() - cx, event.y() - cy);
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
        PagerHit pagerHit = hitTestPager(event.x(), event.y(), cx, cy);
        if (pagerHit == PagerHit.PREV) {
            stepPage(-1);
            return true;
        }
        if (pagerHit == PagerHit.NEXT) {
            stepPage(1);
            return true;
        }
        int idx = globalIndexForCursor(event.x() - cx, event.y() - cy);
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

    private void stepPage(int delta) {
        if (totalPages <= 1) {
            return;
        }
        currentPage = Math.floorMod(currentPage + delta, totalPages);
        if (keyboardNavigation) {
            focusedIndex = RadialWheelMath.pageStartIndex(currentPage, abilities.size());
        } else {
            focusedIndex = -1;
        }
    }

    private int globalIndexForCursor(double dx, double dy) {
        int start = RadialWheelMath.pageStartIndex(currentPage, abilities.size());
        int visible = RadialWheelMath.pageItemCount(currentPage, abilities.size());
        int local = RadialWheelMath.sliceIndexForCursor(dx, dy, visible, DEADZONE_RADIUS);
        return local >= 0 ? start + local : -1;
    }

    private PagerHit hitTestPager(double mouseX, double mouseY, int cx, int cy) {
        if (totalPages <= 1) {
            return PagerHit.NONE;
        }
        int py = cy + PAGER_Y_OFFSET;
        int prevX = cx - PAGER_HALF_SPAN - PAGER_BTN_W;
        int nextX = cx + PAGER_HALF_SPAN;
        if (mouseY >= py && mouseY < py + PAGER_BTN_H) {
            if (mouseX >= prevX && mouseX < prevX + PAGER_BTN_W) {
                return PagerHit.PREV;
            }
            if (mouseX >= nextX && mouseX < nextX + PAGER_BTN_W) {
                return PagerHit.NEXT;
            }
        }
        return PagerHit.NONE;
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

    private DisplayedAbility resolveDisplayedAbility(ClientTraitAbilityWheel.SelectedTrait currentSelected) {
        if (focusedIndex >= 0 && focusedIndex < abilities.size()) {
            return new DisplayedAbility.Shown(abilities.get(focusedIndex));
        }
        if (currentSelected instanceof ClientTraitAbilityWheel.SelectedTrait.Selected(Identifier selectedId)) {
            for (TraitDefinition def : abilities) {
                if (def.id().equals(selectedId)) {
                    return new DisplayedAbility.Shown(def);
                }
            }
        }
        return DisplayedAbility.None.INSTANCE;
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
        int total = abilities.size();
        int pageStart = RadialWheelMath.pageStartIndex(currentPage, total);
        int visibleCount = RadialWheelMath.pageItemCount(currentPage, total);
        double ringRadius = RadialWheelMath.ringRadius(visibleCount, TILE_SIZE, MIN_TILE_GAP, MIN_RING_RADIUS);
        PagerHit hoveredPager = hitTestPager(mouseX, mouseY, cx, cy);

        if (lastMouseX == Integer.MIN_VALUE) {
            lastMouseX = mouseX;
            lastMouseY = mouseY;
        }
        boolean mouseMoved = Math.abs(mouseX - lastMouseX) > 2 || Math.abs(mouseY - lastMouseY) > 2;
        if (mouseMoved) {
            lastMouseX = mouseX;
            lastMouseY = mouseY;
            int cursorIdx = hoveredPager != PagerHit.NONE ? -1 : globalIndexForCursor(mouseX - cx, mouseY - cy);
            if (cursorIdx >= 0 || !keyboardNavigation) {
                keyboardNavigation = false;
                focusedIndex = cursorIdx;
            }
        } else if (!keyboardNavigation) {
            focusedIndex = hoveredPager != PagerHit.NONE ? -1 : globalIndexForCursor(mouseX - cx, mouseY - cy);
        }

        g.fill(0, 0, this.width, this.height, 0x52000000);

        ClientTraitAbilityWheel.SelectedTrait currentSelected = ClientTraitAbilityWheel.selectedTrait();
        int half = TILE_SIZE / 2;
        for (int local = 0; local < visibleCount; local++) {
            int globalIdx = pageStart + local;
            TraitDefinition def = abilities.get(globalIdx);
            RadialWheelMath.SlotCenter pos = RadialWheelMath.slotCenter(cx, cy, local, visibleCount, ringRadius);
            int sx = pos.x();
            int sy = pos.y();
            boolean focused = globalIdx == focusedIndex;
            boolean equipped = currentSelected instanceof ClientTraitAbilityWheel.SelectedTrait.Selected(Identifier selectedId)
                    && def.id().equals(selectedId);
            float cd = ClientTraitAbilityWheel.cooldownRemaining01(def.id());

            int bg = focused ? 0xEE1B3554 : (equipped ? 0xD811241E : 0xCC0D131F);
            g.fill(sx - half, sy - half, sx + half, sy + half, bg);
            if (focused) {
                g.outline(sx - half, sy - half, TILE_SIZE, TILE_SIZE, 0xFF38BDF8);
                if (equipped) {
                    g.fill(sx - half + 1, sy + half - 2, sx + half - 1, sy + half - 1, 0xFF34D399);
                }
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

        int labelY = totalPages > 1 ? cy - 12 : cy - 6;
        if (resolveDisplayedAbility(currentSelected) instanceof DisplayedAbility.Shown(TraitDefinition shown)) {
            g.centeredText(this.font, shown.displayNameText(), cx, labelY, 0xFFF8FAFC);
            long remMs = ClientTraitAbilityWheel.cooldownRemainingMs(shown.id());
            if (remMs > 0L) {
                g.centeredText(this.font, String.format("%.1fs", remMs / 1000.0), cx, labelY + 11, 0xFFFBBF24);
            }
        }

        if (totalPages > 1) {
            int py = cy + PAGER_Y_OFFSET;
            int prevX = cx - PAGER_HALF_SPAN - PAGER_BTN_W;
            int nextX = cx + PAGER_HALF_SPAN;

            if (hoveredPager == PagerHit.PREV) {
                g.fill(prevX, py, prevX + PAGER_BTN_W, py + PAGER_BTN_H, 0xAA1E293B);
            }
            if (hoveredPager == PagerHit.NEXT) {
                g.fill(nextX, py, nextX + PAGER_BTN_W, py + PAGER_BTN_H, 0xAA1E293B);
            }
            g.centeredText(this.font, "<", prevX + PAGER_BTN_W / 2, py + 2, hoveredPager == PagerHit.PREV ? 0xFFF8FAFC : 0xFF94A3B8);
            g.centeredText(this.font, (currentPage + 1) + " / " + totalPages, cx, py + 2, 0xFF94A3B8);
            g.centeredText(this.font, ">", nextX + PAGER_BTN_W / 2, py + 2, hoveredPager == PagerHit.NEXT ? 0xFFF8FAFC : 0xFF94A3B8);
        }
    }
}

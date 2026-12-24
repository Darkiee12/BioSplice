package dev.biosplice.client.screen;

import dev.biosplice.domain.trait.PlayerTraitProfile;
import dev.biosplice.domain.trait.TraitCategory;
import dev.biosplice.domain.trait.TraitDefinition;
import dev.biosplice.domain.trait.TraitIcon;
import dev.biosplice.domain.trait.TraitRegistry;
import dev.biosplice.menu.CreativeTraitControllerMenu;
import dev.biosplice.network.CreativeTraitActionPayload;
import dev.biosplice.trait.TraitAttachments;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@SuppressWarnings("NullAway.Init")
public final class CreativeTraitControllerScreen extends AbstractContainerScreen<CreativeTraitControllerMenu> {
    private static final int PANEL_W = 416;
    private static final int PANEL_H = 236;
    private static final int LIST_X = 8;
    private static final int LIST_Y = 58;
    private static final int LIST_W = 392;
    private static final int LIST_H = 150;
    private static final int COLS = 2;
    private static final int COL_GAP = 6;
    private static final int CELL_W = (LIST_W - COL_GAP) / COLS;
    private static final int CELL_H = 22;
    private static final int CELL_STEP = 25;

    private EditBox searchBox;
    private String searchQuery = "";
    private @Nullable TraitCategory selectedCategory = null;
    private int scrollOffset = 0;
    private int maxScroll = 0;
    private @Nullable TraitDefinition hoveredTrait = null;

    public CreativeTraitControllerScreen(CreativeTraitControllerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, PANEL_W, PANEL_H);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    protected void init() {
        super.init();
        searchBox = new EditBox(this.font, leftPos + 8, topPos + 24, 150, 14, Component.literal("Search"));
        searchBox.setMaxLength(48);
        searchBox.setValue(searchQuery);
        searchBox.setHint(Component.literal("Search traits..."));
        searchBox.setResponder(val -> {
            searchQuery = val == null ? "" : val;
            scrollOffset = 0;
        });
        addRenderableWidget(searchBox);
    }

    private List<TraitDefinition> filteredTraits() {
        String q = searchQuery.trim().toLowerCase(Locale.ROOT);
        List<TraitDefinition> out = new ArrayList<>();
        for (TraitDefinition def : TraitRegistry.instance().allTraits()) {
            if (selectedCategory != null && def.category() != selectedCategory) {
                continue;
            }
            if (!q.isEmpty()) {
                String hay = (def.displayName().getString() + " " + def.id().getPath() + " " + def.description().getString()).toLowerCase(Locale.ROOT);
                if (!hay.contains(q)) {
                    continue;
                }
            }
            out.add(def);
        }
        out.sort(dev.biosplice.domain.trait.TraitSorting.lockedThenAlphabetical());
        return out;
    }

    private PlayerTraitProfile currentProfile() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null ? TraitAttachments.get(mc.player) : PlayerTraitProfile.EMPTY;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (searchBox != null && searchBox.isFocused()) {
            if (event.isEscape()) {
                searchBox.setFocused(false);
                return true;
            }
            if (searchBox.keyPressed(event)) {
                return true;
            }
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (maxScroll > 0 && hit(mouseX, mouseY, leftPos + LIST_X, topPos + LIST_Y, LIST_W + 10, LIST_H)) {
            int delta = (int) Math.round(-scrollY * CELL_STEP);
            scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset + delta));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int x = leftPos;
        int y = topPos;

        int tabX = x + 164;
        int tabY = y + 24;
        if (hit(mx, my, tabX, tabY, 32, 14)) {
            selectedCategory = null;
            scrollOffset = 0;
            return true;
        }
        tabX += 35;
        for (TraitCategory cat : TraitCategory.values()) {
            if (hit(mx, my, tabX, tabY, 40, 14)) {
                selectedCategory = cat;
                scrollOffset = 0;
                return true;
            }
            tabX += 43;
        }

        if (hit(mx, my, x + PANEL_W - 144, y + PANEL_H - 22, 74, 16)) {
            ClientPlayNetworking.send(new CreativeTraitActionPayload(
                    menu.controllerPos(),
                    CreativeTraitActionPayload.Action.CLEAR_ALL,
                    CreativeTraitActionPayload.EMPTY_TARGET
            ));
            return true;
        }
        if (hit(mx, my, x + PANEL_W - 64, y + PANEL_H - 22, 56, 16)) {
            onClose();
            return true;
        }

        if (maxScroll > 0 && hit(mx, my, x + LIST_X + LIST_W + 2, y + LIST_Y, 6, LIST_H)) {
            double ratio = (my - (y + LIST_Y)) / (double) LIST_H;
            scrollOffset = Math.max(0, Math.min(maxScroll, (int) Math.round(ratio * maxScroll)));
            return true;
        }

        if (hit(mx, my, x + LIST_X, y + LIST_Y, LIST_W, LIST_H)) {
            List<TraitDefinition> list = filteredTraits();
            for (int i = 0; i < list.size(); i++) {
                int col = i % COLS;
                int row = i / COLS;
                int cx = x + LIST_X + col * (CELL_W + COL_GAP);
                int cy = y + LIST_Y + row * CELL_STEP - scrollOffset;
                if (hit(mx, my, cx, cy, CELL_W, CELL_H)) {
                    CreativeTraitActionPayload.Action act = event.button() == 1
                            ? CreativeTraitActionPayload.Action.DECREMENT_TRAIT
                            : CreativeTraitActionPayload.Action.TOGGLE_TRAIT;
                    ClientPlayNetworking.send(new CreativeTraitActionPayload(
                            menu.controllerPos(),
                            act,
                            list.get(i).id()
                    ));
                    return true;
                }
            }
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTicks) {
        int x = leftPos;
        int y = topPos;
        g.fill(x, y, x + PANEL_W, y + PANEL_H, 0xEE0B1220);
        drawBorder(g, x, y, PANEL_W, PANEL_H, 0xFF38BDF8);
        g.fill(x + 1, y + 1, x + PANEL_W - 1, y + 20, 0xFF132033);
        g.text(this.font, "Sandbox Trait Controller", x + 8, y + 6, 0xFF38BDF8, false);

        PlayerTraitProfile profile = currentProfile();
        String countText = "Active: " + profile.traits().size() + " / " + TraitRegistry.instance().allTraits().size();
        g.text(this.font, countText, x + PANEL_W - this.font.width(countText) - 8, y + 6, 0xFF94A3B8, false);

        int tabX = x + 164;
        int tabY = y + 24;
        drawTab(g, tabX, tabY, 32, 14, "ALL", selectedCategory == null, 0xFF38BDF8);
        tabX += 35;
        for (TraitCategory cat : TraitCategory.values()) {
            drawTab(g, tabX, tabY, 40, 14, cat.badge(), selectedCategory == cat, cat.accentArgb());
            tabX += 43;
        }

        String hint = "Click any trait to toggle instantly (spine traits swap automatically)";
        g.text(this.font, hint, x + 8, y + 44, 0xFF64748B, false);

        g.fill(x + LIST_X - 1, y + LIST_Y - 1, x + LIST_X + LIST_W + 1, y + LIST_Y + LIST_H + 1, 0xFF070D17);
        drawBorder(g, x + LIST_X - 1, y + LIST_Y - 1, LIST_W + 2, LIST_H + 2, 0xFF1E293B);

        List<TraitDefinition> list = filteredTraits();
        int rows = (list.size() + COLS - 1) / COLS;
        int totalH = Math.max(0, rows * CELL_STEP - 3);
        maxScroll = Math.max(0, totalH - LIST_H);
        scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset));

        hoveredTrait = null;
        g.enableScissor(x + LIST_X, y + LIST_Y, x + LIST_X + LIST_W, y + LIST_Y + LIST_H);
        for (int i = 0; i < list.size(); i++) {
            TraitDefinition def = list.get(i);
            int col = i % COLS;
            int row = i / COLS;
            int cx = x + LIST_X + col * (CELL_W + COL_GAP);
            int cy = y + LIST_Y + row * CELL_STEP - scrollOffset;
            if (cy + CELL_H < y + LIST_Y || cy > y + LIST_Y + LIST_H) {
                continue;
            }
            boolean active = profile.hasTrait(def.id());
            boolean hovered = hit(mouseX, mouseY, x + LIST_X, y + LIST_Y, LIST_W, LIST_H)
                    && hit(mouseX, mouseY, cx, cy, CELL_W, CELL_H);
            if (hovered) {
                hoveredTrait = def;
            }
            int bg = active ? 0xFF123026 : (hovered ? 0xFF172538 : 0xFF0F172A);
            int border = active ? 0xFF34D399 : (hovered ? 0xFF38BDF8 : 0xFF1E293B);
            g.fill(cx, cy, cx + CELL_W, cy + CELL_H, bg);
            drawBorder(g, cx, cy, CELL_W, CELL_H, border);
            g.fill(cx + 1, cy + 1, cx + 3, cy + CELL_H - 1, def.category().accentArgb());

            renderIcon(g, def.icon(), cx + 6, cy + 3);
            String pill;
            if (!active) {
                pill = "OFF";
            } else if (def.levelCap().isUpgradeable()) {
                pill = "Lv." + profile.levelOrOne(def.id()).value() + "/" + def.levelCap().maxLevel().value();
            } else {
                pill = "ON";
            }
            int pillW = this.font.width(pill);
            String name = this.font.plainSubstrByWidth(def.displayName().getString(), Math.max(24, CELL_W - 36 - pillW));
            g.text(this.font, name, cx + 26, cy + 7, active ? 0xFFECFDF5 : 0xFFE2E8F0, false);

            int pillColor = active ? (def.levelCap().isUpgradeable() ? 0xFFFBBF24 : 0xFF34D399) : 0xFF64748B;
            g.text(this.font, pill, cx + CELL_W - pillW - 6, cy + 7, pillColor, false);
        }
        g.disableScissor();

        if (maxScroll > 0) {
            int trackX = x + LIST_X + LIST_W + 3;
            g.fill(trackX, y + LIST_Y, trackX + 4, y + LIST_Y + LIST_H, 0xFF0F172A);
            int thumbH = Math.max(18, (int) ((double) LIST_H * LIST_H / (LIST_H + maxScroll)));
            int thumbY = y + LIST_Y + (int) ((double) (LIST_H - thumbH) * scrollOffset / maxScroll);
            g.fill(trackX, thumbY, trackX + 4, thumbY + thumbH, 0xFF38BDF8);
        }

        drawButton(g, x + PANEL_W - 144, y + PANEL_H - 22, 74, 16, "Clear All",
                hit(mouseX, mouseY, x + PANEL_W - 144, y + PANEL_H - 22, 74, 16), 0xFFEF4444);
        drawButton(g, x + PANEL_W - 64, y + PANEL_H - 22, 56, 16, "Close",
                hit(mouseX, mouseY, x + PANEL_W - 64, y + PANEL_H - 22, 56, 16), 0xFF38BDF8);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor g, int mouseX, int mouseY) {
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTicks) {
        super.extractRenderState(g, mouseX, mouseY, partialTicks);
        if (hoveredTrait != null) {
            List<FormattedCharSequence> lines = new ArrayList<>();
            lines.add(hoveredTrait.displayName().getVisualOrderText());
            lines.addAll(this.font.split(hoveredTrait.description(), 200));
            lines.add(Component.literal(hoveredTrait.category().displayName() + " • " + hoveredTrait.polarity().badge()).getVisualOrderText());
            g.setTooltipForNextFrame(this.font, lines, mouseX, mouseY);
        }
    }

    private static void renderIcon(GuiGraphicsExtractor g, TraitIcon icon, int x, int y) {
        if (icon instanceof TraitIcon.ItemStackIcon itemIcon) {
            Item item = BuiltInRegistries.ITEM.getValue(itemIcon.itemId());
            g.item(new ItemStack(item), x, y);
        } else if (icon instanceof TraitIcon.GlyphShape glyph) {
            g.fill(x + 2, y + 2, x + 14, y + 14, glyph.colorArgb());
        } else {
            g.fill(x + 2, y + 2, x + 14, y + 14, 0xFF38BDF8);
        }
    }

    private void drawTab(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean active, int accent) {
        g.fill(x, y, x + w, y + h, active ? 0xFF1E293B : 0xFF0F172A);
        drawBorder(g, x, y, w, h, active ? accent : 0xFF334155);
        int tx = x + (w - this.font.width(label)) / 2;
        g.text(this.font, label, tx, y + 3, active ? accent : 0xFF94A3B8, false);
    }

    private void drawButton(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean hovered, int accent) {
        g.fill(x, y, x + w, y + h, hovered ? 0xFF1E293B : 0xFF0F172A);
        drawBorder(g, x, y, w, h, hovered ? accent : 0xFF334155);
        int tx = x + (w - this.font.width(label)) / 2;
        g.text(this.font, label, tx, y + 4, hovered ? accent : 0xFFE2E8F0, false);
    }

    private static void drawBorder(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color);
        g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color);
        g.fill(x + w - 1, y, x + w, y + h, color);
    }

    private static boolean hit(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}

package dev.biosplice.client.screen;

import org.jspecify.annotations.Nullable;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import dev.biosplice.block.PodStatus;
import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.client.ClientMobTextureCache;
import dev.biosplice.compat.cobblemon.CobblemonCompatAdapter;
import dev.biosplice.dna.DnaEligibility;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.menu.CreativePodControllerMenu;
import dev.biosplice.morph.CreativePodCatalog;
import dev.biosplice.network.CreativePodSelectPayload;
import dev.biosplice.network.PodStartPayload;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.type.SubjectName;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@SuppressWarnings("NullAway.Init")
public final class CreativePodControllerScreen extends AbstractContainerScreen<CreativePodControllerMenu> {
    private static final Identifier ARROW_BG = BioSpliceRegistries.id("textures/gui/dna_arrow_bg.png");
    private static final Identifier ARROW_FILL = BioSpliceRegistries.id("textures/gui/dna_arrow_fill.png");
    private static final int MAX_SAVED_PODS = 64;
    private static final int PANEL_W = 356;
    private static final int PANEL_H = 226;
    private static final int COL_W = 136;
    private static final int COL_INNER_PAD = 4;
    private static final int YOU_BTN_W = 28;
    private static final int SEARCH_GAP = 4;
    private static final int ROW_H = 20;
    private static final int VISIBLE_ROWS = 5;
    private static final int SCROLLBAR_HIT_W = 8;
    private static final int SCROLLBAR_DRAW_W = 4;

    private record PodCacheKey(String dimension, BlockPos pos) {}

    private static final Map<PodCacheKey, String> LAST_SUBJECT_NAMES = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<PodCacheKey, String> eldest) {
            return size() > MAX_SAVED_PODS;
        }
    };

    private final class PickerColumn {
        final String title;
        final String emptyLabel;
        final int accentColor;
        int colX;
        int colY;
        int innerX;
        int innerW;
        int searchY;
        int searchW;
        int youX;
        int bodyY;
        int bodyH;
        int clearX;
        int clearY;
        int clearW;
        int clearH;
        EditBox searchBox;
        boolean listOpen;
        boolean draggingScrollbar;
        int scrollOffset;
        @Nullable DnaVialComponent selected;

        PickerColumn(String title, String emptyLabel, int accentColor) {
            this.title = title;
            this.emptyLabel = emptyLabel;
            this.accentColor = accentColor;
        }

        void layout(int x, int y) {
            this.colX = x;
            this.colY = y;
            this.innerX = x + COL_INNER_PAD;
            this.innerW = COL_W - COL_INNER_PAD * 2;
            this.searchY = y + 13;
            this.searchW = innerW - YOU_BTN_W - SEARCH_GAP;
            this.youX = innerX + searchW + SEARCH_GAP;
            this.bodyY = searchY + 20;
            this.bodyH = VISIBLE_ROWS * ROW_H + 4;
            this.clearW = 28;
            this.clearH = 10;
            this.clearX = innerX + innerW - clearW;
            this.clearY = y + 1;
        }

        boolean isListVisible() {
            if (searchBox != null && (searchBox.isFocused() || !searchBox.getValue().isBlank())) {
                return true;
            }
            return listOpen;
        }

        List<CreativePodCatalog.Entry> filteredEntries() {
            String query = searchBox != null ? searchBox.getValue() : "";
            return CreativePodCatalog.filter(catalog, query);
        }

        void clampScroll(int total) {
            int maxScroll = Math.max(0, total - VISIBLE_ROWS);
            scrollOffset = Math.max(0, Math.min(scrollOffset, maxScroll));
        }

        boolean inYouButton(double mx, double my) {
            return mx >= youX && mx <= youX + YOU_BTN_W && my >= searchY && my <= searchY + 16;
        }

        boolean inClearButton(double mx, double my) {
            return selected != null && mx >= clearX && mx <= clearX + clearW && my >= clearY && my <= clearY + clearH;
        }

        boolean inBody(double mx, double my) {
            return mx >= innerX && mx <= innerX + innerW && my >= bodyY && my <= bodyY + bodyH;
        }

        int scrollbarHitX() {
            return innerX + innerW - SCROLLBAR_HIT_W;
        }

        boolean inScrollbar(double mx, double my) {
            return mx >= scrollbarHitX() && mx <= innerX + innerW && my >= bodyY && my <= bodyY + bodyH;
        }

        void updateScrollFromMouseY(double my, int total) {
            int maxScroll = Math.max(0, total - VISIBLE_ROWS);
            if (maxScroll == 0) {
                scrollOffset = 0;
                return;
            }
            int trackTop = bodyY + 2;
            int trackH = bodyH - 4;
            int thumbH = Math.max(14, (trackH * VISIBLE_ROWS) / total);
            int usable = Math.max(1, trackH - thumbH);
            double ratio = (my - trackTop - thumbH * 0.5) / usable;
            double clamped = Math.max(0.0, Math.min(1.0, ratio));
            scrollOffset = (int) Math.round(clamped * maxScroll);
        }

        boolean inSearchBox(double mx, double my) {
            return searchBox != null
                    && mx >= searchBox.getX()
                    && mx <= searchBox.getX() + searchBox.getWidth()
                    && my >= searchBox.getY()
                    && my <= searchBox.getY() + searchBox.getHeight();
        }
    }

    private final PickerColumn originCol = new PickerColumn("ORIGIN", "No origin selected", 0xFF7DD3FC);
    private final PickerColumn targetCol = new PickerColumn("TARGET", "No target selected", 0xFF4ADE80);
    private List<CreativePodCatalog.Entry> catalog = List.of();
    private EditBox subjectNameBox;
    private int nameBarX;
    private int nameBarY;
    private int nameBarW;
    private int nameBarH;
    private int btnX;
    private int btnY;
    private int btnW;
    private int btnH;
    private boolean initializedFromPod;

    public CreativePodControllerScreen(CreativePodControllerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, PANEL_W, PANEL_H);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    private PodCacheKey cacheKey() {
        Minecraft mc = Minecraft.getInstance();
        String dim = mc != null && mc.level != null ? mc.level.dimension().identifier().toString() : "default";
        return new PodCacheKey(dim, menu.podPos().immutable());
    }

    @Override
    protected void init() {
        super.init();
        this.catalog = buildCatalog();

        int colTop = topPos + 22;
        originCol.layout(leftPos + 10, colTop);
        targetCol.layout(leftPos + imageWidth - 10 - COL_W, colTop);

        this.nameBarX = leftPos + 14;
        this.nameBarW = imageWidth - 28;
        this.nameBarH = 18;
        this.nameBarY = originCol.bodyY + originCol.bodyH + 6;

        this.btnW = 132;
        this.btnH = 18;
        this.btnX = leftPos + (imageWidth - btnW) / 2;
        this.btnY = topPos + imageHeight - 25;

        String saved = subjectNameBox != null
                ? subjectNameBox.getValue()
                : LAST_SUBJECT_NAMES.getOrDefault(cacheKey(), "");
        subjectNameBox = new EditBox(
                this.font,
                nameBarX + 40,
                nameBarY + 2,
                nameBarW - 72,
                14,
                Component.literal("Subject Name")
        );
        subjectNameBox.setMaxLength(SubjectName.MAX_LENGTH);
        subjectNameBox.setHint(Component.literal("Mob name (optional)"));
        subjectNameBox.setValue(SubjectName.sanitize(saved).wireValue());
        subjectNameBox.setResponder(v -> {
            if (!SubjectName.isAllowedInput(v)) {
                int cursor = Math.max(0, Math.min(subjectNameBox.getCursorPosition(), v.length()));
                String clean = SubjectName.filterPreservingSpaces(v);
                int nextCursor = Math.min(SubjectName.filterPreservingSpaces(v.substring(0, cursor)).length(), clean.length());
                subjectNameBox.setValue(clean);
                subjectNameBox.setCursorPosition(nextCursor);
                LAST_SUBJECT_NAMES.put(cacheKey(), clean);
                return;
            }
            LAST_SUBJECT_NAMES.put(cacheKey(), v);
        });
        addRenderableWidget(subjectNameBox);

        setupSearchBox(originCol);
        setupSearchBox(targetCol);
        syncSelectionFromPodEntity(true);
    }

    private void setupSearchBox(PickerColumn col) {
        String prior = col.searchBox != null ? col.searchBox.getValue() : "";
        EditBox box = new EditBox(
                this.font,
                col.innerX,
                col.searchY,
                col.searchW,
                16,
                Component.literal(col.title + " Search")
        );
        box.setMaxLength(64);
        box.setHint(Component.literal("Search..."));
        box.setValue(prior);
        box.setResponder(v -> {
            col.scrollOffset = 0;
            if (!v.isBlank()) {
                col.listOpen = true;
            }
        });
        col.searchBox = box;
        addRenderableWidget(box);
    }

    private void syncSelectionFromPodEntity(boolean force) {
        if (!force && initializedFromPod) {
            return;
        }
        Minecraft mc = this.minecraft;
        if (mc == null || mc.level == null) {
            return;
        }
        if (mc.level.getBlockEntity(menu.podPos()) instanceof TransformationPodBlockEntity pod) {
            originCol.selected = switch (pod.creativeSource()) {
                case TransformationPodBlockEntity.CreativeDnaChoice.Selected(DnaVialComponent dna) -> dna;
                case TransformationPodBlockEntity.CreativeDnaChoice.Unset _ -> null;
            };
            targetCol.selected = switch (pod.creativeTarget()) {
                case TransformationPodBlockEntity.CreativeDnaChoice.Selected(DnaVialComponent dna) -> dna;
                case TransformationPodBlockEntity.CreativeDnaChoice.Unset _ -> null;
            };
            initializedFromPod = true;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<CreativePodCatalog.Entry> buildCatalog() {
        List<CreativePodCatalog.Entry> entries = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();

        List<CreativePodCatalog.Entry> players = new ArrayList<>();
        Set<UUID> seenPlayers = new HashSet<>();
        if (mc != null && mc.player != null) {
            GameProfile self = mc.player.getGameProfile();
            seenPlayers.add(self.id());
            players.add(CreativePodCatalog.Entry.player(self.id(), self.name()));
        }
        if (mc != null && mc.getConnection() != null) {
            List<CreativePodCatalog.Entry> others = new ArrayList<>();
            for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
                if (info == null) {
                    continue;
                }
                GameProfile profile = info.getProfile();
                if (profile != null && seenPlayers.add(profile.id())) {
                    others.add(CreativePodCatalog.Entry.player(profile.id(), profile.name()));
                }
            }
            others.sort(Comparator.comparing(CreativePodCatalog.Entry::displayName, String.CASE_INSENSITIVE_ORDER));
            players.addAll(others);
        }
        entries.addAll(players);

        List<CobblemonCompatAdapter.SpeciesEntry> cobblemonSpecies = CobblemonCompatAdapter.listImplementedSpecies();
        boolean hasCobblemonSpecies = !cobblemonSpecies.isEmpty();

        List<CreativePodCatalog.Entry> mobs = new ArrayList<>();
        for (EntityType<?> rawType : BuiltInRegistries.ENTITY_TYPE) {
            Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(rawType);
            if (id == null || !DnaEligibility.isBiologicalId(id)) {
                continue;
            }
            if (hasCobblemonSpecies && CreativePodCatalog.COBBLEMON_POKEMON_ID.equals(id)) {
                continue;
            }
            boolean living;
            try {
                living = DefaultAttributes.hasSupplier((EntityType<? extends LivingEntity>) rawType);
            } catch (Throwable ignored) {
                living = false;
            }
            if (!living) {
                continue;
            }
            String name = rawType.getDescription().getString();
            if (name == null || name.isBlank() || name.startsWith("entity.")) {
                name = CreativePodCatalog.prettifyPath(id.getPath());
            }
            mobs.add(CreativePodCatalog.Entry.entity(id, name));
        }
        mobs.sort(Comparator.comparing(CreativePodCatalog.Entry::displayName, String.CASE_INSENSITIVE_ORDER));
        entries.addAll(mobs);

        for (CobblemonCompatAdapter.SpeciesEntry sp : cobblemonSpecies) {
            entries.add(CreativePodCatalog.Entry.cobblemon(sp.speciesId(), sp.speciesKey(), sp.displayName()));
        }

        return List.copyOf(entries);
    }

    private void selectEntry(PickerColumn col, CreativePodCatalog.Entry entry) {
        long gameTime = (this.minecraft != null && this.minecraft.level != null)
                ? this.minecraft.level.getGameTime()
                : 0L;
        col.selected = entry.toDnaComponent(gameTime);
        col.listOpen = false;
        col.scrollOffset = 0;
        if (col.searchBox != null) {
            col.searchBox.setValue("");
            col.searchBox.setFocused(false);
        }
        sendSelectionToServer();
    }

    private void selectSelf(PickerColumn col) {
        Minecraft mc = this.minecraft;
        if (mc == null || mc.player == null) {
            return;
        }
        GameProfile self = mc.player.getGameProfile();
        selectEntry(col, CreativePodCatalog.Entry.player(self.id(), self.name()));
    }

    private void clearSelection(PickerColumn col) {
        col.selected = null;
        col.listOpen = false;
        col.scrollOffset = 0;
        if (col.searchBox != null) {
            col.searchBox.setValue("");
            col.searchBox.setFocused(false);
        }
        sendSelectionToServer();
    }

    private void sendSelectionToServer() {
        ClientPlayNetworking.send(new CreativePodSelectPayload(
                menu.podPos(),
                Optional.ofNullable(originCol.selected),
                Optional.ofNullable(targetCol.selected)
        ));
    }

    private void triggerStartSequence() {
        String raw = subjectNameBox != null ? subjectNameBox.getValue() : "";
        LAST_SUBJECT_NAMES.put(cacheKey(), raw);
        SubjectName validated = SubjectName.sanitize(raw);
        ClientPlayNetworking.send(new PodStartPayload(menu.podPos(), validated));
        onClose();
    }

    @Override
    public void onClose() {
        if (subjectNameBox != null) {
            LAST_SUBJECT_NAMES.put(cacheKey(), subjectNameBox.getValue());
        }
        super.onClose();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();

        if (mx >= btnX && mx <= btnX + btnW && my >= btnY && my <= btnY + btnH) {
            if (originCol.selected != null && targetCol.selected != null || menu.phaseOrdinal() != 0) {
                triggerStartSequence();
            }
            return true;
        }

        if (handleColumnClick(originCol, targetCol, mx, my)) {
            return true;
        }
        if (handleColumnClick(targetCol, originCol, mx, my)) {
            return true;
        }

        if (subjectNameBox != null) {
            boolean clickedName = mx >= subjectNameBox.getX()
                    && mx <= subjectNameBox.getX() + subjectNameBox.getWidth()
                    && my >= subjectNameBox.getY()
                    && my <= subjectNameBox.getY() + subjectNameBox.getHeight();
            if (!clickedName && subjectNameBox.isFocused()) {
                subjectNameBox.setFocused(false);
            }
        }
        if (!originCol.inSearchBox(mx, my) && originCol.searchBox != null && originCol.searchBox.isFocused()) {
            originCol.searchBox.setFocused(false);
            originCol.listOpen = false;
        }
        if (!targetCol.inSearchBox(mx, my) && targetCol.searchBox != null && targetCol.searchBox.isFocused()) {
            targetCol.searchBox.setFocused(false);
            targetCol.listOpen = false;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private boolean handleColumnClick(PickerColumn col, PickerColumn other, double mx, double my) {
        if (col.inYouButton(mx, my)) {
            if (subjectNameBox != null) {
                subjectNameBox.setFocused(false);
            }
            if (other.searchBox != null) {
                other.searchBox.setFocused(false);
            }
            other.listOpen = false;
            selectSelf(col);
            return true;
        }
        if (col.inClearButton(mx, my)) {
            clearSelection(col);
            return true;
        }
        if (col.inSearchBox(mx, my)) {
            if (subjectNameBox != null) {
                subjectNameBox.setFocused(false);
            }
            if (other.searchBox != null) {
                other.searchBox.setFocused(false);
            }
            other.listOpen = false;
            col.listOpen = true;
            return false;
        }
        if (col.inBody(mx, my)) {
            if (subjectNameBox != null) {
                subjectNameBox.setFocused(false);
            }
            if (other.searchBox != null) {
                other.searchBox.setFocused(false);
            }
            other.listOpen = false;
            if (col.isListVisible()) {
                List<CreativePodCatalog.Entry> list = col.filteredEntries();
                col.clampScroll(list.size());
                boolean hasScroll = list.size() > VISIBLE_ROWS;
                if (hasScroll && col.inScrollbar(mx, my)) {
                    col.draggingScrollbar = true;
                    col.updateScrollFromMouseY(my, list.size());
                    return true;
                }
                if (!hasScroll || mx < col.scrollbarHitX()) {
                    int relY = (int) (my - (col.bodyY + 2));
                    int rowIdx = relY / ROW_H;
                    int itemIdx = col.scrollOffset + rowIdx;
                    if (relY >= 0 && rowIdx >= 0 && rowIdx < VISIBLE_ROWS && itemIdx >= 0 && itemIdx < list.size()) {
                        selectEntry(col, list.get(itemIdx));
                        return true;
                    }
                }
                return true;
            } else {
                col.listOpen = true;
                col.scrollOffset = 0;
                if (col.searchBox != null) {
                    setFocused(col.searchBox);
                    col.searchBox.setFocused(true);
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int delta = scrollY > 0 ? -1 : (scrollY < 0 ? 1 : 0);
        if (delta != 0) {
            if (originCol.isListVisible() && originCol.inBody(mouseX, mouseY)) {
                originCol.scrollOffset += delta;
                originCol.clampScroll(originCol.filteredEntries().size());
                return true;
            }
            if (targetCol.isListVisible() && targetCol.inBody(mouseX, mouseY)) {
                targetCol.scrollOffset += delta;
                targetCol.clampScroll(targetCol.filteredEntries().size());
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (originCol.draggingScrollbar) {
            originCol.updateScrollFromMouseY(event.y(), originCol.filteredEntries().size());
            return true;
        }
        if (targetCol.draggingScrollbar) {
            targetCol.updateScrollFromMouseY(event.y(), targetCol.filteredEntries().size());
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        originCol.draggingScrollbar = false;
        targetCol.draggingScrollbar = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE) {
            if (originCol.isListVisible() || targetCol.isListVisible()) {
                originCol.listOpen = false;
                targetCol.listOpen = false;
                if (originCol.searchBox != null) {
                    originCol.searchBox.setValue("");
                    originCol.searchBox.setFocused(false);
                }
                if (targetCol.searchBox != null) {
                    targetCol.searchBox.setValue("");
                    targetCol.searchBox.setFocused(false);
                }
                return true;
            }
            onClose();
            return true;
        }
        if (handleSearchKey(originCol, event)) {
            return true;
        }
        if (handleSearchKey(targetCol, event)) {
            return true;
        }
        if (subjectNameBox != null && subjectNameBox.isFocused()) {
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                if (originCol.selected != null && targetCol.selected != null) {
                    triggerStartSequence();
                }
                return true;
            }
            if (subjectNameBox.keyPressed(event)) {
                return true;
            }
            if (this.minecraft != null && this.minecraft.options.keyInventory.matches(event)) {
                return true;
            }
        }
        return super.keyPressed(event);
    }

    private boolean handleSearchKey(PickerColumn col, KeyEvent event) {
        if (col.searchBox == null || !col.searchBox.isFocused()) {
            return false;
        }
        int key = event.key();
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            List<CreativePodCatalog.Entry> list = col.filteredEntries();
            if (!list.isEmpty()) {
                selectEntry(col, list.get(0));
            }
            return true;
        }
        if (col.searchBox.keyPressed(event)) {
            return true;
        }
        return this.minecraft != null && this.minecraft.options.keyInventory.matches(event);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        syncSelectionFromPodEntity(false);

        int x = leftPos;
        int y = topPos;

        g.fill(x, y, x + imageWidth, y + imageHeight, 0xF20A111D);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + 17, 0xFF0E1B2E);
        g.outline(x, y, imageWidth, imageHeight, 0xFF1E3A5F);
        g.fill(x + 1, y + 17, x + imageWidth - 1, y + 18, 0xFF22D3EE);
        g.text(font, "Creative Pod Controller", x + 10, y + 5, 0xFF67E8F9);

        String badge = "CREATIVE";
        int badgeW = font.width(badge) + 8;
        int badgeX = x + imageWidth - badgeW - 8;
        g.fill(badgeX, y + 3, badgeX + badgeW, y + 14, 0xFF3B1D5E);
        g.outline(badgeX, y + 3, badgeW, 11, 0xFFC084FC);
        g.text(font, badge, badgeX + 4, y + 5, 0xFFE9D5FF);

        renderColumn(g, originCol, mouseX, mouseY);
        renderColumn(g, targetCol, mouseX, mouseY);

        int ax = x + (imageWidth - 52) / 2;
        int ay = originCol.bodyY + (originCol.bodyH - 18) / 2;
        g.blit(RenderPipelines.GUI_TEXTURED, ARROW_BG, ax, ay, 0, 0, 52, 18, 52, 18);
        int fillW = (52 * menu.progressPercent()) / 100;
        if (fillW > 0) {
            g.blit(RenderPipelines.GUI_TEXTURED, ARROW_FILL, ax, ay, 0, 0, fillW, 18, 52, 18);
        }

        String currentRaw = subjectNameBox != null ? subjectNameBox.getValue() : "";
        SubjectName.ParseResult parseResult = SubjectName.parse(currentRaw);
        int barBorder = parseResult.isValid() ? 0xFF1E3A5F : 0xFFF87171;
        g.fill(nameBarX, nameBarY, nameBarX + nameBarW, nameBarY + nameBarH, 0xFF070D17);
        g.outline(nameBarX, nameBarY, nameBarW, nameBarH, barBorder);
        g.text(font, "Name:", nameBarX + 6, nameBarY + 5, 0xFF67E8F9);
        int len = currentRaw.length();
        int countColor = len >= SubjectName.MAX_LENGTH ? 0xFFFBBF24 : 0xFF94A3B8;
        String counter = len + "/" + SubjectName.MAX_LENGTH;
        g.text(font, counter, nameBarX + nameBarW - font.width(counter) - 5, nameBarY + 5, countColor);

        PodStatus podStatus = menu.status();
        String statusLine;
        int statusCol;
        if (menu.phaseOrdinal() != 0) {
            statusLine = podStatus.displayText();
            statusCol = podStatus.hudColor();
        } else if (originCol.selected != null && targetCol.selected != null) {
            statusLine = podStatus == PodStatus.STANDBY ? "READY" : podStatus.displayText();
            statusCol = podStatus == PodStatus.STANDBY ? 0xFF4ADE80 : podStatus.hudColor();
        } else {
            statusLine = "SELECT ORIGIN & TARGET";
            statusCol = 0xFF94A3B8;
        }
        g.centeredText(font, fitText(statusLine, imageWidth - 24), x + imageWidth / 2, btnY - 12, statusCol);

        boolean canStart = (originCol.selected != null && targetCol.selected != null) || menu.phaseOrdinal() != 0;
        boolean hovered = canStart && mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;
        int btnBg = !canStart ? 0xFF1E293B : (hovered ? 0xFF0E7490 : 0xFF0B4666);
        int btnBorder = !canStart ? 0xFF334155 : (hovered ? 0xFF67E8F9 : 0xFF22D3EE);
        int btnTextCol = canStart ? 0xFFFFFFFF : 0xFF64748B;
        g.fill(btnX, btnY, btnX + btnW, btnY + btnH, btnBg);
        if (canStart) {
            g.fill(btnX + 1, btnY + 1, btnX + btnW - 1, btnY + 2, hovered ? 0x88E0F2FE : 0x4467E8F9);
        }
        g.outline(btnX, btnY, btnW, btnH, btnBorder);
        g.centeredText(font, "Start Sequence", btnX + btnW / 2, btnY + 5, btnTextCol);
    }

    private void renderColumn(GuiGraphicsExtractor g, PickerColumn col, int mouseX, int mouseY) {
        g.text(font, col.title, col.innerX, col.colY + 2, col.accentColor);

        if (col.selected != null) {
            boolean clearHov = col.inClearButton(mouseX, mouseY);
            g.text(font, "Clear", col.clearX + 2, col.clearY + 1, clearHov ? 0xFFF87171 : 0xFF64748B);
        }

        boolean youHov = col.inYouButton(mouseX, mouseY);
        int youBg = youHov ? 0xFF0E7490 : 0xFF13263E;
        int youBorder = youHov ? 0xFF67E8F9 : 0xFF22D3EE;
        g.fill(col.youX, col.searchY, col.youX + YOU_BTN_W, col.searchY + 16, youBg);
        g.outline(col.youX, col.searchY, YOU_BTN_W, 16, youBorder);
        g.centeredText(font, "You", col.youX + YOU_BTN_W / 2, col.searchY + 4, 0xFFFFFFFF);

        int bx = col.innerX;
        int by = col.bodyY;
        int bw = col.innerW;
        int bh = col.bodyH;
        g.fill(bx, by, bx + bw, by + bh, 0xFF070D17);
        g.outline(bx, by, bw, bh, col.isListVisible() ? col.accentColor : 0xFF1E3A5F);

        if (col.isListVisible()) {
            renderPickerList(g, col, mouseX, mouseY);
        } else if (col.selected == null) {
            int centerX = bx + bw / 2;
            int centerY = by + bh / 2;
            g.centeredText(font, fitText(col.emptyLabel, bw - 8), centerX, centerY - 14, 0xFF94A3B8);
            g.centeredText(font, "Choose an entity", centerX, centerY - 1, 0xFF64748B);
            g.centeredText(font, "to preview", centerX, centerY + 9, 0xFF64748B);
        } else {
            renderSelectedPreview(g, col, mouseX, mouseY);
        }
    }

    private void renderPickerList(GuiGraphicsExtractor g, PickerColumn col, int mouseX, int mouseY) {
        List<CreativePodCatalog.Entry> list = col.filteredEntries();
        col.clampScroll(list.size());
        int bx = col.innerX;
        int by = col.bodyY;
        int bw = col.innerW;
        int bh = col.bodyH;

        if (list.isEmpty()) {
            g.centeredText(font, "No matches found", bx + bw / 2, by + bh / 2 - 4, 0xFF64748B);
            return;
        }

        boolean hasScroll = list.size() > VISIBLE_ROWS;
        int listW = hasScroll ? bw - SCROLLBAR_HIT_W - 1 : bw - 2;
        int start = col.scrollOffset;
        int end = Math.min(list.size(), start + VISIBLE_ROWS);

        for (int i = start; i < end; i++) {
            CreativePodCatalog.Entry entry = list.get(i);
            int rowIdx = i - start;
            int ry = by + 2 + rowIdx * ROW_H;
            boolean hov = !col.draggingScrollbar && mouseX >= bx + 1 && mouseX <= bx + 1 + listW && mouseY >= ry && mouseY < ry + ROW_H;
            if (hov) {
                g.fill(bx + 1, ry, bx + 1 + listW, ry + ROW_H - 1, 0xFF17324F);
                g.fill(bx + 1, ry, bx + 3, ry + ROW_H - 1, col.accentColor);
            } else if ((rowIdx & 1) == 1) {
                g.fill(bx + 1, ry, bx + 1 + listW, ry + ROW_H - 1, 0xFF0A1424);
            }
            int nameColor = switch (entry.kind()) {
                case PLAYER -> 0xFFFDE68A;
                case COBBLEMON -> 0xFFD8B4FE;
                case ENTITY -> 0xFFE2E8F0;
            };
            String nameStr = fitText(entry.displayName(), listW - 8);
            g.text(font, nameStr, bx + 5, ry + 2, nameColor);
            String subStr = fitText(entry.subtitle(), listW - 8);
            g.text(font, subStr, bx + 5, ry + 11, 0xFF64748B);
        }

        if (hasScroll) {
            int trackX = bx + bw - SCROLLBAR_DRAW_W - 2;
            int trackTop = by + 2;
            int trackH = bh - 4;
            g.fill(trackX, trackTop, trackX + SCROLLBAR_DRAW_W, trackTop + trackH, 0xFF1E293B);
            int thumbH = Math.max(14, (trackH * VISIBLE_ROWS) / list.size());
            int maxScroll = Math.max(1, list.size() - VISIBLE_ROWS);
            int thumbY = trackTop + ((trackH - thumbH) * col.scrollOffset) / maxScroll;
            boolean barHov = col.draggingScrollbar || col.inScrollbar(mouseX, mouseY);
            int thumbColor = barHov ? 0xFFFFFFFF : col.accentColor;
            g.fill(trackX, thumbY, trackX + SCROLLBAR_DRAW_W, thumbY + thumbH, thumbColor);
        }
    }

    private void renderSelectedPreview(GuiGraphicsExtractor g, PickerColumn col, int mouseX, int mouseY) {
        int bx = col.innerX;
        int by = col.bodyY;
        int bw = col.innerW;
        int bh = col.bodyH;
        DnaVialComponent dna = col.selected;
        if (dna == null) return;
        if (ClientMobTextureCache.getPreviewEntity(dna) instanceof ClientMobTextureCache.PreviewEntityResult.Ready(LivingEntity preview)) {
            float maxDim = Math.max(0.6f, Math.max(preview.getBbHeight(), preview.getBbWidth() * 1.15f));
            int scale = Math.clamp(Math.round(52.0f / maxDim), 10, 44);
            InventoryScreen.extractEntityInInventoryFollowsMouse(
                    g,
                    bx + 4,
                    by + 6,
                    bx + bw - 4,
                    by + bh - 24,
                    scale,
                    0.0625f,
                    (float) mouseX,
                    (float) mouseY,
                    preview
            );
        }
        String label = fitText(dna.displayLabel(), bw - 8);
        g.centeredText(font, label, bx + bw / 2, by + bh - 18, col.accentColor);
        boolean hov = col.inBody(mouseX, mouseY);
        String sub = hov ? "Click to change" : fitText(dna.isHuman() ? "Player" : dna.mobId().toString(), bw - 8);
        g.centeredText(font, sub, bx + bw / 2, by + bh - 9, hov ? 0xFF94A3B8 : 0xFF475569);
    }

    private String fitText(String text, int maxW) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        if (font.width(text) <= maxW) {
            return text;
        }
        return font.plainSubstrByWidth(text, Math.max(12, maxW - 4));
    }
}

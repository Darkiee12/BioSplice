package dev.biosplice.client.screen;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import dev.biosplice.block.PodStatus;
import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.block.TransformationPodBlockEntity.CreativeDnaChoice;
import dev.biosplice.client.ClientMobTextureCache;
import dev.biosplice.client.compat.figura.ClientPreviewEntityRegistry;
import dev.biosplice.client.compat.figura.FiguraAvatarRuntimePort;
import dev.biosplice.client.compat.figura.FiguraCompatBootstrap;
import dev.biosplice.client.compat.figura.LocalAvatarDiscovery;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.compat.cobblemon.CobblemonCompatAdapter;
import dev.biosplice.dna.DnaEligibility;
import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.menu.CreativePodControllerMenu;
import dev.biosplice.morph.CreativePodCatalog;
import dev.biosplice.morph.CreativeVariantCatalog;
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
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.player.Inventory;

import java.nio.charset.StandardCharsets;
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
    private static final int MIN_PANEL_W = 392;
    private static final int MIN_PANEL_H = 212;
    private static final int SIDE_RAIL_W = 88;
    private static final int SIDE_RAIL_GAP = 6;
    private static final int ARROW_GAP = 58;
    private static final int COL_INNER_PAD = 4;
    private static final int YOU_BTN_W = 28;
    private static final int SEARCH_GAP = 4;
    private static final int ROW_H = 20;
    private int panelW = MIN_PANEL_W;
    private int panelH = MIN_PANEL_H;
    private int colW = 112;
    private int bodyHeight = 112;
    private int visibleRows = 5;
    private static final int SCROLLBAR_HIT_W = 8;
    private static final int SCROLLBAR_DRAW_W = 4;

    private static final UUID ORIGIN_AVATAR_PREVIEW_UUID = UUID.nameUUIDFromBytes("biosplice:creative_pod_origin".getBytes(StandardCharsets.UTF_8));
    private static final UUID TARGET_AVATAR_PREVIEW_UUID = UUID.nameUUIDFromBytes("biosplice:creative_pod_target".getBytes(StandardCharsets.UTF_8));
    private static final int ORIGIN_AVATAR_PREVIEW_ENTITY_ID = -182041;
    private static final int TARGET_AVATAR_PREVIEW_ENTITY_ID = -182042;

    private sealed interface AvatarPreviewSlot permits AvatarPreviewSlot.Unloaded, AvatarPreviewSlot.Ready {
        enum Unloaded implements AvatarPreviewSlot { INSTANCE }
        record Ready(RemotePlayer player) implements AvatarPreviewSlot {}
    }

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
        final UUID previewUuid;
        final int previewEntityId;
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
        MountedEditBox searchBox = MountedEditBox.Unmounted.INSTANCE;
        boolean listOpen;
        boolean draggingScrollbar;
        int scrollOffset;
        CreativeDnaChoice selected = CreativeDnaChoice.Unset.INSTANCE;
        String loadedAvatarKey = "";
        AvatarPreviewSlot avatarPreview = AvatarPreviewSlot.Unloaded.INSTANCE;

        PickerColumn(String title, String emptyLabel, int accentColor, UUID previewUuid, int previewEntityId) {
            this.title = title;
            this.emptyLabel = emptyLabel;
            this.accentColor = accentColor;
            this.previewUuid = previewUuid;
            this.previewEntityId = previewEntityId;
        }

        void layout(int x, int y) {
            this.colX = x;
            this.colY = y;
            this.innerX = x + COL_INNER_PAD;
            this.innerW = colW - COL_INNER_PAD * 2;
            this.searchY = y + 13;
            this.searchW = innerW - YOU_BTN_W - SEARCH_GAP;
            this.youX = innerX + searchW + SEARCH_GAP;
            this.bodyY = searchY + 20;
            this.bodyH = bodyHeight;
            this.clearW = 28;
            this.clearH = 10;
            this.clearX = innerX + innerW - clearW;
            this.clearY = y + 1;
        }

        boolean isSelected() {
            return selected instanceof CreativeDnaChoice.Selected;
        }

        Optional<DnaVialComponent> selectedOptional() {
            return switch (selected) {
                case CreativeDnaChoice.Unset _ -> Optional.empty();
                case CreativeDnaChoice.Selected(DnaVialComponent dna) -> Optional.of(dna);
            };
        }

        boolean isListVisible() {
            if (searchBox.isFocused() || !searchBox.valueOrEmpty().isBlank()) {
                return true;
            }
            return listOpen;
        }

        List<CreativePodCatalog.Entry> filteredEntries() {
            return CreativePodCatalog.filter(catalog, searchBox.valueOrEmpty());
        }

        void clampScroll(int total) {
            int maxScroll = Math.max(0, total - visibleRows);
            scrollOffset = Math.max(0, Math.min(scrollOffset, maxScroll));
        }

        boolean inYouButton(double mx, double my) {
            return mx >= youX && mx <= youX + YOU_BTN_W && my >= searchY && my <= searchY + 16;
        }

        boolean inClearButton(double mx, double my) {
            return isSelected() && mx >= clearX && mx <= clearX + clearW && my >= clearY && my <= clearY + clearH;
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
            int maxScroll = Math.max(0, total - visibleRows);
            if (maxScroll == 0) {
                scrollOffset = 0;
                return;
            }
            int trackTop = bodyY + 2;
            int trackH = bodyH - 4;
            int thumbH = Math.max(14, (trackH * visibleRows) / total);
            int usable = Math.max(1, trackH - thumbH);
            double ratio = (my - trackTop - thumbH * 0.5) / usable;
            double clamped = Math.max(0.0, Math.min(1.0, ratio));
            scrollOffset = (int) Math.round(clamped * maxScroll);
        }

        boolean inSearchBox(double mx, double my) {
            return searchBox.contains(mx, my);
        }
    }

    private final PickerColumn originCol = new PickerColumn("ORIGIN", "No origin selected", 0xFF7DD3FC, ORIGIN_AVATAR_PREVIEW_UUID, ORIGIN_AVATAR_PREVIEW_ENTITY_ID);
    private final PickerColumn targetCol = new PickerColumn("TARGET", "No target selected", 0xFF4ADE80, TARGET_AVATAR_PREVIEW_UUID, TARGET_AVATAR_PREVIEW_ENTITY_ID);
    private List<CreativePodCatalog.Entry> catalog = List.of();
    private List<LocalAvatarDiscovery.DiscoveredAvatar> discoveredAvatars = List.of();
    private MountedEditBox subjectNameBox = MountedEditBox.Unmounted.INSTANCE;
    private int sideRailX;
    private int sideRailY;
    private int sideRailW;
    private int sideRailH;
    private int diceBtnX;
    private int diceBtnY;
    private int diceBtnW;
    private int diceBtnH;
    private int variantRowX;
    private int variantRowY;
    private int variantRowW;
    private int variantRowH;
    private boolean variantPickerOpen;
    private int variantScrollOffset;
    private int formToggleX;
    private int formToggleY;
    private int formToggleW;
    private int formToggleH;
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
        super(menu, inv, title, MIN_PANEL_W, MIN_PANEL_H);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    private PodCacheKey cacheKey() {
        Minecraft mc = Minecraft.getInstance();
        String dim = mc.level instanceof ClientLevel ? mc.level.dimension().identifier().toString() : "default";
        return new PodCacheKey(dim, menu.podPos().immutable());
    }

    @Override
    protected void init() {
        super.init();
        int maxW = Math.max(320, this.width - 12);
        int maxH = Math.max(196, this.height - 10);
        this.panelW = Math.min(maxW, Math.max(MIN_PANEL_W, this.width - 24));
        this.panelH = Math.min(maxH, Math.max(MIN_PANEL_H, this.height - 20));
        this.leftPos = (this.width - this.panelW) / 2;
        this.topPos = (this.height - this.panelH) / 2;
        this.sideRailW = SIDE_RAIL_W;
        this.colW = Math.max(100, (this.panelW - 20 - ARROW_GAP - SIDE_RAIL_GAP - this.sideRailW) / 2);

        this.btnW = 132;
        this.btnH = 18;
        this.btnX = leftPos + (panelW - btnW) / 2;
        this.btnY = topPos + panelH - 23;

        this.nameBarX = leftPos + 14;
        this.nameBarW = panelW - 28;
        this.nameBarH = 16;
        this.nameBarY = this.btnY - 14 - this.nameBarH;

        int colTop = topPos + 21;
        int bodyTop = colTop + 33;
        this.bodyHeight = Math.max(84, (this.nameBarY - 5) - bodyTop);
        this.visibleRows = Math.max(4, (this.bodyHeight - 4) / ROW_H);

        this.discoveredAvatars = FiguraCompatBootstrap.livePort()
                .map(port -> LocalAvatarDiscovery.refresh(port.localAvatarDirectory()))
                .orElse(List.of());
        this.catalog = buildCatalog(this.discoveredAvatars);

        originCol.layout(leftPos + 10, colTop);
        int targetColX = leftPos + 10 + colW + ARROW_GAP;
        targetCol.layout(targetColX, colTop);

        this.sideRailX = targetCol.colX + colW + SIDE_RAIL_GAP;
        this.sideRailY = targetCol.bodyY;
        this.sideRailH = targetCol.bodyH;
        int railInnerX = this.sideRailX + 4;
        int railInnerW = this.sideRailW - 8;

        this.diceBtnX = railInnerX;
        this.diceBtnY = this.sideRailY + 5;
        this.diceBtnW = railInnerW;
        this.diceBtnH = 16;

        this.formToggleX = railInnerX;
        this.formToggleY = this.diceBtnY + this.diceBtnH + 17;
        this.formToggleW = railInnerW;
        this.formToggleH = 16;

        this.variantRowX = railInnerX;
        this.variantRowY = this.formToggleY + this.formToggleH + 17;
        this.variantRowW = railInnerW;
        this.variantRowH = 16;

        String saved = subjectNameBox.valueOr(LAST_SUBJECT_NAMES.getOrDefault(cacheKey(), ""));
        EditBox nameBox = new EditBox(
                this.font,
                nameBarX + 40,
                nameBarY + 1,
                nameBarW - 72,
                14,
                Component.literal("Subject Name")
        );
        nameBox.setMaxLength(SubjectName.MAX_LENGTH);
        nameBox.setHint(Component.literal("Mob name (optional)"));
        nameBox.setValue(SubjectName.sanitize(saved).wireValue());
        nameBox.setResponder(v -> {
            if (!SubjectName.isAllowedInput(v)) {
                int cursor = Math.max(0, Math.min(nameBox.getCursorPosition(), v.length()));
                String clean = SubjectName.filterPreservingSpaces(v);
                int nextCursor = Math.min(SubjectName.filterPreservingSpaces(v.substring(0, cursor)).length(), clean.length());
                nameBox.setValue(clean);
                nameBox.setCursorPosition(nextCursor);
                LAST_SUBJECT_NAMES.put(cacheKey(), clean);
                return;
            }
            LAST_SUBJECT_NAMES.put(cacheKey(), v);
        });
        this.subjectNameBox = new MountedEditBox.Mounted(nameBox);
        addRenderableWidget(nameBox);

        setupSearchBox(originCol);
        setupSearchBox(targetCol);
        syncSelectionFromPodEntity(true);
    }

    private void setupSearchBox(PickerColumn col) {
        String prior = col.searchBox.valueOrEmpty();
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
        col.searchBox = new MountedEditBox.Mounted(box);
        addRenderableWidget(box);
    }

    private void syncSelectionFromPodEntity(boolean force) {
        if (!force && initializedFromPod) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.level instanceof ClientLevel)) {
            return;
        }
        if (mc.level.getBlockEntity(menu.podPos()) instanceof TransformationPodBlockEntity pod) {
            originCol.selected = pod.creativeSource();
            targetCol.selected = pod.creativeTarget();
            initializedFromPod = true;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<CreativePodCatalog.Entry> buildCatalog(List<LocalAvatarDiscovery.DiscoveredAvatar> discoveredAvatars) {
        List<CreativePodCatalog.Entry> entries = new ArrayList<>();
        Minecraft mc = Minecraft.getInstance();

        List<CreativePodCatalog.Entry> players = new ArrayList<>();
        Set<UUID> seenPlayers = new HashSet<>();
        if (mc.player instanceof LocalPlayer) {
            GameProfile self = mc.player.getGameProfile();
            seenPlayers.add(self.id());
            players.add(CreativePodCatalog.Entry.player(self.id(), self.name()));
        }
        if (mc.getConnection() instanceof ClientPacketListener connection) {
            List<CreativePodCatalog.Entry> others = new ArrayList<>();
            for (PlayerInfo info : connection.getOnlinePlayers()) {
                GameProfile profile = info.getProfile();
                if (seenPlayers.add(profile.id())) {
                    others.add(CreativePodCatalog.Entry.player(profile.id(), profile.name()));
                }
            }
            others.sort(Comparator.comparing(CreativePodCatalog.Entry::displayName, String.CASE_INSENSITIVE_ORDER));
            players.addAll(others);
        }
        entries.addAll(players);

        for (LocalAvatarDiscovery.DiscoveredAvatar discovered : discoveredAvatars) {
            entries.add(CreativePodCatalog.Entry.avatar(discovered.ref()));
        }

        List<CobblemonCompatAdapter.SpeciesEntry> cobblemonSpecies = CobblemonCompatAdapter.listImplementedSpecies();
        boolean hasCobblemonSpecies = !cobblemonSpecies.isEmpty();

        List<CreativePodCatalog.Entry> mobs = new ArrayList<>();
        for (EntityType<?> rawType : BuiltInRegistries.ENTITY_TYPE) {
            Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(rawType);
            if (!DnaEligibility.isBiologicalId(id)) {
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
            if (name.isBlank() || name.startsWith("entity.")) {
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
        Minecraft mc = Minecraft.getInstance();
        long gameTime = mc.level instanceof ClientLevel ? mc.level.getGameTime() : 0L;
        var dna = entry.toDnaComponent(gameTime);
        col.selected = new CreativeDnaChoice.Selected(dna);
        col.listOpen = false;
        col.scrollOffset = 0;
        col.searchBox.clearAndBlur();
        if (col == targetCol) {
            this.variantPickerOpen = false;
            this.variantScrollOffset = 0;
            if (dna.isCustomAvatar() && dna.avatarTarget().isPresent()) {
                String avatarName = SubjectName.sanitize(dna.avatarTarget().get().ref().displayLabel()).wireValue();
                subjectNameBox.ifMounted(box -> box.setValue(avatarName));
                LAST_SUBJECT_NAMES.put(cacheKey(), avatarName);
            }
        }
        sendSelectionToServer();
    }

    private void selectSelf(PickerColumn col) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.player instanceof LocalPlayer)) {
            return;
        }
        GameProfile self = mc.player.getGameProfile();
        selectEntry(col, CreativePodCatalog.Entry.player(self.id(), self.name()));
    }

    private void clearSelection(PickerColumn col) {
        col.selected = CreativeDnaChoice.Unset.INSTANCE;
        col.listOpen = false;
        col.scrollOffset = 0;
        col.searchBox.clearAndBlur();
        if (col == targetCol) {
            this.variantPickerOpen = false;
            this.variantScrollOffset = 0;
        }
        sendSelectionToServer();
    }

    private void sendSelectionToServer() {
        ClientPlayNetworking.send(new CreativePodSelectPayload(
                menu.podPos(),
                originCol.selectedOptional(),
                targetCol.selectedOptional()
        ));
    }

    private void triggerStartSequence() {
        String raw = subjectNameBox.valueOrEmpty();
        LAST_SUBJECT_NAMES.put(cacheKey(), raw);
        SubjectName validated = SubjectName.sanitize(raw);
        ClientPlayNetworking.send(new PodStartPayload(menu.podPos(), validated));
        onClose();
    }

    @Override
    public void onClose() {
        subjectNameBox.ifMounted(box -> LAST_SUBJECT_NAMES.put(cacheKey(), box.getValue()));
        FiguraCompatBootstrap.livePort().ifPresent(port -> {
            port.clearPreviewAvatar(ORIGIN_AVATAR_PREVIEW_UUID);
            port.clearPreviewAvatar(TARGET_AVATAR_PREVIEW_UUID);
        });
        if (originCol.avatarPreview instanceof AvatarPreviewSlot.Ready(RemotePlayer p)) {
            ClientPreviewEntityRegistry.unregister(p.getId());
        }
        if (targetCol.avatarPreview instanceof AvatarPreviewSlot.Ready(RemotePlayer p)) {
            ClientPreviewEntityRegistry.unregister(p.getId());
        }
        originCol.loadedAvatarKey = "";
        targetCol.loadedAvatarKey = "";
        originCol.avatarPreview = AvatarPreviewSlot.Unloaded.INSTANCE;
        targetCol.avatarPreview = AvatarPreviewSlot.Unloaded.INSTANCE;
        super.onClose();
    }

    private static boolean supportsBabyToggle(DnaVialComponent dna) {
        if (dna.isHuman() || dna.isCustomAvatar()) {
            return false;
        }
        if (DnaVialComponent.supportsBabyForm(dna.mobId())) {
            return true;
        }
        return ClientMobTextureCache.getPreviewEntity(dna) instanceof ClientMobTextureCache.PreviewEntityResult.Ready(LivingEntity preview)
                && MobCompatRegistry.resolveSupportsBaby(dna.mobId(), preview);
    }

    private static DnaLifeStage nextTargetLifeStage(DnaLifeStage current) {
        return switch (current) {
            case BABY -> DnaLifeStage.BABY_LOCKED;
            case BABY_LOCKED -> DnaLifeStage.ADULT;
            case ADULT, HUMAN -> DnaLifeStage.BABY;
        };
    }

    private static String lifeStageToggleLabel(DnaLifeStage stage) {
        return switch (stage) {
            case BABY -> "Baby";
            case BABY_LOCKED -> "Baby (Perm)";
            case ADULT, HUMAN -> "Adult";
        };
    }

    private boolean inFormToggle(double mx, double my) {
        return mx >= formToggleX && mx <= formToggleX + formToggleW
                && my >= formToggleY && my <= formToggleY + formToggleH;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();

        if (mx >= btnX && mx <= btnX + btnW && my >= btnY && my <= btnY + btnH) {
            if ((originCol.isSelected() && targetCol.isSelected()) || menu.phaseOrdinal() != 0) {
                triggerStartSequence();
            }
            return true;
        }

        if (inDiceButton(mx, my)) {
            selectRandomTarget();
            return true;
        }

        if (handleVariantRowClick(mx, my)) {
            return true;
        }

        if (variantPickerOpen && targetCol.inBody(mx, my) && handleVariantListClick(mx, my)) {
            return true;
        }

        if (targetCol.selected instanceof CreativeDnaChoice.Selected(DnaVialComponent targetDna)
                && supportsBabyToggle(targetDna)
                && inFormToggle(mx, my)) {
            DnaLifeStage nextStage = nextTargetLifeStage(targetDna.stage());
            targetCol.selected = new CreativeDnaChoice.Selected(new DnaVialComponent(
                    targetDna.mobId(),
                    targetDna.sampleUnits(),
                    targetDna.purity(),
                    targetDna.variant(),
                    nextStage,
                    targetDna.extractedAtTick(),
                    targetDna.ownerName(),
                    targetDna.extraData(),
                    targetDna.avatarTarget()
            ));
            sendSelectionToServer();
            return true;
        }

        if (handleColumnClick(originCol, targetCol, mx, my)) {
            return true;
        }
        if (handleColumnClick(targetCol, originCol, mx, my)) {
            return true;
        }

        if (!subjectNameBox.contains(mx, my) && subjectNameBox.isFocused()) {
            subjectNameBox.setFocused(false);
        }
        if (!originCol.inSearchBox(mx, my) && originCol.searchBox.isFocused()) {
            originCol.searchBox.setFocused(false);
            originCol.listOpen = false;
        }
        if (!targetCol.inSearchBox(mx, my) && targetCol.searchBox.isFocused()) {
            targetCol.searchBox.setFocused(false);
            targetCol.listOpen = false;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private boolean handleColumnClick(PickerColumn col, PickerColumn other, double mx, double my) {
        if (col.inYouButton(mx, my)) {
            subjectNameBox.setFocused(false);
            other.searchBox.setFocused(false);
            other.listOpen = false;
            selectSelf(col);
            return true;
        }
        if (col.inClearButton(mx, my)) {
            clearSelection(col);
            return true;
        }
        if (col.inSearchBox(mx, my)) {
            subjectNameBox.setFocused(false);
            other.searchBox.setFocused(false);
            other.listOpen = false;
            col.listOpen = true;
            return false;
        }
        if (col.inBody(mx, my)) {
            subjectNameBox.setFocused(false);
            other.searchBox.setFocused(false);
            other.listOpen = false;
            if (col.isListVisible()) {
                List<CreativePodCatalog.Entry> list = col.filteredEntries();
                col.clampScroll(list.size());
                boolean hasScroll = list.size() > visibleRows;
                if (hasScroll && col.inScrollbar(mx, my)) {
                    col.draggingScrollbar = true;
                    col.updateScrollFromMouseY(my, list.size());
                    return true;
                }
                if (!hasScroll || mx < col.scrollbarHitX()) {
                    int relY = (int) (my - (col.bodyY + 2));
                    int rowIdx = relY / ROW_H;
                    int itemIdx = col.scrollOffset + rowIdx;
                    if (relY >= 0 && rowIdx >= 0 && rowIdx < visibleRows && itemIdx >= 0 && itemIdx < list.size()) {
                        selectEntry(col, list.get(itemIdx));
                        return true;
                    }
                }
                return true;
            } else {
                col.listOpen = true;
                col.scrollOffset = 0;
                col.searchBox.ifMounted(box -> {
                    setFocused(box);
                    box.setFocused(true);
                });
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int delta = scrollY > 0 ? -1 : (scrollY < 0 ? 1 : 0);
        if (delta != 0) {
            if (variantPickerOpen && targetCol.inBody(mouseX, mouseY)) {
                int count = currentTargetVariants().size();
                int maxScroll = Math.max(0, count - visibleRows);
                variantScrollOffset = Math.max(0, Math.min(variantScrollOffset + delta, maxScroll));
                return true;
            }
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
                originCol.searchBox.clearAndBlur();
                targetCol.searchBox.clearAndBlur();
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
        if (subjectNameBox.isFocused()) {
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                if (originCol.isSelected() && targetCol.isSelected()) {
                    triggerStartSequence();
                }
                return true;
            }
            if (subjectNameBox.keyPressed(event)) {
                return true;
            }
            if (Minecraft.getInstance().options.keyInventory.matches(event)) {
                return true;
            }
        }
        return super.keyPressed(event);
    }

    private boolean handleSearchKey(PickerColumn col, KeyEvent event) {
        if (!col.searchBox.isFocused()) {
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
        return Minecraft.getInstance().options.keyInventory.matches(event);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        syncSelectionFromPodEntity(false);

        int x = leftPos;
        int y = topPos;

        g.fill(x, y, x + panelW, y + panelH, 0xF20A111D);
        g.fill(x + 1, y + 1, x + panelW - 1, y + 17, 0xFF0E1B2E);
        g.outline(x, y, panelW, panelH, 0xFF1E3A5F);
        g.fill(x + 1, y + 17, x + panelW - 1, y + 18, 0xFF22D3EE);
        g.text(font, "Creative Pod Controller", x + 10, y + 5, 0xFF67E8F9);

        String badge = "CREATIVE";
        int badgeW = font.width(badge) + 8;
        int badgeX = x + panelW - badgeW - 8;
        g.fill(badgeX, y + 3, badgeX + badgeW, y + 14, 0xFF3B1D5E);
        g.outline(badgeX, y + 3, badgeW, 11, 0xFFC084FC);
        g.text(font, badge, badgeX + 4, y + 5, 0xFFE9D5FF);

        renderColumn(g, originCol, mouseX, mouseY);
        renderColumn(g, targetCol, mouseX, mouseY);
        renderTargetOptionsRail(g, mouseX, mouseY);

        int gapLeft = originCol.colX + colW;
        int gapRight = targetCol.colX;
        int ax = gapLeft + (gapRight - gapLeft - 52) / 2;
        int ay = originCol.bodyY + (originCol.bodyH - 18) / 2;
        g.blit(RenderPipelines.GUI_TEXTURED, ARROW_BG, ax, ay, 0, 0, 52, 18, 52, 18);
        int fillW = (52 * menu.progressPercent()) / 100;
        if (fillW > 0) {
            g.blit(RenderPipelines.GUI_TEXTURED, ARROW_FILL, ax, ay, 0, 0, fillW, 18, 52, 18);
        }

        String currentRaw = subjectNameBox.valueOrEmpty();
        SubjectName.ParseResult parseResult = SubjectName.parse(currentRaw);
        int barBorder = parseResult.isValid() ? 0xFF1E3A5F : 0xFFF87171;
        g.fill(nameBarX, nameBarY, nameBarX + nameBarW, nameBarY + nameBarH, 0xFF070D17);
        g.outline(nameBarX, nameBarY, nameBarW, nameBarH, barBorder);
        g.text(font, "Name:", nameBarX + 6, nameBarY + 4, 0xFF67E8F9);
        int len = currentRaw.length();
        int countColor = len >= SubjectName.MAX_LENGTH ? 0xFFFBBF24 : 0xFF94A3B8;
        String counter = len + "/" + SubjectName.MAX_LENGTH;
        g.text(font, counter, nameBarX + nameBarW - font.width(counter) - 5, nameBarY + 4, countColor);

        PodStatus podStatus = menu.status();
        String statusLine;
        int statusCol;
        if (menu.phaseOrdinal() != 0) {
            statusLine = podStatus.displayText();
            statusCol = podStatus.hudColor();
        } else if (originCol.isSelected() && targetCol.isSelected()) {
            statusLine = podStatus == PodStatus.STANDBY ? "READY" : podStatus.displayText();
            statusCol = podStatus == PodStatus.STANDBY ? 0xFF4ADE80 : podStatus.hudColor();
        } else {
            statusLine = "SELECT ORIGIN & TARGET";
            statusCol = 0xFF94A3B8;
        }
        g.centeredText(font, fitText(statusLine, panelW - 24), x + panelW / 2, btnY - 12, statusCol);

        boolean canStart = (originCol.isSelected() && targetCol.isSelected()) || menu.phaseOrdinal() != 0;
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

        if (col.isSelected()) {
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

        if (col == targetCol && variantPickerOpen && !col.isListVisible() && !currentTargetVariants().isEmpty()) {
            renderVariantPickerList(g, col, mouseX, mouseY);
        } else if (col.isListVisible()) {
            renderPickerList(g, col, mouseX, mouseY);
        } else {
            switch (col.selected) {
                case CreativeDnaChoice.Unset _ -> {
                    int centerX = bx + bw / 2;
                    int centerY = by + bh / 2;
                    g.centeredText(font, fitText(col.emptyLabel, bw - 8), centerX, centerY - 14, 0xFF94A3B8);
                    g.centeredText(font, "Choose an entity", centerX, centerY - 1, 0xFF64748B);
                    g.centeredText(font, "to preview", centerX, centerY + 9, 0xFF64748B);
                }
                case CreativeDnaChoice.Selected(DnaVialComponent dna) -> renderSelectedPreview(g, col, dna, mouseX, mouseY);
            }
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

        boolean hasScroll = list.size() > visibleRows;
        int listW = hasScroll ? bw - SCROLLBAR_HIT_W - 1 : bw - 2;
        int start = col.scrollOffset;
        int end = Math.min(list.size(), start + visibleRows);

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
                case AVATAR -> 0xFF67E8F9;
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
            int thumbH = Math.max(14, (trackH * visibleRows) / list.size());
            int maxScroll = Math.max(1, list.size() - visibleRows);
            int thumbY = trackTop + ((trackH - thumbH) * col.scrollOffset) / maxScroll;
            boolean barHov = col.draggingScrollbar || col.inScrollbar(mouseX, mouseY);
            int thumbColor = barHov ? 0xFFFFFFFF : col.accentColor;
            g.fill(trackX, thumbY, trackX + SCROLLBAR_DRAW_W, thumbY + thumbH, thumbColor);
        }
    }

    private boolean inDiceButton(double mx, double my) {
        return !catalog.isEmpty()
                && mx >= diceBtnX && mx <= diceBtnX + diceBtnW
                && my >= diceBtnY && my <= diceBtnY + diceBtnH;
    }

    private void selectRandomTarget() {
        if (catalog.isEmpty()) {
            return;
        }
        String currentId = targetCol.selected instanceof CreativeDnaChoice.Selected(DnaVialComponent dna)
                ? (dna.isCustomAvatar() && dna.avatarTarget().isPresent()
                        ? dna.avatarTarget().get().ref().canonicalKey()
                        : dna.mobId().toString())
                : "";
        List<CreativePodCatalog.Entry> pool = new ArrayList<>();
        for (CreativePodCatalog.Entry entry : catalog) {
            if (!entry.mobId().equals(currentId)) {
                pool.add(entry);
            }
        }
        List<CreativePodCatalog.Entry> source = pool.isEmpty() ? catalog : pool;
        int idx = java.util.concurrent.ThreadLocalRandom.current().nextInt(source.size());
        subjectNameBox.setFocused(false);
        originCol.searchBox.setFocused(false);
        originCol.listOpen = false;
        selectEntry(targetCol, source.get(idx));
    }

    private void renderTargetOptionsRail(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        g.text(font, "OPTIONS", sideRailX + 2, targetCol.colY + 2, 0xFF94A3B8);
        g.fill(sideRailX, sideRailY, sideRailX + sideRailW, sideRailY + sideRailH, 0xFF070D17);
        g.outline(sideRailX, sideRailY, sideRailW, sideRailH, 0xFF1E3A5F);
        renderTargetDiceButton(g, mouseX, mouseY);
        renderTargetFormToggle(g, mouseX, mouseY);
        renderTargetVariantSelector(g, mouseX, mouseY);
    }

    private void renderTargetDiceButton(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        boolean enabled = !catalog.isEmpty();
        boolean hov = enabled && inDiceButton(mouseX, mouseY);
        int bg = !enabled ? 0xFF0F172A : (hov ? 0xFF14532D : 0xFF0B2E22);
        int border = !enabled ? 0xFF334155 : (hov ? 0xFF86EFAC : 0xFF22C55E);
        int textColor = enabled ? (hov ? 0xFFFFFFFF : 0xFFBBF7D0) : 0xFF64748B;
        g.fill(diceBtnX, diceBtnY, diceBtnX + diceBtnW, diceBtnY + diceBtnH, bg);
        g.outline(diceBtnX, diceBtnY, diceBtnW, diceBtnH, border);
        String label = "Random";
        int dieSize = 8;
        int gap = 4;
        int totalW = dieSize + gap + font.width(label);
        int startX = diceBtnX + (diceBtnW - totalW) / 2;
        int dieY = diceBtnY + (diceBtnH - dieSize) / 2;
        int dieFill = enabled ? 0xFFE2E8F0 : 0xFF475569;
        int pipCol = 0xFF0F172A;
        g.fill(startX, dieY, startX + dieSize, dieY + dieSize, dieFill);
        g.fill(startX + 1, dieY + 1, startX + 3, dieY + 3, pipCol);
        g.fill(startX + 5, dieY + 1, startX + 7, dieY + 3, pipCol);
        g.fill(startX + 3, dieY + 3, startX + 5, dieY + 5, pipCol);
        g.fill(startX + 1, dieY + 5, startX + 3, dieY + 7, pipCol);
        g.fill(startX + 5, dieY + 5, startX + 7, dieY + 7, pipCol);
        g.text(font, label, startX + dieSize + gap, diceBtnY + 4, textColor);
    }

    private List<CreativeVariantCatalog.VariantOption> currentTargetVariants() {
        if (!(targetCol.selected instanceof CreativeDnaChoice.Selected(DnaVialComponent targetDna))
                || targetDna.isCustomAvatar()) {
            return List.of();
        }
        return CreativeVariantCatalog.variantsFor(targetDna.mobId().toString());
    }

    private void applyTargetVariant(String nextVariant) {
        if (!(targetCol.selected instanceof CreativeDnaChoice.Selected(DnaVialComponent targetDna))) {
            return;
        }
        targetCol.selected = new CreativeDnaChoice.Selected(new DnaVialComponent(
                targetDna.mobId(),
                targetDna.sampleUnits(),
                targetDna.purity(),
                nextVariant,
                targetDna.stage(),
                targetDna.extractedAtTick(),
                targetDna.ownerName(),
                new net.minecraft.nbt.CompoundTag(),
                targetDna.avatarTarget()
        ));
        sendSelectionToServer();
    }

    private boolean handleVariantRowClick(double mx, double my) {
        List<CreativeVariantCatalog.VariantOption> variants = currentTargetVariants();
        if (variants.size() < 2
                || mx < variantRowX || mx > variantRowX + variantRowW
                || my < variantRowY || my > variantRowY + variantRowH) {
            return false;
        }
        if (!(targetCol.selected instanceof CreativeDnaChoice.Selected(DnaVialComponent targetDna))) {
            return false;
        }
        int arrowW = 12;
        String mobId = targetDna.mobId().toString();
        if (mx < variantRowX + arrowW) {
            applyTargetVariant(CreativeVariantCatalog.stepVariant(mobId, targetDna.variant(), -1));
            return true;
        }
        if (mx > variantRowX + variantRowW - arrowW) {
            applyTargetVariant(CreativeVariantCatalog.stepVariant(mobId, targetDna.variant(), 1));
            return true;
        }
        this.variantPickerOpen = !this.variantPickerOpen;
        this.variantScrollOffset = 0;
        if (this.variantPickerOpen) {
            targetCol.listOpen = false;
            targetCol.searchBox.setFocused(false);
        }
        return true;
    }

    private boolean handleVariantListClick(double mx, double my) {
        List<CreativeVariantCatalog.VariantOption> variants = currentTargetVariants();
        if (variants.isEmpty()) {
            variantPickerOpen = false;
            return false;
        }
        int relY = (int) (my - (targetCol.bodyY + 2));
        int rowIdx = relY / ROW_H;
        int itemIdx = variantScrollOffset + rowIdx;
        if (relY >= 0 && rowIdx >= 0 && rowIdx < visibleRows && itemIdx >= 0 && itemIdx < variants.size()) {
            applyTargetVariant(variants.get(itemIdx).id());
            variantPickerOpen = false;
            return true;
        }
        return true;
    }

    private void renderTargetVariantSelector(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        List<CreativeVariantCatalog.VariantOption> variants = currentTargetVariants();
        if (variants.size() < 2
                || !(targetCol.selected instanceof CreativeDnaChoice.Selected(DnaVialComponent targetDna))) {
            return;
        }
        g.text(font, "VARIANT", variantRowX, variantRowY - 9, 0xFF64748B);
        int arrowW = 12;
        boolean inRow = mouseX >= variantRowX && mouseX <= variantRowX + variantRowW
                && mouseY >= variantRowY && mouseY <= variantRowY + variantRowH;
        boolean leftHov = inRow && mouseX < variantRowX + arrowW;
        boolean rightHov = inRow && mouseX > variantRowX + variantRowW - arrowW;
        boolean midHov = inRow && !leftHov && !rightHov;

        int bg = variantPickerOpen ? 0xFF164E63 : (midHov ? 0xFF1E3A5F : 0xFF0F172A);
        int border = variantPickerOpen ? 0xFF67E8F9 : (inRow ? 0xFF38BDF8 : 0xFF334155);
        g.fill(variantRowX, variantRowY, variantRowX + variantRowW, variantRowY + variantRowH, bg);
        g.fill(variantRowX, variantRowY, variantRowX + arrowW, variantRowY + variantRowH, leftHov ? 0xFF0E7490 : 0xFF13263E);
        g.fill(variantRowX + variantRowW - arrowW, variantRowY, variantRowX + variantRowW, variantRowY + variantRowH, rightHov ? 0xFF0E7490 : 0xFF13263E);
        g.outline(variantRowX, variantRowY, variantRowW, variantRowH, border);
        g.centeredText(font, "<", variantRowX + arrowW / 2, variantRowY + 4, leftHov ? 0xFFFFFFFF : 0xFF67E8F9);
        g.centeredText(font, ">", variantRowX + variantRowW - arrowW / 2, variantRowY + 4, rightHov ? 0xFFFFFFFF : 0xFF67E8F9);
        String label = CreativeVariantCatalog.displayLabelFor(targetDna.mobId().toString(), targetDna.variant());
        g.centeredText(font, fitText(label, variantRowW - arrowW * 2 - 4), variantRowX + variantRowW / 2, variantRowY + 4, 0xFFE0F2FE);
    }

    private void renderVariantPickerList(GuiGraphicsExtractor g, PickerColumn col, int mouseX, int mouseY) {
        List<CreativeVariantCatalog.VariantOption> variants = currentTargetVariants();
        int maxScroll = Math.max(0, variants.size() - visibleRows);
        variantScrollOffset = Math.max(0, Math.min(variantScrollOffset, maxScroll));
        int bx = col.innerX;
        int by = col.bodyY;
        int bw = col.innerW;
        int bh = col.bodyH;
        String activeId = targetCol.selected instanceof CreativeDnaChoice.Selected(DnaVialComponent dna)
                ? dna.variant().trim().toLowerCase(java.util.Locale.ROOT)
                : "";
        boolean hasScroll = variants.size() > visibleRows;
        int rowW = hasScroll ? bw - SCROLLBAR_HIT_W - 2 : bw - 4;
        for (int i = 0; i < visibleRows; i++) {
            int idx = variantScrollOffset + i;
            if (idx >= variants.size()) {
                break;
            }
            CreativeVariantCatalog.VariantOption opt = variants.get(idx);
            int ry = by + 2 + i * ROW_H;
            boolean hov = mouseX >= bx + 2 && mouseX <= bx + 2 + rowW && mouseY >= ry && mouseY < ry + ROW_H;
            boolean selected = opt.id().equals(activeId) || (activeId.isEmpty() && idx == 0);
            int rowBg = selected ? 0xFF164E63 : (hov ? 0xFF1E293B : 0xFF0A1424);
            g.fill(bx + 2, ry, bx + 2 + rowW, ry + ROW_H - 1, rowBg);
            if (selected) {
                g.outline(bx + 2, ry, rowW, ROW_H - 1, 0xFF67E8F9);
            }
            g.text(font, fitText(opt.displayLabel(), rowW - 10), bx + 7, ry + 6, selected ? 0xFFFFFFFF : 0xFFCBD5E1);
        }
        if (hasScroll) {
            int trackX = bx + bw - SCROLLBAR_DRAW_W - 2;
            int trackTop = by + 2;
            int trackH = bh - 4;
            g.fill(trackX, trackTop, trackX + SCROLLBAR_DRAW_W, trackTop + trackH, 0xFF1E293B);
            int thumbH = Math.max(14, (trackH * visibleRows) / variants.size());
            int thumbY = trackTop + ((trackH - thumbH) * variantScrollOffset) / Math.max(1, maxScroll);
            g.fill(trackX, thumbY, trackX + SCROLLBAR_DRAW_W, thumbY + thumbH, 0xFF67E8F9);
        }
    }

    private void renderTargetFormToggle(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (!(targetCol.selected instanceof CreativeDnaChoice.Selected(DnaVialComponent targetDna))
                || !supportsBabyToggle(targetDna)) {
            return;
        }
        g.text(font, "FORM", formToggleX, formToggleY - 9, 0xFF64748B);
        DnaLifeStage stage = targetDna.stage();
        boolean hov = inFormToggle(mouseX, mouseY);
        int bg = switch (stage) {
            case BABY -> hov ? 0xFF0E7490 : 0xFF13364D;
            case BABY_LOCKED -> hov ? 0xFF6B21A8 : 0xFF3B1D5E;
            case ADULT, HUMAN -> hov ? 0xFF1E293B : 0xFF0F172A;
        };
        int border = switch (stage) {
            case BABY -> 0xFF38BDF8;
            case BABY_LOCKED -> 0xFFC084FC;
            case ADULT, HUMAN -> hov ? 0xFF64748B : 0xFF334155;
        };
        int textColor = switch (stage) {
            case BABY -> 0xFFE0F2FE;
            case BABY_LOCKED -> 0xFFF3E8FF;
            case ADULT, HUMAN -> 0xFFCBD5E1;
        };
        g.fill(formToggleX, formToggleY, formToggleX + formToggleW, formToggleY + formToggleH, bg);
        g.outline(formToggleX, formToggleY, formToggleW, formToggleH, border);
        g.centeredText(font, fitText(lifeStageToggleLabel(stage), formToggleW - 6), formToggleX + formToggleW / 2, formToggleY + 4, textColor);
    }

    private AvatarPreviewSlot ensureAvatarPreviewPlayer(PickerColumn col) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.level instanceof ClientLevel level)) {
            return AvatarPreviewSlot.Unloaded.INSTANCE;
        }
        if (col.avatarPreview instanceof AvatarPreviewSlot.Ready(RemotePlayer existing)
                && existing.level() == level) {
            ClientPreviewEntityRegistry.register(existing);
            return col.avatarPreview;
        }
        RemotePlayer player = new RemotePlayer(level, new GameProfile(col.previewUuid, "AvatarPreview"));
        player.setId(col.previewEntityId);
        ClientPreviewEntityRegistry.register(player);
        FiguraCompatBootstrap.livePort().ifPresent(port -> port.bindPreviewEntity(player));
        col.avatarPreview = new AvatarPreviewSlot.Ready(player);
        return col.avatarPreview;
    }

    private void renderSelectedPreview(GuiGraphicsExtractor g, PickerColumn col, DnaVialComponent dna, int mouseX, int mouseY) {
        int bx = col.innerX;
        int by = col.bodyY;
        int bw = col.innerW;
        int bh = col.bodyH;
        if (dna.isCustomAvatar() && dna.avatarTarget().isPresent()) {
            renderAvatarSelectedPreview(g, col, dna, bx, by, bw, bh, mouseX, mouseY);
            return;
        }
        if (ClientMobTextureCache.getPreviewEntity(dna) instanceof ClientMobTextureCache.PreviewEntityResult.Ready(LivingEntity preview)) {
            float maxDim = Math.max(0.6f, Math.max(preview.getBbHeight(), preview.getBbWidth() * 1.15f));
            float fitBase = Math.max(52.0f, (bh - 26) * 0.68f);
            int scale = Math.clamp(Math.round(fitBase / maxDim), 12, 56);
            InventoryScreen.extractEntityInInventoryFollowsMouse(
                    g,
                    bx + 4,
                    by + 4,
                    bx + bw - 4,
                    by + bh - 22,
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

    private void renderAvatarSelectedPreview(
            GuiGraphicsExtractor g,
            PickerColumn col,
            DnaVialComponent dna,
            int bx,
            int by,
            int bw,
            int bh,
            int mouseX,
            int mouseY
    ) {
        int cx = bx + bw / 2;
        int cy = by + (bh - 22) / 2;
        String canonicalKey = dna.avatarTarget().map(t -> t.ref().canonicalKey()).orElse("");
        Optional<FiguraAvatarRuntimePort> portOpt = FiguraCompatBootstrap.livePort();
        if (portOpt.isPresent() && !canonicalKey.isBlank()) {
            FiguraAvatarRuntimePort port = portOpt.get();
            AvatarPreviewSlot slot = ensureAvatarPreviewPlayer(col);
            if (!canonicalKey.equals(col.loadedAvatarKey)) {
                Optional<LocalAvatarDiscovery.DiscoveredAvatar> found = discoveredAvatars.stream()
                        .filter(a -> a.ref().canonicalKey().equals(canonicalKey))
                        .findFirst()
                        .or(() -> LocalAvatarDiscovery.findByKey(canonicalKey, port.localAvatarDirectory()));
                if (found.isPresent() && port.loadPreviewAvatar(col.previewUuid, found.get().sourcePath())) {
                    col.loadedAvatarKey = canonicalKey;
                }
            }
            switch (port.previewAvatarStatus(col.previewUuid)) {
                case FiguraAvatarRuntimePort.PreviewStatus.Ready _ -> {
                    if (slot instanceof AvatarPreviewSlot.Ready(RemotePlayer previewEntity)) {
                        int x0 = bx + 2;
                        int y0 = by + 2;
                        int x1 = bx + bw - 2;
                        int y1 = by + bh - 22;
                        float previewScale = Math.clamp((bh - 24) * 0.42f, 22.0f, 48.0f);
                        float yaw = Math.max(-45.0f, Math.min(45.0f, (cx - mouseX) * 0.45f));
                        float pitch = Math.max(-25.0f, Math.min(25.0f, (cy - mouseY) * 0.25f));
                        g.enableScissor(x0, y0, x1, y1);
                        boolean drawn = port.drawPreviewEntity(
                                g,
                                previewEntity,
                                cx,
                                y1 - 6.0f,
                                previewScale,
                                pitch,
                                yaw,
                                x0,
                                y0,
                                x1,
                                y1
                        );
                        g.disableScissor();
                        if (!drawn) {
                            g.centeredText(font, "Figura Avatar", cx, cy - 4, 0xFF67E8F9);
                        }
                    }
                }
                case FiguraAvatarRuntimePort.PreviewStatus.Loading _ -> {
                    g.centeredText(font, "Loading 3D...", cx, by + bh / 2 - 10, 0xFF38BDF8);
                }
                case FiguraAvatarRuntimePort.PreviewStatus.Failed(String reason) -> {
                    g.centeredText(font, fitText(reason, bw - 8), cx, by + bh / 2 - 10, 0xFFF87171);
                }
                case FiguraAvatarRuntimePort.PreviewStatus.Unavailable _ -> {
                    g.centeredText(font, "Figura Avatar", cx, by + bh / 2 - 10, 0xFF67E8F9);
                }
            }
        } else {
            g.centeredText(font, "Figura Avatar", cx, by + bh / 2 - 10, 0xFF67E8F9);
        }
        String label = fitText(dna.displayLabel(), bw - 8);
        g.centeredText(font, label, cx, by + bh - 18, 0xFF67E8F9);
        boolean hov = col.inBody(mouseX, mouseY);
        String sub = hov ? "Click to change" : "Figura Avatar";
        g.centeredText(font, sub, cx, by + bh - 9, hov ? 0xFF94A3B8 : 0xFF475569);
    }

    private String fitText(String text, int maxW) {
        if (text.isEmpty()) {
            return "";
        }
        if (font.width(text) <= maxW) {
            return text;
        }
        return font.plainSubstrByWidth(text, Math.max(12, maxW - 4));
    }
}

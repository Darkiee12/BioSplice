package dev.biosplice.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.authlib.GameProfile;
import dev.biosplice.client.compat.figura.ClientPreviewEntityRegistry;
import dev.biosplice.client.compat.figura.FiguraAvatarRuntimePort;
import dev.biosplice.client.compat.figura.FiguraCompatBootstrap;
import dev.biosplice.client.compat.figura.LocalAvatarDiscovery;
import dev.biosplice.client.identity.ClientDisguiseCache;
import dev.biosplice.dna.AvatarTarget;
import dev.biosplice.identity.MojangProfileResolver;
import dev.biosplice.identity.SkinPngSanitizer;
import dev.biosplice.menu.CloneVatMenu;
import dev.biosplice.network.CloneVatActionPayload;
import dev.biosplice.network.CloneVatSynthesizePayload;
import dev.biosplice.network.GlobalBioLinkStatusPayload;
import dev.biosplice.network.SynthesizeMode;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.type.SubjectName;
import dev.biosplice.vat.CloneVatResources;
import dev.biosplice.vat.CloneVatStage;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.CompletableFuture;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.stream.Stream;

@SuppressWarnings("NullAway.Init")
public class CloneVatScreen extends AbstractContainerScreen<CloneVatMenu> {
    private enum VatSourceTab {
        MOJANG(SynthesizeMode.MOJANG, true, true, false, "Player name"),
        URL(SynthesizeMode.URL, true, true, false, "Skin link (https://...)"),
        LOCAL(SynthesizeMode.LOCAL, false, true, true, "Saved skin file"),
        AVATAR(SynthesizeMode.AVATAR, false, false, true, "Local avatar");

        private final SynthesizeMode synthesizeMode;
        private final boolean requiresUplink;
        private final boolean supportsSlimToggle;
        private final boolean supportsCycling;
        private final String inputHint;

        VatSourceTab(
                SynthesizeMode synthesizeMode,
                boolean requiresUplink,
                boolean supportsSlimToggle,
                boolean supportsCycling,
                String inputHint
        ) {
            this.synthesizeMode = synthesizeMode;
            this.requiresUplink = requiresUplink;
            this.supportsSlimToggle = supportsSlimToggle;
            this.supportsCycling = supportsCycling;
            this.inputHint = inputHint;
        }

        SynthesizeMode synthesizeMode() {
            return synthesizeMode;
        }

        boolean requiresUplink() {
            return requiresUplink;
        }

        boolean supportsSlimToggle() {
            return supportsSlimToggle;
        }

        boolean supportsCycling() {
            return supportsCycling;
        }

        String inputHint() {
            return inputHint;
        }
    }

    private sealed interface VatPreviewState permits
            VatPreviewState.Empty,
            VatPreviewState.Loading,
            VatPreviewState.SkinReady,
            VatPreviewState.AvatarReady {
        record Empty() implements VatPreviewState {
            static final Empty INSTANCE = new Empty();
        }

        record Loading() implements VatPreviewState {
            static final Loading INSTANCE = new Loading();
        }

        record SkinReady(String skinKey, boolean slim, byte[] localPng) implements VatPreviewState {
            public SkinReady {
                
                
            }
        }

        record AvatarReady(LocalAvatarDiscovery.DiscoveredAvatar avatar) implements VatPreviewState {}

        default boolean isReadyFor(VatSourceTab tab) {
            return switch (tab) {
                case AVATAR -> this instanceof AvatarReady;
                case MOJANG, URL, LOCAL -> this instanceof SkinReady;
            };
        }
    }

    private sealed interface VatStatus permits VatStatus.None, VatStatus.Info, VatStatus.Error {
        record None() implements VatStatus {
            static final None INSTANCE = new None();
        }

        record Info(String message) implements VatStatus {}

        record Error(String message) implements VatStatus {}
    }

    private static final float SKIN_PIVOT_Y_OFFSET = -1.0625f;
    private static final Identifier DEFAULT_WIDE_SKIN = Identifier.withDefaultNamespace("textures/entity/player/wide/steve.png");
    private static final Identifier DEFAULT_SLIM_SKIN = Identifier.withDefaultNamespace("textures/entity/player/slim/alex.png");
    private static final ItemStack ICON_BONE = new ItemStack(Items.BONE);
    private static final ItemStack ICON_TISSUE = new ItemStack(Items.BEEF);
    private static final ItemStack ICON_BLOOD = new ItemStack(BioSpliceRegistries.BLOOD_SAMPLE);
    private static final ItemStack ICON_SALINE = new ItemStack(Items.WATER_BUCKET);

    private record VatDraftKey(ResourceKey<Level> dimension, BlockPos pos) {}

    private record DraftState(
            VatSourceTab activeTab,
            String inputValue,
            String subjectValue,
            boolean slimModel,
            VatPreviewState previewState
    ) {}

    private static final int MAX_SAVED_DRAFTS = 16;
    private static final Map<VatDraftKey, DraftState> SAVED_DRAFTS = Collections.synchronizedMap(
            new LinkedHashMap<>(MAX_SAVED_DRAFTS, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<VatDraftKey, DraftState> eldest) {
                    return size() > MAX_SAVED_DRAFTS;
                }
            }
    );

    public static void clearDrafts() {
        SAVED_DRAFTS.clear();
    }

    private VatSourceTab activeTab = VatSourceTab.MOJANG;
    private boolean slimModel;
    private MountedEditBox inputBox = MountedEditBox.Unmounted.INSTANCE;
    private MountedEditBox subjectBox = MountedEditBox.Unmounted.INSTANCE;

    private static final UUID AVATAR_PREVIEW_UUID = UUID.fromString("b10591ce-0000-4000-8000-00000000a7a7");

    private sealed interface AvatarPreviewSlot permits AvatarPreviewSlot.Empty, AvatarPreviewSlot.Ready {
        enum Empty implements AvatarPreviewSlot { INSTANCE }
        record Ready(RemotePlayer player) implements AvatarPreviewSlot {}
    }

    private sealed interface PickedPath permits PickedPath.None, PickedPath.Selected {
        enum None implements PickedPath { INSTANCE }
        record Selected(Path path) implements PickedPath {}
    }

    private VatPreviewState previewState = VatPreviewState.Empty.INSTANCE;
    private String loadedPreviewAvatarKey = "";
    private final AtomicBoolean filePickerOpen = new AtomicBoolean(false);
    private AvatarPreviewSlot avatarPreviewPlayer = AvatarPreviewSlot.Empty.INSTANCE;
    private VatStatus status = VatStatus.None.INSTANCE;

    private float skinRotX = -5.0f;
    private float skinRotY = 30.0f;
    private boolean draggingSkin;
    private double lastDragMouseX;
    private double lastDragMouseY;

    private SkinModelPair skinModels = SkinModelPair.Unloaded.INSTANCE;

    private final List<Path> discoveredLocalSkins = new ArrayList<>();
    private final List<LocalAvatarDiscovery.DiscoveredAvatar> discoveredAvatars = new ArrayList<>();
    private int localFileIndex;
    private int avatarIndex;
    private int browserScroll;
    private boolean draftRestored;
    private boolean userEditedInput;
    private boolean suppressingDraftSave;

    private int panelX;
    private int panelY;
    private int panelW = 348;
    private int panelH = 242;
    private int leftColX;
    private int leftColW;
    private int rightX;
    private int rightW;
    private int previewH;
    private int invGridX;
    private int invGridY;
    private int browserX;
    private int browserY;
    private int browserW;
    private int browserH;

    public CloneVatScreen(CloneVatMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 348, 242);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    private void computeLayout() {
        this.panelW = Math.max(348, this.width - 24);
        this.panelH = Math.max(242, this.height - 24);
        this.panelX = (this.width - this.panelW) / 2;
        this.panelY = (this.height - this.panelH) / 2;
        this.leftColX = panelX + 10;
        this.leftColW = Math.min(180, Math.max(96, panelW / 4));
        this.rightX = leftColX + leftColW + 10;
        this.rightW = panelX + panelW - 10 - rightX;
        this.previewH = Math.max(130, panelH - 110);
        this.invGridY = panelY + panelH - 84;
        int stackedListTop = panelY + 158;
        int stackedListH = invGridY - 6 - stackedListTop;
        if (stackedListH >= 44) {
            this.invGridX = rightX + Math.max(0, (rightW - 162) / 2);
            this.browserX = rightX;
            this.browserY = stackedListTop;
            this.browserW = rightW;
            this.browserH = stackedListH;
        } else if (rightW >= 248) {
            this.invGridX = rightX + rightW - 162;
            this.browserX = rightX;
            this.browserY = invGridY;
            this.browserW = invGridX - rightX - 6;
            this.browserH = 76;
        } else {
            this.invGridX = rightX + Math.max(0, (rightW - 162) / 2);
            this.browserX = rightX;
            this.browserY = stackedListTop;
            this.browserW = rightW;
            this.browserH = Math.max(0, stackedListH);
        }
        this.leftPos = invGridX - 93;
        this.topPos = invGridY - 157;
    }

    @Override
    protected void init() {
        super.init();
        computeLayout();
        ClientDisguiseCache.clearBioLinkStatus();
        scanLocalSkinsFolder();
        scanLocalAvatars();
        ensureSkinModels();

        String prevInput = inputBox.valueOrEmpty();
        String prevSubject = subjectBox.valueOrEmpty();
        boolean hadBoxes = inputBox.isMounted();

        int inputW = activeTab.supportsCycling() ? Math.max(80, rightW - 148) : Math.max(80, rightW - 84);
        EditBox inputWidget = new EditBox(this.font, rightX, panelY + 46, inputW, 15, Component.literal("Skin"));
        inputWidget.setMaxLength(1024);
        inputWidget.setValue(prevInput);
        inputWidget.setResponder(v -> {
            if (suppressingDraftSave) {
                return;
            }
            userEditedInput = true;
            previewState = VatPreviewState.Empty.INSTANCE;
            saveDraft();
        });
        addRenderableWidget(inputWidget);
        inputBox = new MountedEditBox.Mounted(inputWidget);

        EditBox subjectWidget = new EditBox(this.font, rightX, panelY + 66, Math.max(80, rightW - 126), 15, Component.literal("Clone Name"));
        subjectWidget.setMaxLength(SubjectName.MAX_LENGTH);
        subjectWidget.setValue(SubjectName.sanitize(prevSubject).wireValue());
        subjectWidget.setHint(Component.literal("Clone name (optional)"));
        subjectWidget.setResponder(v -> {
            if (suppressingDraftSave) {
                return;
            }
            userEditedInput = true;
            if (!SubjectName.isAllowedInput(v)) {
                int cursor = Math.max(0, Math.min(subjectWidget.getCursorPosition(), v.length()));
                String clean = SubjectName.filterPreservingSpaces(v);
                int nextCursor = Math.min(SubjectName.filterPreservingSpaces(v.substring(0, cursor)).length(), clean.length());
                subjectWidget.setValue(clean);
                subjectWidget.setCursorPosition(nextCursor);
            }
            saveDraft();
        });
        addRenderableWidget(subjectWidget);
        subjectBox = new MountedEditBox.Mounted(subjectWidget);

        if (!hadBoxes) {
            draftRestored = false;
            userEditedInput = false;
            tryRestoreDraft();
        }
        updateInputHint();
    }

    @Override
    public void removed() {
        clearAvatarPreview();
        saveDraft();
        super.removed();
    }

    private void clearAvatarPreview() {
        if (!loadedPreviewAvatarKey.isEmpty()) {
            FiguraCompatBootstrap.livePort().ifPresent(port -> port.clearPreviewAvatar(AVATAR_PREVIEW_UUID));
            loadedPreviewAvatarKey = "";
        }
        if (avatarPreviewPlayer instanceof AvatarPreviewSlot.Ready(RemotePlayer existing)) {
            ClientPreviewEntityRegistry.unregister(existing.getId());
            avatarPreviewPlayer = AvatarPreviewSlot.Empty.INSTANCE;
        }
    }

    private AvatarPreviewSlot ensureAvatarPreviewPlayer() {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.level instanceof net.minecraft.client.multiplayer.ClientLevel clientLevel)) {
            return AvatarPreviewSlot.Empty.INSTANCE;
        }
        RemotePlayer player;
        if (avatarPreviewPlayer instanceof AvatarPreviewSlot.Ready(RemotePlayer existing) && existing.level() == clientLevel) {
            player = existing;
        } else {
            RemotePlayer dummy = new RemotePlayer(clientLevel, new GameProfile(AVATAR_PREVIEW_UUID, "Preview"));
            dummy.setId(-25000);
            avatarPreviewPlayer = new AvatarPreviewSlot.Ready(dummy);
            player = dummy;
        }
        ClientPreviewEntityRegistry.register(player);
        return avatarPreviewPlayer;
    }

    private void tryRestoreDraft() {
        if (draftRestored || userEditedInput || !inputBox.isMounted() || !subjectBox.isMounted()) {
            return;
        }
        VatDraftKey key = currentDraftKey();
        DraftState draft = SAVED_DRAFTS.get(key);
        if (!(draft instanceof Object) && key.pos().equals(BlockPos.ZERO)) {
            return;
        }
        if (draft instanceof Object) {
            suppressingDraftSave = true;
            try {
                this.activeTab = (draft.activeTab() == VatSourceTab.AVATAR && !FiguraCompatBootstrap.isAvatarRuntimeModLoaded()) ? VatSourceTab.MOJANG : draft.activeTab();
                this.slimModel = draft.slimModel();
                this.previewState = draft.previewState();
                inputBox.setValue(draft.inputValue());
                subjectBox.setValue(SubjectName.sanitize(draft.subjectValue()).wireValue());
                updateInputHint();
            } finally {
                suppressingDraftSave = false;
            }
        }
        draftRestored = true;
    }

    private VatDraftKey currentDraftKey() {
        BlockPos pos = menu.vatPos();
        Minecraft mc = Minecraft.getInstance();
        ResourceKey<Level> dim = mc.level instanceof net.minecraft.client.multiplayer.ClientLevel lvl ? lvl.dimension() : Level.OVERWORLD;
        return new VatDraftKey(dim, pos.immutable());
    }

    private void saveDraft() {
        if (suppressingDraftSave) {
            return;
        }
        VatDraftKey key = currentDraftKey();
        if (!draftRestored && !userEditedInput && key.pos().equals(BlockPos.ZERO)) {
            return;
        }
        String inVal = inputBox.valueOrEmpty();
        String subVal = subjectBox.valueOrEmpty();
        if (!draftRestored && !userEditedInput && inVal.isBlank() && subVal.isBlank() && SAVED_DRAFTS.containsKey(key)) {
            return;
        }
        VatPreviewState persistedPreview = previewState instanceof VatPreviewState.Loading
                ? VatPreviewState.Empty.INSTANCE
                : previewState;
        SAVED_DRAFTS.put(key, new DraftState(
                activeTab, inVal, subVal, slimModel, persistedPreview
        ));
    }

    private void ensureSkinModels() {
        skinModels = skinModels.ensureLoaded();
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top) {
        return mouseX < panelX || mouseY < panelY || mouseX >= panelX + panelW || mouseY >= panelY + panelH;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        tryRestoreDraft();
        syncServerStatus();
        int px = panelX;
        int py = panelY;

        g.fill(px, py, px + panelW, py + panelH, 0xFF0A111D);
        g.outline(px, py, panelW, panelH, 0xFF22D3EE);
        g.fill(px + 2, py + 2, px + panelW - 2, py + 20, 0xFF0F1D32);
        g.fill(px + 2, py + 20, px + panelW - 2, py + 21, 0xFF164E63);
        g.text(this.font, "Bio-Replicator", px + 10, py + 7, 0xFF67E8F9);

        int statusMaxW = Math.max(120, panelW - 130);
        switch (status) {
            case VatStatus.None ignored -> {}
            case VatStatus.Info info -> g.text(this.font, fit(info.message(), statusMaxW), px + 114, py + 7, 0xFF7DD3FC);
            case VatStatus.Error error -> g.text(this.font, fit(error.message(), statusMaxW), px + 114, py + 7, 0xFFFCA5A5);
        }

        boolean uplinkOk = menu.isUplinkOnline();

        drawPreviewPanel(g, leftColX, py + 26, leftColW, previewH);

        int rotY = py + 26 + previewH + 4;
        int rotBtnW = (leftColW - 4) / 3;
        drawButton(g, leftColX, rotY, rotBtnW, 15, "<", 0xFF1E293B, 0xFF334155, 0xFF38BDF8, mouseX, mouseY);
        drawButton(g, leftColX + rotBtnW + 2, rotY, rotBtnW, 15, ">", 0xFF1E293B, 0xFF334155, 0xFF38BDF8, mouseX, mouseY);
        drawToggle(g, leftColX + (rotBtnW + 2) * 2, rotY, leftColW - (rotBtnW + 2) * 2, 15, "Spin", menu.isAutoSpin(), mouseX, mouseY);
        drawAngleIndicator(g, leftColX + leftColW / 2, rotY + 19, menu.targetYawDegrees());

        int sysY = py + panelH - 48;
        g.fill(leftColX, sysY, leftColX + leftColW, sysY + 40, 0xFF060B14);
        g.outline(leftColX, sysY, leftColW, 40, 0xFF1E293B);
        g.text(this.font, "System", leftColX + 6, sysY + 4, 0xFF67E8F9);
        g.text(this.font, uplinkOk ? "Link: Online" : "Link: Offline", leftColX + 6, sysY + 16, uplinkOk ? 0xFF38BDF8 : 0xFFFBBF24);
        String sysLine = !menu.isFormed() ? "Unlocked" : fit(menu.stage().displayText(), leftColW - 12);
        g.text(this.font, sysLine, leftColX + 6, sysY + 27, !menu.isFormed() ? 0xFFF87171 : 0xFF94A3B8);

        int tabGap = 3;
        int tabW = (rightW - tabGap * 3) / 4;
        int tabY = py + 26;
        drawTab(g, rightX, tabY, tabW, 16, "Player", activeTab == VatSourceTab.MOJANG, mouseX, mouseY);
        drawTab(g, rightX + (tabW + tabGap), tabY, tabW, 16, "Link", activeTab == VatSourceTab.URL, mouseX, mouseY);
        drawTab(g, rightX + (tabW + tabGap) * 2, tabY, tabW, 16, "File", activeTab == VatSourceTab.LOCAL, mouseX, mouseY);
        int avTabX = rightX + (tabW + tabGap) * 3;
        int avTabW = rightW - (tabW + tabGap) * 3;
        boolean figuraLoaded = FiguraCompatBootstrap.isAvatarRuntimeModLoaded();
        if (figuraLoaded) {
            drawTab(g, avTabX, tabY, avTabW, 16, "Avatar", activeTab == VatSourceTab.AVATAR, mouseX, mouseY);
        } else {
            g.fill(avTabX, tabY, avTabX + avTabW, tabY + 16, 0xFF0A0F18);
            g.outline(avTabX, tabY, avTabW, 16, 0xFF1E293B);
            g.centeredText(this.font, "Avatar", avTabX + avTabW / 2, tabY + 4, 0xFF475569);
            if (inRect(mouseX, mouseY, avTabX, tabY, avTabW, 16)) {
                g.setComponentTooltipForNextFrame(this.font, List.of(Component.literal("Requires Figura or NoFigura mod")), mouseX, mouseY);
            }
        }

        int inputRowY = py + 46;
        if (activeTab.supportsCycling()) {
            int btnBaseX = rightX + rightW - 144;
            drawButton(g, btnBaseX, inputRowY, 16, 15, "<", 0xFF1E293B, 0xFF334155, 0xFF38BDF8, mouseX, mouseY);
            drawButton(g, btnBaseX + 18, inputRowY, 16, 15, ">", 0xFF1E293B, 0xFF334155, 0xFF38BDF8, mouseX, mouseY);
            drawButton(g, btnBaseX + 36, inputRowY, 40, 15, "Load", 0xFF0E7490, 0xFF0891B2, 0xFF67E8F9, mouseX, mouseY);
            drawButton(g, btnBaseX + 78, inputRowY, 66, 15, "Choose File", 0xFF1E3A5F, 0xFF1D4ED8, 0xFF38BDF8, mouseX, mouseY);
        } else {
            drawButton(g, rightX + rightW - 80, inputRowY, 80, 15, "Preview", 0xFF0E7490, 0xFF0891B2, 0xFF67E8F9, mouseX, mouseY);
        }

        int optRowY = py + 66;
        if (activeTab.supportsSlimToggle()) {
            drawToggle(g, rightX + rightW - 122, optRowY, 59, 15, slimModel ? "Slim Arms" : "Classic", slimModel, mouseX, mouseY);
        }
        drawToggle(g, rightX + rightW - 60, optRowY, 60, 15, menu.isBabyMode() ? "[x] Baby" : "[ ] Baby", menu.isBabyMode(), mouseX, mouseY);

        drawResourceBars(g, rightX, py + 86, rightW, mouseX, mouseY);

        int actY = py + 126;
        g.fill(rightX, actY, rightX + rightW, actY + 28, 0xFF060B14);
        g.outline(rightX, actY, rightW, 28, 0xFF1E293B);

        CloneVatStage stage = menu.stage();
        if (stage.isBusy()) {
            drawProgressBar(g, rightX + 6, actY + 5, rightW - 12, 18, menu.progressPercent(), stage.displayText());
        } else {
            int repW = Math.max(100, (rightW - 18) * 3 / 5);
            int lyseX = rightX + 6 + repW + 6;
            int lyseW = rightX + rightW - 6 - lyseX;
            boolean sourceReady = previewState.isReadyFor(activeTab);
            boolean canReplicate = stage == CloneVatStage.IDLE
                    && sourceReady
                    && menu.isFormed()
                    && menu.hasAllResources()
                    && (!activeTab.requiresUplink() || uplinkOk);
            int repBg = canReplicate ? 0xFF065F46 : 0xFF1E293B;
            int repHov = canReplicate ? 0xFF047857 : 0xFF1E293B;
            int repBorder = canReplicate ? 0xFF34D399 : 0xFF334155;
            drawButton(g, rightX + 6, actY + 5, repW, 18, "Replicate", repBg, repHov, repBorder, mouseX, mouseY);
            if (!canReplicate && inRect(mouseX, mouseY, rightX + 6, actY + 5, repW, 18)) {
                String missingSourceTip = activeTab == VatSourceTab.AVATAR
                        ? (FiguraCompatBootstrap.isAvatarRuntimeModLoaded() ? "Select a local avatar first" : "Figura not installed")
                        : "Click Preview to fetch a valid skin first";
                String tip = stage == CloneVatStage.COMPLETE
                        ? "Lyse the suspended clone first"
                        : (!sourceReady ? missingSourceTip
                        : (!menu.isFormed() ? "Assemble the Bio-Replicator with an Assembly Hammer"
                        : (!menu.hasAllResources() ? "Add Bones, Tissue, Blood, and Saline"
                        : "Connect a Bio-Link Router and sky-lit Uplink Dish")));
                g.setComponentTooltipForNextFrame(this.font, List.of(Component.literal(tip)), mouseX, mouseY);
            }

            boolean canLyse = stage == CloneVatStage.COMPLETE && menu.isFormed();
            int lyseBg = canLyse ? 0xFF0E7490 : 0xFF1E293B;
            int lyseHov = canLyse ? 0xFF0891B2 : 0xFF1E293B;
            int lyseBorder = canLyse ? 0xFF22D3EE : 0xFF334155;
            drawButton(g, lyseX, actY + 5, lyseW, 18, "Lyse", lyseBg, lyseHov, lyseBorder, mouseX, mouseY);
            if (inRect(mouseX, mouseY, lyseX, actY + 5, lyseW, 18)) {
                String tip = canLyse
                        ? "Dissolve the suspended clone via cyan Lysis Ring"
                        : "Available when a clone is suspended in the chamber";
                g.setComponentTooltipForNextFrame(this.font, List.of(Component.literal(tip)), mouseX, mouseY);
            }
        }

        if (activeTab.supportsCycling() && browserH >= 28) {
            drawSourceBrowser(g, browserX, browserY, browserW, browserH, mouseX, mouseY);
        }

        drawPlayerInventoryGrid(g, invGridX, invGridY);
    }

    private void drawAngleIndicator(GuiGraphicsExtractor g, int cx, int y, int degrees) {
        String degText = degrees + "\u00B0";
        int textW = this.font.width(degText);
        int iconW = 9;
        int totalW = iconW + 3 + textW;
        int sx = cx - totalW / 2;
        g.fill(sx + 2, y + 1, sx + 7, y + 2, 0xFF38BDF8);
        g.fill(sx + 1, y + 2, sx + 2, y + 6, 0xFF38BDF8);
        g.fill(sx + 7, y + 2, sx + 8, y + 5, 0xFF38BDF8);
        g.fill(sx + 2, y + 6, sx + 6, y + 7, 0xFF38BDF8);
        g.fill(sx + 6, y + 4, sx + 9, y + 5, 0xFF67E8F9);
        g.fill(sx + 7, y + 5, sx + 8, y + 6, 0xFF67E8F9);
        g.text(this.font, degText, sx + iconW + 3, y, 0xFF94A3B8);
    }

    private void drawPreviewPanel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xFF060B14);
        g.outline(x, y, w, h, 0xFF1E3A5F);
        int cx = x + w / 2;
        if (activeTab == VatSourceTab.AVATAR) {
            drawAvatarPreview(g, x, y, w, cx);
        } else {
            String skinKey = previewState instanceof VatPreviewState.SkinReady ready ? ready.skinKey() : "";
            boolean useSlim = previewState instanceof VatPreviewState.SkinReady ready ? ready.slim() : slimModel;
            Identifier fallbackSkin = slimModel ? DEFAULT_SLIM_SKIN : DEFAULT_WIDE_SKIN;
            Identifier skinTex = !skinKey.isEmpty()
                    && ClientDisguiseCache.getOrDownloadSkinTexture(skinKey) instanceof ClientDisguiseCache.SkinTextureResult.Ready(Identifier readyTex)
                    ? readyTex
                    : fallbackSkin;
            ensureSkinModels();
            if (skinModels instanceof SkinModelPair.Loaded loaded) {
                Model.Simple model = loaded.pick(useSlim);
                float scale = (menu.isBabyMode() ? 0.68f : 0.94f) * 84.0f / 2.125f;
                g.skin(model, skinTex, scale, skinRotX, skinRotY, SKIN_PIVOT_Y_OFFSET, x + 4, y + 4, x + w - 4, y + 92);
            }
        }
        if (previewState instanceof VatPreviewState.Loading) {
            g.centeredText(this.font, "Loading...", cx, y + 80, 0xFF38BDF8);
        }
        String trimmedSubj = subjectBox.trimmedOrEmpty();
        String subj = trimmedSubj.isEmpty() ? "Unnamed Clone" : trimmedSubj;
        g.centeredText(this.font, fit(subj, w - 8), cx, y + 96, 0xFF7DD3FC);
        g.centeredText(this.font, fit(menu.stage().displayText(), w - 8), cx, y + 109, 0xFF94A3B8);
        if (menu.isBabyMode()) {
            String babyTag = menu.hasGoldenDandelion() ? "Permanent Baby" : "Baby";
            g.centeredText(this.font, babyTag, cx, y + 121, 0xFFFACC15);
        }
    }

    private void drawAvatarPreview(GuiGraphicsExtractor g, int x, int y, int w, int cx) {
        if (!(previewState instanceof VatPreviewState.AvatarReady ready)) {
            g.centeredText(this.font, "Avatar", cx, y + 36, 0xFF67E8F9);
            g.centeredText(this.font, "None", cx, y + 50, 0xFF94A3B8);
            return;
        }
        Optional<FiguraAvatarRuntimePort> portOpt = FiguraCompatBootstrap.livePort();
        if (portOpt.isEmpty()) {
            g.centeredText(this.font, "Avatar", cx, y + 36, 0xFF67E8F9);
            g.centeredText(this.font, fit(ready.avatar().ref().displayLabel(), w - 8), cx, y + 50, 0xFF4ADE80);
            return;
        }
        FiguraAvatarRuntimePort port = portOpt.get();
        String key = ready.avatar().ref().canonicalKey();
        if (!key.equals(loadedPreviewAvatarKey)) {
            if (port.loadPreviewAvatar(AVATAR_PREVIEW_UUID, ready.avatar().sourcePath())) {
                loadedPreviewAvatarKey = key;
            }
        }
        switch (port.previewAvatarStatus(AVATAR_PREVIEW_UUID)) {
            case FiguraAvatarRuntimePort.PreviewStatus.Ready ignored -> {
                if (ensureAvatarPreviewPlayer() instanceof AvatarPreviewSlot.Ready(RemotePlayer previewEntity)) {
                    float scale = menu.isBabyMode() ? 24.0f : 34.0f;
                    int x0 = x + 2;
                    int y0 = y + 2;
                    int x1 = x + w - 2;
                    int y1 = y + 92;
                    g.enableScissor(x0, y0, x1, y1);
                    boolean drawn = port.drawPreviewEntity(
                            g,
                            previewEntity,
                            cx,
                            y + 78.0f,
                            scale,
                            skinRotX,
                            skinRotY,
                            x0,
                            y0,
                            x1,
                            y1
                    );
                    g.disableScissor();
                    if (drawn) {
                        return;
                    }
                }
                g.centeredText(this.font, "Avatar", cx, y + 36, 0xFF67E8F9);
                g.centeredText(this.font, fit(ready.avatar().ref().displayLabel(), w - 8), cx, y + 50, 0xFF4ADE80);
            }
            case FiguraAvatarRuntimePort.PreviewStatus.Loading ignored -> {
                g.centeredText(this.font, "Loading 3D...", cx, y + 42, 0xFF38BDF8);
            }
            case FiguraAvatarRuntimePort.PreviewStatus.Failed(String reason) -> {
                g.centeredText(this.font, "Invalid Avatar", cx, y + 36, 0xFFF87171);
                g.centeredText(this.font, fit(reason, w - 8), cx, y + 50, 0xFFFCA5A5);
            }
            case FiguraAvatarRuntimePort.PreviewStatus.Unavailable ignored -> {
                g.centeredText(this.font, "Avatar", cx, y + 36, 0xFF67E8F9);
                g.centeredText(this.font, fit(ready.avatar().ref().displayLabel(), w - 8), cx, y + 50, 0xFF4ADE80);
            }
        }
    }

    private void drawResourceBars(GuiGraphicsExtractor g, int x, int y, int w, int mouseX, int mouseY) {
        int half = (w - 6) / 2;
        drawIconBar(g, x, y, half, ICON_BONE,
                menu.bones() + "/" + CloneVatResources.REQUIRED_BONES,
                menu.bones() / (float) CloneVatResources.REQUIRED_BONES, 0xFFE2E8F0,
                "Bones",
                mouseX, mouseY);
        drawIconBar(g, x + half + 6, y, half, ICON_TISSUE,
                menu.meatUnits() + "/" + CloneVatResources.REQUIRED_MEAT_UNITS,
                menu.meatUnits() / (float) CloneVatResources.REQUIRED_MEAT_UNITS, 0xFFEF4444,
                "Tissue",
                mouseX, mouseY);
        drawIconBar(g, x, y + 19, half, ICON_BLOOD,
                menu.bloodSamples() + "/" + CloneVatResources.REQUIRED_BLOOD_SAMPLES,
                menu.bloodSamples() / (float) CloneVatResources.REQUIRED_BLOOD_SAMPLES, 0xFFDC2626,
                "Blood",
                mouseX, mouseY);
        int salineMl = menu.waterBuckets() * 1000;
        int reqSalineMl = CloneVatResources.REQUIRED_WATER_BUCKETS * 1000;
        drawIconBar(g, x + half + 6, y + 19, half, ICON_SALINE,
                salineMl + "/" + reqSalineMl + " mL",
                menu.waterBuckets() / (float) CloneVatResources.REQUIRED_WATER_BUCKETS, 0xFF0EA5E9,
                "Saline",
                mouseX, mouseY);
    }

    private void drawIconBar(
            GuiGraphicsExtractor g,
            int x,
            int y,
            int w,
            ItemStack icon,
            String counter,
            float frac,
            int fillCol,
            String tooltip,
            int mouseX,
            int mouseY
    ) {
        g.item(icon, x, y);
        int bx = x + 18;
        int by = y + 2;
        int bw = w - 18;
        int bh = 13;
        float clamped = Math.max(0.0f, Math.min(1.0f, frac));
        g.fill(bx, by, bx + bw, by + bh, 0xFF111827);
        g.outline(bx, by, bw, bh, clamped >= 1.0f ? 0xFF34D399 : 0xFF334155);
        int fillW = Math.round((bw - 2) * clamped);
        if (fillW > 0) {
            g.fill(bx + 1, by + 1, bx + 1 + fillW, by + bh - 1, fillCol);
        }
        g.centeredText(this.font, counter, bx + bw / 2, by + 3, 0xFFFFFFFF);
        if (inRect(mouseX, mouseY, x, y, w, 17)) {
            g.setComponentTooltipForNextFrame(this.font, List.of(Component.literal(tooltip)), mouseX, mouseY);
        }
    }

    private void drawProgressBar(GuiGraphicsExtractor g, int x, int y, int w, int h, int percent, String stageName) {
        g.fill(x, y, x + w, y + h, 0xFF111827);
        g.outline(x, y, w, h, 0xFF22D3EE);
        int fillW = (w - 2) * Math.max(0, Math.min(100, percent)) / 100;
        if (fillW > 0) {
            g.fill(x + 1, y + 1, x + 1 + fillW, y + h - 1, 0xFF0891B2);
        }
        g.centeredText(this.font, percent + "% " + fit(stageName, w - 28), x + w / 2, y + 5, 0xFFFFFFFF);
    }

    private void drawStatusBanner(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        boolean isError = status instanceof VatStatus.Error;
        int bg = isError ? 0xFF450A0A : 0xFF09101D;
        int border = isError ? 0xFFF87171 : 0xFF1E293B;
        int textCol = isError ? 0xFFFCA5A5 : 0xFF94A3B8;
        g.fill(x, y, x + w, y + h, bg);
        g.outline(x, y, w, h, border);
        String msg = switch (status) {
            case VatStatus.None ignored -> "Add Bones, Raw Meat, Blood, Water, and 16 Empty Vials.";
            case VatStatus.Info info -> info.message();
            case VatStatus.Error error -> error.message();
        };
        g.text(this.font, fit(msg, w - 8), x + 4, y + 4, textCol);
    }

    private void drawSlotFrame(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x, y, x + 18, y + 18, 0xFF0F172A);
        g.outline(x, y, 18, 18, 0xFF38BDF8);
    }

    private void drawPlayerInventoryGrid(GuiGraphicsExtractor g, int x, int y) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                int sx = x + col * 18;
                int sy = y + row * 18;
                g.fill(sx, sy, sx + 18, sy + 18, 0xFF0F172A);
                g.outline(sx, sy, 18, 18, 0xFF1E293B);
            }
        }
        for (int col = 0; col < 9; col++) {
            int sx = x + col * 18;
            int sy = y + 58;
            g.fill(sx, sy, sx + 18, sy + 18, 0xFF0F172A);
            g.outline(sx, sy, 18, 18, 0xFF334155);
        }
    }

    private void drawTab(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean selected, int mx, int my) {
        boolean hov = inRect(mx, my, x, y, w, h);
        g.fill(x, y, x + w, y + h, selected ? 0xFF0E7490 : (hov ? 0xFF162436 : 0xFF0F172A));
        g.outline(x, y, w, h, selected ? 0xFF67E8F9 : 0xFF1E293B);
        g.centeredText(this.font, label, x + w / 2, y + 4, selected ? 0xFFFFFFFF : 0xFFCBD5E1);
    }

    private void drawToggle(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean selected, int mx, int my) {
        boolean hov = inRect(mx, my, x, y, w, h);
        g.fill(x, y, x + w, y + h, selected ? 0xFF155E75 : (hov ? 0xFF1E293B : 0xFF0F172A));
        g.outline(x, y, w, h, selected ? 0xFF22D3EE : 0xFF334155);
        g.centeredText(this.font, label, x + w / 2, y + 4, selected ? 0xFFFFFFFF : 0xFF94A3B8);
    }

    private void drawButton(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int bg, int hoverBg, int border, int mx, int my) {
        boolean hov = inRect(mx, my, x, y, w, h);
        g.fill(x, y, x + w, y + h, hov ? hoverBg : bg);
        g.outline(x, y, w, h, border);
        g.centeredText(this.font, label, x + w / 2, y + (h - 8) / 2, 0xFFFFFFFF);
    }

    private void openActiveFolder() {
        if (!filePickerOpen.compareAndSet(false, true)) {
            status = new VatStatus.Info("File picker is already open.");
            return;
        }
        VatSourceTab targetTab = activeTab;
        Path initialDir = targetTab == VatSourceTab.AVATAR
                ? FiguraCompatBootstrap.livePort()
                        .map(p -> p.localAvatarDirectory())
                        .orElseGet(LocalAvatarDiscovery::resolveDefaultAvatarsDirectory)
                : Minecraft.getInstance().gameDirectory.toPath().resolve("biosplice_skins");
        try {
            Files.createDirectories(initialDir);
        } catch (Exception ignored) {
        }
        status = new VatStatus.Info(targetTab == VatSourceTab.AVATAR
                ? "Choose a Figura avatar (.zip, avatar.json, or .bbmodel)..."
                : "Choose a PNG skin file...");
        CompletableFuture.supplyAsync(() -> openNativeFileDialog(targetTab, initialDir))
                .whenComplete((pickedPath, err) -> {
                    filePickerOpen.set(false);
                    Minecraft.getInstance().execute(() -> {
                        if (err instanceof Throwable) {
                            status = new VatStatus.Error("File picker failed: " + err.getMessage());
                            return;
                        }
                        if (!(pickedPath instanceof PickedPath.Selected(Path selected))) {
                            status = new VatStatus.Info("File selection cancelled.");
                            return;
                        }
                        handlePickedFile(targetTab, initialDir, selected);
                    });
                });
    }

    private static PickedPath openNativeFileDialog(VatSourceTab tab, Path initialDir) {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        String initDirStr = initialDir.toAbsolutePath().normalize().toString();
        try {
            ProcessBuilder pb;
            if (os.contains("win")) {
                String escapedDir = initDirStr.replace("'", "''");
                String filter = tab == VatSourceTab.AVATAR
                        ? "Figura Avatars (*.zip;avatar.json;avatar.jsonc;*.bbmodel;*.moon)|*.zip;avatar.json;avatar.jsonc;*.bbmodel;*.moon|All files (*.*)|*.*"
                        : "PNG Skins (*.png)|*.png|All files (*.*)|*.*";
                String title = tab == VatSourceTab.AVATAR
                        ? "Select Figura Avatar (.zip, avatar.json, or .bbmodel)"
                        : "Select PNG Skin File";
                String script = "Add-Type -AssemblyName System.Windows.Forms; "
                        + "$owner = New-Object System.Windows.Forms.Form; "
                        + "$owner.TopMost = $true; $owner.StartPosition = 'Manual'; $owner.Location = New-Object System.Drawing.Point(-32000,-32000); $owner.ShowInTaskbar = $false; "
                        + "$dlg = New-Object System.Windows.Forms.OpenFileDialog; "
                        + "$dlg.Title = '" + title + "'; "
                        + "$dlg.InitialDirectory = '" + escapedDir + "'; "
                        + "$dlg.Filter = '" + filter + "'; "
                        + "if ($dlg.ShowDialog($owner) -eq [System.Windows.Forms.DialogResult]::OK) { [Console]::Out.Write($dlg.FileName) }; "
                        + "$owner.Dispose()";
                pb = new ProcessBuilder("powershell.exe", "-NoProfile", "-STA", "-Command", script);
            } else if (os.contains("mac")) {
                String prompt = tab == VatSourceTab.AVATAR ? "Select Figura Avatar" : "Select PNG Skin";
                String script = "POSIX path of (choose file with prompt \"" + prompt + "\" default location POSIX file \"" + initDirStr.replace("\"", "\\\"") + "\")";
                pb = new ProcessBuilder("osascript", "-e", script);
            } else {
                String title = tab == VatSourceTab.AVATAR ? "Select Figura Avatar" : "Select PNG Skin";
                pb = new ProcessBuilder("zenity", "--file-selection", "--title=" + title, "--filename=" + initDirStr + "/");
            }
            Process proc = pb.start();
            String output = new String(proc.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).trim();
            proc.waitFor();
            if (output.isEmpty()) {
                return PickedPath.None.INSTANCE;
            }
            return new PickedPath.Selected(Path.of(output).toAbsolutePath().normalize());
        } catch (Exception ignored) {
            return PickedPath.None.INSTANCE;
        }
    }

    private void handlePickedFile(VatSourceTab tab, Path targetDir, Path picked) {
        if (!Files.exists(picked)) {
            status = new VatStatus.Error("Selected file does not exist.");
            return;
        }
        try {
            Path normTargetDir = targetDir.toAbsolutePath().normalize();
            Files.createDirectories(normTargetDir);
            if (tab == VatSourceTab.LOCAL) {
                if (!Files.isRegularFile(picked)
                        || !picked.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".png")) {
                    status = new VatStatus.Error("Please select a .png skin file.");
                    return;
                }
                Path dest = picked.startsWith(normTargetDir)
                        ? picked
                        : normTargetDir.resolve(picked.getFileName().toString()).normalize();
                if (!dest.equals(picked)) {
                    Files.copy(picked, dest, StandardCopyOption.REPLACE_EXISTING);
                }
                scanLocalSkinsFolder();
                String relName = normTargetDir.relativize(dest).toString().replace('\\', '/');
                inputBox.setValue(relName);
                activeTab = VatSourceTab.LOCAL;
                triggerPreviewFetch();
                return;
            }
            if (tab == VatSourceTab.AVATAR) {
                String lower = picked.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
                if (Files.isRegularFile(picked) && lower.endsWith(".zip")) {
                    if (!LocalAvatarDiscovery.isValidAvatarArchive(picked)) {
                        status = new VatStatus.Error("Not a valid 3D Figura archive (needs avatar.json + .bbmodel/.moon).");
                        return;
                    }
                    Path dest = picked.startsWith(normTargetDir)
                            ? picked
                            : normTargetDir.resolve(picked.getFileName().toString()).normalize();
                    if (!dest.equals(picked)) {
                        Files.copy(picked, dest, StandardCopyOption.REPLACE_EXISTING);
                    }
                    selectDiscoveredAvatarByPath(dest);
                    return;
                }
                if (!(resolveAvatarRootFolder(picked) instanceof PickedPath.Selected(Path avatarDir))
                        || !LocalAvatarDiscovery.isValidAvatarDirectory(avatarDir)) {
                    status = new VatStatus.Error("Not a valid 3D Figura folder (needs avatar.json + .bbmodel/.moon).");
                    return;
                }
                Path destDir = avatarDir.startsWith(normTargetDir)
                        ? avatarDir
                        : normTargetDir.resolve(avatarDir.getFileName().toString()).normalize();
                if (!destDir.equals(avatarDir)) {
                    copyDirectoryRecursive(avatarDir, destDir);
                }
                selectDiscoveredAvatarByPath(destDir);
            }
        } catch (Exception ex) {
            status = new VatStatus.Error("Could not import file: " + ex.getMessage());
        }
    }

    private static PickedPath resolveAvatarRootFolder(Path picked) {
        Path cur = Files.isDirectory(picked) ? picked : picked.getParent();
        for (int depth = 0; cur instanceof Path && depth < 5; depth++) {
            if (Files.isRegularFile(cur.resolve("avatar.json"))
                    || Files.isRegularFile(cur.resolve("avatar.jsonc"))) {
                return new PickedPath.Selected(cur);
            }
            cur = cur.getParent();
        }
        return PickedPath.None.INSTANCE;
    }

    private static void copyDirectoryRecursive(Path srcDir, Path destDir) throws java.io.IOException {
        try (var stream = Files.walk(srcDir)) {
            for (Path src : stream.toList()) {
                Path rel = srcDir.relativize(src);
                Path dst = destDir.resolve(rel);
                if (Files.isDirectory(src)) {
                    Files.createDirectories(dst);
                } else {
                    if (dst.getParent() instanceof Path) {
                        Files.createDirectories(dst.getParent());
                    }
                    Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private void selectDiscoveredAvatarByPath(Path sourcePath) {
        scanLocalAvatars();
        Path norm = sourcePath.toAbsolutePath().normalize();
        for (int i = 0; i < discoveredAvatars.size(); i++) {
            LocalAvatarDiscovery.DiscoveredAvatar entry = discoveredAvatars.get(i);
            if (entry.sourcePath().toAbsolutePath().normalize().equals(norm)) {
                avatarIndex = i;
                inputBox.setValue(entry.ref().displayLabel());
                activeTab = VatSourceTab.AVATAR;
                triggerPreviewFetch();
                return;
            }
        }
        status = new VatStatus.Error("Avatar imported, but could not be indexed.");
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int mx = (int) event.x();
        int my = (int) event.y();
        int py = panelY;

        if (inRect(mx, my, leftColX, py + 26, leftColW, previewH)) {
            draggingSkin = true;
            lastDragMouseX = event.x();
            lastDragMouseY = event.y();
            return true;
        }
        int tabGap = 3;
        int tabW = (rightW - tabGap * 3) / 4;
        int tabY = py + 26;
        if (inRect(mx, my, rightX, tabY, tabW, 16)) {
            activeTab = VatSourceTab.MOJANG;
            previewState = VatPreviewState.Empty.INSTANCE;
            updateInputHint();
            saveDraft();
            return true;
        }
        if (inRect(mx, my, rightX + (tabW + tabGap), tabY, tabW, 16)) {
            activeTab = VatSourceTab.URL;
            previewState = VatPreviewState.Empty.INSTANCE;
            updateInputHint();
            saveDraft();
            return true;
        }
        if (inRect(mx, my, rightX + (tabW + tabGap) * 2, tabY, tabW, 16)) {
            activeTab = VatSourceTab.LOCAL;
            previewState = VatPreviewState.Empty.INSTANCE;
            scanLocalSkinsFolder();
            updateInputHint();
            saveDraft();
            return true;
        }
        if (inRect(mx, my, rightX + (tabW + tabGap) * 3, tabY, rightW - (tabW + tabGap) * 3, 16)) {
            if (!FiguraCompatBootstrap.isAvatarRuntimeModLoaded()) {
                status = new VatStatus.Error("Requires Figura or NoFigura mod installed.");
                return true;
            }
            activeTab = VatSourceTab.AVATAR;
            previewState = VatPreviewState.Empty.INSTANCE;
            browserScroll = 0;
            scanLocalAvatars();
            updateInputHint();
            saveDraft();
            return true;
        }
        int inputRowY = py + 46;
        if (activeTab == VatSourceTab.LOCAL) {
            int btnBaseX = rightX + rightW - 144;
            if (inRect(mx, my, btnBaseX, inputRowY, 16, 15)) {
                cycleLocalSkin(-1);
                return true;
            }
            if (inRect(mx, my, btnBaseX + 18, inputRowY, 16, 15)) {
                cycleLocalSkin(1);
                return true;
            }
            if (inRect(mx, my, btnBaseX + 36, inputRowY, 40, 15)) {
                triggerPreviewFetch();
                return true;
            }
            if (inRect(mx, my, btnBaseX + 78, inputRowY, 66, 15)) {
                openActiveFolder();
                return true;
            }
        } else if (activeTab == VatSourceTab.AVATAR) {
            int btnBaseX = rightX + rightW - 144;
            if (inRect(mx, my, btnBaseX, inputRowY, 16, 15)) {
                cycleLocalAvatar(-1);
                return true;
            }
            if (inRect(mx, my, btnBaseX + 18, inputRowY, 16, 15)) {
                cycleLocalAvatar(1);
                return true;
            }
            if (inRect(mx, my, btnBaseX + 36, inputRowY, 40, 15)) {
                triggerPreviewFetch();
                return true;
            }
            if (inRect(mx, my, btnBaseX + 78, inputRowY, 66, 15)) {
                openActiveFolder();
                return true;
            }
        } else if (inRect(mx, my, rightX + rightW - 80, inputRowY, 80, 15)) {
            triggerPreviewFetch();
            return true;
        }
        int optRowY = py + 66;
        if (activeTab.supportsSlimToggle() && inRect(mx, my, rightX + rightW - 122, optRowY, 59, 15)) {
            slimModel = !slimModel;
            if (previewState instanceof VatPreviewState.SkinReady ready) {
                previewState = new VatPreviewState.SkinReady(ready.skinKey(), slimModel, ready.localPng());
            }
            saveDraft();
            return true;
        }
        if (inRect(mx, my, rightX + rightW - 60, optRowY, 60, 15)) {
            ClientPlayNetworking.send(new CloneVatActionPayload(menu.vatPos(), CloneVatActionPayload.Action.TOGGLE_BABY_MODE));
            return true;
        }
        int rotY = py + 26 + previewH + 4;
        int rotBtnW = (leftColW - 4) / 3;
        if (inRect(mx, my, leftColX, rotY, rotBtnW, 15)) {
            ClientPlayNetworking.send(new CloneVatActionPayload(menu.vatPos(), CloneVatActionPayload.Action.ROTATE_CCW));
            return true;
        }
        if (inRect(mx, my, leftColX + rotBtnW + 2, rotY, rotBtnW, 15)) {
            ClientPlayNetworking.send(new CloneVatActionPayload(menu.vatPos(), CloneVatActionPayload.Action.ROTATE_CW));
            return true;
        }
        if (inRect(mx, my, leftColX + (rotBtnW + 2) * 2, rotY, leftColW - (rotBtnW + 2) * 2, 15)) {
            ClientPlayNetworking.send(new CloneVatActionPayload(menu.vatPos(), CloneVatActionPayload.Action.TOGGLE_AUTO_SPIN));
            return true;
        }
        if (!menu.stage().isBusy()) {
            int actY = py + 126;
            int repW = Math.max(100, (rightW - 18) * 3 / 5);
            int lyseX = rightX + 6 + repW + 6;
            int lyseW = rightX + rightW - 6 - lyseX;
            if (inRect(mx, my, rightX + 6, actY + 5, repW, 18)) {
                boolean canReplicate = menu.stage() == CloneVatStage.IDLE
                        && previewState.isReadyFor(activeTab)
                        && menu.isFormed()
                        && menu.hasAllResources()
                        && (!activeTab.requiresUplink() || menu.isUplinkOnline());
                if (canReplicate) {
                    triggerSynthesize();
                }
                return true;
            }
            if (inRect(mx, my, lyseX, actY + 5, lyseW, 18)) {
                if (menu.stage() == CloneVatStage.COMPLETE && menu.isFormed()) {
                    ClientPlayNetworking.send(new CloneVatActionPayload(menu.vatPos(), CloneVatActionPayload.Action.LYSE));
                }
                return true;
            }
        }
        if (activeTab.supportsCycling()) {
            int total = activeTab == VatSourceTab.AVATAR ? discoveredAvatars.size() : discoveredLocalSkins.size();
            if (browserH >= 28 && total > 0 && inRect(mx, my, browserX + 2, browserY + 16, browserW - 8, browserH - 18)) {
                int row = (my - (browserY + 16)) / 14;
                int idx = browserScroll + row;
                if (idx >= 0 && idx < total) {
                    if (activeTab == VatSourceTab.AVATAR) {
                        avatarIndex = idx;
                        inputBox.setValue(discoveredAvatars.get(idx).ref().displayLabel());
                    } else {
                        localFileIndex = idx;
                        inputBox.setValue(discoveredLocalSkins.get(idx).getFileName().toString());
                    }
                    triggerPreviewFetch();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void cycleLocalSkin(int delta) {
        if (discoveredLocalSkins.isEmpty()) {
            scanLocalSkinsFolder();
        }
        if (discoveredLocalSkins.isEmpty() || !inputBox.isMounted()) {
            status = new VatStatus.Error("No PNG files found in your biosplice_skins folder.");
            return;
        }
        localFileIndex = Math.floorMod(localFileIndex + delta, discoveredLocalSkins.size());
        inputBox.setValue(discoveredLocalSkins.get(localFileIndex).getFileName().toString());
        triggerPreviewFetch();
    }

    private void cycleLocalAvatar(int delta) {
        if (discoveredAvatars.isEmpty()) {
            scanLocalAvatars();
        }
        if (discoveredAvatars.isEmpty() || !(inputBox instanceof Object)) {
            status = new VatStatus.Error(FiguraCompatBootstrap.isAvatarRuntimeModLoaded()
                    ? "No local avatars found."
                    : "Figura not installed.");
            return;
        }
        avatarIndex = Math.floorMod(avatarIndex + delta, discoveredAvatars.size());
        inputBox.setValue(discoveredAvatars.get(avatarIndex).ref().displayLabel());
        triggerPreviewFetch();
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (draggingSkin) {
            double dx = event.x() - lastDragMouseX;
            double dy = event.y() - lastDragMouseY;
            lastDragMouseX = event.x();
            lastDragMouseY = event.y();
            skinRotY += (float) dx * 1.4f;
            skinRotX = Mth.clamp(skinRotX - (float) dy * 1.0f, -50.0f, 50.0f);
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        draggingSkin = false;
        return super.mouseReleased(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE) {
            return super.keyPressed(event);
        }
        if (inputBox.isFocused()) {
            return inputBox.keyPressed(event);
        }
        if (subjectBox.isFocused()) {
            return subjectBox.keyPressed(event);
        }
        return super.keyPressed(event);
    }

    private void updateInputHint() {
        inputBox.ifMounted(box -> {
            switch (activeTab) {
                case MOJANG, URL -> {}
                case AVATAR -> {
                    if (!discoveredAvatars.isEmpty() && box.getValue().isBlank()) {
                        LocalAvatarDiscovery.DiscoveredAvatar first = discoveredAvatars.get(Math.floorMod(avatarIndex, discoveredAvatars.size()));
                        box.setValue(first.ref().displayLabel());
                    }
                }
                case LOCAL -> {
                    if (!discoveredLocalSkins.isEmpty() && box.getValue().isBlank()) {
                        Path p = discoveredLocalSkins.get(Math.floorMod(localFileIndex, discoveredLocalSkins.size()));
                        box.setValue(p.getFileName().toString());
                    }
                }
            }
            box.setHint(Component.literal(activeTab.inputHint()));
            int desiredW = activeTab.supportsCycling() ? Math.max(80, rightW - 148) : Math.max(80, rightW - 84);
            box.setWidth(desiredW);
        });
    }

    private void scanLocalSkinsFolder() {
        discoveredLocalSkins.clear();
        Minecraft mc = Minecraft.getInstance();
        Path dir = mc.gameDirectory.toPath().resolve("biosplice_skins");
        try {
            Files.createDirectories(dir);
            try (Stream<Path> stream = Files.list(dir)) {
                stream.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().toLowerCase().endsWith(".png"))
                        .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase()))
                        .forEach(discoveredLocalSkins::add);
            }
        } catch (Exception ignored) {
        }
    }

    private void scanLocalAvatars() {
        discoveredAvatars.clear();
        discoveredAvatars.addAll(FiguraCompatBootstrap.discoverLocalAvatars());
    }

    private void triggerPreviewFetch() {
        String raw = inputBox.trimmedOrEmpty();
        if (raw.isEmpty()) {
            status = new VatStatus.Error("Type a player name, paste a skin link, or pick a file first.");
            return;
        }
        previewState = VatPreviewState.Loading.INSTANCE;
        switch (activeTab) {
            case MOJANG -> {
                status = new VatStatus.Info("Looking up player skin...");
                MojangProfileResolver.resolveByUsernameAsync(raw).whenComplete((resolved, err) -> {
                    Minecraft.getInstance().execute(() -> {
                        if (err instanceof Throwable) {
                            previewState = VatPreviewState.Empty.INSTANCE;
                            status = new VatStatus.Error(unwrapError(err));
                            saveDraft();
                            return;
                        }
                        slimModel = resolved.slim();
                        previewState = new VatPreviewState.SkinReady(resolved.skinUrl(), resolved.slim(), new byte[0]);
                        subjectBox.setValue(SubjectName.sanitize(resolved.canonicalName()).wireValue());
                        status = new VatStatus.Info("Loaded skin for " + resolved.canonicalName() + ".");
                        saveDraft();
                    });
                });
            }
            case URL -> {
                try {
                    String valid = MojangProfileResolver.validateSkinUrl(raw);
                    previewState = new VatPreviewState.SkinReady(valid, slimModel, new byte[0]);
                    status = new VatStatus.Info("Skin link ready.");
                    saveDraft();
                } catch (IllegalArgumentException ex) {
                    previewState = VatPreviewState.Empty.INSTANCE;
                    status = new VatStatus.Error("Invalid skin link: " + ex.getMessage());
                    saveDraft();
                }
            }
            case AVATAR -> {
                scanLocalAvatars();
                for (LocalAvatarDiscovery.DiscoveredAvatar entry : discoveredAvatars) {
                    if (entry.ref().displayLabel().equalsIgnoreCase(raw) || entry.ref().canonicalKey().equalsIgnoreCase(raw)) {
                        boolean avatarChanged = !(previewState instanceof VatPreviewState.AvatarReady(LocalAvatarDiscovery.DiscoveredAvatar prev))
                                || !prev.ref().canonicalKey().equals(entry.ref().canonicalKey());
                        previewState = new VatPreviewState.AvatarReady(entry);
                        if (subjectBox.isMounted() && (subjectBox.valueOrEmpty().isBlank() || avatarChanged)) {
                            subjectBox.setValue(SubjectName.sanitize(entry.ref().displayLabel()).wireValue());
                        }
                        status = new VatStatus.Info("Loaded " + entry.ref().displayLabel() + ".");
                        saveDraft();
                        return;
                    }
                }
                previewState = VatPreviewState.Empty.INSTANCE;
                status = new VatStatus.Error(FiguraCompatBootstrap.isAvatarRuntimeModLoaded()
                        ? "Local avatar not found."
                        : "Figura not installed.");
                saveDraft();
            }
            case LOCAL -> {
                Minecraft mc = Minecraft.getInstance();
                Path baseDir = mc.gameDirectory.toPath().resolve("biosplice_skins").toAbsolutePath().normalize();
                Path target = baseDir.resolve(raw).normalize();
                if (!target.startsWith(baseDir) || !Files.isRegularFile(target)) {
                    previewState = VatPreviewState.Empty.INSTANCE;
                    status = new VatStatus.Error("Skin file not found in biosplice_skins.");
                    saveDraft();
                    return;
                }
                try {
                    byte[] bytes = Files.readAllBytes(target);
                    SkinPngSanitizer.SanitizedSkin sanitized = SkinPngSanitizer.sanitize(bytes);
                    previewState = new VatPreviewState.SkinReady(sanitized.localKey(), slimModel, sanitized.cleanPng());
                    ClientDisguiseCache.registerLocalSkinBytes(sanitized.localKey(), sanitized.cleanPng());
                    status = new VatStatus.Info("Loaded " + target.getFileName() + ".");
                    saveDraft();
                } catch (Exception ex) {
                    previewState = VatPreviewState.Empty.INSTANCE;
                    status = new VatStatus.Error("Could not read skin file: " + ex.getMessage());
                    saveDraft();
                }
            }
        }
    }

    private void triggerSynthesize() {
        String rawInput = inputBox.trimmedOrEmpty();
        String subject = SubjectName.sanitize(subjectBox.valueOrEmpty()).wireValue();
        SynthesizeMode mode = activeTab.synthesizeMode();
        byte[] bytes = mode == SynthesizeMode.LOCAL && previewState instanceof VatPreviewState.SkinReady ready
                ? ready.localPng()
                : new byte[0];
        Optional<AvatarTarget> avatarTarget = mode == SynthesizeMode.AVATAR && previewState instanceof VatPreviewState.AvatarReady ready
                ? Optional.of(AvatarTarget.of(ready.avatar().ref()))
                : Optional.empty();
        ClientPlayNetworking.send(new CloneVatSynthesizePayload(
                menu.vatPos(), mode, rawInput, subject, slimModel, menu.isBabyMode(), bytes, avatarTarget
        ));
    }

    private void syncServerStatus() {
        if (!(ClientDisguiseCache.lastBioLinkStatus() instanceof ClientDisguiseCache.BioLinkStatusSlot.Received(GlobalBioLinkStatusPayload payload))
                || !payload.pos().equals(menu.vatPos())) {
            return;
        }
        status = payload.success()
                ? new VatStatus.Info(payload.message())
                : new VatStatus.Error(payload.message());
        if (payload.success() && !payload.resolvedSkinSource().isEmpty()) {
            byte[] existingBytes = previewState instanceof VatPreviewState.SkinReady ready ? ready.localPng() : new byte[0];
            previewState = new VatPreviewState.SkinReady(payload.resolvedSkinSource(), payload.resolvedSlim(), existingBytes);
        }
        ClientDisguiseCache.clearBioLinkStatus();
    }

    private static String unwrapError(Throwable t) {
        Throwable cur = t;
        while (cur instanceof CompletionException && cur.getCause() instanceof Throwable) {
            cur = cur.getCause();
        }
        return Objects.requireNonNullElse(cur.getMessage(), "Could not find that player");
    }

    private String fit(String s, int maxWidth) {
        if (this.font.width(s) <= maxWidth) {
            return s;
        }
        return this.font.plainSubstrByWidth(s, Math.max(8, maxWidth - 8)) + "...";
    }

    private static boolean inRect(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private void drawSourceBrowser(GuiGraphicsExtractor g, int x, int y, int w, int h, int mouseX, int mouseY) {
        g.fill(x, y, x + w, y + h, 0xFF060B14);
        g.outline(x, y, w, h, 0xFF1E293B);
        int total = activeTab == VatSourceTab.AVATAR ? discoveredAvatars.size() : discoveredLocalSkins.size();
        String title = activeTab == VatSourceTab.AVATAR
                ? "Figura Avatars (" + total + ")"
                : "Local Skins (" + total + ")";
        g.text(this.font, title, x + 6, y + 4, 0xFF67E8F9);
        int bodyY = y + 16;
        int bodyH = h - 18;
        int rowH = 14;
        int visible = Math.max(1, bodyH / rowH);
        int maxScroll = Math.max(0, total - visible);
        browserScroll = Math.max(0, Math.min(browserScroll, maxScroll));
        if (total == 0) {
            String emptyMsg = activeTab == VatSourceTab.AVATAR
                    ? "No avatars found — drop folders/zips in figura/avatars"
                    : "No .png skins found — drop files in biosplice_skins";
            g.text(this.font, fit(emptyMsg, w - 12), x + 6, bodyY + 4, 0xFF64748B);
            return;
        }
        int selIdx = activeTab == VatSourceTab.AVATAR
                ? Math.floorMod(avatarIndex, total)
                : Math.floorMod(localFileIndex, total);
        int textW = maxScroll > 0 ? w - 16 : w - 10;
        for (int i = 0; i < visible && (browserScroll + i) < total; i++) {
            int idx = browserScroll + i;
            int ry = bodyY + i * rowH;
            boolean sel = idx == selIdx;
            boolean hov = inRect(mouseX, mouseY, x + 2, ry, w - (maxScroll > 0 ? 10 : 4), rowH - 1);
            if (sel) {
                g.fill(x + 2, ry, x + w - (maxScroll > 0 ? 8 : 2), ry + rowH - 1, 0xFF0E7490);
            } else if (hov) {
                g.fill(x + 2, ry, x + w - (maxScroll > 0 ? 8 : 2), ry + rowH - 1, 0xFF132238);
            }
            String label = activeTab == VatSourceTab.AVATAR
                    ? discoveredAvatars.get(idx).ref().displayLabel()
                    : discoveredLocalSkins.get(idx).getFileName().toString();
            g.text(this.font, fit(label, textW), x + 6, ry + 3, sel ? 0xFFFFFFFF : 0xFFCBD5E1);
        }
        if (maxScroll > 0) {
            int sbX = x + w - 6;
            g.fill(sbX, bodyY, sbX + 4, bodyY + bodyH, 0xFF0F172A);
            int thumbH = Math.max(10, (bodyH * visible) / total);
            int thumbY = bodyY + ((bodyH - thumbH) * browserScroll) / maxScroll;
            g.fill(sbX, thumbY, sbX + 4, thumbY + thumbH, 0xFF22D3EE);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (activeTab.supportsCycling() && scrollY != 0) {
            if (browserH >= 28 && inRect((int) mouseX, (int) mouseY, browserX, browserY, browserW, browserH)) {
                int total = activeTab == VatSourceTab.AVATAR ? discoveredAvatars.size() : discoveredLocalSkins.size();
                int visible = Math.max(1, (browserH - 18) / 14);
                int maxScroll = Math.max(0, total - visible);
                browserScroll = Math.max(0, Math.min(maxScroll, browserScroll + (scrollY > 0 ? -1 : 1)));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

}

package dev.biosplice.client.screen;

import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletionException;
import java.util.stream.Stream;

@SuppressWarnings("NullAway.Init")
public class CloneVatScreen extends AbstractContainerScreen<CloneVatMenu> {
    private static final int TAB_MOJANG = 0;
    private static final int TAB_URL = 1;
    private static final int TAB_LOCAL = 2;
    private static final int TAB_AVATAR = 3;
    private static final float SKIN_PIVOT_Y_OFFSET = -1.0625f;
    private static final Identifier DEFAULT_WIDE_SKIN = Identifier.withDefaultNamespace("textures/entity/player/wide/steve.png");
    private static final Identifier DEFAULT_SLIM_SKIN = Identifier.withDefaultNamespace("textures/entity/player/slim/alex.png");
    private static final ItemStack ICON_BONE = new ItemStack(Items.BONE);
    private static final ItemStack ICON_TISSUE = new ItemStack(Items.BEEF);
    private static final ItemStack ICON_BLOOD = new ItemStack(BioSpliceRegistries.BLOOD_SAMPLE);
    private static final ItemStack ICON_SALINE = new ItemStack(Items.WATER_BUCKET);

    private record VatDraftKey(ResourceKey<Level> dimension, BlockPos pos) {}

    private record DraftState(
            int activeTab,
            String inputValue,
            String subjectValue,
            boolean slimModel,
            String previewSkinKey,
            boolean previewSlim,
            boolean skinFetchedOk,
            byte[] loadedLocalPng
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

    private int activeTab = TAB_MOJANG;
    private boolean slimModel;
    private MountedEditBox inputBox = MountedEditBox.Unmounted.INSTANCE;
    private MountedEditBox subjectBox = MountedEditBox.Unmounted.INSTANCE;

    private String previewSkinKey = "";
    private boolean previewSlim;
    private boolean skinFetchedOk;
    private byte[] loadedLocalPng = new byte[0];

    private float skinRotX = -5.0f;
    private float skinRotY = 30.0f;
    private boolean draggingSkin;
    private double lastDragMouseX;
    private double lastDragMouseY;

    private SkinModelPair skinModels = SkinModelPair.Unloaded.INSTANCE;

    private String statusMessage = "";
    private boolean statusIsError;
    private boolean previewLoading;

    private final List<Path> discoveredLocalSkins = new ArrayList<>();
    private final List<LocalAvatarDiscovery.DiscoveredAvatar> discoveredAvatars = new ArrayList<>();
    private int localFileIndex;
    private int avatarIndex;
    private LocalAvatarDiscovery.DiscoveredAvatar selectedAvatar;
    private boolean draftRestored;
    private boolean userEditedInput;
    private boolean suppressingDraftSave;

    public CloneVatScreen(CloneVatMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 348, 242);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    protected void init() {
        super.init();
        ClientDisguiseCache.clearBioLinkStatus();
        scanLocalSkinsFolder();
        scanLocalAvatars();
        ensureSkinModels();

        String prevInput = inputBox.valueOrEmpty();
        String prevSubject = subjectBox.valueOrEmpty();
        boolean hadBoxes = inputBox.isMounted();

        EditBox inputWidget = new EditBox(this.font, leftPos + 96, topPos + 44, 162, 15, Component.literal("Skin"));
        inputWidget.setMaxLength(1024);
        inputWidget.setValue(prevInput);
        inputWidget.setResponder(v -> {
            if (suppressingDraftSave) {
                return;
            }
            userEditedInput = true;
            skinFetchedOk = false;
            if (activeTab == TAB_AVATAR) {
                selectedAvatar = null;
            }
            saveDraft();
        });
        addRenderableWidget(inputWidget);
        inputBox = new MountedEditBox.Mounted(inputWidget);

        EditBox subjectWidget = new EditBox(this.font, leftPos + 96, topPos + 64, 122, 15, Component.literal("Clone Name"));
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
        saveDraft();
        super.removed();
    }

    private void tryRestoreDraft() {
        if (draftRestored || userEditedInput || !inputBox.isMounted() || !subjectBox.isMounted()) {
            return;
        }
        VatDraftKey key = currentDraftKey();
        DraftState draft = SAVED_DRAFTS.get(key);
        if (draft == null && key.pos().equals(BlockPos.ZERO)) {
            return;
        }
        if (draft != null) {
            suppressingDraftSave = true;
            try {
                this.activeTab = draft.activeTab();
                this.slimModel = draft.slimModel();
                this.previewSkinKey = draft.previewSkinKey();
                this.previewSlim = draft.previewSlim();
                this.skinFetchedOk = draft.skinFetchedOk();
                this.loadedLocalPng = draft.loadedLocalPng();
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
        ResourceKey<Level> dim = mc.level != null ? mc.level.dimension() : Level.OVERWORLD;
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
        SAVED_DRAFTS.put(key, new DraftState(
                activeTab, inVal, subVal, slimModel, previewSkinKey, previewSlim, skinFetchedOk, loadedLocalPng
        ));
    }

    private void ensureSkinModels() {
        skinModels = skinModels.ensureLoaded();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        tryRestoreDraft();
        syncServerStatus();
        int x = leftPos;
        int y = topPos;

        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF0A111D);
        g.outline(x, y, imageWidth, imageHeight, 0xFF22D3EE);
        g.fill(x + 2, y + 2, x + imageWidth - 2, y + 20, 0xFF0F1D32);
        g.fill(x + 2, y + 20, x + imageWidth - 2, y + 21, 0xFF164E63);
        g.text(this.font, "Bio-Replicator", x + 8, y + 7, 0xFF67E8F9);

        if (!statusMessage.isEmpty()) {
            int msgCol = statusIsError ? 0xFFFCA5A5 : 0xFF7DD3FC;
            g.text(this.font, fit(statusMessage, 224), x + 114, y + 7, msgCol);
        }

        boolean uplinkOk = menu.isUplinkOnline();

        drawPreviewPanel(g, x + 8, y + 24, 82, 134);

        drawButton(g, x + 8, y + 162, 25, 15, "<", 0xFF1E293B, 0xFF334155, 0xFF38BDF8, mouseX, mouseY);
        drawButton(g, x + 35, y + 162, 25, 15, ">", 0xFF1E293B, 0xFF334155, 0xFF38BDF8, mouseX, mouseY);
        drawToggle(g, x + 62, y + 162, 28, 15, "Spin", menu.isAutoSpin(), mouseX, mouseY);
        drawAngleIndicator(g, x + 49, y + 181, menu.targetYawDegrees());

        g.fill(x + 8, y + 194, x + 90, y + 234, 0xFF060B14);
        g.outline(x + 8, y + 194, 82, 40, 0xFF1E293B);
        g.text(this.font, "System", x + 13, y + 198, 0xFF67E8F9);
        g.text(this.font, uplinkOk ? "Link: Online" : "Link: Offline", x + 13, y + 210, uplinkOk ? 0xFF38BDF8 : 0xFFFBBF24);
        String sysLine = !menu.isFormed() ? "Unlocked" : fit(menu.stage().displayText(), 72);
        g.text(this.font, sysLine, x + 13, y + 221, !menu.isFormed() ? 0xFFF87171 : 0xFF94A3B8);

        drawTab(g, x + 96, y + 24, 59, 16, "Player", activeTab == TAB_MOJANG, mouseX, mouseY);
        drawTab(g, x + 157, y + 24, 59, 16, "Link", activeTab == TAB_URL, mouseX, mouseY);
        drawTab(g, x + 218, y + 24, 59, 16, "File", activeTab == TAB_LOCAL, mouseX, mouseY);
        drawTab(g, x + 279, y + 24, 61, 16, "Avatar", activeTab == TAB_AVATAR, mouseX, mouseY);

        if (activeTab == TAB_LOCAL || activeTab == TAB_AVATAR) {
            drawButton(g, x + 262, y + 44, 15, 15, "<", 0xFF1E293B, 0xFF334155, 0xFF38BDF8, mouseX, mouseY);
            drawButton(g, x + 279, y + 44, 15, 15, ">", 0xFF1E293B, 0xFF334155, 0xFF38BDF8, mouseX, mouseY);
            drawButton(g, x + 296, y + 44, 44, 15, "Load", 0xFF0E7490, 0xFF0891B2, 0xFF67E8F9, mouseX, mouseY);
        } else {
            drawButton(g, x + 262, y + 44, 78, 15, "Preview", 0xFF0E7490, 0xFF0891B2, 0xFF67E8F9, mouseX, mouseY);
        }

        if (activeTab != TAB_AVATAR) {
            drawToggle(g, x + 222, y + 64, 58, 15, slimModel ? "Slim Arms" : "Classic", slimModel, mouseX, mouseY);
        }
        drawToggle(g, x + 283, y + 64, 57, 15, menu.isBabyMode() ? "[x] Baby" : "[ ] Baby", menu.isBabyMode(), mouseX, mouseY);

        drawResourceBars(g, x + 96, y + 83, 244, mouseX, mouseY);

        g.fill(x + 96, y + 123, x + 340, y + 151, 0xFF060B14);
        g.outline(x + 96, y + 123, 244, 28, 0xFF1E293B);

        CloneVatStage stage = menu.stage();
        if (stage.isBusy()) {
            drawProgressBar(g, x + 102, y + 128, 232, 18, menu.progressPercent(), stage.displayText());
        } else {
            boolean needsOnline = activeTab != TAB_LOCAL && activeTab != TAB_AVATAR;
            boolean sourceReady = activeTab == TAB_AVATAR ? selectedAvatar != null : skinFetchedOk;
            boolean canReplicate = stage == CloneVatStage.IDLE
                    && sourceReady
                    && menu.isFormed()
                    && menu.hasAllResources()
                    && (!needsOnline || uplinkOk);
            int repBg = canReplicate ? 0xFF065F46 : 0xFF1E293B;
            int repHov = canReplicate ? 0xFF047857 : 0xFF1E293B;
            int repBorder = canReplicate ? 0xFF34D399 : 0xFF334155;
            drawButton(g, x + 102, y + 128, 136, 18, "Replicate", repBg, repHov, repBorder, mouseX, mouseY);
            if (!canReplicate && inRect(mouseX, mouseY, x + 102, y + 128, 136, 18)) {
                String missingSourceTip = activeTab == TAB_AVATAR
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
            drawButton(g, x + 244, y + 128, 90, 18, "Lyse", lyseBg, lyseHov, lyseBorder, mouseX, mouseY);
            if (inRect(mouseX, mouseY, x + 244, y + 128, 90, 18)) {
                String tip = canLyse
                        ? "Dissolve the suspended clone via cyan Lysis Ring"
                        : "Available when a clone is suspended in the chamber";
                g.setComponentTooltipForNextFrame(this.font, List.of(Component.literal(tip)), mouseX, mouseY);
            }
        }

        drawPlayerInventoryGrid(g, x + 93, y + 157);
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
        if (activeTab == TAB_AVATAR) {
            g.centeredText(this.font, "Avatar", cx, y + 36, 0xFF67E8F9);
            String avatarLabel = selectedAvatar != null ? selectedAvatar.ref().displayLabel() : "None";
            g.centeredText(this.font, fit(avatarLabel, w - 8), cx, y + 50, selectedAvatar != null ? 0xFF4ADE80 : 0xFF94A3B8);
        } else {
            Identifier fallbackSkin = slimModel ? DEFAULT_SLIM_SKIN : DEFAULT_WIDE_SKIN;
            Identifier skinTex = previewSkinKey.isEmpty()
                    ? fallbackSkin
                    : Objects.requireNonNullElse(ClientDisguiseCache.getOrDownloadSkinTexture(previewSkinKey), fallbackSkin);
            ensureSkinModels();
            boolean useSlim = previewSkinKey.isEmpty() ? slimModel : previewSlim;
            if (skinModels instanceof SkinModelPair.Loaded loaded) {
                Model.Simple model = loaded.pick(useSlim);
                float scale = (menu.isBabyMode() ? 0.68f : 0.94f) * 84.0f / 2.125f;
                g.skin(model, skinTex, scale, skinRotX, skinRotY, SKIN_PIVOT_Y_OFFSET, x + 4, y + 4, x + w - 4, y + 92);
            }
        }
        if (previewLoading) {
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
        int bg = statusIsError ? 0xFF450A0A : 0xFF09101D;
        int border = statusIsError ? 0xFFF87171 : 0xFF1E293B;
        int textCol = statusIsError ? 0xFFFCA5A5 : 0xFF94A3B8;
        g.fill(x, y, x + w, y + h, bg);
        g.outline(x, y, w, h, border);
        String msg = statusMessage.isEmpty()
                ? "Add Bones, Raw Meat, Blood, Water, and 16 Empty Vials."
                : statusMessage;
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

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int mx = (int) event.x();
        int my = (int) event.y();
        int x = leftPos;
        int y = topPos;

        if (inRect(mx, my, x + 8, y + 24, 82, 98)) {
            draggingSkin = true;
            lastDragMouseX = event.x();
            lastDragMouseY = event.y();
            return true;
        }
        if (inRect(mx, my, x + 96, y + 24, 59, 16)) {
            activeTab = TAB_MOJANG;
            skinFetchedOk = false;
            updateInputHint();
            saveDraft();
            return true;
        }
        if (inRect(mx, my, x + 157, y + 24, 59, 16)) {
            activeTab = TAB_URL;
            skinFetchedOk = false;
            updateInputHint();
            saveDraft();
            return true;
        }
        if (inRect(mx, my, x + 218, y + 24, 59, 16)) {
            activeTab = TAB_LOCAL;
            skinFetchedOk = false;
            scanLocalSkinsFolder();
            updateInputHint();
            saveDraft();
            return true;
        }
        if (inRect(mx, my, x + 279, y + 24, 61, 16)) {
            activeTab = TAB_AVATAR;
            skinFetchedOk = false;
            selectedAvatar = null;
            scanLocalAvatars();
            updateInputHint();
            saveDraft();
            return true;
        }
        if (activeTab == TAB_LOCAL) {
            if (inRect(mx, my, x + 262, y + 44, 15, 15)) {
                cycleLocalSkin(-1);
                return true;
            }
            if (inRect(mx, my, x + 279, y + 44, 15, 15)) {
                cycleLocalSkin(1);
                return true;
            }
            if (inRect(mx, my, x + 296, y + 44, 44, 15)) {
                triggerPreviewFetch();
                return true;
            }
        } else if (activeTab == TAB_AVATAR) {
            if (inRect(mx, my, x + 262, y + 44, 15, 15)) {
                cycleLocalAvatar(-1);
                return true;
            }
            if (inRect(mx, my, x + 279, y + 44, 15, 15)) {
                cycleLocalAvatar(1);
                return true;
            }
            if (inRect(mx, my, x + 296, y + 44, 44, 15)) {
                triggerPreviewFetch();
                return true;
            }
        } else if (inRect(mx, my, x + 262, y + 44, 78, 15)) {
            triggerPreviewFetch();
            return true;
        }
        if (activeTab != TAB_AVATAR && inRect(mx, my, x + 222, y + 64, 58, 15)) {
            slimModel = !slimModel;
            previewSlim = slimModel;
            saveDraft();
            return true;
        }
        if (inRect(mx, my, x + 283, y + 64, 57, 15)) {
            ClientPlayNetworking.send(new CloneVatActionPayload(menu.vatPos(), CloneVatActionPayload.Action.TOGGLE_BABY_MODE));
            return true;
        }
        if (inRect(mx, my, x + 8, y + 162, 25, 15)) {
            ClientPlayNetworking.send(new CloneVatActionPayload(menu.vatPos(), CloneVatActionPayload.Action.ROTATE_CCW));
            return true;
        }
        if (inRect(mx, my, x + 35, y + 162, 25, 15)) {
            ClientPlayNetworking.send(new CloneVatActionPayload(menu.vatPos(), CloneVatActionPayload.Action.ROTATE_CW));
            return true;
        }
        if (inRect(mx, my, x + 62, y + 162, 28, 15)) {
            ClientPlayNetworking.send(new CloneVatActionPayload(menu.vatPos(), CloneVatActionPayload.Action.TOGGLE_AUTO_SPIN));
            return true;
        }
        if (!menu.stage().isBusy()) {
            if (inRect(mx, my, x + 102, y + 128, 136, 18)) {
                boolean needsOnline = activeTab != TAB_LOCAL && activeTab != TAB_AVATAR;
                boolean sourceReady = activeTab == TAB_AVATAR ? selectedAvatar != null : skinFetchedOk;
                boolean canReplicate = menu.stage() == CloneVatStage.IDLE
                        && sourceReady
                        && menu.isFormed()
                        && menu.hasAllResources()
                        && (!needsOnline || menu.isUplinkOnline());
                if (canReplicate) {
                    triggerSynthesize();
                }
                return true;
            }
            if (inRect(mx, my, x + 244, y + 128, 90, 18)) {
                if (menu.stage() == CloneVatStage.COMPLETE && menu.isFormed()) {
                    ClientPlayNetworking.send(new CloneVatActionPayload(menu.vatPos(), CloneVatActionPayload.Action.LYSE));
                }
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    private void cycleLocalSkin(int delta) {
        if (discoveredLocalSkins.isEmpty()) {
            scanLocalSkinsFolder();
        }
        if (discoveredLocalSkins.isEmpty() || !inputBox.isMounted()) {
            statusIsError = true;
            statusMessage = "No PNG files found in your biosplice_skins folder.";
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
        if (discoveredAvatars.isEmpty() || inputBox == null) {
            statusIsError = true;
            statusMessage = FiguraCompatBootstrap.isAvatarRuntimeModLoaded()
                    ? "No local avatars found."
                    : "Figura not installed.";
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
            if (activeTab == TAB_MOJANG) {
                box.setHint(Component.literal("Player name"));
            } else if (activeTab == TAB_URL) {
                box.setHint(Component.literal("Skin link (https://...)"));
            } else if (activeTab == TAB_AVATAR) {
                if (!discoveredAvatars.isEmpty() && box.getValue().isBlank()) {
                    LocalAvatarDiscovery.DiscoveredAvatar first = discoveredAvatars.get(Math.floorMod(avatarIndex, discoveredAvatars.size()));
                    box.setValue(first.ref().displayLabel());
                }
                box.setHint(Component.literal("Local avatar"));
            } else {
                if (!discoveredLocalSkins.isEmpty() && box.getValue().isBlank()) {
                    Path p = discoveredLocalSkins.get(Math.floorMod(localFileIndex, discoveredLocalSkins.size()));
                    box.setValue(p.getFileName().toString());
                }
                box.setHint(Component.literal("Saved skin file"));
            }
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
            statusIsError = true;
            statusMessage = "Type a player name, paste a skin link, or pick a file first.";
            return;
        }
        statusIsError = false;
        previewLoading = true;
        if (activeTab == TAB_MOJANG) {
            statusMessage = "Looking up player skin...";
            MojangProfileResolver.resolveByUsernameAsync(raw).whenComplete((resolved, err) -> {
                Minecraft.getInstance().execute(() -> {
                    previewLoading = false;
                    if (err != null) {
                        skinFetchedOk = false;
                        statusIsError = true;
                        statusMessage = unwrapError(err);
                        saveDraft();
                        return;
                    }
                    previewSkinKey = resolved.skinUrl();
                    previewSlim = resolved.slim();
                    slimModel = resolved.slim();
                    skinFetchedOk = true;
                    subjectBox.setValue(SubjectName.sanitize(resolved.canonicalName()).wireValue());
                    statusIsError = false;
                    statusMessage = "Loaded skin for " + resolved.canonicalName() + ".";
                    saveDraft();
                });
            });
        } else if (activeTab == TAB_URL) {
            try {
                String valid = MojangProfileResolver.validateSkinUrl(raw);
                previewSkinKey = valid;
                previewSlim = slimModel;
                skinFetchedOk = true;
                previewLoading = false;
                statusMessage = "Skin link ready.";
                saveDraft();
            } catch (IllegalArgumentException ex) {
                skinFetchedOk = false;
                previewLoading = false;
                statusIsError = true;
                statusMessage = "Invalid skin link: " + ex.getMessage();
                saveDraft();
            }
        } else if (activeTab == TAB_AVATAR) {
            scanLocalAvatars();
            LocalAvatarDiscovery.DiscoveredAvatar match = null;
            for (LocalAvatarDiscovery.DiscoveredAvatar entry : discoveredAvatars) {
                if (entry.ref().displayLabel().equalsIgnoreCase(raw) || entry.ref().canonicalKey().equalsIgnoreCase(raw)) {
                    match = entry;
                    break;
                }
            }
            previewLoading = false;
            if (match == null) {
                selectedAvatar = null;
                skinFetchedOk = false;
                statusIsError = true;
                statusMessage = FiguraCompatBootstrap.isAvatarRuntimeModLoaded()
                        ? "Local avatar not found."
                        : "Figura not installed.";
                saveDraft();
                return;
            }
            selectedAvatar = match;
            skinFetchedOk = true;
            if (subjectBox != null && subjectBox.getValue().isBlank()) {
                subjectBox.setValue(SubjectName.sanitize(match.ref().displayLabel()).wireValue());
            }
            statusIsError = false;
            statusMessage = "Loaded " + match.ref().displayLabel() + ".";
            saveDraft();
        } else {
            Minecraft mc = Minecraft.getInstance();
            Path baseDir = mc.gameDirectory.toPath().resolve("biosplice_skins").toAbsolutePath().normalize();
            Path target = baseDir.resolve(raw).normalize();
            if (!target.startsWith(baseDir) || !Files.isRegularFile(target)) {
                skinFetchedOk = false;
                previewLoading = false;
                statusIsError = true;
                statusMessage = "Skin file not found in biosplice_skins.";
                saveDraft();
                return;
            }
            try {
                byte[] bytes = Files.readAllBytes(target);
                SkinPngSanitizer.SanitizedSkin sanitized = SkinPngSanitizer.sanitize(bytes);
                loadedLocalPng = sanitized.cleanPng();
                previewSkinKey = sanitized.localKey();
                previewSlim = slimModel;
                skinFetchedOk = true;
                ClientDisguiseCache.registerLocalSkinBytes(previewSkinKey, loadedLocalPng);
                previewLoading = false;
                statusIsError = false;
                statusMessage = "Loaded " + target.getFileName() + ".";
                saveDraft();
            } catch (Exception ex) {
                skinFetchedOk = false;
                previewLoading = false;
                statusIsError = true;
                statusMessage = "Could not read skin file: " + ex.getMessage();
                saveDraft();
            }
        }
    }

    private void triggerSynthesize() {
        String rawInput = inputBox.trimmedOrEmpty();
        String subject = SubjectName.sanitize(subjectBox.valueOrEmpty()).wireValue();
        SynthesizeMode mode = switch (activeTab) {
            case TAB_URL -> SynthesizeMode.URL;
            case TAB_LOCAL -> SynthesizeMode.LOCAL;
            case TAB_AVATAR -> SynthesizeMode.AVATAR;
            default -> SynthesizeMode.MOJANG;
        };
        byte[] bytes = mode == SynthesizeMode.LOCAL ? loadedLocalPng : new byte[0];
        Optional<AvatarTarget> avatarTarget = mode == SynthesizeMode.AVATAR && selectedAvatar != null
                ? Optional.of(AvatarTarget.of(selectedAvatar.ref()))
                : Optional.empty();
        ClientPlayNetworking.send(new CloneVatSynthesizePayload(
                menu.vatPos(), mode, rawInput, subject, slimModel, menu.isBabyMode(), bytes, avatarTarget
        ));
    }

    private void syncServerStatus() {
        GlobalBioLinkStatusPayload payload = ClientDisguiseCache.lastBioLinkStatus();
        if (payload == null || !payload.pos().equals(menu.vatPos())) {
            return;
        }
        statusIsError = !payload.success();
        statusMessage = payload.message();
        if (payload.success() && !payload.resolvedSkinSource().isEmpty()) {
            previewSkinKey = payload.resolvedSkinSource();
            previewSlim = payload.resolvedSlim();
        }
        ClientDisguiseCache.clearBioLinkStatus();
    }

    private static String unwrapError(Throwable t) {
        Throwable cur = t;
        while (cur instanceof CompletionException && cur.getCause() != null) {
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
}

package dev.biosplice.client.screen;

import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;
import dev.biosplice.block.BioLinkStatus;
import dev.biosplice.client.identity.ClientDisguiseCache;
import dev.biosplice.identity.MojangProfileResolver;
import dev.biosplice.identity.SkinPngSanitizer;
import dev.biosplice.menu.DnaReconfiguratorMenu;
import dev.biosplice.network.GlobalBioLinkStatusPayload;
import dev.biosplice.network.GlobalBioLinkSynthesizePayload;
import dev.biosplice.network.SynthesizeMode;
import dev.biosplice.type.SubjectName;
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
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.stream.Stream;

@SuppressWarnings("NullAway.Init")
public class GlobalBioLinkScreen extends AbstractContainerScreen<DnaReconfiguratorMenu> {
    private static final int TAB_MOJANG = 0;
    private static final int TAB_URL = 1;
    private static final int TAB_LOCAL = 2;

    private static final float DEFAULT_ROT_X = -5.0f;
    private static final float DEFAULT_ROT_Y = 30.0f;
    private static final float MIN_ROT_X = -50.0f;
    private static final float MAX_ROT_X = 50.0f;
    private static final float SKIN_PIVOT_Y_OFFSET = -1.0625f;
    private static final int MAX_SAVED_POSITIONS = 64;

    private record SequencerCacheKey(String dimension, BlockPos pos) {
    }

    private record SequencerUiState(
            int activeTab,
            String inputValue,
            String subjectValue,
            boolean slimModel,
            String previewSkinKey,
            boolean previewSlim,
            byte[] loadedLocalPng,
            float rotationX,
            float rotationY
    ) {
    }

    private static final Map<SequencerCacheKey, SequencerUiState> LAST_STATE_BY_POS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<SequencerCacheKey, SequencerUiState> eldest) {
            return size() > MAX_SAVED_POSITIONS;
        }
    };

    public static void clearCachedState() {
        LAST_STATE_BY_POS.clear();
    }

    private SequencerCacheKey cacheKey() {
        Minecraft mc = Minecraft.getInstance();
        String dim = mc != null && mc.level != null ? mc.level.dimension().identifier().toString() : "default";
        return new SequencerCacheKey(dim, menu.reconfiguratorPos().immutable());
    }

    private int activeTab = TAB_MOJANG;
    private boolean slimModel = false;

    private EditBox inputBox;
    private EditBox subjectBox;

    private String previewSkinKey = "";
    private boolean previewSlim = false;
    private byte[] loadedLocalPng = new byte[0];

    private float skinRotX = DEFAULT_ROT_X;
    private float skinRotY = DEFAULT_ROT_Y;
    private boolean draggingSkin = false;
    private double lastDragMouseX = 0.0;
    private double lastDragMouseY = 0.0;
    private boolean stateRestored = false;
    private boolean screenClosed = false;
    private SequencerCacheKey openCacheKey;

    private Model.Simple wideSkinModel;
    private Model.Simple slimSkinModel;

    private String statusMessage = "";
    private boolean statusIsError = false;
    private boolean previewLoading = false;

    private final List<Path> discoveredLocalSkins = new ArrayList<>();
    private int localFileIndex = 0;

    public GlobalBioLinkScreen(DnaReconfiguratorMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 340, 250);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    protected void init() {
        super.init();
        ClientDisguiseCache.clearBioLinkStatus();
        scanLocalSkinsFolder();

        String prevInput = inputBox != null ? inputBox.getValue() : "";
        String prevSubject = subjectBox != null ? subjectBox.getValue() : "";

        if (openCacheKey == null) {
            openCacheKey = cacheKey();
        }
        if (!stateRestored) {
            SequencerUiState saved = LAST_STATE_BY_POS.get(openCacheKey);
            if (saved != null) {
                activeTab = saved.activeTab();
                slimModel = saved.slimModel();
                previewSkinKey = saved.previewSkinKey();
                previewSlim = saved.previewSlim();
                loadedLocalPng = saved.loadedLocalPng();
                skinRotX = Mth.clamp(saved.rotationX(), MIN_ROT_X, MAX_ROT_X);
                skinRotY = saved.rotationY();
                prevInput = saved.inputValue();
                prevSubject = saved.subjectValue();
                if (loadedLocalPng.length > 0 && !previewSkinKey.isEmpty()) {
                    ClientDisguiseCache.registerLocalSkinBytes(previewSkinKey, loadedLocalPng);
                }
            }
            stateRestored = true;
        }

        ensureSkinModels();

        inputBox = new EditBox(this.font, leftPos + 118, topPos + 50, 152, 16, Component.literal("Skin Source"));
        inputBox.setMaxLength(1024);
        inputBox.setValue(prevInput);
        inputBox.setResponder(v -> saveUiState());
        addRenderableWidget(inputBox);

        subjectBox = new EditBox(this.font, leftPos + 166, topPos + 96, 160, 16, Component.literal("Subject Name"));
        subjectBox.setMaxLength(SubjectName.MAX_LENGTH);
        subjectBox.setValue(SubjectName.sanitize(prevSubject).wireValue());
        subjectBox.setHint(Component.literal("Rename Subject"));
        subjectBox.setResponder(v -> {
            if (!SubjectName.isAllowedInput(v)) {
                int cursor = Math.max(0, Math.min(subjectBox.getCursorPosition(), v.length()));
                String clean = SubjectName.filterPreservingSpaces(v);
                int nextCursor = Math.min(SubjectName.filterPreservingSpaces(v.substring(0, cursor)).length(), clean.length());
                subjectBox.setValue(clean);
                subjectBox.setCursorPosition(nextCursor);
                return;
            }
            saveUiState();
        });
        addRenderableWidget(subjectBox);

        updateInputHint();
    }

    private void ensureSkinModels() {
        if (wideSkinModel != null && slimSkinModel != null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getEntityModels() != null) {
            wideSkinModel = new Model.Simple(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER), RenderTypes::entityTranslucent);
            slimSkinModel = new Model.Simple(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM), RenderTypes::entityTranslucent);
        }
    }

    private void saveUiState() {
        SequencerCacheKey key = openCacheKey != null ? openCacheKey : cacheKey();
        String currentInput = inputBox != null ? inputBox.getValue() : "";
        String currentSubject = subjectBox != null ? subjectBox.getValue() : "";
        LAST_STATE_BY_POS.put(
                key,
                new SequencerUiState(
                        activeTab,
                        currentInput,
                        currentSubject,
                        slimModel,
                        previewSkinKey,
                        previewSlim,
                        loadedLocalPng,
                        skinRotX,
                        skinRotY
                )
        );
    }

    @Override
    public void removed() {
        screenClosed = true;
        saveUiState();
        super.removed();
    }

    private void updateInputHint() {
        if (inputBox == null) {
            return;
        }
        switch (activeTab) {
            case TAB_MOJANG -> inputBox.setHint(Component.literal("Mojang username..."));
            case TAB_URL -> inputBox.setHint(Component.literal("https://...skin.png"));
            case TAB_LOCAL -> inputBox.setHint(Component.literal("filename.png or path"));
        }
    }

    private Path skinsDirectory() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("biosplice").resolve("skins");
    }

    private void scanLocalSkinsFolder() {
        discoveredLocalSkins.clear();
        try {
            Path dir = skinsDirectory();
            Files.createDirectories(dir);
            try (Stream<Path> stream = Files.list(dir)) {
                stream.filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().toLowerCase().endsWith(".png"))
                        .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase()))
                        .forEach(discoveredLocalSkins::add);
            }
        } catch (Exception ignored) {
        }
        if (localFileIndex >= discoveredLocalSkins.size()) {
            localFileIndex = 0;
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        syncServerStatus();

        int x = leftPos;
        int y = topPos;

        g.fill(x, y, x + imageWidth, y + imageHeight, 0xF50B1220);
        g.outline(x, y, imageWidth, imageHeight, 0xFF22D3EE);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + 22, 0xFF0F1C2E);
        g.fill(x + 1, y + 22, x + imageWidth - 1, y + 23, 0xFF164E63);

        g.text(this.font, "Global Bio-Link Sequencer", x + 10, y + 7, 0xFF67E8F9);

        BioLinkStatus status = menu.assemblyStatus();
        boolean validAssembly = status.isValid();
        String asmText = status.displayText();
        int pillColor = validAssembly ? 0xFF065F46 : 0xFF7F1D1D;
        int pillBorder = validAssembly ? 0xFF34D399 : 0xFFF87171;
        int pillW = Math.min(155, this.font.width(asmText) + 12);
        int pillX = x + imageWidth - pillW - 8;
        g.fill(pillX, y + 4, pillX + pillW, y + 18, pillColor);
        g.outline(pillX, y + 4, pillW, 14, pillBorder);
        g.centeredText(this.font, fit(asmText, pillW - 6), pillX + pillW / 2, y + 7, 0xFFFFFFFF);

        drawSkinPreviewPanel(g, x + 10, y + 28, 98, 128);

        int tabY = y + 28;
        int tabW = 68;
        drawTab(g, x + 116, tabY, tabW, 17, "Mojang DB", activeTab == TAB_MOJANG, mouseX, mouseY);
        drawTab(g, x + 186, tabY, tabW, 17, "Skin URL", activeTab == TAB_URL, mouseX, mouseY);
        drawTab(g, x + 256, tabY, 72, 17, "Local PNG", activeTab == TAB_LOCAL, mouseX, mouseY);

        String previewBtnLabel = activeTab == TAB_LOCAL ? "Load" : (activeTab == TAB_URL ? "Check" : "Fetch");
        drawButton(g, x + 274, y + 50, 52, 16, previewBtnLabel, 0xFF0E7490, 0xFF0891B2, 0xFF67E8F9, mouseX, mouseY);

        if (activeTab == TAB_MOJANG) {
            g.text(this.font, "Arm model: Auto", x + 118, y + 74, 0xFF64748B);
        } else if (activeTab == TAB_URL) {
            g.text(this.font, "Model:", x + 118, y + 74, 0xFFCBD5E1);
            drawToggle(g, x + 158, y + 70, 80, 16, "Classic", !slimModel, mouseX, mouseY);
            drawToggle(g, x + 244, y + 70, 82, 16, "Slim", slimModel, mouseX, mouseY);
        } else {
            drawToggle(g, x + 118, y + 70, 44, 16, "Classic", !slimModel, mouseX, mouseY);
            drawToggle(g, x + 165, y + 70, 34, 16, "Slim", slimModel, mouseX, mouseY);
            drawButton(g, x + 202, y + 70, 58, 16, "Folder", 0xFF0E7490, 0xFF0891B2, 0xFF38BDF8, mouseX, mouseY);
            String folderBtn = discoveredLocalSkins.isEmpty() ? "Rescan" : ("File " + (localFileIndex + 1) + "/" + discoveredLocalSkins.size());
            drawButton(g, x + 263, y + 70, 63, 16, folderBtn, 0xFF1E293B, 0xFF334155, 0xFF94A3B8, mouseX, mouseY);
        }

        g.text(this.font, "Subject:", x + 118, y + 100, 0xFFE2E8F0);

        drawSlotFrame(g, x + 117, y + 121);
        drawSlotFrame(g, x + 138, y + 121);
        drawSlotFrame(g, x + 307, y + 121);

        int barX = x + 160;
        int barY = y + 121;
        int barW = 143;
        int barH = 18;
        if (menu.isSynthesizing()) {
            g.fill(barX, barY, barX + barW, barY + barH, 0xFF0F172A);
            g.outline(barX, barY, barW, barH, 0xFF38BDF8);
            int fillW = (barW - 2) * menu.triturationPercent() / 100;
            if (fillW > 0) {
                g.fill(barX + 1, barY + 1, barX + 1 + fillW, barY + barH - 1, 0xFF0284C7);
            }
            g.centeredText(this.font, "Triturating " + menu.triturationPercent() + "%", barX + barW / 2, barY + 5, 0xFFFFFFFF);
        } else {
            boolean ready = validAssembly && menu.reconstructionPercent() >= 100
                    && menu.hasInputVial() && !menu.hasOutputVial();
            int bg = ready ? 0xFF047857 : 0xFF1E293B;
            int hov = ready ? 0xFF059669 : 0xFF334155;
            int border = ready ? 0xFF34D399 : 0xFF475569;
            drawButton(g, barX, barY, barW, barH, "Synthesize DNA Vial", bg, hov, border, mouseX, mouseY);
        }

        drawStatusBanner(g, x + 116, y + 143, 212, 16);
        drawPlayerInventoryGrid(g, x + 88, y + 165);
    }

    private void drawSkinPreviewPanel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xFF09101D);
        g.outline(x, y, w, h, statusIsError ? 0xFFF87171 : (draggingSkin ? 0xFF38BDF8 : 0xFF1E3A5F));

        Identifier skinTex = previewSkinKey.isEmpty() ? null : ClientDisguiseCache.getOrDownloadSkinTexture(previewSkinKey);
        String dlErr = previewSkinKey.isEmpty() ? null : ClientDisguiseCache.getDownloadError(previewSkinKey);
        if (dlErr != null && !statusIsError) {
            statusIsError = true;
            statusMessage = SkinPngSanitizer.INVALID_DNA_MESSAGE;
        }

        int cx = x + w / 2;
        ensureSkinModels();
        Model.Simple model = previewSlim ? slimSkinModel : wideSkinModel;
        if (skinTex != null && model != null) {
            int previewX0 = x + 2;
            int previewY0 = y + 3;
            int previewX1 = x + w - 2;
            int previewY1 = y + 83;
            float scale = 0.97f * (previewY1 - previewY0) / 2.125f;
            g.skin(model, skinTex, scale, skinRotX, skinRotY, SKIN_PIVOT_Y_OFFSET, previewX0, previewY0, previewX1, previewY1);
            g.centeredText(this.font, "Drag 3D", cx, y + 76, 0x9964748B);
        } else {
            g.fill(cx - 10, y + 12, cx + 10, y + 32, 0xFF1E293B);
            g.fill(cx - 12, y + 34, cx + 12, y + 60, 0xFF1E293B);
            g.fill(cx - 10, y + 62, cx - 2, y + 84, 0xFF1E293B);
            g.fill(cx + 2, y + 62, cx + 10, y + 84, 0xFF1E293B);
            String label = statusIsError ? "INVALID DNA" : (previewLoading ? "SCANNING..." : "NO SKIN");
            int col = statusIsError ? 0xFFF87171 : (previewLoading ? 0xFF38BDF8 : 0xFF64748B);
            g.centeredText(this.font, label, cx, y + 44, col);
        }

        String displaySubject = subjectBox != null && !subjectBox.getValue().trim().isEmpty()
                ? subjectBox.getValue().trim()
                : "Subject";
        g.centeredText(this.font, fit(displaySubject, w - 8), cx, y + 88, 0xFF7DD3FC);

        int recon = Math.max(0, Math.min(100, menu.reconstructionPercent()));
        int barX = x + 6;
        int barY = y + 102;
        int barW = w - 12;
        int barH = 12;
        g.fill(barX, barY, barX + barW, barY + barH, 0xFF111827);
        g.outline(barX, barY, barW, barH, recon >= 100 ? 0xFF34D399 : 0xFF475569);
        int fill = (barW - 2) * recon / 100;
        if (fill > 0) {
            int col = recon >= 100 ? 0xFF10B981 : (recon >= 50 ? 0xFFF59E0B : 0xFFEF4444);
            g.fill(barX + 1, barY + 1, barX + 1 + fill, barY + barH - 1, col);
        }
        g.centeredText(this.font, "DNA " + recon + "%", cx, barY + 2, 0xFFFFFFFF);
        g.centeredText(this.font, recon >= 100 ? "Biomass Ready" : "Grind Raw Meat", cx, y + 116, recon >= 100 ? 0xFF4ADE80 : 0xFF94A3B8);
    }

    private void drawStatusBanner(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        int bg = statusIsError ? 0xFF450A0A : 0xFF09101D;
        int border = statusIsError ? 0xFFF87171 : 0xFF1E293B;
        int textCol = statusIsError ? 0xFFFCA5A5 : 0xFF94A3B8;
        g.fill(x, y, x + w, y + h, bg);
        g.outline(x, y, w, h, border);
        String msg = statusMessage.isEmpty()
                ? "Add raw meat (or Grinder) + Empty Vial."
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
        int bg = selected ? 0xFF0E7490 : (hov ? 0xFF162436 : 0xFF0F172A);
        int border = selected ? 0xFF67E8F9 : 0xFF1E293B;
        g.fill(x, y, x + w, y + h, bg);
        g.outline(x, y, w, h, border);
        g.centeredText(this.font, label, x + w / 2, y + 5, selected ? 0xFFFFFFFF : 0xFFCBD5E1);
    }

    private void drawToggle(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean selected, int mx, int my) {
        boolean hov = inRect(mx, my, x, y, w, h);
        int bg = selected ? 0xFF155E75 : (hov ? 0xFF1E293B : 0xFF0F172A);
        int border = selected ? 0xFF22D3EE : 0xFF334155;
        g.fill(x, y, x + w, y + h, bg);
        g.outline(x, y, w, h, border);
        g.centeredText(this.font, label, x + w / 2, y + 4, selected ? 0xFFFFFFFF : 0xFF94A3B8);
    }

    private void drawButton(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int bg, int hoverBg, int border, int mx, int my) {
        boolean hov = inRect(mx, my, x, y, w, h);
        g.fill(x, y, x + w, y + h, hov ? hoverBg : bg);
        g.outline(x, y, w, h, border);
        g.centeredText(this.font, label, x + w / 2, y + (h - 8) / 2, 0xFFFFFFFF);
    }

    private void syncServerStatus() {
        GlobalBioLinkStatusPayload payload = ClientDisguiseCache.lastBioLinkStatus();
        if (payload == null) {
            return;
        }
        if (payload.pos().equals(menu.reconfiguratorPos())) {
            statusIsError = !payload.success();
            statusMessage = payload.message();
            if (payload.success() && !payload.resolvedSkinSource().isEmpty()) {
                previewSkinKey = payload.resolvedSkinSource();
                previewSlim = payload.resolvedSlim();
                if (subjectBox != null && subjectBox.getValue().trim().isEmpty() && !payload.resolvedName().isEmpty()) {
                    subjectBox.setValue(SubjectName.sanitize(payload.resolvedName()).wireValue());
                }
                saveUiState();
            }
            ClientDisguiseCache.clearBioLinkStatus();
        }
    }

    private void triggerPreview() {
        String raw = inputBox != null ? inputBox.getValue().trim() : "";
        if (raw.isEmpty()) {
            setError("Enter a source before previewing.");
            return;
        }
        if (activeTab == TAB_MOJANG) {
            if (!MojangProfileResolver.isValidUsername(raw)) {
                setError(SkinPngSanitizer.INVALID_DNA_MESSAGE + " (Invalid username)");
                return;
            }
            previewLoading = true;
            statusIsError = false;
            statusMessage = "Querying Mojang database for " + raw + "...";
            MojangProfileResolver.resolveByUsernameAsync(raw).whenComplete((resolved, throwable) ->
                    Minecraft.getInstance().execute(() -> {
                        previewLoading = false;
                        if (screenClosed) {
                            return;
                        }
                        if (throwable != null) {
                            Throwable cause = throwable instanceof CompletionException && throwable.getCause() != null
                                    ? throwable.getCause()
                                    : throwable;
                            previewSkinKey = "";
                            setError(SkinPngSanitizer.INVALID_DNA_MESSAGE + " (" + cause.getMessage() + ")");
                            saveUiState();
                            return;
                        }
                        previewSkinKey = resolved.skinUrl();
                        previewSlim = resolved.slim();
                        statusIsError = false;
                        statusMessage = "Loaded Mojang DNA: " + resolved.canonicalName();
                        if (subjectBox != null) {
                            subjectBox.setValue(SubjectName.sanitize(resolved.canonicalName()).wireValue());
                        }
                        ClientDisguiseCache.getOrDownloadSkinTexture(resolved.skinUrl());
                        saveUiState();
                    }));
        } else if (activeTab == TAB_URL) {
            try {
                String validated = MojangProfileResolver.validateSkinUrl(raw);
                previewSkinKey = validated;
                previewSlim = slimModel;
                statusIsError = false;
                statusMessage = "Validating remote skin PNG...";
                ClientDisguiseCache.getOrDownloadSkinTexture(validated);
                saveUiState();
            } catch (IllegalArgumentException ex) {
                previewSkinKey = "";
                setError(SkinPngSanitizer.INVALID_DNA_MESSAGE + " (" + ex.getMessage() + ")");
                saveUiState();
            }
        } else {
            loadLocalSkinFile(raw);
        }
    }

    private boolean loadLocalSkinFile(String rawPath) {
        try {
            Path baseDir = skinsDirectory().toAbsolutePath().normalize();
            Path p = Path.of(rawPath);
            if (!p.isAbsolute()) {
                p = baseDir.resolve(rawPath).normalize();
                if (!p.startsWith(baseDir)) {
                    previewSkinKey = "";
                    loadedLocalPng = new byte[0];
                    setError(SkinPngSanitizer.INVALID_DNA_MESSAGE + " (Invalid relative path)");
                    saveUiState();
                    return false;
                }
            }
            if (!Files.isRegularFile(p)) {
                previewSkinKey = "";
                loadedLocalPng = new byte[0];
                setError(SkinPngSanitizer.INVALID_DNA_MESSAGE + " (File not found)");
                saveUiState();
                return false;
            }
            long size = Files.size(p);
            if (size <= 0 || size > SkinPngSanitizer.MAX_INPUT_BYTES) {
                previewSkinKey = "";
                loadedLocalPng = new byte[0];
                setError(SkinPngSanitizer.INVALID_DNA_MESSAGE + " (Exceeds 256 KB)");
                saveUiState();
                return false;
            }
            byte[] rawBytes = Files.readAllBytes(p);
            SkinPngSanitizer.SanitizedSkin sanitized = SkinPngSanitizer.sanitize(rawBytes);
            loadedLocalPng = sanitized.cleanPng();
            previewSkinKey = sanitized.localKey();
            previewSlim = slimModel;
            ClientDisguiseCache.registerLocalSkinBytes(sanitized.localKey(), sanitized.cleanPng());
            if (subjectBox != null && subjectBox.getValue().trim().isEmpty()) {
                String fileName = p.getFileName().toString();
                if (fileName.toLowerCase().endsWith(".png")) {
                    fileName = fileName.substring(0, fileName.length() - 4);
                }
                subjectBox.setValue(SubjectName.sanitize(fileName).wireValue());
            }
            statusIsError = false;
            statusMessage = "Sanitized local PNG (" + sanitized.width() + "x" + sanitized.height() + "). Ready.";
            saveUiState();
            return true;
        } catch (Exception ex) {
            previewSkinKey = "";
            loadedLocalPng = new byte[0];
            setError(ex.getMessage() != null ? ex.getMessage() : SkinPngSanitizer.INVALID_DNA_MESSAGE);
            saveUiState();
            return false;
        }
    }

    private void triggerSynthesize() {
        String rawInput = inputBox != null ? inputBox.getValue().trim() : "";
        String subject = subjectBox != null ? SubjectName.sanitize(subjectBox.getValue()).wireValue() : "";

        if (activeTab == TAB_LOCAL) {
            if (loadedLocalPng.length == 0 && !rawInput.isEmpty()) {
                if (!loadLocalSkinFile(rawInput)) {
                    return;
                }
            }
            if (loadedLocalPng.length == 0) {
                setError(SkinPngSanitizer.INVALID_DNA_MESSAGE + " (Load a valid PNG first)");
                return;
            }
            saveUiState();
            ClientPlayNetworking.send(new GlobalBioLinkSynthesizePayload(
                    menu.reconfiguratorPos(), SynthesizeMode.LOCAL, rawInput, subject, slimModel, loadedLocalPng));
        } else if (activeTab == TAB_URL) {
            if (rawInput.isEmpty()) {
                setError(SkinPngSanitizer.INVALID_DNA_MESSAGE + " (Paste a PNG URL)");
                return;
            }
            saveUiState();
            ClientPlayNetworking.send(new GlobalBioLinkSynthesizePayload(
                    menu.reconfiguratorPos(), SynthesizeMode.URL, rawInput, subject, slimModel, new byte[0]));
        } else {
            if (rawInput.isEmpty()) {
                setError(SkinPngSanitizer.INVALID_DNA_MESSAGE + " (Enter a username)");
                return;
            }
            saveUiState();
            ClientPlayNetworking.send(new GlobalBioLinkSynthesizePayload(
                    menu.reconfiguratorPos(), SynthesizeMode.MOJANG, rawInput, subject, false, new byte[0]));
        }
    }

    private void openLocalSkinsFolder() {
        try {
            Path dir = skinsDirectory().toAbsolutePath().normalize();
            Files.createDirectories(dir);
            String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
            if (os.contains("win")) {
                new ProcessBuilder("explorer.exe", dir.toString()).start();
            } else if (os.contains("mac")) {
                new ProcessBuilder("open", dir.toString()).start();
            } else {
                new ProcessBuilder("xdg-open", dir.toString()).start();
            }
            statusIsError = false;
            statusMessage = "Opened skins folder. Drop .png & click Rescan.";
        } catch (Exception ex) {
            setError("Could not open folder: " + skinsDirectory());
        }
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        if (files == null || files.isEmpty()) {
            return;
        }
        for (Path dropped : files) {
            if (dropped != null && Files.isRegularFile(dropped)
                    && dropped.getFileName().toString().toLowerCase().endsWith(".png")) {
                switchTab(TAB_LOCAL);
                if (inputBox != null) {
                    inputBox.setValue(dropped.toAbsolutePath().toString());
                }
                loadLocalSkinFile(dropped.toAbsolutePath().toString());
                return;
            }
        }
        setError("Drop a .png skin file to load it.");
    }

    private void setError(String msg) {
        statusIsError = true;
        statusMessage = msg;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int x = leftPos;
        int y = topPos;

        if (event.button() == 0 && inRect(mx, my, x + 10, y + 28, 98, 100)) {
            if (doubleClick) {
                skinRotX = DEFAULT_ROT_X;
                skinRotY = DEFAULT_ROT_Y;
                saveUiState();
            }
            this.setFocused(null);
            this.setDragging(true);
            draggingSkin = true;
            lastDragMouseX = mx;
            lastDragMouseY = my;
            return true;
        }

        int tabY = y + 28;
        if (inRect(mx, my, x + 116, tabY, 68, 17)) {
            switchTab(TAB_MOJANG);
            return true;
        }
        if (inRect(mx, my, x + 186, tabY, 68, 17)) {
            switchTab(TAB_URL);
            return true;
        }
        if (inRect(mx, my, x + 256, tabY, 72, 17)) {
            switchTab(TAB_LOCAL);
            return true;
        }

        if (inRect(mx, my, x + 274, y + 50, 52, 16)) {
            triggerPreview();
            return true;
        }

        if (activeTab == TAB_URL) {
            if (inRect(mx, my, x + 158, y + 70, 80, 16)) {
                slimModel = false;
                previewSlim = false;
                saveUiState();
                return true;
            }
            if (inRect(mx, my, x + 244, y + 70, 82, 16)) {
                slimModel = true;
                previewSlim = true;
                saveUiState();
                return true;
            }
        } else if (activeTab == TAB_LOCAL) {
            if (inRect(mx, my, x + 118, y + 70, 44, 16)) {
                slimModel = false;
                previewSlim = false;
                saveUiState();
                return true;
            }
            if (inRect(mx, my, x + 165, y + 70, 34, 16)) {
                slimModel = true;
                previewSlim = true;
                saveUiState();
                return true;
            }
            if (inRect(mx, my, x + 202, y + 70, 58, 16)) {
                openLocalSkinsFolder();
                return true;
            }
            if (inRect(mx, my, x + 263, y + 70, 63, 16)) {
                scanLocalSkinsFolder();
                if (!discoveredLocalSkins.isEmpty()) {
                    Path selected = discoveredLocalSkins.get(localFileIndex % discoveredLocalSkins.size());
                    localFileIndex = (localFileIndex + 1) % discoveredLocalSkins.size();
                    if (inputBox != null) {
                        inputBox.setValue(selected.getFileName().toString());
                    }
                    loadLocalSkinFile(selected.toString());
                } else {
                    statusIsError = false;
                    statusMessage = "Place .png skins in config/biosplice/skins/";
                }
                return true;
            }
        }

        if (!menu.isSynthesizing() && inRect(mx, my, x + 160, y + 121, 143, 18)) {
            triggerSynthesize();
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        if (draggingSkin && event.button() == 0) {
            double dx = (dragX != 0.0 || dragY != 0.0) ? dragX : (event.x() - lastDragMouseX);
            double dy = (dragX != 0.0 || dragY != 0.0) ? dragY : (event.y() - lastDragMouseY);
            lastDragMouseX = event.x();
            lastDragMouseY = event.y();
            skinRotY = (skinRotY - (float) dx * 2.5f) % 360.0f;
            skinRotX = Mth.clamp(skinRotX + (float) dy * 2.0f, MIN_ROT_X, MAX_ROT_X);
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingSkin && event.button() == 0) {
            draggingSkin = false;
            this.setDragging(false);
            saveUiState();
            return true;
        }
        return super.mouseReleased(event);
    }

    private void switchTab(int nextTab) {
        if (this.activeTab == nextTab) {
            return;
        }
        this.activeTab = nextTab;
        this.statusIsError = false;
        this.statusMessage = "";
        this.previewSkinKey = "";
        this.loadedLocalPng = new byte[0];
        if (inputBox != null) {
            inputBox.setValue("");
        }
        if (nextTab == TAB_LOCAL) {
            scanLocalSkinsFolder();
        }
        updateInputHint();
        saveUiState();
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        boolean editing = (inputBox != null && inputBox.isFocused())
                || (subjectBox != null && subjectBox.isFocused());
        if (editing) {
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                triggerPreview();
                return true;
            }
            if (inputBox != null && inputBox.isFocused() && inputBox.keyPressed(event)) {
                return true;
            }
            if (subjectBox != null && subjectBox.isFocused() && subjectBox.keyPressed(event)) {
                return true;
            }
            return true;
        }
        return super.keyPressed(event);
    }

    private String fit(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) {
            return text;
        }
        String suffix = "...";
        int target = Math.max(8, maxWidth - this.font.width(suffix));
        return this.font.plainSubstrByWidth(text, target) + suffix;
    }

    private static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }
}

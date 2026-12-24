package dev.biosplice.client.screen;

import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;
import dev.biosplice.block.PodStatus;
import com.mojang.authlib.GameProfile;
import dev.biosplice.client.ClientMobTextureCache;
import dev.biosplice.client.compat.figura.ClientPreviewEntityRegistry;
import dev.biosplice.client.compat.figura.FiguraAvatarRuntimePort;
import dev.biosplice.client.compat.figura.FiguraCompatBootstrap;
import dev.biosplice.client.compat.figura.LocalAvatarDiscovery;
import dev.biosplice.client.compat.figura.PreviewSubjectModel;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.SplicedVialComponent;
import dev.biosplice.domain.containment.IncubationSpecies;
import dev.biosplice.dna.AvatarTarget;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import java.util.Optional;
import java.util.UUID;
import dev.biosplice.menu.PodControllerMenu;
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
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;

@SuppressWarnings("NullAway.Init")
public class PodControllerScreen extends AbstractContainerScreen<PodControllerMenu> {
    private static final Identifier BG = BioSpliceRegistries.id("textures/gui/pod_controller.png");
    private static final Identifier ARROW_BG = BioSpliceRegistries.id("textures/gui/dna_arrow_bg.png");
    private static final Identifier ARROW_FILL = BioSpliceRegistries.id("textures/gui/dna_arrow_fill.png");
    private static final int MAX_SAVED_PODS = 64;

    private record PodCacheKey(String dimension, BlockPos pos) {
    }

    private static final Map<PodCacheKey, String> LAST_SUBJECT_NAMES = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<PodCacheKey, String> eldest) {
            return size() > MAX_SAVED_PODS;
        }
    };

    public static void clearCachedNames() {
        LAST_SUBJECT_NAMES.clear();
    }

    private sealed interface MountedEditBox permits MountedEditBox.Unmounted, MountedEditBox.Mounted {
        enum Unmounted implements MountedEditBox { INSTANCE }
        record Mounted(EditBox widget) implements MountedEditBox {}

        default String valueOr(String fallback) {
            return this instanceof Mounted(EditBox box) ? box.getValue() : fallback;
        }
    }

    private PodCacheKey cacheKey() {
        Minecraft mc = Minecraft.getInstance();
        String dim = mc.level instanceof ClientLevel ? mc.level.dimension().identifier().toString() : "default";
        return new PodCacheKey(dim, menu.podPos().immutable());
    }

    private sealed interface PreviewPlayerSlot permits PreviewPlayerSlot.Empty, PreviewPlayerSlot.Active {
        enum Empty implements PreviewPlayerSlot { INSTANCE }
        record Active(RemotePlayer player, String loadedKey) implements PreviewPlayerSlot {}
    }

    private static final UUID SOURCE_PREVIEW_UUID = UUID.fromString("b10591ce-0000-4000-8000-00000000b101");
    private static final UUID TARGET_PREVIEW_UUID = UUID.fromString("b10591ce-0000-4000-8000-00000000b102");
    private static final int SOURCE_PREVIEW_ENTITY_ID = -25001;
    private static final int TARGET_PREVIEW_ENTITY_ID = -25002;

    private PreviewPlayerSlot sourceAvatarSlot = PreviewPlayerSlot.Empty.INSTANCE;
    private PreviewPlayerSlot targetAvatarSlot = PreviewPlayerSlot.Empty.INSTANCE;
    private MountedEditBox subjectNameBox = MountedEditBox.Unmounted.INSTANCE;
    private int btnX;
    private int btnY;
    private int btnW;
    private int btnH;
    private int nameBarX;
    private int nameBarY;
    private int nameBarW;
    private int nameBarH;
    private int eggBtnX;
    private int eggBtnY;
    private int eggBtnW;
    private int eggBtnH;
    private boolean eggStageMode;

    public PodControllerScreen(PodControllerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, 176, 196);
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    protected void init() {
        super.init();
        this.btnW = 112;
        this.btnH = 16;
        this.btnX = leftPos + (imageWidth - btnW) / 2;
        this.btnY = topPos + 93;
        this.eggBtnW = 54;
        this.eggBtnH = 14;
        this.eggBtnX = leftPos + imageWidth - eggBtnW - 6;
        this.eggBtnY = topPos + 3;

        this.nameBarW = imageWidth;
        this.nameBarH = 20;
        this.nameBarX = leftPos;
        this.nameBarY = Math.max(4, topPos - 23);

        String saved = subjectNameBox.valueOr(LAST_SUBJECT_NAMES.getOrDefault(cacheKey(), ""));
        EditBox box = new EditBox(
                this.font,
                nameBarX + 44,
                nameBarY + 3,
                nameBarW - 76,
                14,
                Component.literal("Subject Name")
        );
        box.setMaxLength(SubjectName.MAX_LENGTH);
        box.setHint(Component.literal("Mob name (optional)"));
        box.setValue(SubjectName.sanitize(saved).wireValue());
        box.setResponder(v -> {
            if (!SubjectName.isAllowedInput(v)) {
                int cursor = Math.max(0, Math.min(box.getCursorPosition(), v.length()));
                String clean = SubjectName.filterPreservingSpaces(v);
                int nextCursor = Math.min(SubjectName.filterPreservingSpaces(v.substring(0, cursor)).length(), clean.length());
                box.setValue(clean);
                box.setCursorPosition(nextCursor);
                LAST_SUBJECT_NAMES.put(cacheKey(), clean);
                return;
            }
            LAST_SUBJECT_NAMES.put(cacheKey(), v);
        });
        addRenderableWidget(box);
        subjectNameBox = new MountedEditBox.Mounted(box);
    }

    @Override
    public void removed() {
        clearAvatarPreviewSlots();
        super.removed();
    }

    @Override
    public void onClose() {
        clearAvatarPreviewSlots();
        if (subjectNameBox instanceof MountedEditBox.Mounted(EditBox box)) {
            LAST_SUBJECT_NAMES.put(cacheKey(), box.getValue());
        }
        super.onClose();
    }

    private void clearAvatarPreviewSlots() {
        clearSlot(sourceAvatarSlot, SOURCE_PREVIEW_UUID, SOURCE_PREVIEW_ENTITY_ID);
        sourceAvatarSlot = PreviewPlayerSlot.Empty.INSTANCE;
        clearSlot(targetAvatarSlot, TARGET_PREVIEW_UUID, TARGET_PREVIEW_ENTITY_ID);
        targetAvatarSlot = PreviewPlayerSlot.Empty.INSTANCE;
    }

    private static void clearSlot(PreviewPlayerSlot slot, UUID previewUuid, int entityId) {
        if (slot instanceof PreviewPlayerSlot.Active) {
            FiguraCompatBootstrap.livePort().ifPresent(port -> port.clearPreviewAvatar(previewUuid));
            ClientPreviewEntityRegistry.unregister(entityId);
        }
    }

    private PreviewSubjectModel resolvePreviewModel(DnaVialComponent dna, boolean isSource) {
        if (dna.isCustomAvatar() && dna.avatarTarget().isPresent()) {
            AvatarTarget target = dna.avatarTarget().get();
            Optional<FiguraAvatarRuntimePort> portOpt = FiguraCompatBootstrap.livePort();
            Minecraft mc = Minecraft.getInstance();
            if (portOpt.isEmpty() || !(mc.level instanceof ClientLevel level)) {
                return PreviewSubjectModel.Unavailable.INSTANCE;
            }
            FiguraAvatarRuntimePort port = portOpt.get();
            UUID previewUuid = isSource ? SOURCE_PREVIEW_UUID : TARGET_PREVIEW_UUID;
            int entityId = isSource ? SOURCE_PREVIEW_ENTITY_ID : TARGET_PREVIEW_ENTITY_ID;
            PreviewPlayerSlot currentSlot = isSource ? sourceAvatarSlot : targetAvatarSlot;
            String key = target.ref().canonicalKey();

            RemotePlayer previewPlayer;
            String loadedKey = "";
            if (currentSlot instanceof PreviewPlayerSlot.Active(RemotePlayer existing, String existingKey)
                    && existing.level() == level) {
                previewPlayer = existing;
                loadedKey = existingKey;
            } else {
                previewPlayer = new RemotePlayer(level, new GameProfile(previewUuid, "Preview"));
                previewPlayer.setId(entityId);
            }
            ClientPreviewEntityRegistry.register(previewPlayer);

            if (!key.equals(loadedKey)) {
                Optional<LocalAvatarDiscovery.DiscoveredAvatar> found =
                        LocalAvatarDiscovery.findByKey(key, port.localAvatarDirectory());
                if (found.isPresent() && port.loadPreviewAvatar(previewUuid, found.get().sourcePath())) {
                    loadedKey = key;
                }
            }
            PreviewPlayerSlot updatedSlot = new PreviewPlayerSlot.Active(previewPlayer, loadedKey);
            if (isSource) {
                sourceAvatarSlot = updatedSlot;
            } else {
                targetAvatarSlot = updatedSlot;
            }
            float scale = dna.isBaby() ? 14.0f : 19.0f;
            return new PreviewSubjectModel.FiguraModel(port, previewPlayer, port.previewAvatarStatus(previewUuid), scale);
        }

        int nativeScale = (dna.isHuman() && dna.isBaby()) ? 11 : 17;
        if (ClientMobTextureCache.getPreviewEntity(dna) instanceof ClientMobTextureCache.PreviewEntityResult.Ready(LivingEntity entity)) {
            return new PreviewSubjectModel.NativeModel(entity, nativeScale);
        }
        return PreviewSubjectModel.Unavailable.INSTANCE;
    }

    private void renderPodPreview(
            GuiGraphicsExtractor g,
            DnaVialComponent dna,
            boolean isSource,
            int podX,
            int podY,
            int podW,
            int podH,
            int mouseX,
            int mouseY,
            int accentColor
    ) {
        int x0 = podX + 2;
        int y0 = podY + 5;
        int x1 = podX + podW - 2;
        int y1 = podY + podH - 5;
        int cx = podX + podW / 2;
        int cy = podY + podH / 2;

        switch (resolvePreviewModel(dna, isSource)) {
            case PreviewSubjectModel.NativeModel(LivingEntity entity, int scale) ->
                    InventoryScreen.extractEntityInInventoryFollowsMouse(
                            g, x0, y0, x1, y1, scale, 0.0625f, (float) mouseX, (float) mouseY, entity
                    );
            case PreviewSubjectModel.FiguraModel(
                    FiguraAvatarRuntimePort port,
                    RemotePlayer previewEntity,
                    FiguraAvatarRuntimePort.PreviewStatus status,
                    float scale
            ) -> {
                switch (status) {
                    case FiguraAvatarRuntimePort.PreviewStatus.Ready _ -> {
                        float yaw = Math.max(-45.0f, Math.min(45.0f, (cx - mouseX) * 0.45f));
                        float pitch = Math.max(-25.0f, Math.min(25.0f, (cy - mouseY) * 0.25f));
                        g.enableScissor(x0, y0, x1, y1);
                        boolean drawn = port.drawPreviewEntity(
                                g, previewEntity, cx, podY + podH - 8.0f, scale, pitch, yaw, x0, y0, x1, y1
                        );
                        g.disableScissor();
                        if (!drawn) {
                            g.centeredText(font, "Avatar", cx, cy - 4, accentColor);
                        }
                    }
                    case FiguraAvatarRuntimePort.PreviewStatus.Loading _ ->
                            g.centeredText(font, "...", cx, cy - 4, accentColor);
                    case FiguraAvatarRuntimePort.PreviewStatus.Failed _,
                         FiguraAvatarRuntimePort.PreviewStatus.Unavailable _ ->
                            g.centeredText(font, "Avatar", cx, cy - 4, accentColor);
                }
            }
            case PreviewSubjectModel.Unavailable _ -> {
                if (dna.isCustomAvatar()) {
                    g.centeredText(font, "Avatar", cx, cy - 4, accentColor);
                }
            }
        }
    }

    private boolean isEggModeEligible() {
        ItemStack spliced = menu.splicedVialStack();
        if (spliced.is(BioSpliceRegistries.SPLICED_DNA_VIAL)
                && spliced.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT) instanceof SplicedVialComponent comp) {
            return IncubationSpecies.forMobId(comp.target().mobId().toString()).isPresent();
        }
        return false;
    }

    private void triggerStartSequence() {
        String raw = subjectNameBox.valueOr("");
        LAST_SUBJECT_NAMES.put(cacheKey(), raw);
        SubjectName validated = SubjectName.sanitize(raw);
        ClientPlayNetworking.send(new PodStartPayload(menu.podPos(), validated, isEggModeEligible() && eggStageMode));
        onClose();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        if (isEggModeEligible() && mx >= eggBtnX && mx <= eggBtnX + eggBtnW && my >= eggBtnY && my <= eggBtnY + eggBtnH) {
            eggStageMode = !eggStageMode;
            return true;
        }
        if (mx >= btnX && mx <= btnX + btnW && my >= btnY && my <= btnY + btnH) {
            triggerStartSequence();
            return true;
        }
        if (subjectNameBox instanceof MountedEditBox.Mounted(EditBox box)) {
            boolean clickedBox = mx >= box.getX()
                    && mx <= box.getX() + box.getWidth()
                    && my >= box.getY()
                    && my <= box.getY() + box.getHeight();
            if (!clickedBox && box.isFocused()) {
                box.setFocused(false);
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (subjectNameBox instanceof MountedEditBox.Mounted(EditBox box) && box.isFocused()) {
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                triggerStartSequence();
                return true;
            }
            if (box.keyPressed(event)) {
                return true;
            }
            if (Minecraft.getInstance().options.keyInventory.matches(event)) {
                return true;
            }
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos;
        int y = topPos;

        String currentRaw = subjectNameBox.valueOr("");
        SubjectName.ParseResult parseResult = SubjectName.parse(currentRaw);
        int barBorder = parseResult.isValid() ? 0xFF22D3EE : 0xFFF87171;
        g.fill(nameBarX, nameBarY, nameBarX + nameBarW, nameBarY + nameBarH, 0xF00B1220);
        g.outline(nameBarX, nameBarY, nameBarW, nameBarH, barBorder);
        g.text(font, "Name:", nameBarX + 6, nameBarY + 6, 0xFF67E8F9);
        int len = currentRaw.length();
        int countColor = len >= SubjectName.MAX_LENGTH ? 0xFFFBBF24 : 0xFF94A3B8;
        String counter = len + "/" + SubjectName.MAX_LENGTH;
        g.text(font, counter, nameBarX + nameBarW - font.width(counter) - 4, nameBarY + 6, countColor);

        g.blit(RenderPipelines.GUI_TEXTURED, BG, x, y, 0, 0, imageWidth, imageHeight, imageWidth, imageHeight);
        g.text(font, "Chamber Controller", x + 8, y + 5, 0xFF67E8F9);
        if (isEggModeEligible()) {
            boolean eggHovered = mouseX >= eggBtnX && mouseX <= eggBtnX + eggBtnW && mouseY >= eggBtnY && mouseY <= eggBtnY + eggBtnH;
            int eBg = eggStageMode ? (eggHovered ? 0xFF15803D : 0xFF166534) : (eggHovered ? 0xFF1E293B : 0xFF0F172A);
            int eBorder = eggStageMode ? 0xFF4ADE80 : 0xFF38BDF8;
            g.fill(eggBtnX, eggBtnY, eggBtnX + eggBtnW, eggBtnY + eggBtnH, eBg);
            g.outline(eggBtnX, eggBtnY, eggBtnW, eggBtnH, eBorder);
            g.centeredText(font, eggStageMode ? "Egg: ON" : "Egg: OFF", eggBtnX + eggBtnW / 2, eggBtnY + 3, eggStageMode ? 0xFFBBF7D0 : 0xFFCBD5E1);
        }

        ItemStack spliced = menu.splicedVialStack();

        int leftPodX = x + 8;
        int rightPodX = x + 114;
        int podY = y + 19;
        int podW = 42;
        int podH = 48;

        String leftLabel = "";
        String rightLabel = "";

        if (spliced.is(BioSpliceRegistries.SPLICED_DNA_VIAL)
                && spliced.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT) instanceof SplicedVialComponent comp) {
            leftLabel = comp.source().displayLabel();
            rightLabel = comp.target().displayLabel();
            renderPodPreview(g, comp.source(), true, leftPodX, podY, podW, podH, mouseX, mouseY, 0xFF7DD3FC);
            renderPodPreview(g, comp.target(), false, rightPodX, podY, podW, podH, mouseX, mouseY, 0xFF4ADE80);
        }

        if (!leftLabel.isEmpty()) {
            String trimmed = fitText(leftLabel, 38);
            g.centeredText(font, trimmed, leftPodX + podW / 2, y + 69, 0xFF7DD3FC);
        }
        if (!rightLabel.isEmpty()) {
            String trimmed = fitText(rightLabel, 38);
            g.centeredText(font, trimmed, rightPodX + podW / 2, y + 69, 0xFF4ADE80);
        }

        int ax = x + 56;
        int ay = y + 21;
        int aw = 52;
        int ah = 18;
        g.blit(RenderPipelines.GUI_TEXTURED, ARROW_BG, ax, ay, 0, 0, aw, ah, aw, ah);
        int fillW = (aw * menu.progressPercent()) / 100;
        if (fillW > 0) {
            g.blit(RenderPipelines.GUI_TEXTURED, ARROW_FILL, ax, ay, 0, 0, fillW, ah, aw, ah);
        }

        int gx = x + 161;
        int gy = y + 19;
        int gw = 8;
        int gh = 48;
        int fh = (gh * menu.fluidPercent()) / 100;
        if (fh > 0) {
            int top = gy + gh - fh;
            g.fill(gx, top, gx + gw, gy + gh, 0xDD06B6D4);
            g.fill(gx + 1, top, gx + 3, gy + gh, 0xAA67E8F9);
            long t = System.currentTimeMillis() / 90L;
            for (int i = 0; i < 3; i++) {
                int by = gy + gh - 2 - (int) ((t + i * 17L) % Math.max(4, fh));
                int bx = gx + 1 + ((i * 3) % 5);
                if (by >= top) {
                    g.fill(bx, by, bx + 2, by + 2, 0xCCE0F2FE);
                }
            }
        }

        PodStatus podStatus = menu.status();
        String status = podStatus.displayText();
        int purity = menu.purity();
        String statusLine = purity > 0 && podStatus.isIdleOrReady()
                ? status + " — Purity: " + purity + "%"
                : status;
        int statusCol = podStatus.hudColor();
        g.centeredText(font, fitText(statusLine, 152), x + imageWidth / 2, y + 81, statusCol);

        boolean hovered = mouseX >= btnX && mouseX <= btnX + btnW && mouseY >= btnY && mouseY <= btnY + btnH;
        int btnBg = hovered ? 0xFF0E7490 : 0xFF0B4666;
        int btnBorder = hovered ? 0xFF67E8F9 : 0xFF22D3EE;
        g.fill(btnX, btnY, btnX + btnW, btnY + btnH, btnBg);
        g.fill(btnX + 1, btnY + 1, btnX + btnW - 1, btnY + 2, hovered ? 0x88E0F2FE : 0x4467E8F9);
        g.outline(btnX, btnY, btnW, btnH, btnBorder);
        g.centeredText(font, "Start Sequence", btnX + btnW / 2, btnY + 4, 0xFFFFFFFF);
    }

    private String fitText(String text, int maxW) {
        if (font.width(text) <= maxW) {
            return text;
        }
        return font.plainSubstrByWidth(text, Math.max(12, maxW - 4));
    }
}

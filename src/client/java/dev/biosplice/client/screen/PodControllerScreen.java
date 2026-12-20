package dev.biosplice.client.screen;

import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;
import dev.biosplice.block.PodStatus;
import dev.biosplice.client.ClientMobTextureCache;
import dev.biosplice.dna.SplicedVialComponent;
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

    private PodCacheKey cacheKey() {
        Minecraft mc = Minecraft.getInstance();
        String dim = mc != null && mc.level != null ? mc.level.dimension().identifier().toString() : "default";
        return new PodCacheKey(dim, menu.podPos().immutable());
    }

    private EditBox subjectNameBox;
    private int btnX;
    private int btnY;
    private int btnW;
    private int btnH;
    private int nameBarX;
    private int nameBarY;
    private int nameBarW;
    private int nameBarH;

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

        this.nameBarW = imageWidth;
        this.nameBarH = 20;
        this.nameBarX = leftPos;
        this.nameBarY = Math.max(4, topPos - 23);

        String saved = subjectNameBox != null
                ? subjectNameBox.getValue()
                : LAST_SUBJECT_NAMES.getOrDefault(cacheKey(), "");
        subjectNameBox = new EditBox(
                this.font,
                nameBarX + 44,
                nameBarY + 3,
                nameBarW - 76,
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
    }

    @Override
    public void onClose() {
        if (subjectNameBox != null) {
            LAST_SUBJECT_NAMES.put(cacheKey(), subjectNameBox.getValue());
        }
        super.onClose();
    }

    private void triggerStartSequence() {
        String raw = subjectNameBox != null ? subjectNameBox.getValue() : "";
        LAST_SUBJECT_NAMES.put(cacheKey(), raw);
        SubjectName validated = SubjectName.sanitize(raw);
        ClientPlayNetworking.send(new PodStartPayload(menu.podPos(), validated));
        onClose();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        if (mx >= btnX && mx <= btnX + btnW && my >= btnY && my <= btnY + btnH) {
            triggerStartSequence();
            return true;
        }
        if (subjectNameBox != null) {
            boolean clickedBox = mx >= subjectNameBox.getX()
                    && mx <= subjectNameBox.getX() + subjectNameBox.getWidth()
                    && my >= subjectNameBox.getY()
                    && my <= subjectNameBox.getY() + subjectNameBox.getHeight();
            if (!clickedBox && subjectNameBox.isFocused()) {
                subjectNameBox.setFocused(false);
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
        if (subjectNameBox != null && subjectNameBox.isFocused()) {
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                triggerStartSequence();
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

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x = leftPos;
        int y = topPos;

        String currentRaw = subjectNameBox != null ? subjectNameBox.getValue() : "";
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
        g.text(font, "Pod Controller", x + 10, y + 5, 0xFF67E8F9);

        ItemStack spliced = menu.splicedVialStack();
        SplicedVialComponent comp = spliced.is(BioSpliceRegistries.SPLICED_DNA_VIAL)
                ? spliced.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT)
                : null;

        int leftPodX = x + 8;
        int rightPodX = x + 114;
        int podY = y + 19;
        int podW = 42;
        int podH = 48;

        String leftLabel = "";
        String rightLabel = "";

        if (comp != null) {
            leftLabel = comp.source().displayLabel();
            rightLabel = comp.target().displayLabel();
            int srcScale = (comp.source().isHuman() && comp.source().isBaby()) ? 11 : 17;
            int dstScale = (comp.target().isHuman() && comp.target().isBaby()) ? 11 : 17;
            if (ClientMobTextureCache.getPreviewEntity(comp.source()) instanceof ClientMobTextureCache.PreviewEntityResult.Ready(LivingEntity srcEnt)) {
                InventoryScreen.extractEntityInInventoryFollowsMouse(
                        g, leftPodX + 2, podY + 5, leftPodX + podW - 2, podY + podH - 5,
                        srcScale, 0.0625f, (float) mouseX, (float) mouseY, srcEnt
                );
            } else if (comp.source().isCustomAvatar()) {
                g.centeredText(font, "Avatar", leftPodX + podW / 2, podY + podH / 2 - 4, 0xFF7DD3FC);
            }
            if (ClientMobTextureCache.getPreviewEntity(comp.target()) instanceof ClientMobTextureCache.PreviewEntityResult.Ready(LivingEntity dstEnt)) {
                InventoryScreen.extractEntityInInventoryFollowsMouse(
                        g, rightPodX + 2, podY + 5, rightPodX + podW - 2, podY + podH - 5,
                        dstScale, 0.0625f, (float) mouseX, (float) mouseY, dstEnt
                );
            } else if (comp.target().isCustomAvatar()) {
                g.centeredText(font, "Avatar", rightPodX + podW / 2, podY + podH / 2 - 4, 0xFF4ADE80);
            }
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

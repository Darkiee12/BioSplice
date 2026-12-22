package dev.biosplice.client.screen;

import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;
import dev.biosplice.client.identity.ClientDisguiseCache;
import dev.biosplice.identity.PlayerDisguiseState;
import dev.biosplice.network.PlayerDisguiseRequestPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

@SuppressWarnings("NullAway.Init")
public class PlayerDisguiseScreen extends Screen {
    private int panelW = 320;
    private int panelH = 196;

    private static boolean urlMode = false;
    private static boolean slimModel = false;

    private EditBox inputBox;

    public PlayerDisguiseScreen() {
        super(Component.literal("Bio-Identity Sequencer"));
    }

    @Override
    protected void init() {
        this.panelW = Math.max(320, this.width - 24);
        this.panelH = Math.max(196, this.height - 24);
        int x0 = (this.width - panelW) / 2;
        int y0 = (this.height - panelH) / 2;

        String prev = inputBox instanceof EditBox box ? box.getValue() : "";
        inputBox = new EditBox(this.font, x0 + 14, y0 + 74, panelW - 28, 20, Component.literal("Identity Input"));
        inputBox.setMaxLength(1024);
        inputBox.setValue(prev);
        updateHint();
        addRenderableWidget(inputBox);
        setInitialFocus(inputBox);
    }

    private void updateHint() {
        if (!(inputBox instanceof EditBox)) {
            return;
        }
        if (urlMode) {
            inputBox.setHint(Component.literal("Paste https://... skin PNG URL"));
        } else {
            inputBox.setHint(Component.literal("Enter Minecraft username (e.g. Notch)"));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int x0 = (this.width - panelW) / 2;
        int y0 = (this.height - panelH) / 2;

        g.fill(0, 0, this.width, this.height, 0x88020617);
        g.fill(x0, y0, x0 + panelW, y0 + panelH, 0xF20B1220);
        g.outline(x0, y0, panelW, panelH, 0xFF22D3EE);
        g.fill(x0 + 1, y0 + 1, x0 + panelW - 1, y0 + 22, 0xFF0F1C2E);
        g.fill(x0 + 1, y0 + 22, x0 + panelW - 1, y0 + 23, 0xFF164E63);

        g.text(this.font, "Bio-Identity DNA Sequencer", x0 + 12, y0 + 8, 0xFF67E8F9);

        int closeX = x0 + panelW - 18;
        int closeY = y0 + 4;
        boolean closeHover = inRect(mouseX, mouseY, closeX, closeY, 14, 14);
        g.fill(closeX, closeY, closeX + 14, closeY + 14, closeHover ? 0xFF991B1B : 0xFF1E293B);
        g.outline(closeX, closeY, 14, 14, closeHover ? 0xFFF87171 : 0xFF475569);
        g.centeredText(this.font, "X", closeX + 7, closeY + 3, 0xFFFFFFFF);

        int tabY = y0 + 30;
        int tabW = (panelW - 34) / 2;
        drawTab(g, x0 + 14, tabY, tabW, 20, "Search Player Name", !urlMode, mouseX, mouseY);
        drawTab(g, x0 + 20 + tabW, tabY, tabW, 20, "Paste Skin URL", urlMode, mouseX, mouseY);

        String subtitle = urlMode
                ? "Imprints Skin DNA Vial (keeps your name after Pod transformation)"
                : "Imprints Player DNA Vial (changes skin + name after Pod transformation)";
        g.text(this.font, subtitle, x0 + 14, y0 + 58, 0xFF94A3B8);

        if (urlMode) {
            g.text(this.font, "Arm Model:", x0 + 14, y0 + 104, 0xFFCBD5E1);
            drawToggleBtn(g, x0 + 78, y0 + 100, 96, 16, "Classic (Wide)", !slimModel, mouseX, mouseY);
            drawToggleBtn(g, x0 + 180, y0 + 100, 96, 16, "Slim (Alex)", slimModel, mouseX, mouseY);
        } else {
            g.text(this.font, "Arm model (Classic / Slim) is auto-detected from Mojang.", x0 + 14, y0 + 104, 0xFF64748B);
        }

        int btnY = y0 + 124;
        int applyW = 144;
        int restoreW = 140;
        drawActionBtn(g, x0 + 14, btnY, applyW, 20, "Imprint DNA Vial", 0xFF0E7490, 0xFF0891B2, 0xFF67E8F9, mouseX, mouseY);
        drawActionBtn(g, x0 + panelW - 14 - restoreW, btnY, restoreW, 20, "Imprint Self Vial", 0xFF1E293B, 0xFF334155, 0xFF94A3B8, mouseX, mouseY);

        int statusY = y0 + 152;
        g.fill(x0 + 14, statusY, x0 + panelW - 14, y0 + panelH - 10, 0xFF09101D);
        g.outline(x0 + 14, statusY, panelW - 28, panelH - 162, 0xFF1E293B);

        Minecraft mc = Minecraft.getInstance();
        ClientDisguiseCache.DisguiseLookup lookup = mc.player instanceof net.minecraft.client.player.LocalPlayer lp
                ? ClientDisguiseCache.getActiveDisguise(lp.getUUID())
                : ClientDisguiseCache.DisguiseLookup.None.INSTANCE;
        String activeLine = switch (lookup) {
            case ClientDisguiseCache.DisguiseLookup.None _ -> "Active: Original identity";
            case ClientDisguiseCache.DisguiseLookup.Active(PlayerDisguiseState active) when active.hasOverrideName() ->
                    "Active: " + active.displayName() + " (" + (active.slim() ? "Slim" : "Classic") + " • Skin + Name)";
            case ClientDisguiseCache.DisguiseLookup.Active(PlayerDisguiseState active) ->
                    "Active: Custom URL (" + (active.slim() ? "Slim" : "Classic") + " • Name Kept)";
        };
        g.text(this.font, fit(activeLine, panelW - 40), x0 + 20, statusY + 6, 0xFF7DD3FC);

        String feedback = ClientDisguiseCache.lastFeedbackMessage();
        if (feedback.isEmpty()) {
            feedback = "Hold an Empty Bio-Vial, imprint it, splice & run in a Pod!";
            g.text(this.font, fit(feedback, panelW - 40), x0 + 20, statusY + 19, 0xFF64748B);
        } else {
            int color = ClientDisguiseCache.lastFeedbackSuccess() ? 0xFF34D399 : 0xFFF87171;
            g.text(this.font, fit(feedback, panelW - 40), x0 + 20, statusY + 19, color);
        }

        super.extractRenderState(g, mouseX, mouseY, partialTick);
    }

    private void drawTab(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean selected, int mx, int my) {
        boolean hov = inRect(mx, my, x, y, w, h);
        int bg = selected ? 0xFF0E7490 : (hov ? 0xFF162436 : 0xFF0F172A);
        int border = selected ? 0xFF67E8F9 : 0xFF1E293B;
        g.fill(x, y, x + w, y + h, bg);
        g.outline(x, y, w, h, border);
        g.centeredText(this.font, label, x + w / 2, y + 6, selected ? 0xFFFFFFFF : 0xFFCBD5E1);
    }

    private void drawToggleBtn(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, boolean selected, int mx, int my) {
        boolean hov = inRect(mx, my, x, y, w, h);
        int bg = selected ? 0xFF155E75 : (hov ? 0xFF1E293B : 0xFF0F172A);
        int border = selected ? 0xFF22D3EE : 0xFF334155;
        g.fill(x, y, x + w, y + h, bg);
        g.outline(x, y, w, h, border);
        g.centeredText(this.font, label, x + w / 2, y + 4, selected ? 0xFFFFFFFF : 0xFF94A3B8);
    }

    private void drawActionBtn(GuiGraphicsExtractor g, int x, int y, int w, int h, String label, int bg, int hoverBg, int border, int mx, int my) {
        boolean hov = inRect(mx, my, x, y, w, h);
        g.fill(x, y, x + w, y + h, hov ? hoverBg : bg);
        g.outline(x, y, w, h, border);
        g.centeredText(this.font, label, x + w / 2, y + 6, 0xFFFFFFFF);
    }

    private void submitDisguise() {
        String val = inputBox instanceof EditBox box ? box.getValue().trim() : "";
        if (val.isEmpty()) {
            ClientDisguiseCache.setLocalFeedback(false, urlMode ? "Please paste a skin PNG URL first." : "Please enter a Minecraft username first.");
            return;
        }
        String mode = urlMode ? "URL" : "NAME";
        ClientPlayNetworking.send(new PlayerDisguiseRequestPayload(mode, val, slimModel));
    }

    private void restoreOriginal() {
        ClientPlayNetworking.send(new PlayerDisguiseRequestPayload("SELF", "", false));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int x0 = (this.width - panelW) / 2;
        int y0 = (this.height - panelH) / 2;

        if (inRect(mx, my, x0 + panelW - 18, y0 + 4, 14, 14)) {
            onClose();
            return true;
        }

        int tabY = y0 + 30;
        int tabW = (panelW - 34) / 2;
        if (inRect(mx, my, x0 + 14, tabY, tabW, 20)) {
            if (urlMode) {
                urlMode = false;
                if (inputBox instanceof EditBox) {
                    inputBox.setValue("");
                }
                updateHint();
            }
            return true;
        }
        if (inRect(mx, my, x0 + 20 + tabW, tabY, tabW, 20)) {
            if (!urlMode) {
                urlMode = true;
                if (inputBox instanceof EditBox) {
                    inputBox.setValue("");
                }
                updateHint();
            }
            return true;
        }

        if (urlMode) {
            if (inRect(mx, my, x0 + 78, y0 + 100, 96, 16)) {
                slimModel = false;
                return true;
            }
            if (inRect(mx, my, x0 + 180, y0 + 100, 96, 16)) {
                slimModel = true;
                return true;
            }
        }

        int btnY = y0 + 124;
        if (inRect(mx, my, x0 + 14, btnY, 144, 20)) {
            submitDisguise();
            return true;
        }
        if (inRect(mx, my, x0 + panelW - 14 - 140, btnY, 140, 20)) {
            restoreOriginal();
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            submitDisguise();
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

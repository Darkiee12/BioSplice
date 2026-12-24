package dev.biosplice.client.screen.trait;

import dev.biosplice.domain.trait.MobTraitMapping;
import dev.biosplice.domain.trait.TraitConflictEngine;
import dev.biosplice.domain.trait.TraitDefinition;
import dev.biosplice.domain.trait.TraitRegistry;
import dev.biosplice.network.ChamberRemoveTraitC2SPayload;
import dev.biosplice.network.ChamberStartTrainC2SPayload;
import dev.biosplice.network.ChamberStateSyncS2CPayload;
import dev.biosplice.registry.BioSpliceRegistries;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public final class PostAnalyzePanel {
    private static final Identifier LOCK_ICON_TEX = BioSpliceRegistries.id("textures/gui/trait_lock.png");
    private static final Identifier OWNED_ICON_TEX = BioSpliceRegistries.id("textures/gui/trait_owned.png");
    private @Nullable Identifier selectedOwnedId = null;
    private boolean confirmRemove = false;
    private @Nullable Identifier selectedVialTraitId = null;
    private boolean confirmConflict = false;
    private String lastMobId = "";
    private int ownedScroll = 0;
    private int vialScroll = 0;

    public @Nullable List<Component> render(
            GuiGraphicsExtractor g,
            Font font,
            int x,
            int y,
            int w,
            int h,
            ChamberStateSyncS2CPayload state,
            boolean hasMilkBucket,
            int mouseX,
            int mouseY
    ) {
        String currentMob = state.activeMobId().orElse("");
        if (!currentMob.equals(lastMobId)) {
            lastMobId = currentMob;
            selectedVialTraitId = null;
            confirmConflict = false;
            vialScroll = 0;
        }

        SubjectViewportWidget.renderSubjectAndBrain(
                g, font, x + 6, y + 4, 108, h - 27,
                state.subjectUuid(), state.subjectName(), state.subjectSpineHorizontal(),
                state.phase(), state.fluidColorRgb(), mouseX, mouseY
        );
        int ejectY = y + h - 20;
        drawButton(g, font, x + 8, ejectY, 104, 13, "Eject", true, true, mouseX, mouseY);

        TraitRegistry registry = TraitRegistry.instance();
        Set<Identifier> ownedSet = new LinkedHashSet<>(state.subjectTraits());
        List<Component> tooltip = null;

        int exX = x + 120;
        int exW = 142;
        g.fill(exX, y + 4, exX + exW, y + h - 4, 0xFF0E1726);
        g.outline(exX, y + 4, exW, h - 8, 0xFF1E3A5F);
        g.text(font, "Existing Traits (" + ownedSet.size() + ")", exX + 5, y + 7, 0xFF34D399);

        List<Identifier> ownedList = new ArrayList<>(ownedSet);
        int rowH = 13;
        int exListTop = y + 18;
        int maxRows = Math.max(1, (h - 42) / rowH);
        ownedScroll = Math.max(0, Math.min(Math.max(0, ownedList.size() - maxRows), ownedScroll));
        int exRowW = ownedList.size() > maxRows ? exW - 14 : exW - 8;
        for (int i = 0; i < maxRows && (i + ownedScroll) < ownedList.size(); i++) {
            Identifier tid = ownedList.get(i + ownedScroll);
            TraitDefinition def = registry.getTrait(tid).orElse(null);
            int ry = exListTop + i * rowH;
            boolean sel = tid.equals(selectedOwnedId);
            boolean hov = hit(mouseX, mouseY, exX + 4, ry, exRowW, rowH - 1);
            g.fill(exX + 4, ry, exX + 4 + exRowW, ry + rowH - 1, sel ? 0xFF1E3A5F : (hov ? 0xFF17253B : 0xFF101B2C));
            if (def != null) {
                TraitIconRenderer.render(g, def.icon(), exX + 6, ry + 1, 10);
                int textW = def.removable() ? exRowW - 22 : exRowW - 34;
                g.text(font, font.plainSubstrByWidth(def.displayNameText(), textW), exX + 19, ry + 2, def.removable() ? 0xFFE2E8F0 : 0xFF7DD3FC);
                if (!def.removable()) {
                    g.blit(RenderPipelines.GUI_TEXTURED, LOCK_ICON_TEX, exX + 4 + exRowW - 11, ry + 1, 0, 0, 9, 9, 9, 9);
                }
                if (hov) {
                    tooltip = buildOwnedTooltip(font, def);
                }
            }
        }
        drawScrollbar(g, exX + exW - 7, exListTop, maxRows * rowH, ownedList.size(), maxRows, ownedScroll);

        boolean removable = selectedOwnedId != null && ownedSet.contains(selectedOwnedId) && TraitConflictEngine.canRemove(selectedOwnedId, registry);
        boolean canRemove = removable && hasMilkBucket;
        int remY = y + h - 21;
        String remLabel = confirmRemove && canRemove ? "Confirm Remove" : "Remove Trait";
        drawButton(g, font, exX + 6, remY, exW - 12, 13, remLabel, canRemove, confirmRemove && canRemove, mouseX, mouseY);
        if (hit(mouseX, mouseY, exX + 6, remY, exW - 12, 13) && selectedOwnedId != null && !canRemove) {
            List<Component> lockTip = new ArrayList<>();
            if (!removable) {
                lockTip.add(Component.literal("Essential Structural Trait").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
                addWrapped(lockTip, font, "Spine traits cannot be deleted. Train the opposite spine via a mob vial instead.", 190, ChatFormatting.GRAY);
            } else {
                lockTip.add(Component.literal("Milk Bucket Required").withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
                addWrapped(lockTip, font, "Insert a Milk Bucket in the input slot to flush and remove this trait.", 190, ChatFormatting.GRAY);
            }
            tooltip = lockTip;
        }

        int vx = x + 268;
        int vw = w - 274;
        g.fill(vx, y + 4, vx + vw, y + h - 4, 0xFF0E1726);
        g.outline(vx, y + 4, vw, h - 8, 0xFF1E3A5F);
        g.text(font, "Vial & Mob Traits", vx + 5, y + 7, 0xFF67E8F9);

        g.fill(vx + 24, y + 18, vx + 42, y + 36, 0xFF0A101B);
        g.outline(vx + 24, y + 18, 18, 18, state.slotLocked() ? 0xFFF87171 : (hasMilkBucket ? 0xFFF2EFE6 : 0xFF38BDF8));

        if (state.activeMobId().isPresent()) {
            SubjectViewportWidget.renderMobPreview(
                    g, font, vx + 48, y + 16, vw - 53, 36,
                    state.activeMobId(), state.activeMobBaby(), mouseX, mouseY
            );
        } else if (hasMilkBucket) {
            String title = "Milk Purge Ready";
            String hint = "Select trait to purge";
            g.text(font, title, vx + 48, y + 20, 0xFFF8FAFC);
            g.text(font, font.plainSubstrByWidth(hint, vw - 53), vx + 48, y + 31, 0xFF94A3B8);
        } else {
            String emptyMsg = "Insert Vial or Milk";
            g.text(font, emptyMsg, vx + (vw - font.width(emptyMsg)) / 2, y + (h - 10) / 2, 0xFF64748B);
        }

        List<Identifier> vialTraits = orderedVialTraits(state, ownedSet);
        int listTop = y + 54;
        int vMaxRows = Math.max(1, (h - 86) / rowH);
        vialScroll = Math.max(0, Math.min(Math.max(0, vialTraits.size() - vMaxRows), vialScroll));
        int vRowW = vialTraits.size() > vMaxRows ? vw - 14 : vw - 8;

        for (int i = 0; i < vMaxRows && (i + vialScroll) < vialTraits.size(); i++) {
            Identifier tid = vialTraits.get(i + vialScroll);
            TraitDefinition def = registry.getTrait(tid).orElse(null);
            int ry = listTop + i * rowH;
            boolean owned = ownedSet.contains(tid);
            boolean sel = tid.equals(selectedVialTraitId);
            boolean hov = hit(mouseX, mouseY, vx + 4, ry, vRowW, rowH - 1);
            int bg = owned ? 0xFF10241A : (sel ? 0xFF0C4A6E : (hov ? 0xFF17253B : 0xFF101B2C));
            g.fill(vx + 4, ry, vx + 4 + vRowW, ry + rowH - 1, bg);
            if (def != null) {
                TraitIconRenderer.render(g, def.icon(), vx + 6, ry + 1, 10);
                int textW = owned ? vRowW - 34 : vRowW - 22;
                String name = font.plainSubstrByWidth(def.displayNameText(), textW);
                g.text(font, name, vx + 19, ry + 2, owned ? 0xFF64748B : 0xFFE2E8F0);
                if (owned) {
                    g.blit(RenderPipelines.GUI_TEXTURED, OWNED_ICON_TEX, vx + 4 + vRowW - 11, ry + 1, 0, 0, 9, 9, 9, 9);
                }
                if (hov) {
                    tooltip = buildVialTooltip(font, def, owned, TraitConflictEngine.conflictsFor(tid, ownedSet, registry), registry);
                }
            }
        }
        drawScrollbar(g, vx + vw - 7, listTop, vMaxRows * rowH, vialTraits.size(), vMaxRows, vialScroll);

        List<Identifier> conflicts = selectedVialTraitId != null
                ? TraitConflictEngine.conflictsFor(selectedVialTraitId, ownedSet, registry)
                : List.of();
        if (selectedVialTraitId != null && !conflicts.isEmpty()) {
            String repNames = conflicts.stream()
                    .map(id -> registry.getTrait(id).map(TraitDefinition::displayNameText).orElse(id.getPath()))
                    .collect(Collectors.joining(", "));
            String warn = "Replaces: " + repNames;
            g.text(font, font.plainSubstrByWidth(warn, vw - 10), vx + 5, y + h - 30, 0xFFFBBF24);
        }

        boolean canTrain = selectedVialTraitId != null && vialTraits.contains(selectedVialTraitId) && !ownedSet.contains(selectedVialTraitId);
        int trainY = y + h - 21;
        if (confirmConflict && canTrain && !conflicts.isEmpty()) {
            int half = (vw - 16) / 2;
            drawButton(g, font, vx + 6, trainY, half, 13, "Confirm & Train", true, true, mouseX, mouseY);
            drawButton(g, font, vx + 10 + half, trainY, half, 13, "Cancel", true, false, mouseX, mouseY);
        } else {
            drawButton(g, font, vx + 6, trainY, vw - 12, 13, "Train", canTrain, false, mouseX, mouseY);
        }

        if (state.activeMobId().isPresent()) {
            int srcY = y + 34;
            if (selectedVialTraitId != null) {
                int selIdx = vialTraits.indexOf(selectedVialTraitId) - vialScroll;
                if (selIdx >= 0 && selIdx < vMaxRows) {
                    srcY = listTop + selIdx * rowH + 6;
                }
            }
            drawNeuralLinkConduit(g, vx + 2, srcY, x + 106, y + 31, y + h - 26, canTrain);
        }

        return tooltip;
    }

    private static void drawNeuralLinkConduit(GuiGraphicsExtractor g, int fromX, int fromY, int toX, int toY, int channelY, boolean active) {
        int lineCol = active ? 0xAA22D3EE : 0x55155E75;
        int glowCol = active ? 0xFF34D399 : 0x8838BDF8;
        int midRightX = fromX - 5;
        int midLeftX = toX + 8;
        g.fill(midRightX, fromY, fromX, fromY + 1, lineCol);
        int vy0 = Math.min(fromY, channelY);
        int vy1 = Math.max(fromY, channelY);
        g.fill(midRightX, vy0, midRightX + 1, vy1 + 1, lineCol);
        g.fill(midLeftX, channelY, midRightX + 1, channelY + 1, lineCol);
        int ly0 = Math.min(toY, channelY);
        int ly1 = Math.max(toY, channelY);
        g.fill(midLeftX, ly0, midLeftX + 1, ly1 + 1, lineCol);
        g.fill(toX, toY, midLeftX + 1, toY + 1, lineCol);
        if (active) {
            int span = Math.max(1, midRightX - midLeftX);
            int step = (int) ((System.currentTimeMillis() / 30L) % span);
            int px = midRightX - step;
            g.fill(px - 2, channelY - 1, px + 2, channelY + 2, glowCol);
            int px2 = midRightX - ((step + span / 2) % span);
            g.fill(px2 - 1, channelY - 1, px2 + 2, channelY + 2, 0xFF67E8F9);
        }
    }

    private static void drawScrollbar(GuiGraphicsExtractor g, int x, int y, int trackH, int total, int visible, int scroll) {
        if (total <= visible || trackH < 8) {
            return;
        }
        g.fill(x, y, x + 3, y + trackH, 0xFF0A101B);
        int thumbH = Math.max(10, (trackH * visible) / total);
        int maxScroll = Math.max(1, total - visible);
        int thumbY = y + ((trackH - thumbH) * Math.min(scroll, maxScroll)) / maxScroll;
        g.fill(x, thumbY, x + 3, thumbY + thumbH, 0xFF38BDF8);
    }

    public boolean mouseClicked(
            int x,
            int y,
            int w,
            int h,
            BlockPos pos,
            ChamberStateSyncS2CPayload state,
            boolean hasMilkBucket,
            double mx,
            double my
    ) {
        if (state.subjectUuid().isEmpty()) {
            return false;
        }
        TraitRegistry registry = TraitRegistry.instance();
        Set<Identifier> ownedSet = new LinkedHashSet<>(state.subjectTraits());
        List<Identifier> ownedList = new ArrayList<>(ownedSet);
        if (hit(mx, my, x + 8, y + h - 20, 104, 13)) {
            ClientPlayNetworking.send(new dev.biosplice.network.ChamberAbortC2SPayload(pos, false));
            confirmRemove = false;
            confirmConflict = false;
            selectedOwnedId = null;
            selectedVialTraitId = null;
            return true;
        }
        int exX = x + 120;
        int exW = 142;
        int rowH = 13;
        int exListTop = y + 18;
        int maxRows = Math.max(1, (h - 42) / rowH);
        for (int i = 0; i < maxRows && (i + ownedScroll) < ownedList.size(); i++) {
            int ry = exListTop + i * rowH;
            if (hit(mx, my, exX + 4, ry, exW - 8, rowH - 1)) {
                selectedOwnedId = ownedList.get(i + ownedScroll);
                confirmRemove = false;
                return true;
            }
        }
        int remY = y + h - 21;
        if (selectedOwnedId != null && !ownedSet.contains(selectedOwnedId)) {
            selectedOwnedId = null;
            confirmRemove = false;
        }
        if (hit(mx, my, exX + 6, remY, exW - 12, 13)
                && hasMilkBucket
                && selectedOwnedId != null
                && ownedSet.contains(selectedOwnedId)
                && TraitConflictEngine.canRemove(selectedOwnedId, registry)) {
            if (!confirmRemove) {
                confirmRemove = true;
            } else {
                ClientPlayNetworking.send(new ChamberRemoveTraitC2SPayload(pos, state.subjectUuid().get(), selectedOwnedId));
                confirmRemove = false;
                selectedOwnedId = null;
            }
            return true;
        }

        int vx = x + 268;
        int vw = w - 274;
        List<Identifier> vialTraits = orderedVialTraits(state, ownedSet);
        int listTop = y + 54;
        int vMaxRows = Math.max(1, (h - 86) / rowH);
        for (int i = 0; i < vMaxRows && (i + vialScroll) < vialTraits.size(); i++) {
            int ry = listTop + i * rowH;
            if (hit(mx, my, vx + 4, ry, vw - 8, rowH - 1)) {
                Identifier tid = vialTraits.get(i + vialScroll);
                if (!ownedSet.contains(tid)) {
                    selectedVialTraitId = tid;
                    confirmConflict = false;
                }
                return true;
            }
        }

        List<Identifier> conflicts = selectedVialTraitId != null
                ? TraitConflictEngine.conflictsFor(selectedVialTraitId, ownedSet, registry)
                : List.of();
        Identifier chosen = selectedVialTraitId;
        int trainY = y + h - 21;
        if (chosen != null && vialTraits.contains(chosen) && !ownedSet.contains(chosen)) {
            if (confirmConflict && !conflicts.isEmpty()) {
                int half = (vw - 16) / 2;
                if (hit(mx, my, vx + 6, trainY, half, 13)) {
                    ClientPlayNetworking.send(new ChamberStartTrainC2SPayload(pos, state.subjectUuid().get(), chosen, conflicts));
                    confirmConflict = false;
                    selectedVialTraitId = null;
                    return true;
                }
                if (hit(mx, my, vx + 10 + half, trainY, half, 13)) {
                    confirmConflict = false;
                    return true;
                }
            } else if (hit(mx, my, vx + 6, trainY, vw - 12, 13)) {
                if (!conflicts.isEmpty()) {
                    confirmConflict = true;
                } else {
                    ClientPlayNetworking.send(new ChamberStartTrainC2SPayload(pos, state.subjectUuid().get(), chosen, List.of()));
                    selectedVialTraitId = null;
                }
                return true;
            }
        }
        return false;
    }

    public boolean mouseScrolled(int x, int y, int w, int h, double mx, double my, double deltaY) {
        int dir = deltaY > 0 ? -1 : 1;
        if (hit(mx, my, x + 120, y + 4, 142, h - 8)) {
            ownedScroll = Math.max(0, ownedScroll + dir);
            return true;
        }
        if (hit(mx, my, x + 268, y + 4, w - 274, h - 8)) {
            vialScroll = Math.max(0, vialScroll + dir);
            return true;
        }
        return false;
    }

    private static List<Component> buildOwnedTooltip(Font font, TraitDefinition def) {
        List<Component> lines = new ArrayList<>(6);
        lines.add(Component.literal(def.displayNameText()).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD));
        addWrapped(lines, font, def.descriptionText(), 190, ChatFormatting.GRAY);
        lines.add(Component.literal(def.category().displayName()).withStyle(ChatFormatting.AQUA));
        if (!def.removable()) {
            addWrapped(lines, font, "Essential trait (cannot be deleted — swap via vial).", 190, ChatFormatting.YELLOW);
        }
        return lines;
    }

    private static List<Component> buildVialTooltip(Font font, TraitDefinition def, boolean owned, List<Identifier> conflicts, TraitRegistry registry) {
        List<Component> lines = new ArrayList<>(7);
        lines.add(Component.literal(def.displayNameText()).withStyle(owned ? ChatFormatting.GREEN : ChatFormatting.AQUA, ChatFormatting.BOLD));
        addWrapped(lines, font, def.descriptionText(), 190, ChatFormatting.GRAY);
        if (owned) {
            lines.add(Component.literal("Already owned by subject.").withStyle(ChatFormatting.GREEN));
        } else if (!conflicts.isEmpty()) {
            String names = conflicts.stream().map(id -> registry.getTrait(id).map(TraitDefinition::displayNameText).orElse(id.getPath())).collect(Collectors.joining(", "));
            addWrapped(lines, font, "Will replace: " + names, 190, ChatFormatting.GOLD);
        }
        return lines;
    }

    private static void addWrapped(List<Component> out, Font font, String text, int maxWidth, ChatFormatting... styles) {
        if (text.isEmpty()) {
            return;
        }
        String[] words = text.split(" ");
        StringBuilder line = new StringBuilder();
        for (String word : words) {
            if (line.isEmpty()) {
                line.append(word);
            } else if (font.width(line + " " + word) <= maxWidth) {
                line.append(' ').append(word);
            } else {
                out.add(Component.literal(line.toString()).withStyle(styles));
                line.setLength(0);
                line.append(word);
            }
        }
        if (!line.isEmpty()) {
            out.add(Component.literal(line.toString()).withStyle(styles));
        }
    }

    private static void drawButton(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, String label, boolean enabled, boolean warn, int mx, int my) {
        boolean hov = hit(mx, my, x, y, w, h);
        int bg = !enabled ? 0xFF1E293B : (warn ? (hov ? 0xFFB45309 : 0xFF92400E) : (hov ? 0xFF0369A1 : 0xFF075985));
        int border = !enabled ? 0xFF334155 : (warn ? 0xFFFBBF24 : 0xFF38BDF8);
        g.fill(x, y, x + w, y + h, bg);
        g.outline(x, y, w, h, border);
        g.text(font, font.plainSubstrByWidth(label, w - 6), x + (w - font.width(font.plainSubstrByWidth(label, w - 6))) / 2, y + 4, enabled ? 0xFFFFFFFF : 0xFF64748B);
    }

    private static boolean hit(double mx, double my, int bx, int by, int bw, int bh) {
        return mx >= bx && mx <= bx + bw && my >= by && my <= by + bh;
    }

    private static List<Identifier> orderedVialTraits(ChamberStateSyncS2CPayload state, Set<Identifier> ownedSet) {
        List<Identifier> raw = state.activeMobId()
                .map(m -> MobTraitMapping.traitsForMob(m, state.activeMobBaby()))
                .orElse(List.of());
        if (raw.size() <= 1) {
            return raw;
        }
        List<Identifier> unowned = new ArrayList<>(raw.size());
        List<Identifier> owned = new ArrayList<>();
        for (Identifier tid : raw) {
            if (ownedSet.contains(tid)) {
                owned.add(tid);
            } else {
                unowned.add(tid);
            }
        }
        unowned.addAll(owned);
        return unowned;
    }
}

package dev.biosplice.client.screen.trait;

import dev.biosplice.domain.trait.MobTraitMapping;
import dev.biosplice.domain.trait.TraitChamberUiLayout;
import dev.biosplice.domain.trait.TraitConflictEngine;
import dev.biosplice.domain.trait.TraitDefinition;
import dev.biosplice.domain.trait.TraitLevel;
import dev.biosplice.domain.trait.TraitRegistry;
import dev.biosplice.domain.trait.TraitSorting;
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

        TraitChamberUiLayout.Rect subjBox = TraitChamberUiLayout.LEFT_SUBJECT_BOX;
        SubjectViewportWidget.renderSubjectAndBrain(
                g, font, x + subjBox.x(), y + subjBox.y(), subjBox.w(), subjBox.h(),
                state.subjectUuid(), state.subjectName(), state.subjectSpineHorizontal(),
                state.phase(), state.fluidColorRgb(), mouseX, mouseY
        );

        boolean hasVial = state.activeMobId().isPresent();
        TransferConduitWidget.render(
                g, x, y, state.phase(), state.fluidColorRgb(),
                hasVial, hasMilkBucket, selectedVialTraitId != null || (hasMilkBucket && selectedOwnedId != null),
                0.0f
        );

        TraitChamberUiLayout.Rect mobBox = TraitChamberUiLayout.LEFT_MOB_REAGENT_BOX;
        g.fill(x + mobBox.x(), y + mobBox.y(), x + mobBox.right(), y + mobBox.bottom(), 0xFF0E1726);
        g.outline(x + mobBox.x(), y + mobBox.y(), mobBox.w(), mobBox.h(), 0xFF1E3A5F);
        g.text(font, "Reagent & Mob", x + mobBox.x() + 5, y + mobBox.y() + 3, 0xFF67E8F9);

        TraitChamberUiLayout.Rect slotFrame = TraitChamberUiLayout.SLOT0_FRAME;
        g.fill(x + slotFrame.x(), y + slotFrame.y(), x + slotFrame.right(), y + slotFrame.bottom(), 0xFF0A101B);
        g.outline(x + slotFrame.x(), y + slotFrame.y(), slotFrame.w(), slotFrame.h(),
                state.slotLocked() ? 0xFFF87171 : (hasMilkBucket ? 0xFFF2EFE6 : 0xFF38BDF8));

        TraitChamberUiLayout.Rect previewBox = TraitChamberUiLayout.MOB_PREVIEW_BOX;
        if (hasVial) {
            SubjectViewportWidget.renderMobPreview(
                    g, font, x + previewBox.x(), y + previewBox.y(), previewBox.w(), previewBox.h(),
                    state.activeMobId(), state.activeMobBaby(), mouseX, mouseY
            );
        } else if (hasMilkBucket) {
            g.text(font, "Milk Purge", x + previewBox.x() + 2, y + previewBox.y() + 8, 0xFFF8FAFC);
            g.text(font, font.plainSubstrByWidth("Select trait", previewBox.w() - 4), x + previewBox.x() + 2, y + previewBox.y() + 20, 0xFF94A3B8);
        } else {
            g.text(font, font.plainSubstrByWidth("Insert Vial", previewBox.w() - 4), x + previewBox.x() + 2, y + previewBox.y() + 10, 0xFF64748B);
            g.text(font, font.plainSubstrByWidth("or Milk", previewBox.w() - 4), x + previewBox.x() + 2, y + previewBox.y() + 21, 0xFF64748B);
        }

        TraitChamberUiLayout.Rect ejectBtn = TraitChamberUiLayout.EJECT_BUTTON;
        drawButton(g, font, x + ejectBtn.x(), y + ejectBtn.y(), ejectBtn.w(), ejectBtn.h(), "Eject", true, true, mouseX, mouseY);

        TraitRegistry registry = TraitRegistry.instance();
        Set<Identifier> ownedSet = new LinkedHashSet<>(state.subjectTraits());
        List<Component> tooltip = null;

        TraitChamberUiLayout.Rect exPanel = TraitChamberUiLayout.EXISTING_TRAITS_PANEL;
        int exX = x + exPanel.x();
        int exY = y + exPanel.y();
        int exW = exPanel.w();
        g.fill(exX, exY, exX + exW, exY + exPanel.h(), 0xFF0E1726);
        g.outline(exX, exY, exW, exPanel.h(), 0xFF1E3A5F);
        g.text(font, "Existing Traits (" + ownedSet.size() + ")", exX + 5, exY + 3, 0xFF34D399);

        List<Identifier> ownedList = TraitSorting.sortOwnedTraits(ownedSet, registry);
        int rowH = 13;
        int exListTop = exY + 14;
        int maxRows = Math.max(1, (exPanel.h() - 36) / rowH);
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
                TraitLevel lvl = state.levelOrOne(tid);
                String label = TraitSorting.formatTraitLabel(def, lvl);
                int textW = def.removable() ? exRowW - 22 : exRowW - 34;
                g.text(font, font.plainSubstrByWidth(label, textW), exX + 19, ry + 2, def.removable() ? 0xFFE2E8F0 : 0xFF7DD3FC);
                if (!def.removable()) {
                    g.blit(RenderPipelines.GUI_TEXTURED, LOCK_ICON_TEX, exX + 4 + exRowW - 11, ry + 1, 0, 0, 9, 9, 9, 9);
                }
                if (hov) {
                    tooltip = buildOwnedTooltip(font, def, lvl);
                }
            }
        }
        drawScrollbar(g, exX + exW - 7, exListTop, maxRows * rowH, ownedList.size(), maxRows, ownedScroll);

        boolean removable = selectedOwnedId != null && ownedSet.contains(selectedOwnedId) && TraitConflictEngine.canRemove(selectedOwnedId, registry);
        boolean canRemove = removable && hasMilkBucket;
        TraitChamberUiLayout.Rect remBtn = TraitChamberUiLayout.REMOVE_BUTTON;
        String remLabel = confirmRemove && canRemove ? "Confirm Remove" : "Remove Trait";
        drawButton(g, font, x + remBtn.x(), y + remBtn.y(), remBtn.w(), remBtn.h(), remLabel, canRemove, confirmRemove && canRemove, mouseX, mouseY);
        if (hit(mouseX, mouseY, x + remBtn.x(), y + remBtn.y(), remBtn.w(), remBtn.h()) && selectedOwnedId != null && !canRemove) {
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

        TraitChamberUiLayout.Rect mobPanel = TraitChamberUiLayout.MOB_TRAITS_PANEL;
        int vx = x + mobPanel.x();
        int vy = y + mobPanel.y();
        int vw = mobPanel.w();
        g.fill(vx, vy, vx + vw, vy + mobPanel.h(), 0xFF0E1726);
        g.outline(vx, vy, vw, mobPanel.h(), 0xFF1E3A5F);
        g.text(font, "Mob Traits", vx + 5, vy + 3, 0xFF67E8F9);

        List<Identifier> vialTraits = orderedVialTraits(state, ownedSet);
        int listTop = vy + 14;
        int vMaxRows = Math.max(1, (mobPanel.h() - 42) / rowH);
        if (vialTraits.isEmpty()) {
            String emptyMsg = hasMilkBucket ? "Milk purge armed" : "No vial loaded";
            g.text(font, emptyMsg, vx + (vw - font.width(emptyMsg)) / 2, vy + mobPanel.h() / 2 - 4, 0xFF64748B);
        }
        vialScroll = Math.max(0, Math.min(Math.max(0, vialTraits.size() - vMaxRows), vialScroll));
        int vRowW = vialTraits.size() > vMaxRows ? vw - 14 : vw - 8;

        for (int i = 0; i < vMaxRows && (i + vialScroll) < vialTraits.size(); i++) {
            Identifier tid = vialTraits.get(i + vialScroll);
            TraitDefinition def = registry.getTrait(tid).orElse(null);
            int ry = listTop + i * rowH;
            boolean owned = ownedSet.contains(tid);
            TraitLevel curLvl = state.levelOrOne(tid);
            boolean upgradeable = owned && def != null && def.levelCap().canUpgradeFrom(curLvl);
            boolean maxed = owned && !upgradeable;
            boolean sel = tid.equals(selectedVialTraitId);
            boolean hov = hit(mouseX, mouseY, vx + 4, ry, vRowW, rowH - 1);
            int bg = maxed ? 0xFF10241A : (sel ? 0xFF0C4A6E : (hov ? 0xFF17253B : (upgradeable ? 0xFF122B22 : 0xFF101B2C)));
            g.fill(vx + 4, ry, vx + 4 + vRowW, ry + rowH - 1, bg);
            if (def != null) {
                TraitIconRenderer.render(g, def.icon(), vx + 6, ry + 1, 10);
                String upBadge = upgradeable ? "Lv." + (curLvl.value() + 1) : "";
                int rightReserve = maxed ? 34 : (upgradeable ? 24 + font.width(upBadge) : 22);
                String name = font.plainSubstrByWidth(def.displayNameText(), Math.max(24, vRowW - rightReserve));
                g.text(font, name, vx + 19, ry + 2, maxed ? 0xFF64748B : 0xFFE2E8F0);
                if (maxed) {
                    g.blit(RenderPipelines.GUI_TEXTURED, OWNED_ICON_TEX, vx + 4 + vRowW - 11, ry + 1, 0, 0, 9, 9, 9, 9);
                } else if (upgradeable) {
                    g.text(font, upBadge, vx + 4 + vRowW - font.width(upBadge) - 3, ry + 2, 0xFF34D399);
                }
                if (hov) {
                    tooltip = buildVialTooltip(font, def, owned, curLvl, upgradeable, owned ? List.of() : TraitConflictEngine.conflictsFor(tid, ownedSet, registry), registry);
                }
            }
        }
        drawScrollbar(g, vx + vw - 7, listTop, vMaxRows * rowH, vialTraits.size(), vMaxRows, vialScroll);

        Identifier selId = selectedVialTraitId;
        boolean selOwned = selId != null && ownedSet.contains(selId);
        TraitDefinition selDef = selId != null ? registry.getTrait(selId).orElse(null) : null;
        boolean selUpgradeable = selId != null && selOwned && selDef != null && selDef.levelCap().canUpgradeFrom(state.levelOrOne(selId));
        List<Identifier> conflicts = (selId != null && !selOwned)
                ? TraitConflictEngine.conflictsFor(selId, ownedSet, registry)
                : List.of();
        if (selId != null && !conflicts.isEmpty()) {
            String repNames = conflicts.stream()
                    .map(id -> registry.getTrait(id).map(TraitDefinition::displayNameText).orElse(id.getPath()))
                    .collect(Collectors.joining(", "));
            String warn = "Replaces: " + repNames;
            g.text(font, font.plainSubstrByWidth(warn, vw - 10), vx + 5, y + TraitChamberUiLayout.TRAIN_BUTTON.y() - 10, 0xFFFBBF24);
        }

        boolean canTrain = selId != null && vialTraits.contains(selId) && (!selOwned || selUpgradeable);
        String trainLabel = selUpgradeable && selId != null
                ? "Upgrade (Lv." + (state.levelOrOne(selId).value() + 1) + ")"
                : "Train";
        TraitChamberUiLayout.Rect trainBtn = TraitChamberUiLayout.TRAIN_BUTTON;
        if (confirmConflict && canTrain && !conflicts.isEmpty()) {
            int half = (trainBtn.w() - 4) / 2;
            drawButton(g, font, x + trainBtn.x(), y + trainBtn.y(), half, trainBtn.h(), "Confirm & Train", true, true, mouseX, mouseY);
            drawButton(g, font, x + trainBtn.x() + half + 4, y + trainBtn.y(), half, trainBtn.h(), "Cancel", true, false, mouseX, mouseY);
        } else {
            drawButton(g, font, x + trainBtn.x(), y + trainBtn.y(), trainBtn.w(), trainBtn.h(), trainLabel, canTrain, false, mouseX, mouseY);
        }

        return tooltip;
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
        List<Identifier> ownedList = TraitSorting.sortOwnedTraits(ownedSet, registry);
        TraitChamberUiLayout.Rect ejectBtn = TraitChamberUiLayout.EJECT_BUTTON;
        if (hit(mx, my, x + ejectBtn.x(), y + ejectBtn.y(), ejectBtn.w(), ejectBtn.h())) {
            ClientPlayNetworking.send(new dev.biosplice.network.ChamberAbortC2SPayload(pos, false));
            confirmRemove = false;
            confirmConflict = false;
            selectedOwnedId = null;
            selectedVialTraitId = null;
            return true;
        }
        TraitChamberUiLayout.Rect exPanel = TraitChamberUiLayout.EXISTING_TRAITS_PANEL;
        int exX = x + exPanel.x();
        int exY = y + exPanel.y();
        int exW = exPanel.w();
        int rowH = 13;
        int exListTop = exY + 14;
        int maxRows = Math.max(1, (exPanel.h() - 36) / rowH);
        for (int i = 0; i < maxRows && (i + ownedScroll) < ownedList.size(); i++) {
            int ry = exListTop + i * rowH;
            if (hit(mx, my, exX + 4, ry, exW - 8, rowH - 1)) {
                selectedOwnedId = ownedList.get(i + ownedScroll);
                confirmRemove = false;
                return true;
            }
        }
        TraitChamberUiLayout.Rect remBtn = TraitChamberUiLayout.REMOVE_BUTTON;
        if (selectedOwnedId != null && !ownedSet.contains(selectedOwnedId)) {
            selectedOwnedId = null;
            confirmRemove = false;
        }
        if (hit(mx, my, x + remBtn.x(), y + remBtn.y(), remBtn.w(), remBtn.h())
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

        TraitChamberUiLayout.Rect mobPanel = TraitChamberUiLayout.MOB_TRAITS_PANEL;
        int vx = x + mobPanel.x();
        int vy = y + mobPanel.y();
        int vw = mobPanel.w();
        List<Identifier> vialTraits = orderedVialTraits(state, ownedSet);
        int listTop = vy + 14;
        int vMaxRows = Math.max(1, (mobPanel.h() - 42) / rowH);
        for (int i = 0; i < vMaxRows && (i + vialScroll) < vialTraits.size(); i++) {
            int ry = listTop + i * rowH;
            if (hit(mx, my, vx + 4, ry, vw - 8, rowH - 1)) {
                Identifier tid = vialTraits.get(i + vialScroll);
                boolean owned = ownedSet.contains(tid);
                boolean upgradeable = owned && registry.getTrait(tid)
                        .map(d -> d.levelCap().canUpgradeFrom(state.levelOrOne(tid)))
                        .orElse(false);
                if (!owned || upgradeable) {
                    selectedVialTraitId = tid;
                    confirmConflict = false;
                }
                return true;
            }
        }

        Identifier chosen = selectedVialTraitId;
        boolean chosenOwned = chosen != null && ownedSet.contains(chosen);
        boolean chosenUpgradeable = chosen != null && chosenOwned && registry.getTrait(chosen)
                .map(d -> d.levelCap().canUpgradeFrom(state.levelOrOne(chosen)))
                .orElse(false);
        List<Identifier> conflicts = (chosen != null && !chosenOwned)
                ? TraitConflictEngine.conflictsFor(chosen, ownedSet, registry)
                : List.of();
        TraitChamberUiLayout.Rect trainBtn = TraitChamberUiLayout.TRAIN_BUTTON;
        if (chosen != null && vialTraits.contains(chosen) && (!chosenOwned || chosenUpgradeable)) {
            if (confirmConflict && !conflicts.isEmpty()) {
                int half = (trainBtn.w() - 4) / 2;
                if (hit(mx, my, x + trainBtn.x(), y + trainBtn.y(), half, trainBtn.h())) {
                    ClientPlayNetworking.send(new ChamberStartTrainC2SPayload(pos, state.subjectUuid().get(), chosen, conflicts));
                    confirmConflict = false;
                    selectedVialTraitId = null;
                    return true;
                }
                if (hit(mx, my, x + trainBtn.x() + half + 4, y + trainBtn.y(), half, trainBtn.h())) {
                    confirmConflict = false;
                    return true;
                }
            } else if (hit(mx, my, x + trainBtn.x(), y + trainBtn.y(), trainBtn.w(), trainBtn.h())) {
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

    public boolean mouseScrolled(int x, int y, double mx, double my, double deltaY) {
        int dir = deltaY > 0 ? -1 : 1;
        TraitChamberUiLayout.Rect exPanel = TraitChamberUiLayout.EXISTING_TRAITS_PANEL;
        if (hit(mx, my, x + exPanel.x(), y + exPanel.y(), exPanel.w(), exPanel.h())) {
            ownedScroll = Math.max(0, ownedScroll + dir);
            return true;
        }
        TraitChamberUiLayout.Rect mobPanel = TraitChamberUiLayout.MOB_TRAITS_PANEL;
        if (hit(mx, my, x + mobPanel.x(), y + mobPanel.y(), mobPanel.w(), mobPanel.h())) {
            vialScroll = Math.max(0, vialScroll + dir);
            return true;
        }
        return false;
    }

    private static List<Component> buildOwnedTooltip(Font font, TraitDefinition def, TraitLevel level) {
        List<Component> lines = new ArrayList<>(6);
        lines.add(Component.literal(TraitSorting.formatTraitLabel(def, level)).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD));
        addWrapped(lines, font, def.descriptionText(), 190, ChatFormatting.GRAY);
        lines.add(Component.literal(def.category().displayName()).withStyle(ChatFormatting.AQUA));
        if (def.levelCap().isUpgradeable()) {
            lines.add(Component.literal("Level " + level.value() + " / " + def.levelCap().maxLevel().value()).withStyle(ChatFormatting.GOLD));
        }
        if (!def.removable()) {
            addWrapped(lines, font, "Essential trait (cannot be deleted — swap via vial).", 190, ChatFormatting.YELLOW);
        }
        return lines;
    }

    private static List<Component> buildVialTooltip(
            Font font,
            TraitDefinition def,
            boolean owned,
            TraitLevel currentLevel,
            boolean upgradeable,
            List<Identifier> conflicts,
            TraitRegistry registry
    ) {
        List<Component> lines = new ArrayList<>(7);
        lines.add(Component.literal(def.displayNameText()).withStyle(owned ? ChatFormatting.GREEN : ChatFormatting.AQUA, ChatFormatting.BOLD));
        addWrapped(lines, font, def.descriptionText(), 190, ChatFormatting.GRAY);
        if (upgradeable) {
            lines.add(Component.literal("Owned Lv." + currentLevel.value() + " / " + def.levelCap().maxLevel().value() + " — Re-train to upgrade to Lv." + (currentLevel.value() + 1)).withStyle(ChatFormatting.GREEN));
        } else if (owned) {
            String msg = def.levelCap().isUpgradeable()
                    ? "Max level reached (Lv." + def.levelCap().maxLevel().value() + ")."
                    : "Already owned by subject.";
            lines.add(Component.literal(msg).withStyle(ChatFormatting.GREEN));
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

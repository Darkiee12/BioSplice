package dev.biosplice.client.screen.trait;

import dev.biosplice.domain.trait.TraitChamberState;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class SubjectViewportWidget {
    private static final Identifier CORTEX_BRAIN_TEX = BioSpliceRegistries.id("textures/gui/cortex_brain.png");
    private static final Map<String, LivingEntity> MOB_PREVIEW_CACHE = new HashMap<>();

    private SubjectViewportWidget() {}

    public static void renderSubjectAndBrain(
            GuiGraphicsExtractor g,
            Font font,
            int x,
            int y,
            int w,
            int h,
            Optional<UUID> subjectUuid,
            String subjectName,
            boolean spineHorizontal,
            TraitChamberState.Phase phase,
            int fluidColorRgb,
            int mouseX,
            int mouseY
    ) {
        g.fill(x, y, x + w, y + h, 0xFF0C1422);
        g.outline(x, y, w, h, 0xFF1E3A5F);
        g.text(font, "Subject", x + 5, y + 4, 0xFF94A3B8);
        String connLabel = switch (phase) {
            case ANALYZED_READY, ANALYZING, TRAINING, PURGING -> "CONNECTED";
            case ABORTING -> "EJECTING";
            case IDLE -> "STANDBY";
        };
        int connColor = switch (phase) {
            case ANALYZED_READY -> 0xFF34D399;
            case ANALYZING, TRAINING, PURGING -> 0xFF22D3EE;
            case ABORTING -> 0xFFFBBF24;
            case IDLE -> 0xFF64748B;
        };
        g.text(font, connLabel, x + w - 5 - font.width(connLabel), y + 4, connColor);

        boolean linked = phase.isHooked();
        renderNeuralCortex(g, font, x + 5, y + 14, w - 10, 26, linked, fluidColorRgb);

        Minecraft mc = Minecraft.getInstance();
        Player subject = null;
        if (mc.level instanceof ClientLevel level && subjectUuid.isPresent()) {
            subject = level.getPlayerByUUID(subjectUuid.get());
        }
        if (subject != null) {
            int entityX0 = x + 6;
            int entityY0 = y + 42;
            int entityX1 = x + w - 6;
            int entityY1 = y + h - 14;
            int scale = Math.max(14, Math.min(28, (entityY1 - entityY0) / 2));
            InventoryScreen.extractEntityInInventoryFollowsMouse(
                    g, entityX0, entityY0, entityX1, entityY1, scale, 0.0625f, (float) mouseX, (float) mouseY, subject
            );
        } else {
            String empty = "No Subject";
            g.text(font, empty, x + (w - font.width(empty)) / 2, y + 42 + (h - 56) / 2 - 4, 0xFF64748B);
        }

        String footer = subjectName.isEmpty() ? "Stand in chamber" : font.plainSubstrByWidth(subjectName, w - 10);
        g.text(font, footer, x + 5, y + h - 11, subject != null ? 0xFFE2E8F0 : 0xFF64748B);
    }

    private static void renderNeuralCortex(
            GuiGraphicsExtractor g,
            Font font,
            int bx,
            int by,
            int bw,
            int bh,
            boolean linked,
            int fluidColorRgb
    ) {
        int accent = linked ? (0xFF000000 | (fluidColorRgb != 0 ? fluidColorRgb : 0x22D3EE)) : 0xFF334155;
        g.fill(bx, by, bx + bw, by + bh, 0xFF070E1A);
        g.outline(bx, by, bw, bh, linked ? 0xFF155E75 : 0xFF1E293B);

        for (int gx = bx + 6; gx < bx + bw - 4; gx += 12) {
            g.fill(gx, by + 1, gx + 1, by + bh - 1, 0x1822D3EE);
        }
        g.fill(bx + 1, by + bh / 2, bx + bw - 1, by + bh / 2 + 1, 0x1822D3EE);

        int brainX = bx + 3;
        int brainY = by + 1;
        g.blit(RenderPipelines.GUI_TEXTURED, CORTEX_BRAIN_TEX, brainX, brainY, 0, 0, 32, 24, 32, 24);
        if (!linked) {
            g.fill(brainX, brainY, brainX + 32, brainY + 24, 0x99070E1A);
        }

        int pulse = (int) ((System.currentTimeMillis() / 120L) % 6L);
        int synX = bx + bw - 8;
        int synY = by + 13;
        int lineStartX = brainX + 32;
        g.fill(lineStartX, synY, synX, synY + 1, linked ? 0xFF0E7490 : 0xFF1E293B);
        if (linked) {
            int dotX = lineStartX + (Math.max(1, synX - lineStartX - 3) * pulse) / 6;
            g.fill(dotX, synY - 1, dotX + 3, synY + 2, accent);
            g.fill(synX - 2, synY - 2, synX + 3, synY + 3, 0x6634D399);
            g.fill(synX - 1, synY - 1, synX + 2, synY + 2, 0xFF34D399);
        } else {
            g.fill(synX - 1, synY - 1, synX + 2, synY + 2, 0xFF475569);
        }
        g.text(font, "CORTEX", bx + 38, by + 3, linked ? 0xFF67E8F9 : 0xFF475569);
    }

    public static void renderMobPreview(
            GuiGraphicsExtractor g,
            Font font,
            int x,
            int y,
            int w,
            int h,
            Optional<String> mobIdOpt,
            boolean baby,
            int mouseX,
            int mouseY
    ) {
        g.fill(x, y, x + w, y + h, 0xFF0C1422);
        g.outline(x, y, w, h, 0xFF1E3A5F);
        if (mobIdOpt.isEmpty()) {
            String msg = "Insert Vial";
            g.text(font, msg, x + (w - font.width(msg)) / 2, y + h / 2 - 4, 0xFF64748B);
            return;
        }
        LivingEntity entity = getOrCreateMobPreview(mobIdOpt.get(), baby);
        if (entity != null) {
            float maxDim = Math.max(0.5f, Math.max(entity.getBbHeight(), entity.getBbWidth() * 1.15f));
            int scale = Math.max(10, Math.min(24, Math.round(((h - 14) * 0.52f) / maxDim)));
            InventoryScreen.extractEntityInInventoryFollowsMouse(
                    g, x + 2, y + 4, x + w - 2, y + h - 10, scale, 0.0625f, (float) mouseX, (float) mouseY, entity
            );
        }
        String baseName = entity != null
                ? entity.getType().getDescription().getString()
                : formatMobDisplayName(mobIdOpt.get());
        String label = baseName + (baby ? " (Baby)" : "");
        g.text(font, font.plainSubstrByWidth(label, w - 6), x + 3, y + h - 9, 0xFFBAE6FD);
    }

    private static String formatMobDisplayName(String rawId) {
        String path = rawId.contains(":") ? rawId.substring(rawId.indexOf(':') + 1) : rawId;
        String[] parts = path.split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.isEmpty() ? path : sb.toString();
    }

    private static @Nullable LivingEntity getOrCreateMobPreview(String mobId, boolean baby) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.level instanceof ClientLevel level)) {
            return null;
        }
        String cacheKey = mobId + "|" + baby;
        LivingEntity cached = MOB_PREVIEW_CACHE.get(cacheKey);
        if (cached != null) {
            if (cached.level() == level) {
                return cached;
            }
            MOB_PREVIEW_CACHE.clear();
        }
        Identifier id = Identifier.tryParse(mobId);
        if (id == null) {
            return null;
        }
        var typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(id);
        if (typeOpt.isEmpty()) {
            return null;
        }
        var created = typeOpt.get().create(level, EntitySpawnReason.LOAD);
        if (created instanceof LivingEntity living) {
            if (living instanceof net.minecraft.world.entity.AgeableMob ageable) {
                ageable.setBaby(baby);
            }
            MOB_PREVIEW_CACHE.put(cacheKey, living);
            return living;
        }
        return null;
    }
}

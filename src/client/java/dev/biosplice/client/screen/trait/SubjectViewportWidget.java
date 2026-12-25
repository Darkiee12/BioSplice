package dev.biosplice.client.screen.trait;

import dev.biosplice.domain.trait.TraitChamberState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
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

        Minecraft mc = Minecraft.getInstance();
        Player subject = null;
        if (mc.level instanceof ClientLevel level && subjectUuid.isPresent()) {
            subject = level.getPlayerByUUID(subjectUuid.get());
        }
        if (subject != null) {
            int entityX0 = x + 6;
            int entityY0 = y + 8;
            int entityX1 = x + w - 6;
            int entityY1 = y + h - 16;
            int scale = Math.max(16, Math.min(34, (entityY1 - entityY0) / 2));
            InventoryScreen.extractEntityInInventoryFollowsMouse(
                    g, entityX0, entityY0, entityX1, entityY1, scale, 0.0625f, (float) mouseX, (float) mouseY, subject
            );
        } else {
            String empty = "No subject";
            g.text(font, empty, x + (w - font.width(empty)) / 2, y + h / 2 - 4, 0xFF64748B);
        }

        if (!subjectName.isEmpty()) {
            String footer = font.plainSubstrByWidth(subjectName, w - 10);
            g.text(font, footer, x + (w - font.width(footer)) / 2, y + h - 12, 0xFFE2E8F0);
        }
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
        if (mobIdOpt.isEmpty()) {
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
        g.text(font, font.plainSubstrByWidth(label, w - 6), x + 3, y + h - 9, 0xFFE2E8F0);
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

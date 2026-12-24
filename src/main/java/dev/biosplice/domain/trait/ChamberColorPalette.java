package dev.biosplice.domain.trait;

import net.minecraft.resources.Identifier;

import java.util.Map;
import java.util.Optional;

public final class ChamberColorPalette {
    public static final int BLOOD_CRIMSON_PRIMARY = 0x9E1220;
    public static final int BLOOD_CRIMSON_SECONDARY = 0xE62E3D;
    public static final int SCAN_CYAN = 0x38BDF8;

    private static final Map<String, Integer> VANILLA_FALLBACK = Map.ofEntries(
            Map.entry("minecraft:creeper", 0x3FBF4F),
            Map.entry("minecraft:spider", 0x4A3A3A),
            Map.entry("minecraft:cave_spider", 0x1E5159),
            Map.entry("minecraft:enderman", 0x9B30FF),
            Map.entry("minecraft:warden", 0x0E7490),
            Map.entry("minecraft:blaze", 0xF59E0B),
            Map.entry("minecraft:axolotl", 0xF48FB1),
            Map.entry("minecraft:allay", 0x67E8F9),
            Map.entry("minecraft:wither", 0x2D2D34),
            Map.entry("minecraft:breeze", 0x93C5FD),
            Map.entry("minecraft:shulker", 0x9467A6),
            Map.entry("minecraft:dolphin", 0x7FA8C9),
            Map.entry("minecraft:zombie", 0x4E8046),
            Map.entry("minecraft:skeleton", 0xD4D4D4),
            Map.entry("minecraft:bee", 0xFACC15),
            Map.entry("minecraft:wolf", 0xBDBDBD),
            Map.entry("minecraft:llama", 0xD2B48C),
            Map.entry("minecraft:donkey", 0x7A6855),
            Map.entry("minecraft:mule", 0x5E4A3A),
            Map.entry("minecraft:horse", 0x9C6B3B),
            Map.entry("minecraft:fox", 0xE67E22),
            Map.entry("minecraft:cat", 0xE6B17E)
    );

    private ChamberColorPalette() {}

    public static int resolvePrimaryRgb(String mobId, Optional<Integer> vialColorHint, TraitRegistryView registry) {
        Identifier parsed = MobTraitMapping.parseMobId(mobId);
        if (parsed != null) {
            Optional<Integer> fromProfile = registry.fluidColorForMob(parsed);
            if (fromProfile.isPresent()) {
                return fromProfile.get() & 0xFFFFFF;
            }
            Integer fromVanilla = VANILLA_FALLBACK.get(parsed.toString());
            if (fromVanilla != null) {
                return fromVanilla & 0xFFFFFF;
            }
        }
        if (vialColorHint.isPresent()) {
            return vialColorHint.get() & 0xFFFFFF;
        }
        return deterministicHsvRgb(mobId == null ? "biosplice:default" : mobId);
    }

    public static int brightenRgb(int rgb, float factor) {
        int r = Math.min(255, Math.round(((rgb >> 16) & 0xFF) * factor));
        int g = Math.min(255, Math.round(((rgb >> 8) & 0xFF) * factor));
        int b = Math.min(255, Math.round((rgb & 0xFF) * factor));
        return (r << 16) | (g << 8) | b;
    }

    public static int deterministicHsvRgb(String key) {
        int hash = key.hashCode();
        float hue = ((hash & 0x7FFFFFFF) % 360) / 360.0f;
        float sat = 0.68f;
        float val = 0.88f;
        int h = (int) (hue * 6.0f);
        float f = hue * 6.0f - h;
        float p = val * (1.0f - sat);
        float q = val * (1.0f - f * sat);
        float t = val * (1.0f - (1.0f - f) * sat);
        float r, g, b;
        switch (h % 6) {
            case 0 -> { r = val; g = t; b = p; }
            case 1 -> { r = q; g = val; b = p; }
            case 2 -> { r = p; g = val; b = t; }
            case 3 -> { r = p; g = q; b = val; }
            case 4 -> { r = t; g = p; b = val; }
            default -> { r = val; g = p; b = q; }
        }
        return (Math.round(r * 255.0f) << 16) | (Math.round(g * 255.0f) << 8) | Math.round(b * 255.0f);
    }
}

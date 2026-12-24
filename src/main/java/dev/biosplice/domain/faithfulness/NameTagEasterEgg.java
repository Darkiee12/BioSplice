package dev.biosplice.domain.faithfulness;

import java.util.Set;

public enum NameTagEasterEgg {
    NONE,
    JEB_RAINBOW,
    INVERTED_DINNERBONE,
    TOAST_RABBIT,
    JOHNNY_VINDICATOR;

    private static final Set<String> DINNERBONE_EXEMPT_MOBS = Set.of(
            "minecraft:ender_dragon",
            "minecraft:squid",
            "minecraft:glow_squid"
    );

    public static NameTagEasterEgg resolve(String mobId, String customName) {
        if (customName.isEmpty()) {
            return NONE;
        }
        if ("jeb_".equals(customName) && "minecraft:sheep".equals(mobId)) {
            return JEB_RAINBOW;
        }
        if ("Toast".equals(customName) && "minecraft:rabbit".equals(mobId)) {
            return TOAST_RABBIT;
        }
        if ("Johnny".equals(customName) && "minecraft:vindicator".equals(mobId)) {
            return JOHNNY_VINDICATOR;
        }
        if (("Dinnerbone".equals(customName) || "Grumm".equals(customName))
                && !DINNERBONE_EXEMPT_MOBS.contains(mobId)) {
            return INVERTED_DINNERBONE;
        }
        return NONE;
    }
}

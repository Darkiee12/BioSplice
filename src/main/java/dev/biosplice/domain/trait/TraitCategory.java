package dev.biosplice.domain.trait;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Locale;

public enum TraitCategory {
    PHYSICAL("physical", "Physical", "PHY", 0xFF38BDF8),
    SURVIVAL("survival", "Survival & Defense", "SRV", 0xFF34D399),
    MOBILITY("mobility", "Mobility & Traversal", "MOB", 0xFFA78BFA),
    COMBAT("combat", "Combat & Abilities", "CMB", 0xFFF87171),
    SENSES_SOCIAL("senses_social", "Senses & Social", "SNS", 0xFFFBBF24);

    public static final Codec<TraitCategory> CODEC = Codec.STRING.xmap(
            TraitCategory::fromKey,
            TraitCategory::key
    );

    public static final StreamCodec<ByteBuf, TraitCategory> STREAM_CODEC = ByteBufCodecs.STRING_UTF8.map(
            TraitCategory::fromKey,
            TraitCategory::key
    );

    private final String key;
    private final String displayName;
    private final String badge;
    private final int accentArgb;

    TraitCategory(String key, String displayName, String badge, int accentArgb) {
        this.key = key;
        this.displayName = displayName;
        this.badge = badge;
        this.accentArgb = accentArgb;
    }

    public String key() {
        return key;
    }

    public String displayName() {
        return displayName;
    }

    public String badge() {
        return badge;
    }

    public int accentArgb() {
        return accentArgb;
    }

    public static TraitCategory fromKey(String raw) {
        if (raw == null || raw.isEmpty()) {
            return PHYSICAL;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (TraitCategory category : values()) {
            if (category.key.equals(norm) || category.name().toLowerCase(Locale.ROOT).equals(norm)) {
                return category;
            }
        }
        return PHYSICAL;
    }
}

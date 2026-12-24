package dev.biosplice.domain.trait;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Locale;

public enum TraitPolarity {
    BUFF("buff", "BUF", 0xFF34D399),
    NEUTRAL("neutral", "NEU", 0xFF38BDF8),
    NERF("nerf", "NRF", 0xFFF87171);

    public static final Codec<TraitPolarity> CODEC = Codec.STRING.xmap(
            TraitPolarity::fromKey,
            TraitPolarity::key
    );

    public static final StreamCodec<ByteBuf, TraitPolarity> STREAM_CODEC = ByteBufCodecs.STRING_UTF8.map(
            TraitPolarity::fromKey,
            TraitPolarity::key
    );

    private final String key;
    private final String badge;
    private final int colorArgb;

    TraitPolarity(String key, String badge, int colorArgb) {
        this.key = key;
        this.badge = badge;
        this.colorArgb = colorArgb;
    }

    public String key() {
        return key;
    }

    public String badge() {
        return badge;
    }

    public int colorArgb() {
        return colorArgb;
    }

    public static TraitPolarity fromKey(String raw) {
        if (raw == null || raw.isEmpty()) {
            return NEUTRAL;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        for (TraitPolarity polarity : values()) {
            if (polarity.key.equals(norm) || polarity.name().toLowerCase(Locale.ROOT).equals(norm)) {
                return polarity;
            }
        }
        return NEUTRAL;
    }
}

package dev.biosplice.type;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public record RgbColor(int rgb) {
    public static final int MASK = 0x00FF_FFFF;
    public static final RgbColor WHITE = new RgbColor(0xFFFFFF);
    public static final RgbColor BLACK = new RgbColor(0x000000);

    public static final Codec<RgbColor> CODEC =
            Codec.INT.xmap(RgbColor::new, RgbColor::rgb);

    public static final StreamCodec<ByteBuf, RgbColor> STREAM_CODEC =
            ByteBufCodecs.INT.map(RgbColor::new, RgbColor::rgb);

    public RgbColor {
        rgb = rgb & MASK;
    }

    public int argb(int alpha) {
        return ((alpha & 0xFF) << 24) | rgb;
    }

    public int red() {
        return (rgb >> 16) & 0xFF;
    }

    public int green() {
        return (rgb >> 8) & 0xFF;
    }

    public int blue() {
        return rgb & 0xFF;
    }
}

package dev.biosplice.domain.trait;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public enum SpinePosture {
    UPRIGHT(0.60f, 1.80f, 1.62f),
    HORIZONTAL(0.85f, 0.95f, 0.78f);

    public static final Codec<SpinePosture> CODEC = Codec.STRING.xmap(
            raw -> "HORIZONTAL".equalsIgnoreCase(raw) ? HORIZONTAL : UPRIGHT,
            Enum::name
    );

    public static final StreamCodec<ByteBuf, SpinePosture> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(
            ordinal -> ordinal == 1 ? HORIZONTAL : UPRIGHT,
            Enum::ordinal
    );

    private final float width;
    private final float height;
    private final float eyeHeight;

    SpinePosture(float width, float height, float eyeHeight) {
        this.width = width;
        this.height = height;
        this.eyeHeight = eyeHeight;
    }

    public float width() {
        return width;
    }

    public float height() {
        return height;
    }

    public float eyeHeight() {
        return eyeHeight;
    }
}

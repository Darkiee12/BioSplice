package dev.biosplice.domain.trait;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public enum SpinePosture {
    UPRIGHT(0.60f, 1.80f, 1.62f),
    HORIZONTAL(0.85f, 0.95f, 0.78f),
    LATERAL(0.85f, 0.55f, 0.45f);

    public static final Codec<SpinePosture> CODEC = Codec.STRING.xmap(
            raw -> {
                if ("HORIZONTAL".equalsIgnoreCase(raw)) {
                    return HORIZONTAL;
                }
                if ("LATERAL".equalsIgnoreCase(raw)) {
                    return LATERAL;
                }
                return UPRIGHT;
            },
            Enum::name
    );

    public static final StreamCodec<ByteBuf, SpinePosture> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(
            ordinal -> switch (ordinal) {
                case 1 -> HORIZONTAL;
                case 2 -> LATERAL;
                default -> UPRIGHT;
            },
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

    public boolean isHorizontalLike() {
        return this == HORIZONTAL || this == LATERAL;
    }
}

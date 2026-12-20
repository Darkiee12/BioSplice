package dev.biosplice.type;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;

public record YawDegrees(float value) {
    public static final YawDegrees ZERO = new YawDegrees(0.0f);

    public static final StreamCodec<ByteBuf, YawDegrees> STREAM_CODEC = StreamCodec.of(
            (buf, v) -> buf.writeFloat(v.value),
            buf -> ofWrapped(buf.readFloat())
    );

    public YawDegrees {
        if (!Float.isFinite(value) || value < -180.0f || value >= 180.0f) {
            throw new IllegalArgumentException("YawDegrees out of range [-180, 180): " + value);
        }
        if (value == 0.0f) {
            value = 0.0f;
        }
    }

    public static YawDegrees ofWrapped(float raw) {
        if (!Float.isFinite(raw)) {
            return ZERO;
        }
        float wrapped = raw % 360.0f;
        if (wrapped >= 180.0f) {
            wrapped -= 360.0f;
        }
        if (wrapped < -180.0f) {
            wrapped += 360.0f;
        }
        if (wrapped == 0.0f) {
            return ZERO;
        }
        return new YawDegrees(wrapped);
    }
}

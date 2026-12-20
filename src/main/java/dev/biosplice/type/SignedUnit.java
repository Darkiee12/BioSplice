package dev.biosplice.type;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;

public record SignedUnit(float value) {
    public static final SignedUnit ZERO = new SignedUnit(0.0f);
    public static final SignedUnit ONE = new SignedUnit(1.0f);
    public static final SignedUnit NEGATIVE_ONE = new SignedUnit(-1.0f);

    public static final StreamCodec<ByteBuf, SignedUnit> STREAM_CODEC = StreamCodec.of(
            (buf, v) -> buf.writeFloat(v.value),
            buf -> ofClamped(buf.readFloat())
    );

    public SignedUnit {
        if (!Float.isFinite(value) || value < -1.0f || value > 1.0f) {
            throw new IllegalArgumentException("SignedUnit out of range [-1, 1]: " + value);
        }
        if (value == 0.0f) {
            value = 0.0f;
        }
    }

    public static SignedUnit ofClamped(float raw) {
        if (!Float.isFinite(raw)) {
            return ZERO;
        }
        if (raw <= -1.0f) {
            return NEGATIVE_ONE;
        }
        if (raw >= 1.0f) {
            return ONE;
        }
        if (raw == 0.0f) {
            return ZERO;
        }
        return new SignedUnit(raw);
    }
}

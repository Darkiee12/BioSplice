package dev.biosplice.type;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public record UnitInterval(float value) {
    public static final float MIN = 0.0f;
    public static final float MAX = 1.0f;
    public static final UnitInterval ZERO = new UnitInterval(MIN);
    public static final UnitInterval ONE = new UnitInterval(MAX);

    public static final Codec<UnitInterval> CODEC =
            Codec.FLOAT.xmap(UnitInterval::ofClamped, UnitInterval::value);

    public static final StreamCodec<ByteBuf, UnitInterval> STREAM_CODEC =
            ByteBufCodecs.FLOAT.map(UnitInterval::ofClamped, UnitInterval::value);

    public UnitInterval {
        if (!Float.isFinite(value) || value < MIN || value > MAX) {
            throw new IllegalArgumentException("Expected finite value in [0.0, 1.0], got: " + value);
        }
        value = value == -0.0f ? 0.0f : value;
    }

    public static UnitInterval ofClamped(float raw) {
        if (!Float.isFinite(raw) || raw <= MIN) {
            return ZERO;
        }
        if (raw >= MAX) {
            return ONE;
        }
        return new UnitInterval(raw);
    }

    public boolean isZero() {
        return value <= MIN;
    }

    public boolean isComplete() {
        return value >= MAX;
    }

    public int percent() {
        return Math.round(value * 100.0f);
    }
}

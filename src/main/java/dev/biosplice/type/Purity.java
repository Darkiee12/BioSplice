package dev.biosplice.type;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public record Purity(int value) {
    public static final int MIN = 0;
    public static final int MAX = 100;
    public static final Purity ZERO = new Purity(MIN);
    public static final Purity FULL = new Purity(MAX);

    public static final Codec<Purity> CODEC =
            Codec.INT.xmap(Purity::clamped, Purity::value);

    public static final StreamCodec<ByteBuf, Purity> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(Purity::clamped, Purity::value);

    public Purity {
        if (value < MIN || value > MAX) {
            throw new IllegalArgumentException("Expected purity in [0, 100], got: " + value);
        }
    }

    public static Purity clamped(int raw) {
        if (raw <= MIN) {
            return ZERO;
        }
        if (raw >= MAX) {
            return FULL;
        }
        return new Purity(raw);
    }

    public float asFraction() {
        return value / 100.0f;
    }

    public boolean isPure() {
        return value == MAX;
    }

    public boolean isPositive() {
        return value > MIN;
    }
}

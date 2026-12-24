package dev.biosplice.domain.trait;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.Optional;

public record TraitLevel(int value) implements Comparable<TraitLevel> {
    public static final int MIN_VALUE = 1;
    public static final int MAX_VALUE = 255;
    private static final TraitLevel[] CACHE = createCache();
    public static final TraitLevel ONE = CACHE[0];

    public static final Codec<TraitLevel> CODEC = Codec.intRange(MIN_VALUE, MAX_VALUE)
            .xmap(TraitLevel::of, TraitLevel::value);

    public static final StreamCodec<ByteBuf, TraitLevel> STREAM_CODEC = StreamCodec.of(
            (buf, level) -> buf.writeByte(level.value),
            buf -> TraitLevel.of(Byte.toUnsignedInt(buf.readByte()))
    );

    public TraitLevel {
        if (value < MIN_VALUE || value > MAX_VALUE) {
            throw new IllegalArgumentException("TraitLevel must be in 1..255, got " + value);
        }
    }

    private static TraitLevel[] createCache() {
        TraitLevel[] out = new TraitLevel[16];
        for (int i = 0; i < out.length; i++) {
            out[i] = new TraitLevel(i + 1);
        }
        return out;
    }

    public static TraitLevel of(int value) {
        if (value >= MIN_VALUE && value <= CACHE.length) {
            return CACHE[value - 1];
        }
        return new TraitLevel(value);
    }

    public int amplifier() {
        return value - 1;
    }

    public Optional<TraitLevel> incrementWithin(LevelCap cap) {
        if (value >= cap.maxLevel().value()) {
            return Optional.empty();
        }
        return Optional.of(of(value + 1));
    }

    public Optional<TraitLevel> decrement() {
        if (value <= MIN_VALUE) {
            return Optional.empty();
        }
        return Optional.of(of(value - 1));
    }

    public TraitLevel clampedTo(LevelCap cap) {
        int max = cap.maxLevel().value();
        return value <= max ? this : cap.maxLevel();
    }

    public String roman() {
        return switch (value) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            case 6 -> "VI";
            case 7 -> "VII";
            case 8 -> "VIII";
            case 9 -> "IX";
            case 10 -> "X";
            default -> String.valueOf(value);
        };
    }

    @Override
    public int compareTo(TraitLevel other) {
        return Integer.compare(this.value, other.value);
    }
}

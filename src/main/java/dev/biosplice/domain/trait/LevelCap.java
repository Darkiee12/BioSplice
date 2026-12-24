package dev.biosplice.domain.trait;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;

import java.util.Objects;

public sealed interface LevelCap permits LevelCap.Fixed, LevelCap.Bounded {

    enum Fixed implements LevelCap {
        INSTANCE;

        @Override
        public TraitLevel maxLevel() {
            return TraitLevel.ONE;
        }
    }

    record Bounded(TraitLevel max) implements LevelCap {
        public Bounded {
            Objects.requireNonNull(max, "max");
            if (max.value() < 2) {
                throw new IllegalArgumentException("Bounded LevelCap max must be >= 2, got " + max.value());
            }
        }

        @Override
        public TraitLevel maxLevel() {
            return max;
        }
    }

    TraitLevel maxLevel();

    default boolean isUpgradeable() {
        return this instanceof Bounded;
    }

    default boolean canUpgradeFrom(TraitLevel current) {
        return current.value() < maxLevel().value();
    }

    default TraitLevel clamp(TraitLevel level) {
        return level.clampedTo(this);
    }

    static LevelCap ofMax(int max) {
        if (max <= 1) {
            return Fixed.INSTANCE;
        }
        return new Bounded(TraitLevel.of(max));
    }

    Codec<LevelCap> CODEC = Codec.intRange(TraitLevel.MIN_VALUE, TraitLevel.MAX_VALUE)
            .xmap(LevelCap::ofMax, cap -> cap.maxLevel().value());

    StreamCodec<ByteBuf, LevelCap> STREAM_CODEC = StreamCodec.of(
            (buf, cap) -> buf.writeByte(cap.maxLevel().value()),
            buf -> ofMax(Byte.toUnsignedInt(buf.readByte()))
    );
}

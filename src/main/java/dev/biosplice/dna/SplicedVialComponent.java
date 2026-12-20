package dev.biosplice.dna;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.biosplice.type.Purity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Objects;

public record SplicedVialComponent(
        DnaVialComponent source,
        DnaVialComponent target,
        long splicedAtTick
) {
    public SplicedVialComponent {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(target, "target");
        splicedAtTick = Math.max(0L, splicedAtTick);
    }

    public SplicedVialComponent(DnaVialComponent source, DnaVialComponent target) {
        this(source, target, 0L);
    }

    public static final Codec<SplicedVialComponent> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            DnaVialComponent.CODEC.fieldOf("source").forGetter(SplicedVialComponent::source),
            DnaVialComponent.CODEC.fieldOf("target").forGetter(SplicedVialComponent::target),
            Codec.LONG.optionalFieldOf("spliced_at_tick", 0L).forGetter(SplicedVialComponent::splicedAtTick)
    ).apply(instance, SplicedVialComponent::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, SplicedVialComponent> STREAM_CODEC = StreamCodec.composite(
            DnaVialComponent.STREAM_CODEC, SplicedVialComponent::source,
            DnaVialComponent.STREAM_CODEC, SplicedVialComponent::target,
            ByteBufCodecs.VAR_LONG, SplicedVialComponent::splicedAtTick,
            SplicedVialComponent::new
    );

    public int basePurity() {
        return Math.min(source.purity(), target.purity());
    }

    public int combinedPurity(long gameTime) {
        int sP = source.effectivePurity(gameTime);
        int tP = target.effectivePurity(gameTime);
        Purity base = Purity.clamped(Math.min(sP, tP));
        return SampleDecay.apply(base, splicedAtTick, gameTime).value();
    }

    public SplicedVialComponent refreshed(long currentGameTime) {
        long nextTick = splicedAtTick > 0L ? currentGameTime : 0L;
        return new SplicedVialComponent(source.refreshed(currentGameTime), target.refreshed(currentGameTime), nextTick);
    }
}

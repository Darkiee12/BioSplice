package dev.biosplice.domain.trait;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

public record MobTraitProfile(
        Identifier id,
        List<Identifier> entityTypes,
        List<Identifier> entityTags,
        List<Identifier> adultTraits,
        List<Identifier> babyTraits,
        Optional<Integer> fluidColorRgb
) {
    public MobTraitProfile {
        Objects.requireNonNull(id, "id");
        entityTypes = List.copyOf(Objects.requireNonNull(entityTypes, "entityTypes"));
        entityTags = List.copyOf(Objects.requireNonNull(entityTags, "entityTags"));
        adultTraits = List.copyOf(Objects.requireNonNull(adultTraits, "adultTraits"));
        babyTraits = List.copyOf(Objects.requireNonNull(babyTraits, "babyTraits"));
        fluidColorRgb = Objects.requireNonNull(fluidColorRgb, "fluidColorRgb");
    }

    public static final Codec<MobTraitProfile> JSON_CODEC = RecordCodecBuilder.create(i -> i.group(
            Identifier.CODEC.optionalFieldOf("id", Identifier.fromNamespaceAndPath("biosplice", "unknown")).forGetter(MobTraitProfile::id),
            Identifier.CODEC.listOf().optionalFieldOf("entity_types", List.of()).forGetter(MobTraitProfile::entityTypes),
            Identifier.CODEC.listOf().optionalFieldOf("entity_tags", List.of()).forGetter(MobTraitProfile::entityTags),
            Identifier.CODEC.listOf().optionalFieldOf("adult_traits", List.of()).forGetter(MobTraitProfile::adultTraits),
            Identifier.CODEC.listOf().optionalFieldOf("baby_traits", List.of()).forGetter(MobTraitProfile::babyTraits),
            Codec.INT.optionalFieldOf("fluid_color_rgb").forGetter(MobTraitProfile::fluidColorRgb)
    ).apply(i, MobTraitProfile::new));

    public static final StreamCodec<ByteBuf, MobTraitProfile> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                Identifier.STREAM_CODEC.encode(buf, p.id());
                Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, p.entityTypes());
                Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, p.entityTags());
                Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, p.adultTraits());
                Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, p.babyTraits());
                buf.writeBoolean(p.fluidColorRgb().isPresent());
                p.fluidColorRgb().ifPresent(buf::writeInt);
            },
            buf -> {
                Identifier id = Identifier.STREAM_CODEC.decode(buf);
                List<Identifier> entities = Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf);
                List<Identifier> tags = Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf);
                List<Identifier> adult = Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf);
                List<Identifier> baby = Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf);
                Optional<Integer> color = buf.readBoolean() ? Optional.of(buf.readInt()) : Optional.empty();
                return new MobTraitProfile(id, entities, tags, adult, baby, color);
            }
    );

    public MobTraitProfile withId(Identifier overrideId) {
        return new MobTraitProfile(overrideId, entityTypes, entityTags, adultTraits, babyTraits, fluidColorRgb);
    }
}

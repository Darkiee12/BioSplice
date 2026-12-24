package dev.biosplice.domain.trait;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import java.util.Locale;
import java.util.Objects;

public sealed interface TraitIcon permits
        TraitIcon.ItemStackIcon,
        TraitIcon.Sprite,
        TraitIcon.MobHeadIcon,
        TraitIcon.GlyphShape {

    enum Shape {
        CIRCLE,
        DIAMOND,
        HEX,
        TRIANGLE,
        EYE,
        SPINE,
        SCALE;

        public static final Codec<Shape> CODEC = Codec.STRING.xmap(
                Shape::fromName,
                s -> s.name().toLowerCase(Locale.ROOT)
        );

        public static Shape fromName(String raw) {
            if (raw == null) {
                return CIRCLE;
            }
            String norm = raw.trim().toUpperCase(Locale.ROOT);
            for (Shape s : values()) {
                if (s.name().equals(norm)) {
                    return s;
                }
            }
            return CIRCLE;
        }
    }

    String kind();

    record ItemStackIcon(Identifier itemId) implements TraitIcon {
        public static final MapCodec<ItemStackIcon> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Identifier.CODEC.fieldOf("item").forGetter(ItemStackIcon::itemId)
        ).apply(i, ItemStackIcon::new));

        public ItemStackIcon {
            Objects.requireNonNull(itemId, "itemId");
        }

        @Override
        public String kind() {
            return "item";
        }
    }

    record Sprite(Identifier textureId, int colorTint) implements TraitIcon {
        public static final MapCodec<Sprite> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Identifier.CODEC.fieldOf("texture").forGetter(Sprite::textureId),
                Codec.INT.optionalFieldOf("tint", 0xFFFFFFFF).forGetter(Sprite::colorTint)
        ).apply(i, Sprite::new));

        public Sprite {
            Objects.requireNonNull(textureId, "textureId");
        }

        @Override
        public String kind() {
            return "sprite";
        }
    }

    record MobHeadIcon(Identifier entityTypeId) implements TraitIcon {
        public static final MapCodec<MobHeadIcon> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Identifier.CODEC.fieldOf("entity").forGetter(MobHeadIcon::entityTypeId)
        ).apply(i, MobHeadIcon::new));

        public MobHeadIcon {
            Objects.requireNonNull(entityTypeId, "entityTypeId");
        }

        @Override
        public String kind() {
            return "mob_head";
        }
    }

    record GlyphShape(Shape shape, int colorArgb) implements TraitIcon {
        public static final MapCodec<GlyphShape> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Shape.CODEC.optionalFieldOf("shape", Shape.CIRCLE).forGetter(GlyphShape::shape),
                Codec.INT.optionalFieldOf("color", 0xFF38BDF8).forGetter(GlyphShape::colorArgb)
        ).apply(i, GlyphShape::new));

        public GlyphShape {
            Objects.requireNonNull(shape, "shape");
        }

        @Override
        public String kind() {
            return "glyph";
        }
    }

    Codec<TraitIcon> CODEC = Codec.STRING.dispatch(
            "type",
            TraitIcon::kind,
            type -> switch (type) {
                case "item" -> ItemStackIcon.MAP_CODEC;
                case "sprite" -> Sprite.MAP_CODEC;
                case "mob_head" -> MobHeadIcon.MAP_CODEC;
                default -> GlyphShape.MAP_CODEC;
            }
    );

    StreamCodec<ByteBuf, TraitIcon> STREAM_CODEC = StreamCodec.of(
            (buf, icon) -> {
                ByteBufCodecs.STRING_UTF8.encode(buf, icon.kind());
                switch (icon) {
                    case ItemStackIcon item -> Identifier.STREAM_CODEC.encode(buf, item.itemId());
                    case Sprite sprite -> {
                        Identifier.STREAM_CODEC.encode(buf, sprite.textureId());
                        buf.writeInt(sprite.colorTint());
                    }
                    case MobHeadIcon head -> Identifier.STREAM_CODEC.encode(buf, head.entityTypeId());
                    case GlyphShape glyph -> {
                        ByteBufCodecs.STRING_UTF8.encode(buf, glyph.shape().name());
                        buf.writeInt(glyph.colorArgb());
                    }
                }
            },
            buf -> {
                String kind = ByteBufCodecs.STRING_UTF8.decode(buf);
                return switch (kind) {
                    case "item" -> new ItemStackIcon(Identifier.STREAM_CODEC.decode(buf));
                    case "sprite" -> new Sprite(Identifier.STREAM_CODEC.decode(buf), buf.readInt());
                    case "mob_head" -> new MobHeadIcon(Identifier.STREAM_CODEC.decode(buf));
                    default -> new GlyphShape(Shape.fromName(ByteBufCodecs.STRING_UTF8.decode(buf)), buf.readInt());
                };
            }
    );
}

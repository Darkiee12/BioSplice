package dev.biosplice.domain.trait;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public record TraitDefinition(
        Identifier id,
        String displayNameText,
        String descriptionText,
        TraitCategory category,
        TraitPolarity polarity,
        TraitIcon icon,
        float trainingTimeMultiplier,
        Set<Identifier> exclusiveSets,
        List<Identifier> conflictsWith,
        Optional<Identifier> slot,
        List<TraitBehavior> behaviors,
        boolean selectableFromVial,
        boolean removable,
        boolean preserveWhenMorphed,
        LevelCap levelCap
) {
    public static final float MIN_MULTIPLIER = 0.05f;
    public static final float MAX_MULTIPLIER = 10.0f;

    public TraitDefinition(
            Identifier id,
            String displayNameText,
            String descriptionText,
            TraitCategory category,
            TraitPolarity polarity,
            TraitIcon icon,
            float trainingTimeMultiplier,
            Set<Identifier> exclusiveSets,
            List<Identifier> conflictsWith,
            Optional<Identifier> slot,
            List<TraitBehavior> behaviors,
            boolean selectableFromVial,
            boolean removable,
            boolean preserveWhenMorphed
    ) {
        this(
                id, displayNameText, descriptionText, category, polarity, icon,
                trainingTimeMultiplier, exclusiveSets, conflictsWith, slot, behaviors,
                selectableFromVial, removable, preserveWhenMorphed, LevelCap.Fixed.INSTANCE
        );
    }

    public TraitDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayNameText, "displayNameText");
        Objects.requireNonNull(descriptionText, "descriptionText");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(polarity, "polarity");
        Objects.requireNonNull(icon, "icon");
        if (!Float.isFinite(trainingTimeMultiplier)) {
            trainingTimeMultiplier = 1.0f;
        }
        trainingTimeMultiplier = Math.max(MIN_MULTIPLIER, Math.min(MAX_MULTIPLIER, trainingTimeMultiplier));
        exclusiveSets = Set.copyOf(Objects.requireNonNull(exclusiveSets, "exclusiveSets"));
        conflictsWith = List.copyOf(Objects.requireNonNull(conflictsWith, "conflictsWith"));
        slot = Objects.requireNonNull(slot, "slot");
        behaviors = List.copyOf(Objects.requireNonNull(behaviors, "behaviors"));
        Objects.requireNonNull(levelCap, "levelCap");
    }

    public Component displayName() {
        return Component.literal(displayNameText);
    }

    public Component description() {
        return Component.literal(descriptionText);
    }

    public boolean requiresHorizontalSpine() {
        return id.equals(BuiltInTraits.SADDLEABLE_BACK);
    }

    public static final Codec<TraitDefinition> JSON_CODEC = RecordCodecBuilder.create(i -> i.group(
            Identifier.CODEC.optionalFieldOf("id", Identifier.fromNamespaceAndPath("biosplice", "unknown")).forGetter(TraitDefinition::id),
            Codec.STRING.fieldOf("display_name").forGetter(TraitDefinition::displayNameText),
            Codec.STRING.fieldOf("description").forGetter(TraitDefinition::descriptionText),
            TraitCategory.CODEC.optionalFieldOf("category", TraitCategory.PHYSICAL).forGetter(TraitDefinition::category),
            TraitPolarity.CODEC.optionalFieldOf("polarity", TraitPolarity.BUFF).forGetter(TraitDefinition::polarity),
            TraitIcon.CODEC.optionalFieldOf("icon", new TraitIcon.GlyphShape(TraitIcon.Shape.CIRCLE, 0xFF38BDF8)).forGetter(TraitDefinition::icon),
            Codec.FLOAT.optionalFieldOf("training_time_multiplier", 1.0f).forGetter(TraitDefinition::trainingTimeMultiplier),
            Identifier.CODEC.listOf().optionalFieldOf("exclusive_sets", List.of()).forGetter(d -> new ArrayList<>(d.exclusiveSets())),
            Identifier.CODEC.listOf().optionalFieldOf("conflicts_with", List.of()).forGetter(TraitDefinition::conflictsWith),
            Identifier.CODEC.optionalFieldOf("slot").forGetter(TraitDefinition::slot),
            TraitBehavior.CODEC.listOf().optionalFieldOf("behaviors", List.of()).forGetter(TraitDefinition::behaviors),
            Codec.BOOL.optionalFieldOf("selectable_from_vial", true).forGetter(TraitDefinition::selectableFromVial),
            Codec.BOOL.optionalFieldOf("removable", true).forGetter(TraitDefinition::removable),
            Codec.BOOL.optionalFieldOf("preserve_when_morphed", false).forGetter(TraitDefinition::preserveWhenMorphed),
            LevelCap.CODEC.optionalFieldOf("max_level", LevelCap.Fixed.INSTANCE).forGetter(TraitDefinition::levelCap)
    ).apply(i, (id, name, desc, cat, pol, icon, mult, exSets, conflicts, slot, behaviors, selectable, removable, preserve, cap) ->
            new TraitDefinition(id, name, desc, cat, pol, icon, mult, new LinkedHashSet<>(exSets), conflicts, slot, behaviors, selectable, removable, preserve, cap)
    ));

    private static final StreamCodec<ByteBuf, List<TraitBehavior>> BEHAVIORS_STREAM_CODEC =
            ByteBufCodecs.fromCodec(TraitBehavior.CODEC).apply(ByteBufCodecs.list());

    public static final StreamCodec<ByteBuf, TraitDefinition> STREAM_CODEC = StreamCodec.of(
            (buf, def) -> {
                Identifier.STREAM_CODEC.encode(buf, def.id());
                ByteBufCodecs.STRING_UTF8.encode(buf, def.displayNameText());
                ByteBufCodecs.STRING_UTF8.encode(buf, def.descriptionText());
                TraitCategory.STREAM_CODEC.encode(buf, def.category());
                TraitPolarity.STREAM_CODEC.encode(buf, def.polarity());
                TraitIcon.STREAM_CODEC.encode(buf, def.icon());
                buf.writeFloat(def.trainingTimeMultiplier());
                Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, new ArrayList<>(def.exclusiveSets()));
                Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, def.conflictsWith());
                buf.writeBoolean(def.slot().isPresent());
                def.slot().ifPresent(s -> Identifier.STREAM_CODEC.encode(buf, s));
                BEHAVIORS_STREAM_CODEC.encode(buf, def.behaviors());
                buf.writeBoolean(def.selectableFromVial());
                buf.writeBoolean(def.removable());
                buf.writeBoolean(def.preserveWhenMorphed());
                LevelCap.STREAM_CODEC.encode(buf, def.levelCap());
            },
            buf -> {
                Identifier id = Identifier.STREAM_CODEC.decode(buf);
                String name = ByteBufCodecs.STRING_UTF8.decode(buf);
                String desc = ByteBufCodecs.STRING_UTF8.decode(buf);
                TraitCategory cat = TraitCategory.STREAM_CODEC.decode(buf);
                TraitPolarity pol = TraitPolarity.STREAM_CODEC.decode(buf);
                TraitIcon icon = TraitIcon.STREAM_CODEC.decode(buf);
                float mult = buf.readFloat();
                List<Identifier> exSets = Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf);
                List<Identifier> conflicts = Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf);
                Optional<Identifier> slot = buf.readBoolean() ? Optional.of(Identifier.STREAM_CODEC.decode(buf)) : Optional.empty();
                List<TraitBehavior> behaviors = BEHAVIORS_STREAM_CODEC.decode(buf);
                boolean selectable = buf.readBoolean();
                boolean removable = buf.readBoolean();
                boolean preserve = buf.readBoolean();
                LevelCap cap = LevelCap.STREAM_CODEC.decode(buf);
                return new TraitDefinition(id, name, desc, cat, pol, icon, mult, new LinkedHashSet<>(exSets), conflicts, slot, behaviors, selectable, removable, preserve, cap);
            }
    );

    public TraitDefinition withBehaviors(List<TraitBehavior> overrideBehaviors) {
        return new TraitDefinition(
                id, displayNameText, descriptionText, category, polarity, icon,
                trainingTimeMultiplier, exclusiveSets, conflictsWith, slot, overrideBehaviors,
                selectableFromVial, removable, preserveWhenMorphed, levelCap
        );
    }

    public TraitDefinition withId(Identifier overrideId) {
        return new TraitDefinition(
                overrideId, displayNameText, descriptionText, category, polarity, icon,
                trainingTimeMultiplier, exclusiveSets, conflictsWith, slot, behaviors,
                selectableFromVial, removable, preserveWhenMorphed, levelCap
        );
    }

    public TraitDefinition withLevelCap(LevelCap overrideCap) {
        return new TraitDefinition(
                id, displayNameText, descriptionText, category, polarity, icon,
                trainingTimeMultiplier, exclusiveSets, conflictsWith, slot, behaviors,
                selectableFromVial, removable, preserveWhenMorphed, overrideCap
        );
    }

    public TraitDefinition withAddedExclusiveSet(Identifier setId) {
        Set<Identifier> merged = new LinkedHashSet<>(exclusiveSets);
        merged.add(setId);
        return new TraitDefinition(
                id, displayNameText, descriptionText, category, polarity, icon,
                trainingTimeMultiplier, merged, conflictsWith, slot, behaviors,
                selectableFromVial, removable, preserveWhenMorphed
        );
    }
}

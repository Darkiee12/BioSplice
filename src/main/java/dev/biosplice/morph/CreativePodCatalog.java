package dev.biosplice.morph;

import dev.biosplice.dna.AvatarTarget;
import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.domain.avatar.ScaleRatio;
import dev.biosplice.domain.target.MorphTarget;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class CreativePodCatalog {
    public static final Identifier COBBLEMON_POKEMON_ID = Identifier.fromNamespaceAndPath("cobblemon", "pokemon");

    private CreativePodCatalog() {}

    public enum Kind {
        PLAYER,
        AVATAR,
        ENTITY,
        COBBLEMON
    }

    public record Entry(
            Kind kind,
            Identifier mobId,
            String variant,
            String displayName,
            String subtitle,
            String ownerName,
            CompoundTag extraData,
            Optional<AvatarTarget> avatarTarget
    ) {
        public Entry {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(mobId, "mobId");
            Objects.requireNonNull(avatarTarget, "avatarTarget");
            displayName = displayName.isBlank() ? prettifyPath(mobId.getPath()) : displayName;
            extraData = extraData.copy();
        }

        public Entry(
                Kind kind,
                Identifier mobId,
                String variant,
                String displayName,
                String subtitle,
                String ownerName,
                CompoundTag extraData
        ) {
            this(kind, mobId, variant, displayName, subtitle, ownerName, extraData, Optional.empty());
        }

        public static Entry player(UUID uuid, String playerName) {
            String safeName = playerName.isBlank() ? "Player" : playerName;
            String idStr = uuid.toString();
            return new Entry(
                    Kind.PLAYER,
                    DnaVialComponent.HUMAN_DNA_ID,
                    idStr,
                    safeName,
                    "Player",
                    safeName,
                    new CompoundTag(),
                    Optional.empty()
            );
        }

        public static Entry avatar(AvatarRef ref) {
            Objects.requireNonNull(ref, "ref");
            AvatarTarget target = new AvatarTarget(
                    ref,
                    ScaleRatio.IDENTITY,
                    MorphTarget.AvatarPresentationPolicy.STRICT_HASH_MATCH
            );
            String label = ref.displayLabel().isBlank() ? ref.canonicalKey() : ref.displayLabel();
            return new Entry(
                    Kind.AVATAR,
                    DnaVialComponent.AVATAR_DNA_ID,
                    ref.canonicalKey(),
                    label,
                    "Figura Avatar",
                    "",
                    new CompoundTag(),
                    Optional.of(target)
            );
        }

        public static Entry entity(Identifier mobId, String displayName) {
            return new Entry(
                    Kind.ENTITY,
                    mobId,
                    "",
                    displayName,
                    mobId.toString(),
                    "",
                    new CompoundTag(),
                    Optional.empty()
            );
        }

        public static Entry cobblemon(Identifier speciesId, String speciesKey, String displayName) {
            String key = speciesKey.isBlank() ? speciesId.getPath() : speciesKey;
            String label = displayName.isBlank() ? prettifyPath(key) : displayName;
            CompoundTag extra = new CompoundTag();
            extra.putString("pokemon_props", key);
            extra.putString("species_id", speciesId.toString());
            extra.putString("display_name", label);
            return new Entry(
                    Kind.COBBLEMON,
                    COBBLEMON_POKEMON_ID,
                    key,
                    label,
                    "cobblemon:" + key,
                    "",
                    extra,
                    Optional.empty()
            );
        }

        public DnaVialComponent toDnaComponent(long gameTime) {
            return toDnaComponent(gameTime, DnaLifeStage.ADULT);
        }

        public DnaVialComponent toDnaComponent(long gameTime, DnaLifeStage targetLifeStage) {
            return switch (kind) {
                case PLAYER -> new DnaVialComponent(
                        DnaVialComponent.HUMAN_DNA_ID,
                        DnaVialComponent.PLAYER_TARGET_90 * 2.0,
                        100,
                        variant,
                        DnaLifeStage.HUMAN,
                        Math.max(0L, gameTime),
                        ownerName,
                        new CompoundTag()
                );
                case AVATAR -> new DnaVialComponent(
                        DnaVialComponent.AVATAR_DNA_ID,
                        DnaVialComponent.PLAYER_TARGET_90 * 2.0,
                        100,
                        variant,
                        DnaLifeStage.HUMAN,
                        Math.max(0L, gameTime),
                        "",
                        new CompoundTag(),
                        avatarTarget
                );
                case ENTITY, COBBLEMON -> {
                    DnaLifeStage resolvedStage = (targetLifeStage == DnaLifeStage.BABY || targetLifeStage == DnaLifeStage.BABY_LOCKED)
                            ? targetLifeStage
                            : DnaLifeStage.ADULT;
                    yield new DnaVialComponent(
                            mobId,
                            20.0,
                            100,
                            variant,
                            resolvedStage,
                            0L,
                            "",
                            extraData
                    );
                }
            };
        }

        public String searchBlob() {
            return (displayName + " " + subtitle + " " + mobId + " " + variant + " " + ownerName)
                    .toLowerCase(Locale.ROOT);
        }
    }

    public static List<Entry> filter(List<Entry> entries, String query) {
        if (entries.isEmpty()) {
            return List.of();
        }
        String trimmed = query.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty()) {
            return entries;
        }
        List<Entry> exact = new ArrayList<>();
        List<Entry> prefix = new ArrayList<>();
        List<Entry> pathPrefix = new ArrayList<>();
        List<Entry> contains = new ArrayList<>();
        for (Entry entry : entries) {
            String nameLower = entry.displayName().toLowerCase(Locale.ROOT);
            String pathLower = entry.mobId().getPath().toLowerCase(Locale.ROOT);
            String variantLower = entry.variant().toLowerCase(Locale.ROOT);
            if (nameLower.equals(trimmed) || pathLower.equals(trimmed) || variantLower.equals(trimmed)) {
                exact.add(entry);
            } else if (nameLower.startsWith(trimmed)) {
                prefix.add(entry);
            } else if (pathLower.startsWith(trimmed) || variantLower.startsWith(trimmed)) {
                pathPrefix.add(entry);
            } else if (entry.searchBlob().contains(trimmed)) {
                contains.add(entry);
            }
        }
        List<Entry> combined = new ArrayList<>(exact.size() + prefix.size() + pathPrefix.size() + contains.size());
        combined.addAll(exact);
        combined.addAll(prefix);
        combined.addAll(pathPrefix);
        combined.addAll(contains);
        return combined;
    }

    public static String prettifyPath(String path) {
        if (path.isBlank()) {
            return "Unknown";
        }
        String[] parts = path.split("[_\\-]");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                sb.append(part.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return sb.isEmpty() ? path : sb.toString();
    }
}

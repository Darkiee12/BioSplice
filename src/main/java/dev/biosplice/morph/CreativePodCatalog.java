package dev.biosplice.morph;

import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.dna.DnaVialComponent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

public final class CreativePodCatalog {
    public static final Identifier COBBLEMON_POKEMON_ID = Identifier.fromNamespaceAndPath("cobblemon", "pokemon");

    private CreativePodCatalog() {}

    public enum Kind {
        PLAYER,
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
            CompoundTag extraData
    ) {
        public Entry {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(mobId, "mobId");
            variant = variant == null ? "" : variant;
            displayName = (displayName == null || displayName.isBlank()) ? prettifyPath(mobId.getPath()) : displayName;
            subtitle = subtitle == null ? "" : subtitle;
            ownerName = ownerName == null ? "" : ownerName;
            extraData = extraData == null ? new CompoundTag() : extraData.copy();
        }

        public static Entry player(UUID uuid, String playerName) {
            String safeName = (playerName == null || playerName.isBlank()) ? "Player" : playerName;
            String idStr = uuid == null ? "" : uuid.toString();
            return new Entry(
                    Kind.PLAYER,
                    DnaVialComponent.HUMAN_DNA_ID,
                    idStr,
                    safeName,
                    "Player",
                    safeName,
                    new CompoundTag()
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
                    new CompoundTag()
            );
        }

        public static Entry cobblemon(Identifier speciesId, String speciesKey, String displayName) {
            String key = (speciesKey == null || speciesKey.isBlank()) ? speciesId.getPath() : speciesKey;
            String label = (displayName == null || displayName.isBlank()) ? prettifyPath(key) : displayName;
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
                    extra
            );
        }

        public DnaVialComponent toDnaComponent(long gameTime) {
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
                case ENTITY, COBBLEMON -> new DnaVialComponent(
                        mobId,
                        20.0,
                        100,
                        variant,
                        DnaLifeStage.ADULT,
                        0L,
                        "",
                        extraData
                );
            };
        }

        public String searchBlob() {
            return (displayName + " " + subtitle + " " + mobId + " " + variant + " " + ownerName)
                    .toLowerCase(Locale.ROOT);
        }
    }

    public static List<Entry> filter(List<Entry> entries, String query) {
        if (entries == null || entries.isEmpty()) {
            return List.of();
        }
        String trimmed = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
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
        if (path == null || path.isBlank()) {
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

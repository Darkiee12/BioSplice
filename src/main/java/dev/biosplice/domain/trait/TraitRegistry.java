package dev.biosplice.domain.trait;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Reader;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class TraitRegistry implements TraitRegistryView {
    public static final Identifier TRAIT_REGISTRY_ID = Identifier.fromNamespaceAndPath("biosplice", "trait");
    public static final Identifier MOB_PROFILE_REGISTRY_ID = Identifier.fromNamespaceAndPath("biosplice", "mob_trait_profile");
    private static final Logger LOGGER = LoggerFactory.getLogger("biosplice");

    private static final TraitRegistry INSTANCE = new TraitRegistry();

    private final Map<Identifier, TraitDefinition> codeTraits = new ConcurrentHashMap<>();
    private final Map<Identifier, MobTraitProfile> codeProfiles = new ConcurrentHashMap<>();
    private final Map<Identifier, Set<Identifier>> codeExclusiveTags = new ConcurrentHashMap<>();

    private volatile Map<Identifier, TraitDefinition> activeTraits = Map.of();
    private volatile Map<Identifier, MobTraitProfile> activeProfiles = Map.of();

    private TraitRegistry() {
        TraitBehaviorRegistry.registerBuiltIns();
        BuiltInTraits.createAll().forEach(codeTraits::put);
        MobTraitMapping.createBuiltInProfiles().forEach(codeProfiles::put);
        rebuildActive(Map.of(), Map.of(), Map.of());
    }

    public static TraitRegistry instance() {
        return INSTANCE;
    }

    public void registerTrait(TraitDefinition definition) {
        Objects.requireNonNull(definition, "definition");
        codeTraits.put(definition.id(), definition);
        rebuildActive(Map.of(), Map.of(), Map.of());
    }

    public void registerMobProfile(MobTraitProfile profile) {
        Objects.requireNonNull(profile, "profile");
        codeProfiles.put(profile.id(), profile);
        rebuildActive(Map.of(), Map.of(), Map.of());
    }

    public void registerExclusiveSetMember(Identifier exclusiveSetId, Identifier traitId) {
        Objects.requireNonNull(exclusiveSetId, "exclusiveSetId");
        Objects.requireNonNull(traitId, "traitId");
        codeExclusiveTags.computeIfAbsent(exclusiveSetId, k -> ConcurrentHashMap.newKeySet()).add(traitId);
        rebuildActive(Map.of(), Map.of(), Map.of());
    }

    public void reloadFromResourceManager(ResourceManager resourceManager) {
        Map<Identifier, TraitDefinition> dataTraits = new LinkedHashMap<>();
        Map<Identifier, MobTraitProfile> dataProfiles = new LinkedHashMap<>();
        Map<Identifier, Set<Identifier>> dataExclusiveTags = new LinkedHashMap<>();

        Map<Identifier, Resource> traitResources = resourceManager.listResources(
                "biosplice/trait",
                id -> id.getPath().endsWith(".json")
        );
        for (Map.Entry<Identifier, Resource> entry : traitResources.entrySet()) {
            Identifier traitId = stripJsonPath(entry.getKey(), "biosplice/trait/");
            try (Reader reader = entry.getValue().openAsReader()) {
                JsonElement json = JsonParser.parseReader(reader);
                TraitDefinition.JSON_CODEC.parse(JsonOps.INSTANCE, json)
                        .resultOrPartial(err -> LOGGER.warn("Failed to parse trait {}: {}", traitId, err))
                        .ifPresent(def -> dataTraits.put(traitId, def.withId(traitId)));
            } catch (Exception ex) {
                LOGGER.warn("Error reading trait JSON {}: {}", traitId, ex.getMessage());
            }
        }

        Map<Identifier, Resource> profileResources = resourceManager.listResources(
                "biosplice/mob_trait_profile",
                id -> id.getPath().endsWith(".json")
        );
        for (Map.Entry<Identifier, Resource> entry : profileResources.entrySet()) {
            Identifier profileId = stripJsonPath(entry.getKey(), "biosplice/mob_trait_profile/");
            try (Reader reader = entry.getValue().openAsReader()) {
                JsonElement json = JsonParser.parseReader(reader);
                MobTraitProfile.JSON_CODEC.parse(JsonOps.INSTANCE, json)
                        .resultOrPartial(err -> LOGGER.warn("Failed to parse mob trait profile {}: {}", profileId, err))
                        .ifPresent(p -> dataProfiles.put(profileId, p.withId(profileId)));
            } catch (Exception ex) {
                LOGGER.warn("Error reading mob trait profile JSON {}: {}", profileId, ex.getMessage());
            }
        }

        Map<Identifier, Resource> tagResources = resourceManager.listResources(
                "tags/biosplice/trait/exclusive_set",
                id -> id.getPath().endsWith(".json")
        );
        for (Map.Entry<Identifier, Resource> entry : tagResources.entrySet()) {
            Identifier tagId = stripJsonPath(entry.getKey(), "tags/biosplice/trait/");
            try (Reader reader = entry.getValue().openAsReader()) {
                JsonElement json = JsonParser.parseReader(reader);
                if (json instanceof JsonObject obj && obj.has("values") && obj.get("values").isJsonArray()) {
                    Set<Identifier> members = dataExclusiveTags.computeIfAbsent(tagId, k -> new LinkedHashSet<>());
                    for (JsonElement el : obj.getAsJsonArray("values")) {
                        if (el.isJsonPrimitive()) {
                            Identifier member = Identifier.tryParse(el.getAsString());
                            if (member != null) {
                                members.add(member);
                            }
                        }
                    }
                }
            } catch (Exception ex) {
                LOGGER.warn("Error reading exclusive_set tag {}: {}", tagId, ex.getMessage());
            }
        }

        rebuildActive(dataTraits, dataProfiles, dataExclusiveTags);
    }

    public void applySyncedSnapshot(List<TraitDefinition> traits, List<MobTraitProfile> profiles) {
        Map<Identifier, TraitDefinition> previous = this.activeTraits;
        Map<Identifier, TraitDefinition> nextTraits = new LinkedHashMap<>();
        for (TraitDefinition def : traits) {
            TraitDefinition resolved = def;
            if (resolved.behaviors().isEmpty()) {
                TraitDefinition fallback = previous.getOrDefault(def.id(), codeTraits.get(def.id()));
                if (fallback != null && !fallback.behaviors().isEmpty()) {
                    resolved = resolved.withBehaviors(fallback.behaviors());
                }
            }
            nextTraits.put(resolved.id(), resolved);
        }
        Map<Identifier, MobTraitProfile> nextProfiles = new LinkedHashMap<>();
        for (MobTraitProfile profile : profiles) {
            nextProfiles.put(profile.id(), profile);
        }
        this.activeTraits = Collections.unmodifiableMap(nextTraits);
        this.activeProfiles = Collections.unmodifiableMap(nextProfiles);
    }

    private void rebuildActive(
            Map<Identifier, TraitDefinition> dataTraits,
            Map<Identifier, MobTraitProfile> dataProfiles,
            Map<Identifier, Set<Identifier>> dataExclusiveTags
    ) {
        Map<Identifier, TraitDefinition> mergedTraits = new LinkedHashMap<>(codeTraits);
        mergedTraits.putAll(dataTraits);

        applyTagMap(mergedTraits, codeExclusiveTags);
        applyTagMap(mergedTraits, dataExclusiveTags);

        Map<Identifier, MobTraitProfile> mergedProfiles = new LinkedHashMap<>(codeProfiles);
        mergedProfiles.putAll(dataProfiles);

        this.activeTraits = Collections.unmodifiableMap(mergedTraits);
        this.activeProfiles = Collections.unmodifiableMap(mergedProfiles);
    }

    private static void applyTagMap(
            Map<Identifier, TraitDefinition> traits,
            Map<Identifier, Set<Identifier>> tagMap
    ) {
        for (Map.Entry<Identifier, Set<Identifier>> entry : tagMap.entrySet()) {
            Identifier setId = entry.getKey();
            for (Identifier traitId : entry.getValue()) {
                TraitDefinition existing = traits.get(traitId);
                if (existing != null) {
                    traits.put(traitId, existing.withAddedExclusiveSet(setId));
                }
            }
        }
    }

    private static Identifier stripJsonPath(Identifier raw, String prefix) {
        String path = raw.getPath();
        if (path.startsWith(prefix)) {
            path = path.substring(prefix.length());
        }
        if (path.endsWith(".json")) {
            path = path.substring(0, path.length() - 5);
        }
        return Identifier.fromNamespaceAndPath(raw.getNamespace(), path);
    }

    @Override
    public Optional<TraitDefinition> getTrait(Identifier id) {
        return Optional.ofNullable(activeTraits.get(id));
    }

    public Optional<TraitDefinition> findByKeyOrId(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String trimmed = raw.trim();
        Identifier parsed = trimmed.contains(":")
                ? Identifier.tryParse(trimmed)
                : Identifier.fromNamespaceAndPath("biosplice", trimmed);
        if (parsed != null) {
            TraitDefinition direct = activeTraits.get(parsed);
            if (direct != null) {
                return Optional.of(direct);
            }
        }
        for (TraitDefinition def : activeTraits.values()) {
            if (def.id().getPath().equalsIgnoreCase(trimmed) || def.id().toString().equalsIgnoreCase(trimmed)) {
                return Optional.of(def);
            }
        }
        return Optional.empty();
    }

    @Override
    public Collection<TraitDefinition> allTraits() {
        return activeTraits.values();
    }

    public Collection<MobTraitProfile> allMobProfiles() {
        return activeProfiles.values();
    }

    @Override
    public List<Identifier> traitsForMob(Identifier mobId, boolean baby) {
        Set<Identifier> resolved = new LinkedHashSet<>();
        for (MobTraitProfile profile : activeProfiles.values()) {
            if (matchesProfile(profile, mobId)) {
                List<Identifier> source = baby && !profile.babyTraits().isEmpty()
                        ? profile.babyTraits()
                        : profile.adultTraits();
                for (Identifier tid : source) {
                    TraitDefinition def = activeTraits.get(tid);
                    if (def != null && def.selectableFromVial()) {
                        resolved.add(tid);
                    }
                }
            }
        }
        if (baby && activeTraits.containsKey(BuiltInTraits.BABY_SMALL)) {
            resolved.add(BuiltInTraits.BABY_SMALL);
        }
        return List.copyOf(resolved);
    }

    @Override
    public Optional<Integer> fluidColorForMob(Identifier mobId) {
        for (MobTraitProfile profile : activeProfiles.values()) {
            if (matchesProfile(profile, mobId) && profile.fluidColorRgb().isPresent()) {
                return profile.fluidColorRgb();
            }
        }
        return Optional.empty();
    }

    private static boolean matchesProfile(MobTraitProfile profile, Identifier mobId) {
        if (profile.entityTypes().contains(mobId)) {
            return true;
        }
        if (profile.entityTags().isEmpty()) {
            return false;
        }
        try {
            var holderOpt = BuiltInRegistries.ENTITY_TYPE.get(mobId);
            if (holderOpt.isEmpty()) {
                return false;
            }
            var holder = holderOpt.get();
            for (Identifier tagId : profile.entityTags()) {
                if (holder.is(TagKey.create(Registries.ENTITY_TYPE, tagId))) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public List<TraitDefinition> snapshotTraits() {
        return new ArrayList<>(activeTraits.values());
    }

    public List<MobTraitProfile> snapshotProfiles() {
        return new ArrayList<>(activeProfiles.values());
    }
}

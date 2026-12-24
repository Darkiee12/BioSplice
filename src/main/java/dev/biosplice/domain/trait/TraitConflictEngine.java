package dev.biosplice.domain.trait;

import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class TraitConflictEngine {
    private static final Logger LOGGER = LoggerFactory.getLogger("biosplice");
    private static final Set<Identifier> WARNED_UNKNOWN_IDS = ConcurrentHashMap.newKeySet();

    public record TrainingResolution(Set<Identifier> resultingTraits, List<Identifier> replacedTraits) {
        public TrainingResolution {
            resultingTraits = Collections.unmodifiableSet(new LinkedHashSet<>(resultingTraits));
            replacedTraits = List.copyOf(replacedTraits);
        }
    }

    private TraitConflictEngine() {}

    public static boolean areCompatible(Identifier aId, Identifier bId, TraitRegistryView registry) {
        if (aId.equals(bId)) {
            return true;
        }
        Optional<TraitDefinition> aOpt = registry.getTrait(aId);
        Optional<TraitDefinition> bOpt = registry.getTrait(bId);
        if (aOpt.isEmpty()) {
            warnUnknownOnce(aId);
            return true;
        }
        if (bOpt.isEmpty()) {
            warnUnknownOnce(bId);
            return true;
        }
        TraitDefinition a = aOpt.get();
        TraitDefinition b = bOpt.get();

        if (a.slot().isPresent() && b.slot().isPresent() && a.slot().get().equals(b.slot().get())) {
            return false;
        }
        for (Identifier setId : a.exclusiveSets()) {
            if (b.exclusiveSets().contains(setId)) {
                return false;
            }
        }
        if (a.conflictsWith().contains(bId) || b.conflictsWith().contains(aId)) {
            return false;
        }
        return true;
    }

    public static List<Identifier> conflictsFor(
            Identifier candidateId,
            Set<Identifier> existingIds,
            TraitRegistryView registry
    ) {
        List<Identifier> conflicts = new ArrayList<>();
        for (Identifier existing : existingIds) {
            if (!existing.equals(candidateId) && !areCompatible(candidateId, existing, registry)) {
                conflicts.add(existing);
            }
        }
        conflicts.sort(Identifier::compareTo);
        return List.copyOf(conflicts);
    }

    public static TrainingResolution resolveTrainingOutcome(
            Identifier candidateId,
            Set<Identifier> existingIds,
            TraitRegistryView registry
    ) {
        List<Identifier> replaced = conflictsFor(candidateId, existingIds, registry);
        Set<Identifier> next = new LinkedHashSet<>(existingIds);
        next.removeAll(replaced);
        next.add(candidateId);
        return new TrainingResolution(next, replaced);
    }

    public static boolean canRemove(Identifier traitId, TraitRegistryView registry) {
        Optional<TraitDefinition> defOpt = registry.getTrait(traitId);
        if (defOpt.isEmpty()) {
            return true;
        }
        return defOpt.get().removable();
    }

    public static Set<Identifier> removeTraitWithoutGrantingConflicts(
            Identifier traitId,
            Set<Identifier> existingIds,
            TraitRegistryView registry
    ) {
        if (!canRemove(traitId, registry)) {
            return existingIds;
        }
        Set<Identifier> next = new LinkedHashSet<>(existingIds);
        next.remove(traitId);
        return Collections.unmodifiableSet(next);
    }

    private static void warnUnknownOnce(Identifier id) {
        if (WARNED_UNKNOWN_IDS.add(id)) {
            LOGGER.warn("TraitConflictEngine encountered unknown trait ID from unloaded addon: {}", id);
        }
    }
}

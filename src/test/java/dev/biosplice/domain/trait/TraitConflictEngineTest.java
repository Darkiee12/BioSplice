package dev.biosplice.domain.trait;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraitConflictEngineTest {
    @Test
    void additiveTraitsCoexistWithoutConflicts() {
        TraitRegistry registry = TraitRegistry.instance();
        Set<Identifier> current = Set.of(BuiltInTraits.UPRIGHT_SPINE, BuiltInTraits.PERM_NIGHT_VISION);
        List<Identifier> conflicts = TraitConflictEngine.conflictsFor(BuiltInTraits.AQUATIC_ADAPTATION, current, registry);
        assertTrue(conflicts.isEmpty());
    }

    @Test
    void exclusiveSetReplacesPreviousMember() {
        TraitRegistry registry = TraitRegistry.instance();
        Set<Identifier> current = Set.of(BuiltInTraits.UPRIGHT_SPINE, BuiltInTraits.CREEPER_VISION);
        List<Identifier> conflicts = TraitConflictEngine.conflictsFor(BuiltInTraits.SPIDER_VISION, current, registry);
        assertEquals(List.of(BuiltInTraits.CREEPER_VISION), conflicts);

        Set<Identifier> next = TraitConflictEngine.resolveTrainingOutcome(BuiltInTraits.SPIDER_VISION, current, registry).resultingTraits();
        assertTrue(next.contains(BuiltInTraits.SPIDER_VISION));
        assertFalse(next.contains(BuiltInTraits.CREEPER_VISION));
        assertTrue(next.contains(BuiltInTraits.UPRIGHT_SPINE));
    }

    @Test
    void symmetricPairwiseConflictWorksInBothDirections() {
        TraitRegistry registry = TraitRegistry.instance();
        assertTrue(TraitConflictEngine.conflictsFor(
                BuiltInTraits.PERM_SPEED,
                Set.of(BuiltInTraits.UPRIGHT_SPINE, BuiltInTraits.PERM_SLOWNESS),
                registry
        ).contains(BuiltInTraits.PERM_SLOWNESS));

        assertTrue(TraitConflictEngine.conflictsFor(
                BuiltInTraits.PERM_SLOWNESS,
                Set.of(BuiltInTraits.UPRIGHT_SPINE, BuiltInTraits.PERM_SPEED),
                registry
        ).contains(BuiltInTraits.PERM_SPEED));
    }

    @Test
    void nonRemovableTraitCannotBeRemovedAndRemovalDoesNotGrantConflicts() {
        TraitRegistry registry = TraitRegistry.instance();
        assertFalse(TraitConflictEngine.canRemove(BuiltInTraits.UPRIGHT_SPINE, registry));
        assertFalse(TraitConflictEngine.canRemove(BuiltInTraits.HORIZONTAL_SPINE, registry));
        assertTrue(TraitConflictEngine.canRemove(BuiltInTraits.PERM_SPEED, registry));

        Set<Identifier> current = Set.of(BuiltInTraits.UPRIGHT_SPINE, BuiltInTraits.PERM_SPEED);
        Set<Identifier> after = TraitConflictEngine.removeTraitWithoutGrantingConflicts(BuiltInTraits.PERM_SPEED, current, registry);
        assertFalse(after.contains(BuiltInTraits.PERM_SPEED));
        assertFalse(after.contains(BuiltInTraits.PERM_SLOWNESS));
        assertTrue(after.contains(BuiltInTraits.UPRIGHT_SPINE));
    }

    @Test
    void unknownAddonTraitIdHandledSafely() {
        TraitRegistry registry = TraitRegistry.instance();
        Identifier unknown = Identifier.fromNamespaceAndPath("some_addon", "mystery_trait");
        assertTrue(TraitConflictEngine.conflictsFor(unknown, Set.of(BuiltInTraits.UPRIGHT_SPINE), registry).isEmpty());
        assertTrue(TraitConflictEngine.canRemove(unknown, registry));
    }
}

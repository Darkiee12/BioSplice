package dev.biosplice.domain.trait;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraitBehaviorIndexTest {
    @Test
    void emptyProfileReturnsSingletonEmptyIndexWithNoFlags() {
        TraitBehaviorIndex idx = TraitBehaviorIndex.build(PlayerTraitProfile.EMPTY, false, TraitRegistry.instance());
        assertTrue(idx.passiveKinds().isEmpty());
        assertTrue(idx.socialKinds().isEmpty());
        assertTrue(idx.damageKinds().isEmpty());
        assertTrue(idx.activeAbilityKinds().isEmpty());
        assertFalse(idx.hasAnyRepellent());
        assertFalse(idx.phobiaRule().isActive());
        assertFalse(idx.needsNearbyMobs(true));
        assertFalse(idx.needsNearbyMobs(false));
        assertFalse(idx.wallClimb());
        assertFalse(idx.slimeBounce());
        assertFalse(idx.ghastHoverGlide());
        TraitBehaviorIndex morphedEmpty = TraitBehaviorIndex.build(PlayerTraitProfile.EMPTY, true, TraitRegistry.instance());
        assertTrue(morphedEmpty.passiveKinds().isEmpty());
        assertTrue(morphedEmpty.socialKinds().isEmpty());
        assertFalse(morphedEmpty.hasAnyRepellent());
        assertTrue(TraitBehaviorIndex.EMPTY.activeTraits().isEmpty());
    }

    @Test
    void unrelatedTraitsDoNotActivateRepellentsOrMovementFlags() {
        TraitRegistry registry = TraitRegistry.instance();
        PlayerTraitProfile profile = PlayerTraitProfile.EMPTY
                .withTrainedTrait(BuiltInTraits.AQUATIC_ADAPTATION, registry);
        TraitBehaviorIndex idx = TraitBehaviorIndex.build(profile, false, registry);

        assertFalse(idx.hasAnyRepellent());
        assertFalse(idx.wallClimb());
        assertFalse(idx.lavaWalker());
        assertFalse(idx.lavaSwimSpeed());
        assertFalse(idx.slimeBounce());
        assertFalse(idx.ghastHoverGlide());
        assertFalse(idx.phobiaRule().isActive());
        assertFalse(idx.needsNearbyMobs(true));
    }

    @Test
    void repellentsActivateOnlyTheirOwnMobClasses() {
        TraitRegistry registry = TraitRegistry.instance();
        PlayerTraitProfile creakingProfile = PlayerTraitProfile.EMPTY
                .withTrainedTrait(BuiltInTraits.ILLAGER_REPELLENT, registry);
        TraitBehaviorIndex creakingIdx = TraitBehaviorIndex.build(creakingProfile, false, registry);
        assertTrue(creakingIdx.hasAnyRepellent());
        assertTrue(creakingIdx.repelIllagers());
        assertFalse(creakingIdx.repelSpiders());
        assertFalse(creakingIdx.repelCreepers());
        assertFalse(creakingIdx.repelPhantoms());

        PlayerTraitProfile catProfile = PlayerTraitProfile.EMPTY
                .withTrainedTrait(BuiltInTraits.PHANTOM_REPELLENT, registry);
        TraitBehaviorIndex catIdx = TraitBehaviorIndex.build(catProfile, false, registry);
        assertTrue(catIdx.hasAnyRepellent());
        assertTrue(catIdx.repelPhantoms());
        assertFalse(catIdx.repelIllagers());
        assertFalse(catIdx.repelSpiders());
    }

    @Test
    void morphedStateSuppressesTraitBehaviorsAndIndexCollectionsAreImmutable() {
        TraitRegistry registry = TraitRegistry.instance();
        PlayerTraitProfile profile = PlayerTraitProfile.EMPTY
                .withTrainedTrait(BuiltInTraits.SLIME_BOUNCE, registry)
                .withTrainedTrait(BuiltInTraits.WALL_CLIMB, registry);
        TraitBehaviorIndex unmorphed = TraitBehaviorIndex.build(profile, false, registry);
        assertTrue(unmorphed.slimeBounce());
        assertTrue(unmorphed.wallClimb());
        assertThrows(UnsupportedOperationException.class, () -> unmorphed.passiveKinds().add("injected"));
        assertThrows(UnsupportedOperationException.class, () -> unmorphed.socialKinds().add("injected"));

        TraitBehaviorIndex morphed = TraitBehaviorIndex.build(profile, true, registry);
        boolean slimePreserved = registry.getTrait(BuiltInTraits.SLIME_BOUNCE).orElseThrow().preserveWhenMorphed();
        boolean climbPreserved = registry.getTrait(BuiltInTraits.WALL_CLIMB).orElseThrow().preserveWhenMorphed();
        assertTrue(morphed.slimeBounce() == slimePreserved);
        assertTrue(morphed.wallClimb() == climbPreserved);
    }
}

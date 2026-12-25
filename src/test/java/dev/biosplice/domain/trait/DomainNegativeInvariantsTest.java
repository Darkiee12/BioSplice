package dev.biosplice.domain.trait;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DomainNegativeInvariantsTest {
    @Test
    void invalidOrUnknownMobIdsNeverReturnTraitsOrIncubationSpecies() {
        assertTrue(MobTraitMapping.traitsForMob("", false).isEmpty());
        assertTrue(MobTraitMapping.traitsForMob("   ", false).isEmpty());
        assertTrue(MobTraitMapping.traitsForMob("INVALID::MOB!!", false).isEmpty());
        assertTrue(MobTraitMapping.traitsForMob("minecraft:does_not_exist_mob", false).isEmpty());
        assertTrue(MobTraitMapping.primaryTraitForMob("minecraft:does_not_exist_mob").isEmpty());

        assertEquals(Optional.empty(), MobTraitMapping.incubationSpeciesForMob("minecraft:ender_dragon"));
        assertEquals(Optional.empty(), MobTraitMapping.incubationSpeciesForMob("minecraft:creeper"));
        assertEquals(Optional.empty(), MobTraitMapping.incubationSpeciesForMob("minecraft:zombie"));
        assertEquals(Optional.empty(), MobTraitMapping.incubationSpeciesForMob(""));
    }

    @Test
    void chamberValidatorRejectsOutOfRangeInvalidChamberWrongSubjectAndMissingMilk() {
        TraitRegistry registry = TraitRegistry.instance();
        UUID subject = UUID.randomUUID();
        UUID intruder = UUID.randomUUID();
        TraitChamberState.AnalyzedReady ready = new TraitChamberState.AnalyzedReady(subject, "Alice", 0, 0);

        assertInstanceOf(
                ChamberValidator.ValidationOutcome.Denied.class,
                ChamberValidator.validateStartAnalyze(ChamberValidator.MAX_INTERACTION_DIST_SQR + 1.0, true, TraitChamberState.Idle.INSTANCE, Optional.of(subject))
        );
        assertInstanceOf(
                ChamberValidator.ValidationOutcome.Denied.class,
                ChamberValidator.validateStartAnalyze(1.0, false, TraitChamberState.Idle.INSTANCE, Optional.of(subject))
        );
        assertInstanceOf(
                ChamberValidator.ValidationOutcome.Denied.class,
                ChamberValidator.validateStartAnalyze(1.0, true, TraitChamberState.Idle.INSTANCE, Optional.empty())
        );
        assertInstanceOf(
                ChamberValidator.ValidationOutcome.Denied.class,
                ChamberValidator.validateStartAnalyze(1.0, true, new TraitChamberState.Analyzing(subject, "Alice", 0, 100), Optional.of(subject))
        );

        assertInstanceOf(
                ChamberValidator.ValidationOutcome.Denied.class,
                ChamberValidator.validateRemoveTrait(1.0, ready, subject, Optional.of(subject), BuiltInTraits.SLIME_BOUNCE, Set.of(BuiltInTraits.SLIME_BOUNCE), false, registry)
        );
        assertInstanceOf(
                ChamberValidator.ValidationOutcome.Denied.class,
                ChamberValidator.validateRemoveTrait(1.0, ready, subject, Optional.of(intruder), BuiltInTraits.SLIME_BOUNCE, Set.of(BuiltInTraits.SLIME_BOUNCE), true, registry)
        );
        assertInstanceOf(
                ChamberValidator.ValidationOutcome.Denied.class,
                ChamberValidator.validateRemoveTrait(1.0, ready, subject, Optional.of(subject), BuiltInTraits.SLIME_BOUNCE, Set.of(), true, registry)
        );

        assertInstanceOf(
                ChamberValidator.ValidationOutcome.Denied.class,
                ChamberValidator.validateStartTrain(1.0, true, TraitChamberState.Idle.INSTANCE, subject, Optional.of(subject), BuiltInTraits.SLIME_BOUNCE, List.of(BuiltInTraits.SLIME_BOUNCE), Map.of(), List.of(), registry)
        );
        assertInstanceOf(
                ChamberValidator.ValidationOutcome.Denied.class,
                ChamberValidator.validateStartTrain(1.0, true, ready, subject, Optional.of(subject), BuiltInTraits.SLIME_BOUNCE, List.of(), Map.of(), List.of(), registry)
        );
    }

    @Test
    void mutuallyExclusiveSpinesCannotCoexistAndTraitLevelNeverExceedsCap() {
        TraitRegistry registry = TraitRegistry.instance();
        PlayerTraitProfile horizontal = PlayerTraitProfile.EMPTY
                .withTrainedTrait(BuiltInTraits.HORIZONTAL_SPINE, registry);
        assertTrue(horizontal.hasTrait(BuiltInTraits.HORIZONTAL_SPINE));
        assertFalse(horizontal.hasTrait(BuiltInTraits.UPRIGHT_SPINE));
        assertFalse(horizontal.hasTrait(BuiltInTraits.LATERAL_SPINE));

        PlayerTraitProfile switched = horizontal.withTrainedTrait(BuiltInTraits.LATERAL_SPINE, registry);
        assertTrue(switched.hasTrait(BuiltInTraits.LATERAL_SPINE));
        assertFalse(switched.hasTrait(BuiltInTraits.HORIZONTAL_SPINE));

        PlayerTraitProfile upgraded = PlayerTraitProfile.EMPTY;
        for (int i = 0; i < 10; i++) {
            upgraded = upgraded.withTrainedTrait(BuiltInTraits.GUARDIAN_LASER_BEAM, registry);
        }
        int cap = registry.getTrait(BuiltInTraits.GUARDIAN_LASER_BEAM).orElseThrow().levelCap().maxLevel().value();
        assertEquals(cap, upgraded.levelOrOne(BuiltInTraits.GUARDIAN_LASER_BEAM).value());
        assertFalse(upgraded.levelOrOne(BuiltInTraits.GUARDIAN_LASER_BEAM).value() > cap);

        Identifier unknownAddonTrait = Identifier.fromNamespaceAndPath("unknown_mod", "ghost_trait");
        assertTrue(TraitConflictEngine.conflictsFor(unknownAddonTrait, Set.of(BuiltInTraits.SLIME_BOUNCE), registry).isEmpty());
    }
}

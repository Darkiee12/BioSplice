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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraitLevelAndSortingTest {

    @Test
    void traitLevelRejectsOutOfRangeValuesAndCachesCommonLevels() {
        assertThrows(IllegalArgumentException.class, () -> TraitLevel.of(0));
        assertThrows(IllegalArgumentException.class, () -> TraitLevel.of(-1));
        assertThrows(IllegalArgumentException.class, () -> TraitLevel.of(Integer.MIN_VALUE));
        assertThrows(IllegalArgumentException.class, () -> TraitLevel.of(256));

        assertSame(TraitLevel.ONE, TraitLevel.of(1));
        assertSame(TraitLevel.of(5), TraitLevel.of(5));
        assertEquals(0, TraitLevel.ONE.amplifier());
        assertEquals(4, TraitLevel.of(5).amplifier());
        assertEquals("I", TraitLevel.ONE.roman());
        assertEquals("IV", TraitLevel.of(4).roman());
        assertEquals("V", TraitLevel.of(5).roman());
        assertEquals("X", TraitLevel.of(10).roman());
        assertEquals(TraitLevel.of(255), TraitLevel.of(255));
    }

    @Test
    void levelCapSupportsFixedSubFiveAndAboveFiveCaps() {
        assertThrows(IllegalArgumentException.class, () -> new LevelCap.Bounded(TraitLevel.ONE));

        LevelCap fixed = LevelCap.Fixed.INSTANCE;
        assertEquals(TraitLevel.ONE, fixed.maxLevel());
        assertFalse(fixed.canUpgradeFrom(TraitLevel.ONE));
        assertEquals(TraitLevel.ONE, fixed.clamp(TraitLevel.of(5)));

        LevelCap cap3 = LevelCap.ofMax(3);
        assertTrue(cap3.canUpgradeFrom(TraitLevel.ONE));
        assertTrue(cap3.canUpgradeFrom(TraitLevel.of(2)));
        assertFalse(cap3.canUpgradeFrom(TraitLevel.of(3)));
        assertEquals(TraitLevel.of(3), cap3.clamp(TraitLevel.of(7)));

        LevelCap cap10 = LevelCap.ofMax(10);
        assertTrue(cap10.canUpgradeFrom(TraitLevel.of(5)));
        assertTrue(cap10.canUpgradeFrom(TraitLevel.of(9)));
        assertFalse(cap10.canUpgradeFrom(TraitLevel.of(10)));
    }

    @Test
    void reTrainingUpgradesScalableTraitsUpToCapAndScalesPackSlots() {
        TraitRegistry registry = TraitRegistry.instance();
        PlayerTraitProfile profile = PlayerTraitProfile.EMPTY;

        for (int expected = 1; expected <= 5; expected++) {
            assertTrue(profile.canTrainOrUpgrade(BuiltInTraits.VILLAGER_DISCOUNT, registry));
            profile = profile.withTrainedTrait(BuiltInTraits.VILLAGER_DISCOUNT, registry);
            assertEquals(TraitLevel.of(expected), profile.levelOrOne(BuiltInTraits.VILLAGER_DISCOUNT));
        }
        assertFalse(profile.canTrainOrUpgrade(BuiltInTraits.VILLAGER_DISCOUNT, registry));

        profile = profile.withTrainedTrait(BuiltInTraits.PACK_INVENTORY, registry);
        assertEquals(15, TraitEcologyRules.packSlotsForLevel(profile.levelOrOne(BuiltInTraits.PACK_INVENTORY)));
        profile = profile.withTrainedTrait(BuiltInTraits.PACK_INVENTORY, registry);
        assertEquals(21, TraitEcologyRules.packSlotsForLevel(profile.levelOrOne(BuiltInTraits.PACK_INVENTORY)));
        profile = profile.withTrainedTrait(BuiltInTraits.PACK_INVENTORY, registry);
        assertEquals(27, TraitEcologyRules.packSlotsForLevel(profile.levelOrOne(BuiltInTraits.PACK_INVENTORY)));
        assertFalse(profile.canTrainOrUpgrade(BuiltInTraits.PACK_INVENTORY, registry));
    }

    @Test
    void chamberValidatorAllowsUpgradesBelowCapAndRejectsAtMaxCap() {
        TraitRegistry registry = TraitRegistry.instance();
        UUID subject = UUID.randomUUID();
        TraitChamberState ready = new TraitChamberState.AnalyzedReady(subject, "TestSubject", 0, 0);

        ChamberValidator.ValidationOutcome upgradeOk = ChamberValidator.validateStartTrain(
                4.0,
                true,
                ready,
                subject,
                Optional.of(subject),
                BuiltInTraits.VILLAGER_DISCOUNT,
                List.of(BuiltInTraits.VILLAGER_DISCOUNT),
                Map.of(BuiltInTraits.UPRIGHT_SPINE, TraitLevel.ONE, BuiltInTraits.VILLAGER_DISCOUNT, TraitLevel.of(2)),
                List.of(),
                registry
        );
        assertInstanceOf(ChamberValidator.ValidationOutcome.Allowed.class, upgradeOk);

        ChamberValidator.ValidationOutcome capped = ChamberValidator.validateStartTrain(
                4.0,
                true,
                ready,
                subject,
                Optional.of(subject),
                BuiltInTraits.VILLAGER_DISCOUNT,
                List.of(BuiltInTraits.VILLAGER_DISCOUNT),
                Map.of(BuiltInTraits.UPRIGHT_SPINE, TraitLevel.ONE, BuiltInTraits.VILLAGER_DISCOUNT, TraitLevel.of(5)),
                List.of(),
                registry
        );
        assertInstanceOf(ChamberValidator.ValidationOutcome.Denied.class, capped);
    }

    @Test
    void traitSortingPlacesLockedTraitsFirstThenAlphabetical() {
        TraitRegistry registry = TraitRegistry.instance();
        Set<Identifier> owned = Set.of(
                BuiltInTraits.AQUATIC_ADAPTATION,
                BuiltInTraits.UPRIGHT_SPINE,
                BuiltInTraits.COPPER_INVENTORY_SORT,
                BuiltInTraits.PACK_INVENTORY
        );

        List<Identifier> sorted = TraitSorting.sortOwnedTraits(owned, registry);
        assertEquals(BuiltInTraits.UPRIGHT_SPINE, sorted.getFirst());

        List<String> removableNames = sorted.subList(1, sorted.size()).stream()
                .map(id -> registry.getTrait(id).map(TraitDefinition::displayNameText).orElse(id.getPath()))
                .toList();
        assertEquals(List.of("Copper Sorter", "Pack Saddle Storage", "Water Breathing"), removableNames);
    }

    @Test
    void ravagerPolarBearCopperGolemAndIllagerTraitsAreRegisteredAndMapped() {
        TraitRegistry registry = TraitRegistry.instance();
        assertTrue(registry.getTrait(BuiltInTraits.RAVAGER_TRAMPLE).isPresent());
        assertTrue(registry.getTrait(BuiltInTraits.POLAR_BEAR_KINSHIP).isPresent());
        assertTrue(registry.getTrait(BuiltInTraits.COPPER_INVENTORY_SORT).isPresent());

        assertTrue(MobTraitMapping.traitsForMob("minecraft:ravager", false).contains(BuiltInTraits.RAVAGER_TRAMPLE));
        assertTrue(MobTraitMapping.traitsForMob("minecraft:polar_bear", false).contains(BuiltInTraits.POLAR_BEAR_KINSHIP));
        assertTrue(MobTraitMapping.traitsForMob("minecraft:copper_golem", false).contains(BuiltInTraits.COPPER_INVENTORY_SORT));
        assertTrue(MobTraitMapping.traitsForMob("minecraft:vindicator", false).contains(BuiltInTraits.VILLAGER_FEAR));
        assertTrue(MobTraitMapping.traitsForMob("minecraft:vindicator", false).contains(BuiltInTraits.HOSTILE_NEUTRALITY));
        assertTrue(MobTraitMapping.traitsForMob("minecraft:pillager", false).contains(BuiltInTraits.VILLAGER_FEAR));
        assertTrue(registry.getTrait(BuiltInTraits.WEAKNESS_STRIKE).isPresent());
        assertTrue(MobTraitMapping.traitsForMob("minecraft:parched", false).contains(BuiltInTraits.WEAKNESS_STRIKE));
        assertFalse(MobTraitMapping.traitsForMob("minecraft:parched", false).contains(BuiltInTraits.SUNBURN));

        assertTrue(TraitEcologyRules.isArrowInfusableStrike("poison_strike"));
        assertTrue(TraitEcologyRules.isArrowInfusableStrike("frostbite_strike"));
        assertTrue(TraitEcologyRules.isArrowInfusableStrike("wither_strike"));
        assertTrue(TraitEcologyRules.isArrowInfusableStrike("weakness_strike"));
        assertFalse(TraitEcologyRules.isArrowInfusableStrike("hunger_strike"));
        assertFalse(TraitEcologyRules.isArrowInfusableStrike("stinger_backlash"));

        TraitDefinition copperDef = registry.getTrait(BuiltInTraits.COPPER_INVENTORY_SORT).orElseThrow();
        assertTrue(copperDef.behaviors().stream().anyMatch(
                b -> b instanceof TraitBehavior.ActiveAbilityBehavior a && "copper_inventory_sort".equals(a.kind())
        ));
    }
}

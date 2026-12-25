package dev.biosplice.domain.trait;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MorphTraitInheritanceTest {
    @Test
    void piglinMorphInheritsSoulFirePhobiaBarterAndZombifiedPhobiaWithoutSpineOrUnrelatedTraits() {
        TraitRegistry registry = TraitRegistry.instance();
        MorphTraitInheritance.MorphContext piglin = new MorphTraitInheritance.MorphContext.Morphed("minecraft:piglin", false);
        TraitBehaviorIndex index = TraitBehaviorIndex.build(PlayerTraitProfile.EMPTY, piglin, registry);

        assertTrue(index.activeTraits().contains(BuiltInTraits.SOUL_FIRE_PHOBIA));
        assertTrue(index.activeTraits().contains(BuiltInTraits.PIGLIN_BARTER_LUCK));
        assertTrue(index.activeTraits().contains(BuiltInTraits.GOLD_PACIFICATION));
        assertTrue(index.activeTraits().contains(BuiltInTraits.NETHER_THERMAL_IMMUNITY));
        assertTrue(index.passiveKinds().contains("soul_fire_phobia"));
        assertTrue(index.phobiaRule().fears("zombified_piglin"));

        Set<Identifier> inheritedOnly = MorphTraitInheritance.inheritedTraitsFor("minecraft:piglin", false);
        assertFalse(inheritedOnly.contains(BuiltInTraits.UPRIGHT_SPINE));
        assertFalse(index.activeTraits().contains(BuiltInTraits.WARPED_FUNGUS_PHOBIA));
        assertFalse(index.slimeBounce());
        assertFalse(index.wallClimb());
    }

    @Test
    void hoglinCreakingSlimeAndRecentDropMorphsInheritOnlyTheirOwnBehaviors() {
        TraitRegistry registry = TraitRegistry.instance();

        TraitBehaviorIndex hoglin = TraitBehaviorIndex.build(
                PlayerTraitProfile.EMPTY,
                new MorphTraitInheritance.MorphContext.Morphed("minecraft:hoglin", false),
                registry
        );
        assertTrue(hoglin.passiveKinds().contains("warped_fungus_phobia"));
        assertFalse(hoglin.passiveKinds().contains("soul_fire_phobia"));
        assertFalse(MorphTraitInheritance.inheritedTraitsFor("minecraft:hoglin", false).contains(BuiltInTraits.HORIZONTAL_SPINE));

        TraitBehaviorIndex creaking = TraitBehaviorIndex.build(
                PlayerTraitProfile.EMPTY,
                new MorphTraitInheritance.MorphContext.Morphed("minecraft:creaking", false),
                registry
        );
        assertTrue(creaking.repelIllagers());
        assertTrue(creaking.passiveKinds().contains("weeping_angel_freeze"));
        assertFalse(creaking.repelSpiders());
        assertFalse(creaking.repelPhantoms());

        TraitBehaviorIndex slime = TraitBehaviorIndex.build(
                PlayerTraitProfile.EMPTY,
                new MorphTraitInheritance.MorphContext.Morphed("minecraft:slime", false),
                registry
        );
        assertTrue(slime.slimeBounce());
        assertFalse(slime.ghastHoverGlide());

        TraitBehaviorIndex happyGhast = TraitBehaviorIndex.build(
                PlayerTraitProfile.EMPTY,
                new MorphTraitInheritance.MorphContext.Morphed("minecraft:happy_ghast", false),
                registry
        );
        assertTrue(happyGhast.ghastHoverGlide());
        assertFalse(happyGhast.slimeBounce());

        TraitBehaviorIndex nautilus = TraitBehaviorIndex.build(
                PlayerTraitProfile.EMPTY,
                new MorphTraitInheritance.MorphContext.Morphed("minecraft:nautilus", false),
                registry
        );
        assertTrue(nautilus.passiveKinds().contains("breath_of_nautilus_aura"));
        assertFalse(nautilus.passiveKinds().contains("soul_fire_phobia"));
    }

    @Test
    void noMappedMobEverInheritsSpinePostureAndInvalidOrUnmorphedContextsNeverLeakTraits() {
        for (Identifier mobKey : MobTraitMapping.createBuiltInProfiles().keySet()) {
            Set<Identifier> inherited = MorphTraitInheritance.inheritedTraitsFor("minecraft:" + mobKey.getPath(), false);
            assertFalse(inherited.contains(BuiltInTraits.UPRIGHT_SPINE), mobKey.toString());
            assertFalse(inherited.contains(BuiltInTraits.HORIZONTAL_SPINE), mobKey.toString());
            assertFalse(inherited.contains(BuiltInTraits.LATERAL_SPINE), mobKey.toString());
        }

        assertTrue(MorphTraitInheritance.inheritedTraitsFor("", false).isEmpty());
        assertTrue(MorphTraitInheritance.inheritedTraitsFor("   ", false).isEmpty());
        assertTrue(MorphTraitInheritance.inheritedTraitsFor("minecraft:not_a_real_mob", false).isEmpty());
        assertTrue(MorphTraitInheritance.inheritedTraitsFor("INVALID::MOB!!", false).isEmpty());

        TraitBehaviorIndex unmorphed = TraitBehaviorIndex.build(
                PlayerTraitProfile.EMPTY,
                MorphTraitInheritance.MorphContext.Unmorphed.INSTANCE,
                TraitRegistry.instance()
        );
        assertFalse(unmorphed.passiveKinds().contains("soul_fire_phobia"));
        assertFalse(unmorphed.slimeBounce());

        Set<Identifier> effective = MorphTraitInheritance.resolveEffectiveTraits(
                PlayerTraitProfile.EMPTY,
                new MorphTraitInheritance.MorphContext.Morphed("minecraft:piglin", false)
        );
        assertThrows(UnsupportedOperationException.class, () -> effective.add(BuiltInTraits.SLIME_BOUNCE));
    }
}

package dev.biosplice.domain.trait;

import dev.biosplice.morph.PhobiaRule;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraitEcologyRulesTest {
    @Test
    void magneticPhobiaRulesMatchVanillaCountersAndRepel() {
        assertFalse(TraitEcologyRules.phobiaRuleFor(Set.of()).isActive());

        PhobiaRule wolf = TraitEcologyRules.phobiaRuleFor(Set.of("wolf_phobia"));
        assertTrue(wolf.fears("wolf"));
        assertFalse(wolf.fears("cat"));

        PhobiaRule feline = TraitEcologyRules.phobiaRuleFor(Set.of("feline_phobia"));
        assertTrue(feline.fears("cat"));
        assertTrue(feline.fears("ocelot"));
        assertFalse(feline.fears("wolf"));

        PhobiaRule armadillo = TraitEcologyRules.phobiaRuleFor(Set.of("armadillo_phobia"));
        assertTrue(armadillo.fears("armadillo"));

        PhobiaRule zPiglin = TraitEcologyRules.phobiaRuleFor(Set.of("zombified_piglin_phobia"));
        assertTrue(zPiglin.fears("zombified_piglin"));
        assertFalse(zPiglin.fears("piglin"));

        Vec3 pushed = PhobiaRule.computeMagneticRepulsion(
                new Vec3(-0.2, 0.0, 0.0),
                new Vec3(2.0, 64.0, 0.0),
                List.of(new Vec3(0.0, 64.0, 0.0)),
                wolf
        );
        assertTrue(pushed.x > 0.0);
    }

    @Test
    void foxAndWolfPreyMatchVanillaRulesIncludingBabyTurtleEdgeCases() {
        assertTrue(TraitEcologyRules.isFoxPrey("chicken", false, false));
        assertTrue(TraitEcologyRules.isFoxPrey("rabbit", false, false));
        assertTrue(TraitEcologyRules.isFoxPrey("cod", false, true));
        assertTrue(TraitEcologyRules.isFoxPrey("salmon", false, true));
        assertTrue(TraitEcologyRules.isFoxPrey("tropical_fish", false, true));
        assertTrue(TraitEcologyRules.isFoxPrey("turtle", true, false));
        assertFalse(TraitEcologyRules.isFoxPrey("turtle", true, true));
        assertFalse(TraitEcologyRules.isFoxPrey("turtle", false, false));
        assertFalse(TraitEcologyRules.isFoxPrey("sheep", false, false));

        assertTrue(TraitEcologyRules.isWolfPrey("sheep", false));
        assertTrue(TraitEcologyRules.isWolfPrey("rabbit", false));
        assertTrue(TraitEcologyRules.isWolfPrey("fox", false));
        assertTrue(TraitEcologyRules.isWolfPrey("turtle", true));
        assertTrue(TraitEcologyRules.isWolfPrey("skeleton", false));
        assertTrue(TraitEcologyRules.isWolfPrey("stray", false));
        assertTrue(TraitEcologyRules.isWolfPrey("bogged", false));
        assertTrue(TraitEcologyRules.isWolfPrey("wither_skeleton", false));
        assertFalse(TraitEcologyRules.isWolfPrey("turtle", false));
        assertFalse(TraitEcologyRules.isWolfPrey("cow", false));
    }

    @Test
    void bidirectionalRivalryAndBossExclusionsWork() {
        assertEquals(TraitEcologyRules.RIVALRY_BONUS_DAMAGE,
                TraitEcologyRules.bonusDamageAgainst(Set.of("piglin_rivalry"), "piglin", false, false));
        assertEquals(TraitEcologyRules.RIVALRY_BONUS_DAMAGE,
                TraitEcologyRules.bonusDamageAgainst(Set.of("piglin_rivalry"), "piglin_brute", false, false));
        assertEquals(0.0f,
                TraitEcologyRules.bonusDamageAgainst(Set.of("piglin_rivalry"), "zombified_piglin", false, false));

        assertEquals(TraitEcologyRules.RIVALRY_BONUS_DAMAGE,
                TraitEcologyRules.bonusDamageAgainst(Set.of("wither_rivalry"), "wither_skeleton", false, false));
        assertEquals(0.0f,
                TraitEcologyRules.bonusDamageAgainst(Set.of("wither_rivalry"), "skeleton", false, false));

        assertTrue(TraitEcologyRules.isBossMob("wither"));
        assertTrue(TraitEcologyRules.isBossMob("ender_dragon"));
        assertTrue(TraitEcologyRules.isBossMob("warden"));
        assertFalse(TraitEcologyRules.isBossMob("creeper"));
        assertFalse(TraitEcologyRules.isBossMob("zombie"));
    }

    @Test
    void lateralSpineFlopsOnDryLandAndSwapsCleanlyInProfile() {
        assertTrue(TraitEcologyRules.shouldFlopOnLand(SpinePosture.LATERAL, false, true));
        assertFalse(TraitEcologyRules.shouldFlopOnLand(SpinePosture.LATERAL, true, true));
        assertFalse(TraitEcologyRules.shouldFlopOnLand(SpinePosture.LATERAL, false, false));
        assertFalse(TraitEcologyRules.shouldFlopOnLand(SpinePosture.HORIZONTAL, false, true));
        assertFalse(TraitEcologyRules.shouldFlopOnLand(SpinePosture.UPRIGHT, false, true));

        TraitRegistry registry = TraitRegistry.instance();
        PlayerTraitProfile lateral = PlayerTraitProfile.EMPTY.withTrainedTrait(BuiltInTraits.LATERAL_SPINE, registry);
        assertEquals(SpinePosture.LATERAL, lateral.sculpt().posture());
        assertTrue(lateral.hasTrait(BuiltInTraits.LATERAL_SPINE));
        assertFalse(lateral.hasTrait(BuiltInTraits.UPRIGHT_SPINE));
        assertFalse(registry.getTrait(BuiltInTraits.LATERAL_SPINE).orElseThrow().removable());
    }

    @Test
    void newTraitsAndMobMappingsAreRegisteredWithCastableActiveAbilities() {
        Map<Identifier, TraitDefinition> all = BuiltInTraits.createAll();
        assertTrue(all.size() >= 93);

        TraitDefinition pack = Objects.requireNonNull(all.get(BuiltInTraits.PACK_INVENTORY));
        assertTrue(pack.behaviors().stream().anyMatch(
                b -> b instanceof TraitBehavior.ActiveAbilityBehavior a && "pack_inventory".equals(a.kind()) && RadialWheelMath.isCastableActiveKind(a.kind())
        ));
        TraitDefinition wool = Objects.requireNonNull(all.get(BuiltInTraits.WOOL_GROWTH));
        assertTrue(wool.behaviors().stream().anyMatch(
                b -> b instanceof TraitBehavior.ActiveAbilityBehavior a && "wool_graze".equals(a.kind()) && RadialWheelMath.isCastableActiveKind(a.kind())
        ));

        Map<Identifier, MobTraitProfile> mobs = MobTraitMapping.createBuiltInProfiles();
        assertTrue(Objects.requireNonNull(mobs.get(Identifier.fromNamespaceAndPath("biosplice", "endermite"))).adultTraits().contains(BuiltInTraits.ENDERMAN_HOSTILITY));
        assertTrue(Objects.requireNonNull(mobs.get(Identifier.fromNamespaceAndPath("biosplice", "armadillo"))).adultTraits().contains(BuiltInTraits.SPIDER_REPELLENT));
        assertTrue(Objects.requireNonNull(mobs.get(Identifier.fromNamespaceAndPath("biosplice", "cod"))).adultTraits().contains(BuiltInTraits.LATERAL_SPINE));
        assertTrue(Objects.requireNonNull(mobs.get(Identifier.fromNamespaceAndPath("biosplice", "sheep"))).adultTraits().contains(BuiltInTraits.WOOL_GROWTH));
        assertTrue(Objects.requireNonNull(mobs.get(Identifier.fromNamespaceAndPath("biosplice", "cow"))).adultTraits().contains(BuiltInTraits.MILK_PRODUCTION));
        assertTrue(Objects.requireNonNull(mobs.get(Identifier.fromNamespaceAndPath("biosplice", "chicken"))).adultTraits().contains(BuiltInTraits.EGG_LAYING));
        assertTrue(Objects.requireNonNull(mobs.get(Identifier.fromNamespaceAndPath("biosplice", "bogged"))).adultTraits().contains(BuiltInTraits.WOLF_PHOBIA));
        assertTrue(Objects.requireNonNull(mobs.get(Identifier.fromNamespaceAndPath("biosplice", "piglin_brute"))).adultTraits().contains(BuiltInTraits.WITHER_RIVALRY));
    }
}

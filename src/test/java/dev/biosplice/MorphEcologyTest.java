package dev.biosplice;

import dev.biosplice.chimera.ChimeraArchetype;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.morph.CubeMobKind;
import dev.biosplice.morph.MobInteractionProfile;
import dev.biosplice.morph.MorphEcologyHandler;
import dev.biosplice.morph.MorphSpeciesTraits;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MorphEcologyTest {
    @Test
    void armadilloRepelsSpidersAndHasShellCurl() {
        MorphSpeciesTraits.SpeciesProfile armadillo = MorphSpeciesTraits.forSpecies("armadillo");
        assertTrue(armadillo.repelsSpecies("spider"));
        assertTrue(armadillo.repelsSpecies("cave_spider"));
        assertFalse(armadillo.repelsSpecies("creeper"));
        assertTrue(armadillo.hasTalent(MorphSpeciesTraits.Talent.SHELL_CURL));
    }

    @Test
    void catAndWolfRepelVanillaCounters() {
        MorphSpeciesTraits.SpeciesProfile cat = MorphSpeciesTraits.forSpecies("cat");
        assertTrue(cat.repelsSpecies("creeper"));
        assertTrue(cat.repelsSpecies("phantom"));
        assertTrue(cat.hasTalent(MorphSpeciesTraits.Talent.NO_FALL_DAMAGE));

        MorphSpeciesTraits.SpeciesProfile wolf = MorphSpeciesTraits.forSpecies("wolf");
        assertTrue(wolf.repelsSpecies("skeleton"));
        assertTrue(wolf.repelsSpecies("rabbit"));
    }

    @Test
    void habitatAndWeaknessInheritance() {
        MorphSpeciesTraits.SpeciesProfile enderman = MorphSpeciesTraits.forSpecies("enderman");
        assertTrue(enderman.hasWeakness(MorphSpeciesTraits.Weakness.WATER_SENSITIVE));
        assertTrue(enderman.isIgnoredBy("enderman"));

        MorphSpeciesTraits.SpeciesProfile salmon = MorphSpeciesTraits.forSpecies("salmon");
        assertEquals(MorphSpeciesTraits.Habitat.AQUATIC, salmon.habitat());
        assertTrue(salmon.hasTalent(MorphSpeciesTraits.Talent.WATER_BREATHING));
        assertTrue(salmon.hasWeakness(MorphSpeciesTraits.Weakness.LAND_DEHYDRATION_SHORT));

        MorphSpeciesTraits.SpeciesProfile zombie = MorphSpeciesTraits.forSpecies("zombie");
        assertTrue(zombie.isIgnoredBy("skeleton"));
        assertTrue(zombie.hasWeakness(MorphSpeciesTraits.Weakness.SUNBURN));

        MorphSpeciesTraits.SpeciesProfile spider = MorphSpeciesTraits.forSpecies("spider");
        assertTrue(spider.hasTalent(MorphSpeciesTraits.Talent.WALL_CLIMB));
        assertTrue(spider.hasWeakness(MorphSpeciesTraits.Weakness.ARMADILLO_FEAR));
    }

    @Test
    void cubeMobKindRejectsNonCubeSpeciesAndMapsAllThreeCubes() {
        assertEquals(CubeMobKind.SLIME, CubeMobKind.fromMobPath("slime").orElseThrow());
        assertEquals(CubeMobKind.MAGMA_CUBE, CubeMobKind.fromMobPath("magma_cube").orElseThrow());
        assertEquals(CubeMobKind.SULFUR_CUBE, CubeMobKind.fromMobPath("sulfur_cube").orElseThrow());
        assertTrue(CubeMobKind.isCubeMob("SULFUR_CUBE"));
        assertTrue(CubeMobKind.fromMobPath("creeper").isEmpty());
        assertTrue(CubeMobKind.fromMobPath("").isEmpty());
        assertTrue(CubeMobKind.fromMobPath(null).isEmpty());
        assertFalse(CubeMobKind.isCubeMob("shulker"));
    }

    @Test
    void auditSpeciesTraitsInteractionProfilesAndArchetypesWork() {
        MorphSpeciesTraits.SpeciesProfile magma = MorphSpeciesTraits.forSpecies("magma_cube");
        assertEquals(MorphSpeciesTraits.Habitat.NETHER, magma.habitat());
        assertTrue(magma.hasTalent(MorphSpeciesTraits.Talent.FIRE_IMMUNE));
        assertTrue(magma.hasTalent(MorphSpeciesTraits.Talent.HIGH_JUMP));
        assertTrue(magma.hasTalent(MorphSpeciesTraits.Talent.NO_FALL_DAMAGE));
        assertTrue(magma.isIgnoredBy("magma_cube"));

        MorphSpeciesTraits.SpeciesProfile sulfur = MorphSpeciesTraits.forSpecies("sulfur_cube");
        assertEquals(MorphSpeciesTraits.Habitat.CAVE, sulfur.habitat());
        assertTrue(sulfur.hasTalent(MorphSpeciesTraits.Talent.HIGH_JUMP));
        assertTrue(sulfur.hasTalent(MorphSpeciesTraits.Talent.NO_FALL_DAMAGE));
        assertTrue(sulfur.isIgnoredBy("sulfur_cube"));

        MorphSpeciesTraits.SpeciesProfile breeze = MorphSpeciesTraits.forSpecies("breeze");
        assertEquals(MorphSpeciesTraits.Habitat.AERIAL, breeze.habitat());
        assertTrue(breeze.hasTalent(MorphSpeciesTraits.Talent.HIGH_JUMP));
        assertTrue(breeze.hasTalent(MorphSpeciesTraits.Talent.NO_FALL_DAMAGE));
        assertTrue(breeze.hasTalent(MorphSpeciesTraits.Talent.SLOW_FALL));
        assertTrue(breeze.isIgnoredBy("breeze"));

        MorphSpeciesTraits.SpeciesProfile bee = MorphSpeciesTraits.forSpecies("bee");
        assertEquals(MorphSpeciesTraits.Habitat.AERIAL, bee.habitat());
        assertTrue(bee.hasTalent(MorphSpeciesTraits.Talent.SLOW_FALL));

        MorphSpeciesTraits.SpeciesProfile creaking = MorphSpeciesTraits.forSpecies("creaking");
        assertTrue(creaking.hasTalent(MorphSpeciesTraits.Talent.HEAVY_ARMOR));
        assertTrue(creaking.hasWeakness(MorphSpeciesTraits.Weakness.DAYLIGHT_CRUMBLE));
        assertTrue(creaking.isIgnoredBy("creaking"));

        MorphSpeciesTraits.SpeciesProfile shulker = MorphSpeciesTraits.forSpecies("shulker");
        assertTrue(shulker.hasTalent(MorphSpeciesTraits.Talent.SHELL_CURL));
        assertTrue(shulker.hasTalent(MorphSpeciesTraits.Talent.HEAVY_ARMOR));
        assertTrue(shulker.isIgnoredBy("shulker"));

        assertFalse(MobInteractionProfile.forMobPath("sulfur_cube").leashable());
        assertEquals(MobInteractionProfile.UNLEASHABLE, MobInteractionProfile.forMobPath("sulfur_cube"));

        assertTrue(MobInteractionProfile.canRideAsJockey("zombie", true, "chicken"));
        assertTrue(MobInteractionProfile.canRideAsJockey("husk", true, "chicken"));
        assertTrue(MobInteractionProfile.canRideAsJockey("drowned", true, "chicken"));
        assertTrue(MobInteractionProfile.canRideAsJockey("zombie_villager", true, "chicken"));
        assertTrue(MobInteractionProfile.canRideAsJockey("zombified_piglin", true, "chicken"));
        assertFalse(MobInteractionProfile.canRideAsJockey("zombie", false, "chicken"));
        assertFalse(MobInteractionProfile.canRideAsJockey("zombie", true, "pig"));
        assertFalse(MobInteractionProfile.canRideAsJockey("skeleton", true, "chicken"));

        assertTrue(DnaVialComponent.supportsBabyForm(Identifier.withDefaultNamespace("magma_cube")));
        assertTrue(DnaVialComponent.supportsBabyForm(Identifier.withDefaultNamespace("sulfur_cube")));
        assertEquals(ChimeraArchetype.BIPED, ChimeraArchetype.fromMobId(Identifier.withDefaultNamespace("sulfur_cube")));
    }

    @Test
    void ecologyPredicatesAndFroglightMappingWorkWithoutMinecraftBootstrap() {
        assertTrue(MorphEcologyHandler.shouldCrumbleInDaylight(true, true, false));
        assertFalse(MorphEcologyHandler.shouldCrumbleInDaylight(false, true, false));
        assertFalse(MorphEcologyHandler.shouldCrumbleInDaylight(true, false, false));
        assertFalse(MorphEcologyHandler.shouldCrumbleInDaylight(true, true, true));

        assertTrue(MorphEcologyHandler.isSmallFrogPrey("magma_cube", true));
        assertTrue(MorphEcologyHandler.isSmallFrogPrey("slime", true));
        assertFalse(MorphEcologyHandler.isSmallFrogPrey("magma_cube", false));
        assertFalse(MorphEcologyHandler.isSmallFrogPrey("sulfur_cube", true));

        assertTrue(MorphEcologyHandler.dropsFroglightOnFrogAttack("magma_cube", true));
        assertFalse(MorphEcologyHandler.dropsFroglightOnFrogAttack("magma_cube", false));
        assertFalse(MorphEcologyHandler.dropsFroglightOnFrogAttack("slime", true));

        assertEquals(MorphEcologyHandler.FroglightDropKind.TEMPERATE, MorphEcologyHandler.FroglightDropKind.fromVariantPath("temperate"));
        assertEquals(MorphEcologyHandler.FroglightDropKind.COLD, MorphEcologyHandler.FroglightDropKind.fromVariantPath("cold"));
        assertEquals(MorphEcologyHandler.FroglightDropKind.WARM, MorphEcologyHandler.FroglightDropKind.fromVariantPath("warm"));
        assertEquals(MorphEcologyHandler.FroglightDropKind.TEMPERATE, MorphEcologyHandler.FroglightDropKind.fromVariantPath(null));
    }
}

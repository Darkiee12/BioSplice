package dev.biosplice;

import dev.biosplice.morph.MorphSpeciesTraits;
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
}

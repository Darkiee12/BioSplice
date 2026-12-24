package dev.biosplice.domain.trait;

import dev.biosplice.domain.containment.IncubationSpecies;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MobTraitMappingTest {
    @Test
    void representativeMobsResolveTraitsThroughOpenRegistry() {
        List<String> representativeMobs = List.of(
                "minecraft:axolotl",
                "minecraft:dolphin",
                "minecraft:blaze",
                "minecraft:wither",
                "minecraft:ocelot",
                "minecraft:bat",
                "minecraft:sniffer",
                "minecraft:warden",
                "minecraft:horse",
                "minecraft:donkey",
                "minecraft:pig",
                "minecraft:sheep",
                "minecraft:wolf",
                "minecraft:bee",
                "minecraft:zombified_piglin",
                "minecraft:zombie",
                "minecraft:llama",
                "minecraft:creeper",
                "minecraft:wither_skeleton",
                "minecraft:vex",
                "minecraft:evoker",
                "minecraft:spider",
                "minecraft:enderman"
        );
        for (String mob : representativeMobs) {
            List<Identifier> mapped = MobTraitMapping.traitsForMob(mob, false);
            assertFalse(mapped.isEmpty(), "Expected trait mapping for " + mob);
        }
        assertTrue(MobTraitMapping.traitsForMob("minecraft:donkey", false).contains(BuiltInTraits.PACK_INVENTORY));
        assertTrue(MobTraitMapping.traitsForMob("minecraft:creeper", false).contains(BuiltInTraits.CREEPER_VISION));
        assertTrue(MobTraitMapping.traitsForMob("minecraft:zombie", true).contains(BuiltInTraits.BABY_SMALL));
    }

    @Test
    void allFiveTraitCategoriesArePopulated() {
        TraitRegistry registry = TraitRegistry.instance();
        for (TraitCategory cat : TraitCategory.values()) {
            long count = registry.allTraits().stream().filter(t -> t.category() == cat).count();
            assertTrue(count >= 4, "Category " + cat + " should be richly populated, found " + count);
        }
    }

    @Test
    void allFourIncubationSpeciesResolveFromMobAndRejectEnderDragon() {
        assertEquals(Optional.of(IncubationSpecies.TURTLE_EGG), MobTraitMapping.incubationSpeciesForMob("turtle"));
        assertEquals(Optional.of(IncubationSpecies.SNIFFER_EGG), MobTraitMapping.incubationSpeciesForMob("minecraft:sniffer"));
        assertEquals(Optional.of(IncubationSpecies.DRIED_GHAST), MobTraitMapping.incubationSpeciesForMob("minecraft:happy_ghast"));
        assertEquals(Optional.of(IncubationSpecies.FROGSPAWN), MobTraitMapping.incubationSpeciesForMob("minecraft:tadpole"));
        assertEquals(Optional.empty(), MobTraitMapping.incubationSpeciesForMob("minecraft:ender_dragon"));
    }
}

package dev.biosplice;

import dev.biosplice.dna.MobDnaProfile;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MobDnaProfileCoverageTest {
    private static final Set<String> EXPECTED_VANILLA_MOB_IDS = Set.of(
            "allay", "armadillo", "axolotl", "bat", "bee", "blaze", "bogged", "breeze",
            "camel", "camel_husk", "cat", "cave_spider", "chicken", "cod", "copper_golem",
            "cow", "creaking", "creeper", "dolphin", "donkey", "drowned", "elder_guardian",
            "enderman", "endermite", "evoker", "fox", "frog", "ghast", "glow_squid", "goat",
            "guardian", "happy_ghast", "hoglin", "horse", "husk", "iron_golem", "llama",
            "magma_cube", "mooshroom", "mule", "nautilus", "ocelot", "panda", "parched",
            "parrot", "phantom", "pig", "piglin", "piglin_brute", "pillager", "polar_bear",
            "pufferfish", "rabbit", "ravager", "salmon", "sheep", "shulker", "silverfish",
            "skeleton", "skeleton_horse", "slime", "sniffer", "snow_golem", "spider", "squid",
            "stray", "strider", "sulfur_cube", "tadpole", "trader_llama", "tropical_fish",
            "turtle", "vex", "villager", "vindicator", "wandering_trader", "warden", "witch",
            "wither", "wither_skeleton", "wolf", "zoglin", "zombie", "zombie_horse",
            "zombie_nautilus", "zombie_villager", "zombified_piglin"
    );

    private static final Set<String> INTENTIONALLY_EXCLUDED_IDS = Set.of(
            "ender_dragon", "giant", "illusioner", "mannequin"
    );

    @Test
    void registersAllExpectedVanilla263MobsAndExcludesDeferredOnes() {
        Map<Identifier, MobDnaProfile> profiles = MobDnaProfile.all();
        assertEquals(EXPECTED_VANILLA_MOB_IDS.size(), profiles.size());

        for (String mobPath : EXPECTED_VANILLA_MOB_IDS) {
            Identifier id = Identifier.withDefaultNamespace(mobPath);
            assertTrue(profiles.containsKey(id), "Missing MobDnaProfile for " + mobPath);
        }

        for (String excluded : INTENTIONALLY_EXCLUDED_IDS) {
            Identifier id = Identifier.withDefaultNamespace(excluded);
            assertFalse(profiles.containsKey(id), "Deferred/unused mob should not be registered: " + excluded);
        }
    }

    @Test
    void everyProfileSatisfiesStructuralAndDisplayInvariants() {
        for (Map.Entry<Identifier, MobDnaProfile> entry : MobDnaProfile.all().entrySet()) {
            Identifier id = entry.getKey();
            MobDnaProfile profile = entry.getValue();

            assertEquals(id, profile.mobId());
            assertFalse(profile.displayName().isBlank(), "Blank displayName for " + id);
            assertTrue(profile.target90() > 0.0, "Non-positive target90 for " + id);
            assertTrue(profile.targetScale() > 0.0f, "Non-positive targetScale for " + id);
            assertTrue(profile.baseStabilityTicks() > 0, "Non-positive stability ticks for " + id);
            assertEquals(0xFF000000, profile.accentColor() & 0xFF000000, "Opaque alpha required for " + id);
            assertEquals(3, profile.traits().size(), "Expected 3 traits for " + id);
            assertEquals(3, new HashSet<>(profile.traits()).size(), "Duplicate traits for " + id);
            for (String trait : profile.traits()) {
                assertFalse(trait.isBlank(), "Blank trait for " + id);
            }
            assertEquals(profile.traits(), MobDnaProfile.traitsFor(id.toString()));
        }
    }
}

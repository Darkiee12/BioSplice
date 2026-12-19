package dev.biosplice.identity;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RawProteinRegistryTest {

    @Test
    void coversAllMinecraft263VanillaRawProteins() {
        assertEquals(11, RawProteinRegistry.vanillaEntries().size());
        assertEquals(RawProteinRegistry.HIGH_YIELD_PERCENT, RawProteinRegistry.yieldForVanillaPath("beef"));
        assertEquals(RawProteinRegistry.HIGH_YIELD_PERCENT, RawProteinRegistry.yieldForVanillaPath("porkchop"));
        assertEquals(RawProteinRegistry.HIGH_YIELD_PERCENT, RawProteinRegistry.yieldForVanillaPath("mutton"));
        assertEquals(RawProteinRegistry.HIGH_YIELD_PERCENT, RawProteinRegistry.yieldForVanillaPath("rabbit"));
        assertEquals(RawProteinRegistry.HIGH_YIELD_PERCENT, RawProteinRegistry.yieldForVanillaPath("chicken"));
        assertEquals(RawProteinRegistry.AQUATIC_YIELD_PERCENT, RawProteinRegistry.yieldForVanillaPath("cod"));
        assertEquals(RawProteinRegistry.AQUATIC_YIELD_PERCENT, RawProteinRegistry.yieldForVanillaPath("salmon"));
        assertEquals(RawProteinRegistry.AQUATIC_YIELD_PERCENT, RawProteinRegistry.yieldForVanillaPath("tropical_fish"));
        assertEquals(RawProteinRegistry.AQUATIC_YIELD_PERCENT, RawProteinRegistry.yieldForVanillaPath("pufferfish"));
        assertEquals(RawProteinRegistry.DECAYED_YIELD_PERCENT, RawProteinRegistry.yieldForVanillaPath("rotten_flesh"));
        assertEquals(RawProteinRegistry.DECAYED_YIELD_PERCENT, RawProteinRegistry.yieldForVanillaPath("spider_eye"));
    }

    @Test
    void rejectsCookedAndNonProteinItems() {
        assertEquals(0, RawProteinRegistry.yieldForVanillaPath("cooked_beef"));
        assertEquals(0, RawProteinRegistry.yieldForVanillaPath("cooked_chicken"));
        assertEquals(0, RawProteinRegistry.yieldForVanillaPath("bread"));
        assertEquals(0, RawProteinRegistry.yieldForVanillaPath(""));
        assertEquals(0, RawProteinRegistry.yieldForVanillaPath(null));
    }
}

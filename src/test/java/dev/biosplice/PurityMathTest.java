package dev.biosplice;

import dev.biosplice.block.ChamberRules;
import dev.biosplice.dna.MobDnaProfile;
import dev.biosplice.dna.PurityMath;
import dev.biosplice.morph.MorphPhase;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PurityMathTest {
    @Test
    void chickenStackHits90AndDoubleStackSnaps100() {
        assertEquals(90, PurityMath.purityPercent(64.0, 64.0));
        assertEquals(100, PurityMath.purityPercent(128.0, 64.0));
        assertEquals(44, PurityMath.purityPercent(16.0, 64.0));
        assertEquals(68, PurityMath.purityPercent(32.0, 64.0));
    }

    @Test
    void parrotAndEndermanScaleWithTarget90() {
        assertEquals(90, PurityMath.purityPercent(32.0, 32.0));
        assertEquals(100, PurityMath.purityPercent(64.0, 32.0));
        assertEquals(90, PurityMath.purityPercent(16.0, 16.0));
        assertEquals(100, PurityMath.purityPercent(32.0, 16.0));
    }

    @Test
    void failureChanceDropsToZeroAtPure() {
        assertEquals(0.0, PurityMath.failChance(100));
        assertEquals(0.0, PurityMath.failChance(99));
        assertTrue(PurityMath.failChance(90) < 0.01);
        assertTrue(PurityMath.failChance(44) > 0.15);
    }

    @Test
    void morphPhaseScalesByMobDuration() {
        int small = MorphPhase.totalTicksFor(Identifier.withDefaultNamespace("chicken"));
        int medium = MorphPhase.totalTicksFor(Identifier.withDefaultNamespace("spider"));
        int large = MorphPhase.totalTicksFor(Identifier.withDefaultNamespace("enderman"));
        assertEquals(1000, small);
        assertEquals(1200, medium);
        assertEquals(1440, large);

        assertEquals(MorphPhase.LOCKING, MorphPhase.forElapsedTick(0, medium));
        assertEquals(MorphPhase.INJECTING, MorphPhase.forElapsedTick(MorphPhase.lockingEnd(medium), medium));
        assertEquals(MorphPhase.PARTIAL_MORPH, MorphPhase.forElapsedTick(MorphPhase.injectingEnd(medium), medium));
        assertEquals(MorphPhase.NEURAL_LOCK, MorphPhase.forElapsedTick(MorphPhase.partialEnd(medium), medium));
        assertEquals(MorphPhase.STABILIZING, MorphPhase.forElapsedTick(MorphPhase.neuralEnd(medium), medium));
        assertEquals(MorphPhase.MORPHED, MorphPhase.forElapsedTick(medium, medium));
    }

    @Test
    void chamberRequiresDoorFourArmsAndHelmetRig() {
        assertEquals(6, ChamberRules.validateHardwareCounts(0, 4, true));
        assertEquals(15, ChamberRules.validateHardwareCounts(1, 0, true));
        assertEquals(15, ChamberRules.validateHardwareCounts(1, 3, true));
        assertEquals(16, ChamberRules.validateHardwareCounts(1, 4, false));
        assertEquals(0, ChamberRules.validateHardwareCounts(2, 4, true));
    }

    @Test
    void airlockDoorPairsLeftRightAndSingleCleanly() {
        assertEquals("single", ChamberRules.resolveDoorPart(false, false));
        assertEquals("left", ChamberRules.resolveDoorPart(false, true));
        assertEquals("right", ChamberRules.resolveDoorPart(true, false));
        assertEquals("middle", ChamberRules.resolveDoorPart(true, true));
    }

    @Test
    void newMobProfilesRegisterWithValidDurationsAndTraits() {
        String[] added = {"horse", "cat", "wolf", "donkey", "bat", "allay", "slime", "camel", "frog", "cow"};
        for (String name : added) {
            Identifier id = Identifier.withDefaultNamespace(name);
            var profile = MobDnaProfile.byId(id);
            assertTrue(profile.isPresent(), "Missing profile for " + name);
            assertEquals(3, profile.get().traits().size());
            assertTrue(MorphPhase.totalTicksFor(id) >= 1000);
        }
        assertEquals(1440, MorphPhase.totalTicksFor(Identifier.withDefaultNamespace("horse")));
        assertEquals(1440, MorphPhase.totalTicksFor(Identifier.withDefaultNamespace("camel")));
        assertEquals(1200, MorphPhase.totalTicksFor(Identifier.withDefaultNamespace("cow")));
        assertEquals(1000, MorphPhase.totalTicksFor(Identifier.withDefaultNamespace("bat")));
        assertEquals(1000, MorphPhase.totalTicksFor(Identifier.withDefaultNamespace("allay")));
        assertEquals(1000, MorphPhase.totalTicksFor(Identifier.withDefaultNamespace("frog")));
        assertEquals(1000, MorphPhase.totalTicksFor(Identifier.withDefaultNamespace("slime")));
        for (String babyMob : new String[]{"horse", "cat", "wolf", "donkey", "camel", "frog", "slime", "chicken", "dolphin", "cow",
                "squid", "polar_bear", "panda", "rabbit", "llama", "armadillo", "axolotl"}) {
            assertTrue(dev.biosplice.dna.DnaVialComponent.supportsBabyForm(Identifier.withDefaultNamespace(babyMob)), "Missing baby form for " + babyMob);
        }
    }

    @Test
    void expandedBatchMobProfilesAndCopperGolemVariantsWork() {
        String[] batch = {
                "squid", "salmon", "pufferfish", "polar_bear", "panda", "rabbit", "llama",
                "copper_golem", "snow_golem", "blaze", "guardian", "elder_guardian",
                "vex", "endermite", "silverfish", "armadillo", "axolotl"
        };
        for (String name : batch) {
            Identifier id = Identifier.withDefaultNamespace(name);
            var profile = MobDnaProfile.byId(id);
            assertTrue(profile.isPresent(), "Missing profile for " + name);
            assertEquals(3, profile.get().traits().size());
            assertTrue(MorphPhase.totalTicksFor(id) >= 1000);
        }
        assertEquals(8, MobDnaProfile.COPPER_GOLEM_VARIANTS.size());
        assertEquals(net.minecraft.world.level.block.WeatheringCopper.WeatherState.UNAFFECTED, MobDnaProfile.parseCopperWeatherState("unaffected"));
        assertEquals(net.minecraft.world.level.block.WeatheringCopper.WeatherState.EXPOSED, MobDnaProfile.parseCopperWeatherState("exposed"));
        assertEquals(net.minecraft.world.level.block.WeatheringCopper.WeatherState.WEATHERED, MobDnaProfile.parseCopperWeatherState("weathered"));
        assertEquals(net.minecraft.world.level.block.WeatheringCopper.WeatherState.OXIDIZED, MobDnaProfile.parseCopperWeatherState("oxidized"));
        assertEquals(net.minecraft.world.level.block.WeatheringCopper.WeatherState.OXIDIZED, MobDnaProfile.parseCopperWeatherState("waxed_oxidized"));
        assertTrue(MobDnaProfile.isCopperWaxed("waxed_unaffected"));
        assertTrue(!MobDnaProfile.isCopperWaxed("unaffected"));
        assertEquals("waxed_weathered", MobDnaProfile.formatCopperVariant(net.minecraft.world.level.block.WeatheringCopper.WeatherState.WEATHERED, true));
        assertEquals(1440, MorphPhase.totalTicksFor(Identifier.withDefaultNamespace("elder_guardian")));
        assertEquals(1000, MorphPhase.totalTicksFor(Identifier.withDefaultNamespace("vex")));
        assertEquals(1000, MorphPhase.totalTicksFor(Identifier.withDefaultNamespace("armadillo")));
    }

    @Test
    void unitsForPurityRoundTripsWithPurityPercent() {
        for (int p = 1; p <= 98; p++) {
            double units = PurityMath.unitsForPurity(p, 64.0);
            assertEquals(p, PurityMath.purityPercent(units, 64.0), "Mismatch for purity " + p);
        }
        assertEquals(100, PurityMath.purityPercent(PurityMath.unitsForPurity(100, 64.0), 64.0));
        assertEquals(0.0, PurityMath.unitsForPurity(0, 64.0));
    }

    @Test
    void refinePurityCombinesLowVialsWithDiminishingBoostAndCapsAt100() {
        assertEquals(58, PurityMath.refinePurity(40, 40));
        assertEquals(76, PurityMath.refinePurity(58, 40));
        assertEquals(96, PurityMath.refinePurity(76, 45));
        assertEquals(100, PurityMath.refinePurity(80, 50));
        assertEquals(100, PurityMath.refinePurity(95, 35));
        assertEquals(PurityMath.refinePurity(35, 70), PurityMath.refinePurity(70, 35));
        assertEquals(100, PurityMath.refinePurity(100, 40));
    }
}

package dev.biosplice.domain.trait;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReagentDockStateTest {
    @Test
    void wireDeserializationSafelyDegradesInvalidAndBlankInputs() {
        assertInstanceOf(ReagentDockState.Empty.class, ReagentDockState.fromWire("", "", false, 0));
        assertInstanceOf(ReagentDockState.Empty.class, ReagentDockState.fromWire("CORRUPT_KIND", "minecraft:pig", false, 0x112233));
        assertInstanceOf(ReagentDockState.Empty.class, ReagentDockState.fromWire("DNA_VIAL", "   ", false, 0x112233));

        ReagentDockState vial = ReagentDockState.fromWire("DNA_VIAL", "minecraft:llama", true, 0xABCDEF);
        assertInstanceOf(ReagentDockState.DnaVial.class, vial);
        assertTrue(vial.hasDrainableFluid());
        assertEquals(0xABCDEF, vial.fluidRgb());

        ReagentDockState milk = ReagentDockState.fromWire("MILK_BUCKET", "", false, 0);
        assertInstanceOf(ReagentDockState.MilkBucket.class, milk);
        assertTrue(milk.hasDrainableFluid());
        assertEquals(ReagentDockState.MILK_FLUID_RGB, milk.fluidRgb());

        ReagentDockState bucket = ReagentDockState.fromWire("EMPTY_BUCKET", "", false, 0);
        assertInstanceOf(ReagentDockState.EmptyBucket.class, bucket);
        assertFalse(bucket.hasDrainableFluid());
    }

    @Test
    void timelineDrainCurvesClampInvalidAndNanProgress() {
        assertEquals(1.0f, TraitChamberTimelineMath.physicalVialFluidLevel01(TraitChamberState.Phase.ANALYZED_READY, Float.NaN), 1e-4f);
        assertEquals(1.0f, TraitChamberTimelineMath.physicalVialFluidLevel01(TraitChamberState.Phase.TRAINING, -0.5f), 1e-4f);
        assertEquals(0.0f, TraitChamberTimelineMath.physicalVialFluidLevel01(TraitChamberState.Phase.TRAINING, 1.5f), 1e-4f);
        assertEquals(1.0f, TraitChamberTimelineMath.milkPurgeFluidLevel01(TraitChamberState.Phase.PURGING, Float.NaN), 1e-4f);
        assertEquals(0.5f, TraitChamberTimelineMath.milkPurgeFluidLevel01(TraitChamberState.Phase.PURGING, 0.5f), 1e-4f);
        assertEquals(0.0f, TraitChamberTimelineMath.milkPurgeFluidLevel01(TraitChamberState.Phase.IDLE, 0.5f), 1e-4f);
        assertTrue(TraitChamberTimelineMath.conduitFlowSpeed(TraitChamberState.Phase.TRAINING, true, true) > 0.0f);
        assertTrue(TraitChamberTimelineMath.conduitFlowSpeed(TraitChamberState.Phase.PURGING, true, false) < 0.0f);
    }
}

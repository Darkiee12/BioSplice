package dev.biosplice;

import dev.biosplice.block.BioLinkStatus;
import dev.biosplice.block.ConveyorStage;
import dev.biosplice.block.FusionStage;
import dev.biosplice.block.PodStatus;
import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.StageProgresses;
import dev.biosplice.morph.TransformStage;
import dev.biosplice.type.IndexedState;
import dev.biosplice.type.Purity;
import dev.biosplice.type.RenderOpacity;
import dev.biosplice.type.RgbColor;
import dev.biosplice.type.UnitInterval;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StrictTypeRefactorTest {
    @Test
    void unitIntervalEnforcesBoundsAndSanitizesSpecialFloats() {
        assertEquals(0.0f, UnitInterval.ofClamped(Float.NaN).value());
        assertEquals(0.0f, UnitInterval.ofClamped(Float.NEGATIVE_INFINITY).value());
        assertEquals(0.0f, UnitInterval.ofClamped(Float.POSITIVE_INFINITY).value());
        assertEquals(0.0f, UnitInterval.ofClamped(-5.0f).value());
        assertEquals(1.0f, UnitInterval.ofClamped(5.0f).value());
        assertEquals(Float.floatToRawIntBits(0.0f), Float.floatToRawIntBits(new UnitInterval(-0.0f).value()));

        assertTrue(UnitInterval.ZERO.isZero());
        assertTrue(UnitInterval.ONE.isComplete());
        assertEquals(50, new UnitInterval(0.5f).percent());

        assertThrows(IllegalArgumentException.class, () -> new UnitInterval(-0.01f));
        assertThrows(IllegalArgumentException.class, () -> new UnitInterval(1.01f));
        assertThrows(IllegalArgumentException.class, () -> new UnitInterval(Float.NaN));
    }

    @Test
    void purityEnforcesZeroToHundredInvariant() {
        assertEquals(0, Purity.clamped(-10).value());
        assertEquals(100, Purity.clamped(150).value());
        assertEquals(0.75f, Purity.clamped(75).asFraction(), 1e-5f);
        assertTrue(Purity.FULL.isPure());
        assertTrue(Purity.FULL.isPositive());
        assertFalse(Purity.ZERO.isPure());
        assertFalse(Purity.ZERO.isPositive());

        assertThrows(IllegalArgumentException.class, () -> new Purity(-1));
        assertThrows(IllegalArgumentException.class, () -> new Purity(101));
    }

    @Test
    void rgbColorMasksUpperByteAndPacksArgbSafely() {
        RgbColor color = new RgbColor(0xFF123456);
        assertEquals(0x123456, color.rgb());
        assertEquals(0x12, color.red());
        assertEquals(0x34, color.green());
        assertEquals(0x56, color.blue());
        assertEquals(0xFF123456, color.argb(0xFF));
        assertEquals(0x80123456, color.argb(0x80));
        assertEquals(0x00123456, color.argb(0));
    }

    @Test
    void renderOpacityAndDrawBucketMatchAcrossThresholds() {
        assertInstanceOf(RenderOpacity.Hidden.class, RenderOpacity.from(0.0f));
        assertInstanceOf(RenderOpacity.Hidden.class, RenderOpacity.from(0.02f));
        assertInstanceOf(RenderOpacity.Fading.class, RenderOpacity.from(0.021f));
        assertInstanceOf(RenderOpacity.Fading.class, RenderOpacity.from(0.5f));
        assertInstanceOf(RenderOpacity.Fading.class, RenderOpacity.from(0.989f));
        assertInstanceOf(RenderOpacity.Opaque.class, RenderOpacity.from(0.99f));
        assertInstanceOf(RenderOpacity.Opaque.class, RenderOpacity.from(1.0f));
        assertThrows(IllegalArgumentException.class, () -> new RenderOpacity.Fading(new UnitInterval(0.02f)));
        assertThrows(IllegalArgumentException.class, () -> new RenderOpacity.Fading(new UnitInterval(0.99f)));

        float[] samples = {-1.0f, 0.0f, 0.02f, 0.021f, 0.5f, 0.989f, 0.99f, 1.0f, 2.0f, Float.NaN};
        for (float alpha : samples) {
            RenderOpacity opacity = RenderOpacity.from(alpha);
            RenderOpacity.DrawBucket expected = switch (opacity) {
                case RenderOpacity.Hidden h -> RenderOpacity.DrawBucket.SKIP;
                case RenderOpacity.Fading f -> RenderOpacity.DrawBucket.TRANSLUCENT;
                case RenderOpacity.Opaque o -> RenderOpacity.DrawBucket.CUTOUT;
            };
            assertEquals(expected, RenderOpacity.DrawBucket.classify(alpha));
        }
    }

    @Test
    void dnaLifeStagePreservesLegacyPlayerSerialization() {
        assertEquals("PLAYER", DnaLifeStage.HUMAN.getSerializedName());
        assertEquals("BABY", DnaLifeStage.BABY.getSerializedName());
        assertEquals("ADULT", DnaLifeStage.ADULT.getSerializedName());
        assertEquals("BABY_LOCKED", DnaLifeStage.BABY_LOCKED.getSerializedName());

        assertEquals(DnaLifeStage.HUMAN, DnaLifeStage.parseOrAdult("PLAYER"));
        assertEquals(DnaLifeStage.HUMAN, DnaLifeStage.parseOrAdult("HUMAN"));
        assertEquals(DnaLifeStage.BABY, DnaLifeStage.parseOrAdult("baby"));
        assertEquals(DnaLifeStage.BABY_LOCKED, DnaLifeStage.parseOrAdult("BABY_LOCKED"));
        assertEquals(DnaLifeStage.ADULT, DnaLifeStage.parseOrAdult(null));
        assertEquals(DnaLifeStage.ADULT, DnaLifeStage.parseOrAdult("UNKNOWN"));
        assertTrue(DnaLifeStage.fromLegacyString("INVALID").isError());

        Set<Integer> wireIds = new HashSet<>();
        for (DnaLifeStage s : DnaLifeStage.values()) {
            assertTrue(wireIds.add(s.wireId()));
            assertEquals(s, DnaLifeStage.fromWireId(s.wireId()));
        }
        assertEquals(DnaLifeStage.ADULT, DnaLifeStage.fromWireId(-1));
        assertEquals(DnaLifeStage.ADULT, DnaLifeStage.fromWireId(99));

        assertTrue(DnaLifeStage.BABY.isBaby());
        assertTrue(DnaLifeStage.BABY_LOCKED.isBaby());
        assertFalse(DnaLifeStage.ADULT.isBaby());
        assertFalse(DnaLifeStage.HUMAN.isBaby());
    }

    @Test
    void morphPhaseAndTransformStageWireIdsRoundTripAndFallback() {
        Set<Integer> phaseIds = new HashSet<>();
        for (MorphPhase p : MorphPhase.values()) {
            assertTrue(phaseIds.add(p.wireId()));
            assertEquals(p, MorphPhase.fromWireId(p.wireId()));
        }
        assertEquals(MorphPhase.IDLE, MorphPhase.fromWireId(-1));
        assertEquals(MorphPhase.IDLE, MorphPhase.fromWireId(999));

        Set<Integer> stageIds = new HashSet<>();
        for (TransformStage s : TransformStage.values()) {
            assertTrue(stageIds.add(s.wireId()));
            assertEquals(s, TransformStage.fromWireId(s.wireId()));
        }
        assertEquals(TransformStage.IDLE, TransformStage.fromWireId(-1));
        assertEquals(TransformStage.IDLE, TransformStage.fromWireId(999));
    }

    @Test
    void indexedMachineStatesHaveUniqueIdsAndSafeFallbacks() {
        assertUniqueIndexedStates(BioLinkStatus.values());
        for (BioLinkStatus s : BioLinkStatus.values()) {
            assertEquals(s, BioLinkStatus.fromId(s.id()));
        }
        assertEquals(BioLinkStatus.MISSING_ROUTER, BioLinkStatus.fromId(-1));
        assertEquals(BioLinkStatus.MISSING_ROUTER, BioLinkStatus.fromId(99));

        assertUniqueIndexedStates(FusionStage.values());
        for (FusionStage s : FusionStage.values()) {
            assertEquals(s, FusionStage.fromId(s.id()));
        }
        assertEquals(FusionStage.IDLE, FusionStage.fromId(-1));
        assertEquals(FusionStage.IDLE, FusionStage.fromId(99));
        assertFalse(FusionStage.IDLE.isActive());
        assertTrue(FusionStage.DONOR_DISSOLUTION.isInjecting());
        assertTrue(FusionStage.CONDUIT_TRANSFER.isTransferringOrGrafting());

        assertUniqueIndexedStates(ConveyorStage.values());
        for (ConveyorStage s : ConveyorStage.values()) {
            assertEquals(s, ConveyorStage.fromId(s.id()));
        }
        assertEquals(ConveyorStage.IDLE, ConveyorStage.fromId(-1));
        assertEquals(ConveyorStage.IDLE, ConveyorStage.fromId(99));
        assertTrue(ConveyorStage.BEAM.isInBooth());
        assertTrue(ConveyorStage.DISSOLVING.isInBooth());
        assertFalse(ConveyorStage.CONVEYING.isInBooth());

        assertUniqueIndexedStates(PodStatus.values());
        for (PodStatus s : PodStatus.values()) {
            assertEquals(s, PodStatus.fromId(s.id()));
        }
        assertEquals(PodStatus.STANDBY, PodStatus.fromId(-1));
        assertEquals(PodStatus.STANDBY, PodStatus.fromId(999));
        assertTrue(PodStatus.STANDBY.isIdleOrReady());
        assertTrue(PodStatus.READY.isIdleOrReady());
        assertFalse(PodStatus.DNA_MISMATCH.isIdleOrReady());
        assertTrue(PodStatus.INJECTING.isActiveOperation());
        assertEquals(0xFF4ADE80, PodStatus.READY.hudColor());
        assertEquals(0xFF38BDF8, PodStatus.TRANSFORMING.hudColor());
        assertEquals(0xFF94A3B8, PodStatus.STANDBY.hudColor());
        assertEquals(0xFFF87171, PodStatus.WALL_GAP_DETECTED.hudColor());
    }

    @Test
    void stageProgressesClampAllChannels() {
        StageProgresses p = StageProgresses.ofClamped(-1.0f, 0.25f, 0.5f, 0.75f, 2.0f);
        assertEquals(0.0f, p.scale().value());
        assertEquals(0.25f, p.limbs().value(), 1e-5f);
        assertEquals(0.5f, p.torso().value(), 1e-5f);
        assertEquals(0.75f, p.head().value(), 1e-5f);
        assertEquals(1.0f, p.overall().value());
    }

    private static void assertUniqueIndexedStates(IndexedState[] states) {
        Set<Integer> ids = new HashSet<>();
        for (IndexedState s : states) {
            assertTrue(ids.add(s.id()));
            assertFalse(s.displayText().isBlank());
        }
    }
}

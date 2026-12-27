package dev.biosplice.domain.eggchamber;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransformationValueObjectsTest {
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final TargetMobId TURTLE = new TargetMobId("minecraft:turtle");
    private static final ChamberAnchor ANCHOR = ChamberAnchor.of(
            "minecraft:overworld",
            new BlockCoord(10, 64, 10),
            new BlockCoord(12, 64, 10)
    );

    @Test
    void tickCountAndDurationRejectInvalidValues() {
        assertEquals(0, TickCount.ZERO.value());
        assertEquals(1, TickCount.ZERO.next().value());
        assertThrows(IllegalArgumentException.class, () -> new TickCount(-1));

        assertEquals(1, DurationTicks.ONE.value());
        assertThrows(IllegalArgumentException.class, () -> new DurationTicks(0));
        assertThrows(IllegalArgumentException.class, () -> new DurationTicks(-5));

        DurationTicks d = new DurationTicks(20);
        assertEquals(0.5f, d.fraction(new TickCount(10)).value(), 1e-6f);
        assertEquals(1.0f, d.fraction(new TickCount(30)).value(), 1e-6f);
        assertTrue(new TickCount(20).isAtLeast(d));
        assertFalse(new TickCount(19).isAtLeast(d));
    }

    @Test
    void normalizedProgressRejectsOutOfRangeAndNonFinite() {
        assertEquals(0.0f, NormalizedProgress.ZERO.value());
        assertEquals(1.0f, NormalizedProgress.ONE.value());
        assertEquals(0.75f, new NormalizedProgress(0.25f).inverted().value(), 1e-6f);
        assertEquals(15.0f, new NormalizedProgress(0.5f).lerp(10.0f, 20.0f), 1e-6f);

        assertThrows(IllegalArgumentException.class, () -> new NormalizedProgress(-0.001f));
        assertThrows(IllegalArgumentException.class, () -> new NormalizedProgress(1.001f));
        assertThrows(IllegalArgumentException.class, () -> new NormalizedProgress(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> new NormalizedProgress(Float.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> new NormalizedProgress(Float.NEGATIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> NormalizedProgress.ofClamped(Float.NaN));
        assertEquals(0.0f, NormalizedProgress.ofClamped(-5.0f).value());
        assertEquals(1.0f, NormalizedProgress.ofClamped(5.0f).value());
    }

    @Test
    void wrapperProgressTypesEnforceBounds() {
        assertEquals(0.0f, FluidLevel.EMPTY.value());
        assertEquals(1.0f, FluidLevel.FULL.value());
        assertThrows(IllegalArgumentException.class, () -> FluidLevel.of(-0.1f));
        assertThrows(IllegalArgumentException.class, () -> FluidLevel.of(1.1f));

        assertEquals(0.0f, MorphFactor.ZERO.value());
        assertEquals(1.0f, MorphFactor.ONE.value());
        assertThrows(IllegalArgumentException.class, () -> MorphFactor.of(Float.NaN));

        assertTrue(EntityAlpha.TRANSPARENT.isFullyHidden());
        assertFalse(EntityAlpha.OPAQUE.isFullyHidden());
        assertThrows(IllegalArgumentException.class, () -> EntityAlpha.of(1.5f));

        assertEquals(1.0f, StreamTipHeight.NOZZLE.value());
        assertEquals(0.0f, StreamTipHeight.FLOOR.value());
        assertThrows(IllegalArgumentException.class, () -> StreamTipHeight.of(-1.0f));

        assertEquals(0.35f, EggBuildProgress.ENCAPSULATE_CAP.value(), 1e-5f);
        assertThrows(IllegalArgumentException.class, () -> EggBuildProgress.of(2.0f));

        assertEquals(0.0f, ConduitFlowProgress.ZERO.value());
        assertEquals(1.0f, ConduitFlowProgress.of(1.0f).value());
        assertThrows(IllegalArgumentException.class, () -> ConduitFlowProgress.of(-0.5f));

        assertEquals(0.0f, ArmDockProgress.RETRACTED.value());
        assertEquals(1.0f, ArmDockProgress.DOCKED.value());
        assertThrows(IllegalArgumentException.class, () -> ArmDockProgress.of(1.2f));

        assertEquals(0.0f, CameraBlend.FIRST_PERSON.value());
        assertEquals(1.0f, CameraBlend.CINEMATIC.value());
        assertThrows(IllegalArgumentException.class, () -> CameraBlend.of(Float.POSITIVE_INFINITY));
    }

    @Test
    void targetMobIdAndAnchorValidateAtBoundary() {
        assertEquals(Optional.of(new TargetMobId("minecraft:turtle")), TargetMobId.parse("  Minecraft:Turtle "));
        assertEquals(Optional.empty(), TargetMobId.parse(""));
        assertEquals(Optional.empty(), TargetMobId.parse("turtle"));
        assertEquals(Optional.empty(), TargetMobId.parse(":turtle"));
        assertEquals(Optional.empty(), TargetMobId.parse("minecraft:"));
        assertEquals(Optional.empty(), TargetMobId.parse("a:b:c"));
        assertThrows(IllegalArgumentException.class, () -> new TargetMobId("invalid"));

        assertThrows(IllegalArgumentException.class, () -> ChamberAnchor.of("   ", new BlockCoord(0, 0, 0), new BlockCoord(1, 0, 0)));
    }

    @Test
    void stateConstructorsEnforceCrossFieldInvariants() {
        assertThrows(IllegalArgumentException.class, () -> new TransformationState.Encapsulate(
                PLAYER, TURTLE, ANCHOR, TickCount.ZERO, NormalizedProgress.ZERO, EggBuildProgress.of(0.5f)
        ));
        assertThrows(IllegalArgumentException.class, () -> new TransformationState.BuildEgg(
                PLAYER, TURTLE, ANCHOR, TickCount.ZERO, EggBuildProgress.of(0.2f)
        ));
        assertThrows(IllegalArgumentException.class, () -> new TransformationState.SubmergeAndPartialMorph(
                PLAYER,
                TURTLE,
                ANCHOR,
                new TickCount(5),
                new PourSubPhase.ValveOpenAndPour(new TickCount(5), StreamTipHeight.of(0.4f), false),
                FluidLevel.of(0.1f),
                MorphFactor.ZERO,
                NormalizedProgress.ZERO
        ));
        assertThrows(IllegalArgumentException.class, () -> new PourSubPhase.PoolRiseAndSplash(
                TickCount.ZERO, 0.2f, NormalizedProgress.ZERO
        ));
        assertThrows(IllegalArgumentException.class, () -> new PourSubPhase.PoolRiseAndSplash(
                TickCount.ZERO, 2.5f, NormalizedProgress.ZERO
        ));
    }

    @Test
    void eggDimensionsValidateBoundsAndScaleMicroPin() {
        assertThrows(IllegalArgumentException.class, () -> new EggDimensions(0.0f, 0.36f));
        assertThrows(IllegalArgumentException.class, () -> new EggDimensions(0.13f, -0.1f));
        assertThrows(IllegalArgumentException.class, () -> new EggDimensions(Float.NaN, 0.36f));
        EggDimensions turtle = MobMorphProfileRegistry.BABY_TURTLE.eggDimensions();
        assertTrue(turtle.halfWidth() < 0.20f);
        assertTrue(turtle.height() < 0.45f);
        assertTrue(turtle.microPinRadius() >= 0.010f && turtle.microPinRadius() <= 0.020f);
    }
}

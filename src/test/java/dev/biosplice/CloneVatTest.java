package dev.biosplice;

import dev.biosplice.vat.CloneVatResources;
import dev.biosplice.vat.CloneVatStage;
import dev.biosplice.vat.CloneVatState;
import dev.biosplice.vat.CloneVatStructureValidator;
import dev.biosplice.vat.CloneVatTimeline;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CloneVatTest {
    @Test
    void timelineTransitionsAcrossAllThreeStagesAndComplete() {
        int total = CloneVatResources.DEFAULT_DURATION_TICKS;
        CloneVatTimeline.Frame idleNoBones = CloneVatTimeline.evaluate(0, total, false, false);
        assertEquals(CloneVatStage.IDLE, idleNoBones.stage());
        assertEquals(0.0f, idleNoBones.skeletonVisibility());

        CloneVatTimeline.Frame idleWithBones = CloneVatTimeline.evaluate(0, total, true, false);
        assertEquals(CloneVatStage.IDLE, idleWithBones.stage());
        assertEquals(1.0f, idleWithBones.skeletonVisibility());

        CloneVatTimeline.Frame skeleton = CloneVatTimeline.evaluate(100, total, true, false);
        assertEquals(CloneVatStage.SKELETON, skeleton.stage());
        assertEquals(0.0f, skeleton.fleshWrapProgress());
        assertEquals(0.0f, skeleton.limbsSkinProgress());

        CloneVatTimeline.Frame fleshMid = CloneVatTimeline.evaluate(450, total, true, false);
        assertEquals(CloneVatStage.FLESH_GROWTH, fleshMid.stage());
        assertTrue(fleshMid.fleshWrapProgress() > 0.3f && fleshMid.fleshWrapProgress() < 0.8f);
        assertTrue(fleshMid.bloodPulseIntensity() > 0.2f);
        assertEquals(0.0f, fleshMid.limbsSkinProgress());

        CloneVatTimeline.Frame skinEarly = CloneVatTimeline.evaluate(780, total, true, false);
        assertEquals(CloneVatStage.SKIN_SPREAD, skinEarly.stage());
        assertTrue(skinEarly.limbsSkinProgress() > 0.0f);
        assertEquals(0.0f, skinEarly.headSkinProgress());

        CloneVatTimeline.Frame skinLate = CloneVatTimeline.evaluate(1140, total, true, false);
        assertEquals(CloneVatStage.SKIN_SPREAD, skinLate.stage());
        assertEquals(1.0f, skinLate.limbsSkinProgress());
        assertEquals(1.0f, skinLate.torsoSkinProgress());
        assertTrue(skinLate.headSkinProgress() > 0.5f);

        CloneVatTimeline.Frame complete = CloneVatTimeline.evaluate(total, total, true, true);
        assertEquals(CloneVatStage.COMPLETE, complete.stage());
        assertEquals(1.0f, complete.headSkinProgress());

        assertEquals(CloneVatStage.LYSING, CloneVatStage.fromId(5));
        assertTrue(CloneVatStage.LYSING.isLysing());
        assertTrue(CloneVatStage.LYSING.isBusy());
        assertFalse(CloneVatStage.LYSING.isRunning());
        assertFalse(CloneVatStage.COMPLETE.isBusy());
        assertTrue(CloneVatStage.IDLE.acceptsResourceInput());
        assertFalse(CloneVatStage.IDLE.occupiesChamber());
        for (CloneVatStage stage : CloneVatStage.values()) {
            if (stage != CloneVatStage.IDLE) {
                assertFalse(stage.acceptsResourceInput());
                assertTrue(stage.occupiesChamber());
            }
        }
    }

    @Test
    void cloneVatStateEnforcesTypeDrivenLifecycleAndBlocksInputWhileOccupied() {
        CloneVatState.AcceptingInput filled = CloneVatState.AcceptingInput.EMPTY
                .withBones(CloneVatResources.REQUIRED_BONES)
                .withMeatUnits(CloneVatResources.REQUIRED_MEAT_UNITS)
                .withBloodSamples(CloneVatResources.REQUIRED_BLOOD_SAMPLES)
                .withWaterBuckets(CloneVatResources.REQUIRED_WATER_BUCKETS);
        assertTrue(filled.hasAllResources());
        assertEquals(CloneVatStage.IDLE, filled.stage());

        CloneVatState.SubjectProfile subject = new CloneVatState.SubjectProfile(
                "xDarkRCS", "https://textures.minecraft.net/texture/test", false, true, false, false);
        CloneVatState.Synthesizing synth = filled.startSynthesis(subject, 1200);
        CloneVatState synthState = synth;
        assertEquals(CloneVatStage.SKELETON, synthState.stage());
        assertFalse(synthState instanceof CloneVatState.AcceptingInput);

        CloneVatState.Suspended suspended = synth.complete();
        CloneVatState suspendedState = suspended;
        assertEquals(CloneVatStage.COMPLETE, suspendedState.stage());
        assertEquals(CloneVatResources.OUTPUT_VIAL_COUNT, suspended.remainingLysateVials());
        assertFalse(suspendedState instanceof CloneVatState.AcceptingInput);

        CloneVatState.Lysing lysing = suspended.beginLysis().advance();
        CloneVatState lysingState = lysing;
        assertEquals(CloneVatStage.LYSING, lysingState.stage());
        assertEquals(1, lysing.lysisTicks());
        assertFalse(lysingState instanceof CloneVatState.AcceptingInput);

        CloneVatState.AcceptingInput reset = lysing.finish();
        assertEquals(CloneVatStage.IDLE, reset.stage());
        assertEquals(0, reset.bones());
        assertFalse(reset.hasAllResources());

        CloneVatState restoredSuspended = CloneVatState.restore(
                CloneVatStage.COMPLETE, 206, 100, 4, 4, 1200, 1200, 0, 16, subject);
        assertTrue(restoredSuspended instanceof CloneVatState.Suspended);
        assertEquals(CloneVatStage.COMPLETE, restoredSuspended.stage());
    }

    @Test
    void structureValidatorAcceptsValid5x7x5VatAcrossAllFourFacings() {
        BlockPos controllerPos = new BlockPos(10, 64, 10);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            Map<BlockPos, CloneVatStructureValidator.BlockKind> world = buildValidVat(controllerPos, facing);
            CloneVatStructureValidator.ValidationResult result = CloneVatStructureValidator.validate(
                    controllerPos,
                    facing,
                    pos -> world.getOrDefault(pos, CloneVatStructureValidator.BlockKind.AIR),
                    pos -> new CloneVatStructureValidator.GlassTint.Tinted(0xA855F7)
            );
            assertTrue(result.isValid(), "Failed for facing " + facing + ": " + result.status());
            assertEquals(25, result.baseBlocks().size());
            assertEquals(48, result.glassWallBlocks().size());
            assertEquals(25, result.capBlocks().size());
            assertEquals(1, result.intakeBlocks().size());
            assertEquals(0xA855F7, result.glassTintRgb());
        }
    }

    @Test
    void structureValidatorDetectsMissingBaseGlassCapAndBlockedInterior() {
        BlockPos controllerPos = new BlockPos(0, 64, 0);
        Direction facing = Direction.NORTH;
        BlockPos center = CloneVatStructureValidator.computeCenterBase(controllerPos, facing);

        Map<BlockPos, CloneVatStructureValidator.BlockKind> blockedInterior = buildValidVat(controllerPos, facing);
        blockedInterior.put(center.offset(1, 2, -1), CloneVatStructureValidator.BlockKind.CASING);
        CloneVatStructureValidator.ValidationResult interiorRes = CloneVatStructureValidator.validate(
                controllerPos, facing, pos -> blockedInterior.getOrDefault(pos, CloneVatStructureValidator.BlockKind.AIR), pos -> CloneVatStructureValidator.GlassTint.Clear.INSTANCE);
        assertFalse(interiorRes.isValid());
        assertEquals(CloneVatStructureValidator.Status.INTERIOR_BLOCKED, interiorRes.status());

        Map<BlockPos, CloneVatStructureValidator.BlockKind> missingGlass = buildValidVat(controllerPos, facing);
        missingGlass.remove(center.offset(2, 2, 2));
        CloneVatStructureValidator.ValidationResult glassRes = CloneVatStructureValidator.validate(
                controllerPos, facing, pos -> missingGlass.getOrDefault(pos, CloneVatStructureValidator.BlockKind.AIR), pos -> CloneVatStructureValidator.GlassTint.Clear.INSTANCE);
        assertEquals(CloneVatStructureValidator.Status.MISSING_GLASS, glassRes.status());

        Map<BlockPos, CloneVatStructureValidator.BlockKind> missingCap = buildValidVat(controllerPos, facing);
        missingCap.remove(center.offset(0, 4, 0));
        CloneVatStructureValidator.ValidationResult capRes = CloneVatStructureValidator.validate(
                controllerPos, facing, pos -> missingCap.getOrDefault(pos, CloneVatStructureValidator.BlockKind.AIR), pos -> CloneVatStructureValidator.GlassTint.Clear.INSTANCE);
        assertEquals(CloneVatStructureValidator.Status.MISSING_CAP, capRes.status());

        Map<BlockPos, CloneVatStructureValidator.BlockKind> missingBase = buildValidVat(controllerPos, facing);
        missingBase.remove(center);
        CloneVatStructureValidator.ValidationResult baseRes = CloneVatStructureValidator.validate(
                controllerPos, facing, pos -> missingBase.getOrDefault(pos, CloneVatStructureValidator.BlockKind.AIR), pos -> CloneVatStructureValidator.GlassTint.Clear.INSTANCE);
        assertEquals(CloneVatStructureValidator.Status.MISSING_BASE, baseRes.status());
    }

    @Test
    void sterileTissueYieldAndFluidEnumContractsHold() {
        assertEquals(10, CloneVatResources.STERILE_TISSUE_UNITS);
        assertEquals(100, CloneVatResources.REQUIRED_MEAT_UNITS);
        assertEquals(4, dev.biosplice.block.PerfusionTubingBlock.FluidType.values().length);
        assertEquals("empty", dev.biosplice.block.PerfusionTubingBlock.FluidType.EMPTY.getSerializedName());
        assertEquals("saline", dev.biosplice.block.PerfusionTubingBlock.FluidType.SALINE.getSerializedName());
        assertEquals("blood", dev.biosplice.block.PerfusionTubingBlock.FluidType.BLOOD.getSerializedName());
        assertEquals("lysate", dev.biosplice.block.PerfusionTubingBlock.FluidType.LYSATE.getSerializedName());
        assertEquals(dev.biosplice.block.PerfusionReservoirBlockEntity.ReservoirFluid.SALINE,
                dev.biosplice.block.PerfusionReservoirBlockEntity.ReservoirFluid.fromSerializedName("saline"));
        assertEquals(dev.biosplice.block.PerfusionReservoirBlockEntity.ReservoirFluid.BLOOD,
                dev.biosplice.block.PerfusionReservoirBlockEntity.ReservoirFluid.fromSerializedName("blood"));
        assertEquals(dev.biosplice.block.PerfusionReservoirBlockEntity.ReservoirFluid.EMPTY,
                dev.biosplice.block.PerfusionReservoirBlockEntity.ReservoirFluid.fromSerializedName("unknown"));
    }

    @Test
    void actionPayloadRejectsInvalidIds() {
        for (dev.biosplice.network.CloneVatActionPayload.Action action : dev.biosplice.network.CloneVatActionPayload.Action.values()) {
            assertEquals(action, dev.biosplice.network.CloneVatActionPayload.Action.fromId(action.id()));
        }
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> dev.biosplice.network.CloneVatActionPayload.Action.fromId(-1));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> dev.biosplice.network.CloneVatActionPayload.Action.fromId(99));
    }

    @Test
    void lysisTransferResultCoversAllOutcomes() {
        dev.biosplice.block.CloneVatControllerBlockEntity.LysisTransferResult[] samples = new dev.biosplice.block.CloneVatControllerBlockEntity.LysisTransferResult[]{
                new dev.biosplice.block.CloneVatControllerBlockEntity.LysisTransferResult.Complete(16),
                new dev.biosplice.block.CloneVatControllerBlockEntity.LysisTransferResult.Partial(8, 8),
                new dev.biosplice.block.CloneVatControllerBlockEntity.LysisTransferResult.Blocked("No extractor")
        };
        int sum = 0;
        for (dev.biosplice.block.CloneVatControllerBlockEntity.LysisTransferResult r : samples) {
            sum += switch (r) {
                case dev.biosplice.block.CloneVatControllerBlockEntity.LysisTransferResult.Complete(int filled) -> filled;
                case dev.biosplice.block.CloneVatControllerBlockEntity.LysisTransferResult.Partial(int filled, int rem) -> filled + rem;
                case dev.biosplice.block.CloneVatControllerBlockEntity.LysisTransferResult.Blocked(String reason) -> reason.isEmpty() ? 0 : 1;
            };
        }
        assertEquals(33, sum);
    }

    @Test
    void roofRouterAndDishAreCollectedAsAssemblyUplinkBlocks() {
        BlockPos controllerPos = new BlockPos(10, 64, 10);
        Direction facing = Direction.NORTH;
        Map<BlockPos, CloneVatStructureValidator.BlockKind> world = buildValidVat(controllerPos, facing);
        BlockPos center = CloneVatStructureValidator.computeCenterBase(controllerPos, facing);
        BlockPos dishPos = center.offset(0, 5, 0);
        BlockPos routerPos = center.offset(0, 5, -1);
        world.put(dishPos, CloneVatStructureValidator.BlockKind.DISH);
        world.put(routerPos, CloneVatStructureValidator.BlockKind.ROUTER);

        CloneVatStructureValidator.ValidationResult result = CloneVatStructureValidator.validate(
                controllerPos, facing, pos -> world.getOrDefault(pos, CloneVatStructureValidator.BlockKind.AIR), pos -> CloneVatStructureValidator.GlassTint.Clear.INSTANCE);
        assertTrue(result.isValid());
        assertEquals(2, result.uplinkBlocks().size());
        assertTrue(result.uplinkBlocks().contains(dishPos));
        assertTrue(result.uplinkBlocks().contains(routerPos));
    }

    private static Map<BlockPos, CloneVatStructureValidator.BlockKind> buildValidVat(BlockPos controllerPos, Direction facing) {
        Map<BlockPos, CloneVatStructureValidator.BlockKind> map = new HashMap<>();
        BlockPos center = CloneVatStructureValidator.computeCenterBase(controllerPos, facing);
        int radius = CloneVatStructureValidator.BASE_RADIUS;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                BlockPos bp = center.offset(dx, 0, dz);
                if (bp.equals(controllerPos)) {
                    map.put(bp, CloneVatStructureValidator.BlockKind.CONTROLLER);
                } else if (dx == 0 && dz == 0) {
                    map.put(bp, CloneVatStructureValidator.BlockKind.INTAKE);
                } else {
                    map.put(bp, CloneVatStructureValidator.BlockKind.CASING);
                }
            }
        }
        for (int dy = 1; dy <= CloneVatStructureValidator.CYLINDER_HEIGHT; dy++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
                        continue;
                    }
                    map.put(center.offset(dx, dy, dz), CloneVatStructureValidator.BlockKind.GLASS);
                }
            }
        }
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                boolean innerCorner = Math.abs(dx) == 1 && Math.abs(dz) == 1;
                boolean centerCap = dx == 0 && dz == 0;
                CloneVatStructureValidator.BlockKind kind = innerCorner
                        ? CloneVatStructureValidator.BlockKind.ARM
                        : (centerCap ? CloneVatStructureValidator.BlockKind.HELMET : CloneVatStructureValidator.BlockKind.CASING);
                map.put(center.offset(dx, 4, dz), kind);
            }
        }
        return map;
    }
}

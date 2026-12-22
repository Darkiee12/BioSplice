package dev.biosplice;

import dev.biosplice.block.FusionStage;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.RestraintRigKinematics;
import dev.biosplice.morph.TransformProgressEngine;
import dev.biosplice.morph.TransformStage;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RestraintRigKinematicsTest {
    @Test
    void preTransformationRunsScanStripBoxTubePinInStrictOrder() {
        int lockTicks = (int) TransformProgressEngine.LOCK_BASE_TICKS;
        RestraintRigKinematics.ArmRigState scanStart = RestraintRigKinematics.evaluatePodRig(
                MorphPhase.LOCKING, TransformStage.LOCKING, 5, 0.0f);
        assertTrue(scanStart.preScanProgress() > 0.0f);
        assertFalse(scanStart.stripClothes());
        assertEquals(0.0f, scanStart.boxExtend(), 1e-4f);
        assertEquals(0.0f, scanStart.tubeSlide(), 1e-4f);
        assertEquals(0.0f, scanStart.pinDepth(), 1e-4f);

        RestraintRigKinematics.ArmRigState midScan = RestraintRigKinematics.evaluatePodRig(
                MorphPhase.LOCKING, TransformStage.LOCKING, (int) (lockTicks * 0.25f), 0.0f);
        assertTrue(midScan.preScanProgress() > 0.4f);
        assertTrue(midScan.stripClothes());
        assertEquals(0.0f, midScan.boxExtend(), 1e-4f);

        RestraintRigKinematics.ArmRigState boxMoving = RestraintRigKinematics.evaluatePodRig(
                MorphPhase.LOCKING, TransformStage.LOCKING, (int) (lockTicks * 0.55f), 0.0f);
        assertTrue(boxMoving.boxExtend() > 0.5f);
        assertEquals(0.0f, boxMoving.tubeSlide(), 1e-4f);
        assertEquals(0.0f, boxMoving.pinDepth(), 1e-4f);

        RestraintRigKinematics.ArmRigState tubeMoving = RestraintRigKinematics.evaluatePodRig(
                MorphPhase.LOCKING, TransformStage.LOCKING, (int) (lockTicks * 0.82f), 0.0f);
        assertEquals(1.0f, tubeMoving.boxExtend(), 1e-4f);
        assertEquals(1.0f, tubeMoving.boxLatch(), 1e-4f);
        assertTrue(tubeMoving.tubeSlide() > 0.3f && tubeMoving.tubeSlide() < 1.0f);
        assertEquals(0.0f, tubeMoving.pinDepth(), 1e-4f);

        RestraintRigKinematics.ArmRigState pinPierced = RestraintRigKinematics.evaluatePodRig(
                MorphPhase.LOCKING, TransformStage.LOCKING, lockTicks, 0.0f);
        assertEquals(1.0f, pinPierced.boxExtend(), 1e-4f);
        assertEquals(1.0f, pinPierced.tubeSlide(), 1e-4f);
        assertEquals(1.0f, pinPierced.pinDepth(), 1e-4f);
    }

    @Test
    void postTransformationRetractsPinFirstThenTubeThenBox() {
        RestraintRigKinematics.ArmRigState pinRetracting = RestraintRigKinematics.evaluatePodRig(
                MorphPhase.STABILIZING, TransformStage.FINALIZE, 400, 0.12f);
        assertTrue(pinRetracting.pinDepth() < 1.0f && pinRetracting.pinDepth() > 0.0f);
        assertEquals(1.0f, pinRetracting.tubeSlide(), 1e-4f);
        assertEquals(1.0f, pinRetracting.boxExtend(), 1e-4f);

        RestraintRigKinematics.ArmRigState tubeRetracting = RestraintRigKinematics.evaluatePodRig(
                MorphPhase.STABILIZING, TransformStage.FINALIZE, 420, 0.36f);
        assertEquals(0.0f, tubeRetracting.pinDepth(), 1e-4f);
        assertTrue(tubeRetracting.tubeSlide() < 1.0f && tubeRetracting.tubeSlide() > 0.0f);
        assertEquals(1.0f, tubeRetracting.boxExtend(), 1e-4f);

        RestraintRigKinematics.ArmRigState boxRetracting = RestraintRigKinematics.evaluatePodRig(
                MorphPhase.STABILIZING, TransformStage.FINALIZE, 440, 0.72f);
        assertEquals(0.0f, boxRetracting.pinDepth(), 1e-4f);
        assertEquals(0.0f, boxRetracting.tubeSlide(), 1e-4f);
        assertTrue(boxRetracting.boxExtend() < 1.0f && boxRetracting.boxExtend() > 0.0f);

        RestraintRigKinematics.ArmRigState done = RestraintRigKinematics.evaluatePodRig(
                MorphPhase.STABILIZING, TransformStage.FINALIZE, 460, 0.95f);
        assertEquals(0.0f, done.pinDepth(), 1e-4f);
        assertEquals(0.0f, done.tubeSlide(), 1e-4f);
        assertEquals(0.0f, done.boxExtend(), 1e-4f);
        assertFalse(done.stripClothes());
    }

    @Test
    void fusionRigFollowsSameLockAndReverseRetractionOrder() {
        RestraintRigKinematics.ArmRigState lockMid = RestraintRigKinematics.evaluateFusionRig(
                FusionStage.DUAL_LOCK, 45.0f, 80, 300);
        assertTrue(lockMid.boxExtend() > 0.5f);
        assertEquals(0.0f, lockMid.pinDepth(), 1e-4f);

        RestraintRigKinematics.ArmRigState graftingPinOut = RestraintRigKinematics.evaluateFusionRig(
                FusionStage.LIVE_GRAFTING, 270.0f, 80, 300);
        assertTrue(graftingPinOut.pinDepth() < 0.8f);
        assertEquals(1.0f, graftingPinOut.tubeSlide(), 1e-4f);
        assertEquals(1.0f, graftingPinOut.boxExtend(), 1e-4f);

        RestraintRigKinematics.ArmRigState graftingBoxOut = RestraintRigKinematics.evaluateFusionRig(
                FusionStage.LIVE_GRAFTING, 294.0f, 80, 300);
        assertEquals(0.0f, graftingBoxOut.pinDepth(), 1e-4f);
        assertEquals(0.0f, graftingBoxOut.tubeSlide(), 1e-4f);
        assertTrue(graftingBoxOut.boxExtend() < 0.5f);
    }

    @Test
    void boxDimensionsAdaptAcrossArchetypesAndSlimArms() {
        RestraintRigKinematics.BoxDimensions classic = RestraintRigKinematics.computeBoxDimensions(
                RestraintRigKinematics.ClampArchetype.HUMANOID_ARM, 0.6f, 1.8f, false);
        RestraintRigKinematics.BoxDimensions slim = RestraintRigKinematics.computeBoxDimensions(
                RestraintRigKinematics.ClampArchetype.HUMANOID_ARM, 0.6f, 1.8f, true);
        RestraintRigKinematics.BoxDimensions golem = RestraintRigKinematics.computeBoxDimensions(
                RestraintRigKinematics.ClampArchetype.HUMANOID_ARM, 1.4f, 2.7f, false);
        RestraintRigKinematics.BoxDimensions creeper = RestraintRigKinematics.computeBoxDimensions(
                RestraintRigKinematics.ClampArchetype.TORSO_CLAMP, 0.6f, 1.7f, false);

        assertTrue(slim.halfX() < classic.halfX());
        assertTrue(golem.halfX() > classic.halfX());
        assertTrue(creeper.halfX() >= 0.14f);

        RestraintRigKinematics.BoxDimensions tinyMob = RestraintRigKinematics.computeBoxDimensions(
                RestraintRigKinematics.ClampArchetype.HUMANOID_ARM, 0.25f, 0.70f, false);
        assertTrue(tinyMob.halfX() < classic.halfX() * 0.5f);
        assertTrue(tinyMob.halfY() < classic.halfY() * 0.5f);

        RestraintRigKinematics.BoxDimensions distalCuff = RestraintRigKinematics.computeLimbCuffDimensions(0.75f, 0.25f, true);
        assertEquals(0.0375f, distalCuff.halfX(), 1e-4f);
        float pinMark = distalCuff.halfX() + RestraintRigKinematics.computeInjectionPinOffset(distalCuff.halfX());
        assertEquals(0.75f * 0.15f, pinMark, 1e-4f);
    }

    @Test
    void centerCorePinStaysLockedToTorsoCenterEvenWhenJitteredOffZero() {
        float jitteredTx = 0.035f;
        float ty = 1.12f;
        float smallHalfX = 0.075f;
        float smallHalfY = 0.055f;

        float vx = RestraintRigKinematics.computePinTargetX(
                jitteredTx, smallHalfX, -1.0f, true, RestraintRigKinematics.InjectionTargetMode.CENTER_CORE);
        float vy = RestraintRigKinematics.computePinTargetY(
                ty, smallHalfY, -1.0f, true, RestraintRigKinematics.InjectionTargetMode.CENTER_CORE);
        assertEquals(jitteredTx, vx, 1e-6f);
        assertEquals(ty, vy, 1e-6f);

        float pinScale = RestraintRigKinematics.computeInjectorPinScale(
                smallHalfX, smallHalfY, RestraintRigKinematics.InjectionTargetMode.CENTER_CORE);
        float tipHalf = RestraintRigKinematics.computeSafePinTipHalf(
                smallHalfX, smallHalfY, pinScale, RestraintRigKinematics.InjectionTargetMode.CENTER_CORE);
        assertTrue(pinScale < 0.70f);
        assertTrue(tipHalf < smallHalfY * 0.35f);
    }

    @Test
    void interiorArmFacingAlwaysPointsIntoChamber() {
        net.minecraft.core.Direction flipped = RestraintRigKinematics.resolveInteriorArmFacing(
                net.minecraft.core.Direction.SOUTH,
                0.0, 0.0, -3.0,
                dir -> dir == net.minecraft.core.Direction.NORTH
        );
        assertEquals(net.minecraft.core.Direction.NORTH, flipped);

        net.minecraft.core.Direction rotatedFromSideways = RestraintRigKinematics.resolveInteriorArmFacing(
                net.minecraft.core.Direction.EAST,
                0.0, 0.0, -3.0,
                dir -> dir == net.minecraft.core.Direction.NORTH || dir == net.minecraft.core.Direction.EAST
        );
        assertEquals(net.minecraft.core.Direction.NORTH, rotatedFromSideways);

        net.minecraft.core.Direction kept = RestraintRigKinematics.resolveInteriorArmFacing(
                net.minecraft.core.Direction.WEST,
                -2.5, 0.2, 0.1,
                dir -> dir == net.minecraft.core.Direction.WEST
        );
        assertEquals(net.minecraft.core.Direction.WEST, kept);
    }
}

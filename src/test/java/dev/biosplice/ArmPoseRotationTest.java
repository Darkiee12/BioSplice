package dev.biosplice;

import dev.biosplice.morph.ArmPoseArchetype;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.morph.RestraintAnchorMapper;
import dev.biosplice.morph.RestraintRigKinematics;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArmPoseRotationTest {
    @Test
    void classifiesZombieVillagerVexAndHangingArmPoses() {
        var zombieArms = Map.of(
                "right_arm", new MorphProportionMath.PartBounds(-0.50f, 0.00f, -0.75f, -0.25f, 0.25f, 0.00f),
                "left_arm", new MorphProportionMath.PartBounds(0.25f, 0.00f, -0.75f, 0.50f, 0.25f, 0.00f)
        );
        var zombiePose = ArmPoseArchetype.classify(zombieArms);
        assertInstanceOf(ArmPoseArchetype.OutstretchedForward.class, zombiePose);
        var zEuler = zombiePose.targetArmPose();
        assertEquals(-1.52f, zEuler.rightXRot(), 1e-4f);
        assertEquals(-1.52f, zEuler.leftXRot(), 1e-4f);
        assertEquals(0.06f, zEuler.rightZRot(), 1e-4f);
        assertEquals(-0.06f, zEuler.leftZRot(), 1e-4f);

        var villagerArms = Map.of(
                "arms", new MorphProportionMath.PartBounds(-0.50f, 0.00f, -0.35f, 0.50f, 0.55f, 0.15f)
        );
        var villagerPose = ArmPoseArchetype.classify(villagerArms);
        assertInstanceOf(ArmPoseArchetype.CrossedChest.class, villagerPose);
        var vEuler = villagerPose.targetArmPose();
        assertTrue(vEuler.rightXRot() < -0.5f);
        assertTrue(vEuler.rightYRot() < 0.0f && vEuler.rightZRot() < 0.0f);
        assertTrue(vEuler.leftYRot() > 0.0f && vEuler.leftZRot() > 0.0f);

        var vexArms = Map.of(
                "right_arm", new MorphProportionMath.PartBounds(-0.42f, 0.90f, -0.06f, -0.10f, 1.10f, 0.06f),
                "left_arm", new MorphProportionMath.PartBounds(0.10f, 0.90f, -0.06f, 0.42f, 1.10f, 0.06f)
        );
        var vexPose = ArmPoseArchetype.classify(vexArms);
        var splayed = assertInstanceOf(ArmPoseArchetype.SplayedOutward.class, vexPose);
        assertTrue(splayed.splayAngleRad() > 0.25f && splayed.splayAngleRad() <= 1.48f);

        var skeletonArms = Map.of(
                "right_arm", new MorphProportionMath.PartBounds(-0.50f, 0.00f, -0.125f, -0.25f, 0.75f, 0.125f),
                "left_arm", new MorphProportionMath.PartBounds(0.25f, 0.00f, -0.125f, 0.50f, 0.75f, 0.125f)
        );
        assertInstanceOf(ArmPoseArchetype.HangingVertical.class, ArmPoseArchetype.classify(skeletonArms));

        assertThrows(IllegalArgumentException.class, () -> new ArmPoseArchetype.SplayedOutward(0.0f));
        assertThrows(IllegalArgumentException.class, () -> new ArmPoseArchetype.SplayedOutward(Float.NaN));
    }

    @Test
    void cuffOrientationInfersAxesAndLerpsSmoothlyIn3D() {
        var tPose = RestraintRigKinematics.CuffOrientation.fromModelPart(0.0f, 0.0f, 1.48f);
        var zombie = RestraintRigKinematics.CuffOrientation.fromModelPart(-1.52f, 0.0f, 0.06f);
        var hanging = RestraintRigKinematics.CuffOrientation.fromModelPart(0.0f, 0.0f, 0.08f);
        assertEquals(RestraintRigKinematics.CuffAxis.HORIZONTAL_X, tPose.axis());
        assertEquals(RestraintRigKinematics.CuffAxis.HORIZONTAL_Z, zombie.axis());
        assertEquals(RestraintRigKinematics.CuffAxis.VERTICAL_Y, hanging.axis());

        var mid = tPose.lerpTo(zombie, 0.5f);
        assertEquals(-0.76f, mid.pitchRad(), 1e-4f);
        assertEquals(0.77f, mid.rollRad(), 1e-4f);
    }

    @Test
    void restraintAnchorMapperPlacesForwardAndCrossedArmAnchors() {
        var zombieArms = Map.of(
                "right_arm", new MorphProportionMath.PartBounds(-0.50f, 0.00f, -0.75f, -0.25f, 0.25f, 0.00f),
                "left_arm", new MorphProportionMath.PartBounds(0.25f, 0.00f, -0.75f, 0.50f, 0.25f, 0.00f)
        );
        var zombieLayout = assertInstanceOf(
                RestraintAnchorMapper.TargetLimbLayout.Measured.class,
                RestraintAnchorMapper.measureFromParts(zombieArms, Map.of())
        );
        var zombieRu = assertInstanceOf(RestraintAnchorMapper.AnchorSlot.Anchored.class, zombieLayout.rightUpper()).pose();
        assertEquals(RestraintRigKinematics.CuffAxis.HORIZONTAL_Z, zombieRu.orientation().axis());
        assertTrue(zombieRu.z() < -0.375f);
        assertEquals(0.125f, zombieRu.y(), 1e-4f);

        var villagerArms = Map.of(
                "arms", new MorphProportionMath.PartBounds(-0.50f, 0.00f, -0.35f, 0.50f, 0.55f, 0.15f)
        );
        var villagerLayout = assertInstanceOf(
                RestraintAnchorMapper.TargetLimbLayout.Measured.class,
                RestraintAnchorMapper.measureFromParts(villagerArms, Map.of())
        );
        var villagerRu = assertInstanceOf(RestraintAnchorMapper.AnchorSlot.Anchored.class, villagerLayout.rightUpper()).pose();
        var villagerLu = assertInstanceOf(RestraintAnchorMapper.AnchorSlot.Anchored.class, villagerLayout.leftUpper()).pose();
        assertTrue(villagerRu.x() < 0.0f);
        assertTrue(villagerLu.x() > 0.0f);
        assertTrue(villagerRu.orientation().pitchRad() < -0.5f);
        assertTrue(villagerLu.orientation().pitchRad() < -0.5f);
    }

    @Test
    void armPoseTransitionRunsDuringTorsoBeforeSwap() {
        assertEquals(0.0f, MorphProportionMath.armPoseTransitionProgress(0.50f, 0.0f), 1e-6f);
        assertEquals(0.0f, MorphProportionMath.armPoseTransitionProgress(0.84f, 0.50f), 1e-6f);
        assertEquals(0.0f, MorphProportionMath.armPoseTransitionProgress(1.0f, 0.10f), 1e-6f);
        float mid = MorphProportionMath.armPoseTransitionProgress(1.0f, 0.45f);
        assertTrue(mid > 0.0f && mid < 1.0f);
        assertEquals(1.0f, MorphProportionMath.armPoseTransitionProgress(1.0f, MorphProportionMath.SWAP_START), 1e-6f);
    }
}

package dev.biosplice;

import dev.biosplice.morph.BodySwapPlan;
import dev.biosplice.morph.CubeMorphGeometry;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.morph.RestraintAnchorMapper;
import dev.biosplice.morph.RestraintRigKinematics;
import dev.biosplice.morph.RigAnatomy;
import dev.biosplice.morph.StageProgresses;
import dev.biosplice.type.UnitInterval;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CubeAndLimblessMorphTest {
    @Test
    void hiddenDuringScaleAndLimbsStages() {
        assertInstanceOf(CubeMorphGeometry.CubeBodyPose.Hidden.class, CubeMorphGeometry.evaluate(0.0f, 0.0f, 10));
        assertInstanceOf(CubeMorphGeometry.CubeBodyPose.Hidden.class, CubeMorphGeometry.evaluate(0.02f, 0.0f, 40));
        assertInstanceOf(CubeMorphGeometry.CubeBodyPose.Hidden.class, CubeMorphGeometry.evaluate(-0.5f, 0.0f, 0));
        assertInstanceOf(CubeMorphGeometry.CubeBodyPose.Hidden.class, CubeMorphGeometry.evaluate(Float.NaN, 0.0f, 0));
        assertEquals(CubeMorphGeometry.PlayerCubeBodyPose.INACTIVE, CubeMorphGeometry.evaluatePlayerBody(0.0f, 0.0f, 25));
        assertEquals(CubeMorphGeometry.PlayerCubeBodyPose.INACTIVE, CubeMorphGeometry.evaluatePlayerBody(0.02f, 0.0f, 25));
    }

    @Test
    void descendsFromTorsoToFloorAndRevealsFaceOnlyInHeadStage() {
        CubeMorphGeometry.CubeBodyPose.Forming start = assertInstanceOf(
                CubeMorphGeometry.CubeBodyPose.Forming.class,
                CubeMorphGeometry.evaluate(0.025f, 0.0f, 0)
        );
        assertEquals(0.375f, start.centerY(), 0.005f);
        assertEquals(0.25f, start.halfX(), 0.005f);
        assertEquals(0.375f, start.halfY(), 0.005f);
        assertEquals(0.125f, start.halfZ(), 0.005f);
        assertEquals(0.0f, start.faceAlpha(), 1e-5f);

        CubeMorphGeometry.CubeBodyPose.Forming midTorso = assertInstanceOf(
                CubeMorphGeometry.CubeBodyPose.Forming.class,
                CubeMorphGeometry.evaluate(0.50f, 0.0f, 0)
        );
        assertTrue(midTorso.centerY() > start.centerY());
        assertTrue(midTorso.halfX() > start.halfX());
        assertEquals(0.0f, midTorso.faceAlpha(), 1e-5f);

        CubeMorphGeometry.CubeBodyPose.Forming endTorso = assertInstanceOf(
                CubeMorphGeometry.CubeBodyPose.Forming.class,
                CubeMorphGeometry.evaluate(1.0f, 0.0f, 0)
        );
        assertEquals(1.50f, endTorso.bottomY(), 1e-4f);
        assertEquals(0.50f, endTorso.topY(), 1e-4f);
        assertEquals(0.50f, endTorso.halfX(), 1e-4f);
        assertEquals(0.50f, endTorso.halfY(), 1e-4f);
        assertEquals(0.50f, endTorso.halfZ(), 1e-4f);
        assertEquals(1.0f, endTorso.gelAlpha(), 1e-4f);
        assertEquals(1.0f, endTorso.coreAlpha(), 1e-4f);
        assertEquals(0.0f, endTorso.faceAlpha(), 1e-4f);

        CubeMorphGeometry.CubeBodyPose.Forming headMid = assertInstanceOf(
                CubeMorphGeometry.CubeBodyPose.Forming.class,
                CubeMorphGeometry.evaluate(1.0f, 0.525f, 0)
        );
        assertTrue(headMid.faceAlpha() > 0.0f && headMid.faceAlpha() < 1.0f);

        CubeMorphGeometry.CubeBodyPose.Forming headDone = assertInstanceOf(
                CubeMorphGeometry.CubeBodyPose.Forming.class,
                CubeMorphGeometry.evaluate(1.0f, 0.85f, 0)
        );
        assertEquals(1.0f, headDone.faceAlpha(), 1e-4f);
    }

    @Test
    void playerBodyAlignsWithFormingCubeAndHidesAfterTorsoThreshold() {
        for (float torsoP : new float[]{0.10f, 0.35f, 0.65f, 0.90f}) {
            CubeMorphGeometry.CubeBodyPose.Forming cube = assertInstanceOf(
                    CubeMorphGeometry.CubeBodyPose.Forming.class,
                    CubeMorphGeometry.evaluate(torsoP, 0.0f, 0)
            );
            CubeMorphGeometry.PlayerCubeBodyPose bodyPose = CubeMorphGeometry.evaluatePlayerBody(torsoP, 0.0f, 0);
            assertTrue(bodyPose.active());
            assertEquals(cube.centerY(), bodyPose.bodyDropPx() / 16.0f + 0.375f * bodyPose.bodyYScale(), 1e-4f);
            assertEquals(Math.max(0.0f, cube.topY() * 16.0f), bodyPose.headDropPx(), 1e-4f);
            assertEquals(torsoP >= 0.72f, bodyPose.hideBody());
        }
        assertFalse(CubeMorphGeometry.evaluatePlayerBody(0.71f, 0.0f, 0).hideBody());
        assertTrue(CubeMorphGeometry.evaluatePlayerBody(0.72f, 0.0f, 0).hideBody());
    }

    @Test
    void torsoAndCubeCuffDimensionsScaleProportionallyForBabyAndMatchAtTransition() {
        RestraintRigKinematics.BoxDimensions adultTorso = RestraintRigKinematics.computeLimblessTorsoCuffDimensions(1.0f, 1.0f, 1.0f, 1.0f);
        RestraintRigKinematics.BoxDimensions babyTorso = RestraintRigKinematics.computeLimblessTorsoCuffDimensions(1.0f, 1.0f, 1.0f, 0.5f);
        assertEquals(adultTorso.halfX() * 0.5f, babyTorso.halfX(), 1e-4f);
        assertEquals(adultTorso.halfY() * 0.5f, babyTorso.halfY(), 1e-4f);
        assertEquals(adultTorso.halfZ() * 0.5f, babyTorso.halfZ(), 1e-4f);

        CubeMorphGeometry.CubeBodyPose.Forming cubeStart = assertInstanceOf(
                CubeMorphGeometry.CubeBodyPose.Forming.class,
                CubeMorphGeometry.evaluate(0.0201f, 0.0f, 0)
        );
        RestraintRigKinematics.BoxDimensions adultCubeStart = RestraintRigKinematics.computeCubeCoreCuffDimensions(cubeStart, 1.0f);
        RestraintRigKinematics.BoxDimensions babyCubeStart = RestraintRigKinematics.computeCubeCoreCuffDimensions(cubeStart, 0.5f);
        assertEquals(adultCubeStart.halfX() * 0.5f, babyCubeStart.halfX(), 1e-4f);
        assertEquals(adultCubeStart.halfY() * 0.5f, babyCubeStart.halfY(), 1e-4f);
        assertEquals(adultCubeStart.halfZ() * 0.5f, babyCubeStart.halfZ(), 1e-4f);

        assertEquals(adultTorso.halfX(), adultCubeStart.halfX(), 0.005f);
        assertEquals(adultTorso.halfY(), adultCubeStart.halfY(), 0.005f);
        assertEquals(adultTorso.halfZ(), adultCubeStart.halfZ(), 0.005f);

        CubeMorphGeometry.CubeBodyPose.Forming cubeEnd = assertInstanceOf(
                CubeMorphGeometry.CubeBodyPose.Forming.class,
                CubeMorphGeometry.evaluate(1.0f, 1.0f, 0)
        );
        RestraintRigKinematics.BoxDimensions adultCubeEnd = RestraintRigKinematics.computeCubeCoreCuffDimensions(cubeEnd, 1.0f);
        RestraintRigKinematics.BoxDimensions babyCubeEnd = RestraintRigKinematics.computeCubeCoreCuffDimensions(cubeEnd, 0.5f);
        assertEquals(adultCubeEnd.halfX() * 0.5f, babyCubeEnd.halfX(), 1e-4f);
        assertEquals(adultCubeEnd.halfY() * 0.5f, babyCubeEnd.halfY(), 1e-4f);
        assertEquals(adultCubeEnd.halfZ() * 0.5f, babyCubeEnd.halfZ(), 1e-4f);
    }

    @Test
    void helmetStaysOnHeadBeforeHeadStageAndWrapsScaledCubeDuringHeadStage() {
        float baseHx = 0.02f;
        float baseHy = 0.625f;
        float baseHz = -0.01f;
        float baseHalfW = 0.15f;
        float baseHalfH = 0.14f;
        float dropOffset = 0.0f;

        CubeMorphGeometry.HelmetBox duringLimbs = CubeMorphGeometry.resolveHelmetBox(
                baseHx, baseHy, baseHz, baseHalfW, baseHalfH, dropOffset,
                CubeMorphGeometry.CubeBodyPose.HIDDEN, 0.0f, 0.5f
        );
        assertEquals(baseHx, duringLimbs.hx(), 1e-4f);
        assertEquals(baseHalfW, duringLimbs.halfW(), 1e-4f);
        assertEquals(baseHy - baseHalfH, duringLimbs.topY(), 1e-4f);
        assertEquals(baseHy + baseHalfH, duringLimbs.botY(), 1e-4f);

        CubeMorphGeometry.CubeBodyPose.Forming cube = assertInstanceOf(
                CubeMorphGeometry.CubeBodyPose.Forming.class,
                CubeMorphGeometry.evaluate(1.0f, 0.0f, 0)
        );
        CubeMorphGeometry.HelmetBox duringTorso = CubeMorphGeometry.resolveHelmetBox(
                baseHx, baseHy, baseHz, baseHalfW, baseHalfH, dropOffset,
                cube, 0.0f, 0.5f
        );
        assertEquals(baseHy - baseHalfH, duringTorso.topY(), 1e-4f);
        assertEquals(baseHy + baseHalfH, duringTorso.botY(), 1e-4f);

        CubeMorphGeometry.HelmetBox babyWrapped = CubeMorphGeometry.resolveHelmetBox(
                baseHx, baseHy, baseHz, baseHalfW, baseHalfH, dropOffset,
                cube, 1.0f, 0.5f
        );
        CubeMorphGeometry.HelmetBox adultWrapped = CubeMorphGeometry.resolveHelmetBox(
                baseHx, baseHy, baseHz, baseHalfW, baseHalfH, dropOffset,
                cube, 1.0f, 1.0f
        );
        assertEquals(0.0f, babyWrapped.hx(), 1e-4f);
        assertEquals(0.0f, babyWrapped.hz(), 1e-4f);
        assertEquals(adultWrapped.halfW() * 0.5f, babyWrapped.halfW(), 1e-4f);
        assertEquals(cube.uprightBottomY(0.5f), babyWrapped.botY(), 1e-4f);
        assertEquals(cube.uprightTopY(0.5f) - 0.025f, babyWrapped.topY(), 1e-4f);
        assertEquals(cube.uprightBottomY(1.0f), adultWrapped.botY(), 1e-4f);
        assertEquals(cube.uprightTopY(1.0f) - 0.05f, adultWrapped.topY(), 1e-4f);
    }

    @Test
    void validatesInvariantsAndScalesAlphaWithoutCorruptingRgb() {
        assertThrows(IllegalArgumentException.class, () -> new CubeMorphGeometry.CubeBodyPose.Forming(
                1.2f, 0.5f, 0.5f, 0.0f, 0.5f, 0.25f, 0.25f, 0.25f, 0.0f, 0.0f
        ));
        assertThrows(IllegalArgumentException.class, () -> new CubeMorphGeometry.CubeBodyPose.Forming(
                0.5f, 0.5f, 0.5f, 0.0f, 0.5f, 0.0f, 0.25f, 0.25f, 0.0f, 0.0f
        ));
        assertThrows(IllegalArgumentException.class, () -> new CubeMorphGeometry.HelmetBox(0.0f, 0.0f, -0.1f, 0.0f, 1.0f));
        assertEquals(0x80EAB308, CubeMorphGeometry.scaleColorAlpha(0xFFEAB308, 0.502f));
        assertEquals(0x00EAB308, CubeMorphGeometry.scaleColorAlpha(0xFFEAB308, 0.0f));
        assertEquals(0xAAEAB308, CubeMorphGeometry.scaleColorAlpha(0xAAEAB308, 2.0f));
    }

    @Test
    void fusedBodyDisablesPreHeadTorsoBlendAndRetractsNonCubeHelmet() {
        MorphProportionMath.TargetProportions beeProps = new MorphProportionMath.TargetProportions(
                true,
                1.0f, 1.0f, 1.0f,
                1.0f, 0.9f, 1.6f,
                1.0f, 0.4f, 0.4f,
                1.0f, 0.4f, 0.4f,
                1.5f, 0.8f,
                0.0f, 0.0f, 0.0f,
                false, true, true, true, true, true, true, false
        );
        BodySwapPlan torsoPlan = BodySwapPlan.evaluate(
                beeProps,
                RigAnatomy.LIMBLESS,
                new StageProgresses(UnitInterval.ONE, UnitInterval.ONE, UnitInterval.ONE, UnitInterval.ZERO, UnitInterval.ZERO),
                true
        );
        assertTrue(torsoPlan.isFusedBody());
        assertFalse(torsoPlan.allowsPreHeadTorsoBlend());
        assertEquals(1.0f, RestraintRigKinematics.resolveHelmetExtend(1.0f, torsoPlan, false), 1e-5f);

        BodySwapPlan mergingPlan = BodySwapPlan.evaluate(
                beeProps,
                RigAnatomy.LIMBLESS,
                new StageProgresses(UnitInterval.ONE, UnitInterval.ONE, UnitInterval.ONE, new UnitInterval(0.25f), UnitInterval.ZERO),
                true
        );
        assertEquals(1.0f, RestraintRigKinematics.resolveHelmetExtend(1.0f, mergingPlan, false), 1e-3f);

        BodySwapPlan lateMergingPlan = BodySwapPlan.evaluate(
                beeProps,
                RigAnatomy.LIMBLESS,
                new StageProgresses(UnitInterval.ONE, UnitInterval.ONE, UnitInterval.ONE, new UnitInterval(0.52f), UnitInterval.ZERO),
                true
        );
        float retractingHelmet = RestraintRigKinematics.resolveHelmetExtend(1.0f, lateMergingPlan, false);
        assertTrue(retractingHelmet > 0.0f && retractingHelmet < 1.0f);

        BodySwapPlan mergedPlan = BodySwapPlan.evaluate(
                beeProps,
                RigAnatomy.LIMBLESS,
                new StageProgresses(UnitInterval.ONE, UnitInterval.ONE, UnitInterval.ONE, new UnitInterval(0.85f), UnitInterval.ZERO),
                true
        );
        assertEquals(0.0f, RestraintRigKinematics.resolveHelmetExtend(1.0f, mergedPlan, false), 1e-5f);
        assertEquals(1.0f, RestraintRigKinematics.resolveHelmetExtend(1.0f, mergedPlan, true), 1e-5f);

        BodySwapPlan separateHeadPlan = BodySwapPlan.evaluate(
                beeProps,
                RigAnatomy.STANDARD_BIPED,
                new StageProgresses(UnitInterval.ONE, UnitInterval.ONE, UnitInterval.ONE, new UnitInterval(0.85f), UnitInterval.ZERO),
                false
        );
        assertFalse(separateHeadPlan.isFusedBody());
        assertTrue(separateHeadPlan.allowsPreHeadTorsoBlend());
        assertEquals(1.0f, RestraintRigKinematics.resolveHelmetExtend(1.0f, separateHeadPlan, false), 1e-5f);
    }

    @Test
    void splitsCenteredFlatBeeLegBarsAndSwapsHorizontalTorsoCuffAxes() {
        RestraintAnchorMapper.TargetLimbLayout layout = RestraintAnchorMapper.measureFromParts(
                Map.of("front_legs", new MorphProportionMath.PartBounds(-0.21875f, 1.375f, -0.125f, 0.21875f, 1.50f, -0.125f)),
                Map.of(
                        "middle_legs", new MorphProportionMath.PartBounds(-0.21875f, 1.375f, 0.0f, 0.21875f, 1.50f, 0.0f),
                        "back_legs", new MorphProportionMath.PartBounds(-0.21875f, 1.375f, 0.125f, 0.21875f, 1.50f, 0.125f)
                )
        );
        var measured = assertInstanceOf(RestraintAnchorMapper.TargetLimbLayout.Measured.class, layout);
        var ru = assertInstanceOf(RestraintAnchorMapper.AnchorSlot.Anchored.class, measured.rightUpper()).pose();
        var lu = assertInstanceOf(RestraintAnchorMapper.AnchorSlot.Anchored.class, measured.leftUpper()).pose();
        var rl = assertInstanceOf(RestraintAnchorMapper.AnchorSlot.Anchored.class, measured.rightLower()).pose();
        var ll = assertInstanceOf(RestraintAnchorMapper.AnchorSlot.Anchored.class, measured.leftLower()).pose();
        assertTrue(ru.x() < 0.0f);
        assertTrue(lu.x() > 0.0f);
        assertTrue(rl.x() < 0.0f);
        assertTrue(ll.x() > 0.0f);
        assertTrue(ru.cuffHalf() < 0.16f);
        assertTrue(lu.cuffHalf() < 0.16f);
        assertTrue(rl.cuffHalf() < 0.16f);
        assertTrue(ll.cuffHalf() < 0.16f);

        RestraintRigKinematics.BoxDimensions adultVert = RestraintRigKinematics.computeLimblessTorsoCuffDimensions(
                1.2f, 0.9f, 1.6f, 1.0f, RestraintRigKinematics.CuffAxis.VERTICAL_Y
        );
        RestraintRigKinematics.BoxDimensions adultHoriz = RestraintRigKinematics.computeLimblessTorsoCuffDimensions(
                1.2f, 0.9f, 1.6f, 1.0f, RestraintRigKinematics.CuffAxis.HORIZONTAL_Z
        );
        RestraintRigKinematics.BoxDimensions babyHoriz = RestraintRigKinematics.computeLimblessTorsoCuffDimensions(
                1.2f, 0.9f, 1.6f, 0.5f, RestraintRigKinematics.CuffAxis.HORIZONTAL_Z
        );
        assertEquals(adultVert.halfX(), adultHoriz.halfX(), 1e-5f);
        assertEquals(adultVert.halfY(), adultHoriz.halfZ(), 1e-5f);
        assertEquals(adultVert.halfZ(), adultHoriz.halfY(), 1e-5f);
        assertEquals(adultHoriz.halfX() * 0.5f, babyHoriz.halfX(), 1e-5f);
        assertEquals(adultHoriz.halfY() * 0.5f, babyHoriz.halfY(), 1e-5f);
        assertEquals(adultHoriz.halfZ() * 0.5f, babyHoriz.halfZ(), 1e-5f);
    }

    @Test
    void classifyRigLimbSlotExcludesWingsAndMapsCenteredPairsAndLimbs() {
        assertEquals(RestraintRigKinematics.LimbSlotMatch.NONE,
                RestraintRigKinematics.classifyRigLimbSlot("bone/left_wing", MorphProportionMath.PartRegion.WINGS));
        assertEquals(RestraintRigKinematics.LimbSlotMatch.NONE,
                RestraintRigKinematics.classifyRigLimbSlot("bone/right_wing", MorphProportionMath.PartRegion.WINGS));
        assertEquals(RestraintRigKinematics.LimbSlotMatch.NONE,
                RestraintRigKinematics.classifyRigLimbSlot("bone/left_wing", MorphProportionMath.PartRegion.ARMS_WINGS));
        assertEquals(RestraintRigKinematics.LimbSlotMatch.NONE,
                RestraintRigKinematics.classifyRigLimbSlot("body/dorsal_fin", MorphProportionMath.PartRegion.WINGS));
        assertEquals(RestraintRigKinematics.LimbSlotMatch.NONE,
                RestraintRigKinematics.classifyRigLimbSlot("bone/body/stinger", MorphProportionMath.PartRegion.TAIL));
        assertEquals(RestraintRigKinematics.LimbSlotMatch.NONE,
                RestraintRigKinematics.classifyRigLimbSlot("bone/body/left_antenna", MorphProportionMath.PartRegion.HEAD_APPENDAGE));
        assertEquals(RestraintRigKinematics.LimbSlotMatch.NONE,
                RestraintRigKinematics.classifyRigLimbSlot("bone/body", MorphProportionMath.PartRegion.TORSO));

        assertEquals(new RestraintRigKinematics.LimbSlotMatch.Of(RestraintRigKinematics.LimbSlot.CENTER_FRONT_PAIR),
                RestraintRigKinematics.classifyRigLimbSlot("bone/front_legs", MorphProportionMath.PartRegion.ARMS_WINGS));
        assertEquals(new RestraintRigKinematics.LimbSlotMatch.Of(RestraintRigKinematics.LimbSlot.CENTER_HIND_PAIR),
                RestraintRigKinematics.classifyRigLimbSlot("bone/middle_legs", MorphProportionMath.PartRegion.LEGS));
        assertEquals(new RestraintRigKinematics.LimbSlotMatch.Of(RestraintRigKinematics.LimbSlot.CENTER_HIND_PAIR),
                RestraintRigKinematics.classifyRigLimbSlot("bone/back_legs", MorphProportionMath.PartRegion.LEGS));

        assertEquals(new RestraintRigKinematics.LimbSlotMatch.Of(RestraintRigKinematics.LimbSlot.FRONT_RIGHT),
                RestraintRigKinematics.classifyRigLimbSlot("right_arm", MorphProportionMath.PartRegion.ARMS_WINGS));
        assertEquals(new RestraintRigKinematics.LimbSlotMatch.Of(RestraintRigKinematics.LimbSlot.FRONT_LEFT),
                RestraintRigKinematics.classifyRigLimbSlot("left_arm", MorphProportionMath.PartRegion.ARMS_WINGS));
        assertEquals(new RestraintRigKinematics.LimbSlotMatch.Of(RestraintRigKinematics.LimbSlot.HIND_RIGHT),
                RestraintRigKinematics.classifyRigLimbSlot("right_hind_leg", MorphProportionMath.PartRegion.LEGS));
        assertEquals(new RestraintRigKinematics.LimbSlotMatch.Of(RestraintRigKinematics.LimbSlot.HIND_LEFT),
                RestraintRigKinematics.classifyRigLimbSlot("left_hind_leg", MorphProportionMath.PartRegion.LEGS));
        assertEquals(new RestraintRigKinematics.LimbSlotMatch.Of(RestraintRigKinematics.LimbSlot.HIND_RIGHT),
                RestraintRigKinematics.classifyRigLimbSlot("leg0", MorphProportionMath.PartRegion.LEGS));
        assertEquals(new RestraintRigKinematics.LimbSlotMatch.Of(RestraintRigKinematics.LimbSlot.FRONT_RIGHT),
                RestraintRigKinematics.classifyRigLimbSlot("leg1", MorphProportionMath.PartRegion.LEGS));
        assertEquals(new RestraintRigKinematics.LimbSlotMatch.Of(RestraintRigKinematics.LimbSlot.FRONT_LEFT),
                RestraintRigKinematics.classifyRigLimbSlot("leg2", MorphProportionMath.PartRegion.LEGS));
        assertEquals(new RestraintRigKinematics.LimbSlotMatch.Of(RestraintRigKinematics.LimbSlot.HIND_LEFT),
                RestraintRigKinematics.classifyRigLimbSlot("leg3", MorphProportionMath.PartRegion.LEGS));
    }
}

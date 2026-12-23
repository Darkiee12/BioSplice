package dev.biosplice;

import dev.biosplice.morph.MorphProportionMath;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MorphProportionMathTest {
    @Test
    void classifiesStandardVanillaPartPaths() {
        assertEquals(MorphProportionMath.PartRegion.HEAD, MorphProportionMath.classifyPartPath("/head"));
        assertEquals(MorphProportionMath.PartRegion.HEAD_APPENDAGE, MorphProportionMath.classifyPartPath("/head/feather"));
        assertEquals(MorphProportionMath.PartRegion.HEAD_APPENDAGE, MorphProportionMath.classifyPartPath("/head/beak1"));
        assertEquals(MorphProportionMath.PartRegion.TORSO, MorphProportionMath.classifyPartPath("/body"));
        assertEquals(MorphProportionMath.PartRegion.WINGS, MorphProportionMath.classifyPartPath("/left_wing"));
        assertEquals(MorphProportionMath.PartRegion.WINGS, MorphProportionMath.classifyPartPath("/dorsal_fin"));
        assertEquals(MorphProportionMath.PartRegion.ARMS_WINGS, MorphProportionMath.classifyPartPath("/right_front_leg"));
        assertEquals(MorphProportionMath.ClipDirection.POS_X, MorphProportionMath.pickWingClipDirection("/left_wing", 4.0f, 1.0f, 2.0f, 2.0f));
        assertEquals(MorphProportionMath.ClipDirection.NEG_X, MorphProportionMath.pickWingClipDirection("/right_wing", 4.0f, 1.0f, 2.0f, -2.0f));
        assertEquals(MorphProportionMath.ClipDirection.NEG_Y, MorphProportionMath.pickWingClipDirection("/dorsal_fin", 1.0f, 4.0f, 2.0f, 0.0f));
        assertTrue(MorphProportionMath.hasBodyFeaturesForSpecies("allay"));
        assertFalse(MorphProportionMath.hasHeadFeaturesForSpecies("allay"));
        assertFalse(MorphProportionMath.hasBodyFeaturesForSpecies("zombie"));
        assertFalse(MorphProportionMath.hasHeadFeaturesForSpecies("zombie"));
        assertTrue(MorphProportionMath.hasBodyFeaturesForSpecies("wolf"));
        assertTrue(MorphProportionMath.hasHeadFeaturesForSpecies("wolf"));
        assertEquals(MorphProportionMath.PartRegion.LEGS, MorphProportionMath.classifyPartPath("/right_hind_leg"));
        assertEquals(MorphProportionMath.PartRegion.LEGS, MorphProportionMath.classifyPartPath("/left_leg"));
        assertEquals(MorphProportionMath.PartRegion.TAIL, MorphProportionMath.classifyPartPath("/body/tail"));
        assertEquals(MorphProportionMath.PartRegion.HEAD_APPENDAGE, MorphProportionMath.classifyPartPath("/head/left_ear"));
        assertEquals(MorphProportionMath.PartRegion.HEAD_APPENDAGE, MorphProportionMath.classifyPartPath("/ears"));
        assertEquals(MorphProportionMath.PartRegion.TORSO, MorphProportionMath.classifyPartPath("/rear_body"));
        assertEquals(MorphProportionMath.PartRegion.OTHER, MorphProportionMath.classifyPartPath(""));
    }

    @Test
    void multiSegmentWingChainsGrowSequentiallyWithoutGaps() {
        assertEquals("body/right_wing", MorphProportionMath.wingChainRootPath("body/right_wing"));
        assertEquals("body/right_wing", MorphProportionMath.wingChainRootPath("body/right_wing/right_wing_tip"));
        assertEquals("root/body/left_wing", MorphProportionMath.wingChainRootPath("root/body/left_wing"));

        assertEquals(0.5f, MorphProportionMath.wingSegmentGrowth(0.125f, 0.0f, 2.0f, 8.0f), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.wingSegmentGrowth(0.125f, 2.0f, 6.0f, 8.0f), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.wingSegmentGrowth(0.25f, 0.0f, 2.0f, 8.0f), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.wingSegmentGrowth(0.25f, 2.0f, 6.0f, 8.0f), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.wingSegmentGrowth(0.625f, 0.0f, 2.0f, 8.0f), 1e-4f);
        assertEquals(0.5f, MorphProportionMath.wingSegmentGrowth(0.625f, 2.0f, 6.0f, 8.0f), 1e-4f);
        assertEquals(0.4f, MorphProportionMath.wingSegmentGrowth(0.4f, 0.0f, 8.0f, 8.0f), 1e-4f);
    }

    @Test
    void parrotHeadIsThinnerThanTorsoAndWingsAreThin() {
        MorphProportionMath.PartBounds whole = new MorphProportionMath.PartBounds(-0.20f, 0.94f, -0.22f, 0.20f, 1.50f, 0.24f);
        MorphProportionMath.PartBounds head = new MorphProportionMath.PartBounds(-0.0625f, 0.94f, -0.0625f, 0.0625f, 1.1275f, 0.0625f);
        MorphProportionMath.PartBounds torso = new MorphProportionMath.PartBounds(-0.09375f, 1.06f, -0.09375f, 0.09375f, 1.435f, 0.09375f);
        MorphProportionMath.PartBounds wing = new MorphProportionMath.PartBounds(0.09375f, 1.08f, -0.09375f, 0.15625f, 1.3925f, 0.09375f);
        MorphProportionMath.PartBounds leg = new MorphProportionMath.PartBounds(-0.0625f, 1.375f, -0.03125f, 0.0f, 1.50f, 0.03125f);

        MorphProportionMath.TargetProportions p = MorphProportionMath.computeProportions(whole, head, torso, wing, leg);
        assertTrue(p.valid());
        assertTrue(p.hasSwappableHead());
        assertTrue(p.hasSwappableTorso());
        assertTrue(p.hasSwappableLimbs());
        assertTrue(p.headX() < p.torsoX(), "Parrot headX (" + p.headX() + ") should be thinner than torsoX (" + p.torsoX() + ")");
        assertTrue(p.armX() < 1.0f, "Parrot wing armX should be thinner than a player arm");
        assertTrue(p.legY() < 1.0f, "Parrot legY should be shorter than a player leg");
    }

    @Test
    void invalidOrTinyBoundsReturnIdentity() {
        MorphProportionMath.TargetProportions empty = MorphProportionMath.computeProportions(
                MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY,
                MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY
        );
        assertFalse(empty.valid());
        assertFalse(empty.hasSwappableHead());
        assertFalse(empty.hasSwappableTorso());
        assertFalse(empty.hasSwappableLimbs());
        assertEquals(1.0f, empty.headX(), 1e-4f);
    }

    @Test
    void swapThresholdOnlyTriggersLateInStage() {
        assertEquals(0.0f, MorphProportionMath.swapFactor(0.0f), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.swapFactor(0.70f), 1e-4f);
        assertFalse(MorphProportionMath.shouldHidePlayerRegion(0.75f, true));
        assertTrue(MorphProportionMath.shouldHidePlayerRegion(0.90f, true));
        assertFalse(MorphProportionMath.shouldHidePlayerRegion(0.99f, false));
        assertEquals(0.0f, MorphProportionMath.effectiveLimbSwapProgress(1.0f, 0.0f, true), 1e-4f);
        float quadLateSwap = MorphProportionMath.effectiveLimbSwapProgress(1.0f, 0.80f, true);
        assertTrue(quadLateSwap > 0.70f && quadLateSwap < 1.0f);
        assertEquals(1.0f, MorphProportionMath.effectiveLimbSwapProgress(1.0f, 0.92f, true), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.effectiveLimbSwapProgress(1.0f, 0.0f, false), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.limbGeometryProgress(0.0f, 0.0f, true), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.limbGeometryProgress(MorphProportionMath.LIMB_PAINT_COMPLETE, 0.0f, true), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.limbSkinSpreadProgress(MorphProportionMath.LIMB_PAINT_COMPLETE), 1e-4f);
        float midLimbGeom = MorphProportionMath.limbGeometryProgress(0.68f, 0.0f, true);
        assertTrue(midLimbGeom > 0.0f && midLimbGeom < 1.0f);
        assertEquals(1.0f, MorphProportionMath.limbGeometryProgress(1.0f, 0.0f, true), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.limbGeometryProgress(0.95f, 0.0f, false), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.limbAnchorTrackProgress(0.60f), 1e-4f);
        float midTrack = MorphProportionMath.limbAnchorTrackProgress(0.84f);
        assertTrue(midTrack > 0.0f && midTrack < 1.0f);
        assertEquals(1.0f, MorphProportionMath.limbAnchorTrackProgress(0.98f), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.swapFactor(1.0f), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.lerpScale(0.5f, 0.0f), 1e-4f);
        assertEquals(0.5f, MorphProportionMath.lerpScale(0.5f, 1.0f), 1e-4f);
    }

    @Test
    void spineTiltLivesInTorsoAndBabyScaleLivesInScale() {
        assertEquals(0.0f, MorphProportionMath.spineTiltProgress(0.0f, 0.0f), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.spineTiltProgress(0.50f, 0.0f), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.spineTiltProgress(1.0f, 0.0f), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.spineTiltProgress(1.0f, MorphProportionMath.TORSO_PAINT_COMPLETE), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.torsoSkinSpreadProgress(MorphProportionMath.TORSO_PAINT_COMPLETE), 1e-4f);
        assertTrue(MorphProportionMath.spineTiltProgress(1.0f, 0.60f) > 0.50f);
        assertEquals(1.0f, MorphProportionMath.spineTiltProgress(1.0f, 1.0f), 1e-4f);

        assertEquals(0.0f, MorphProportionMath.babyScaleProgress(0.0f, false), 1e-4f);
        assertEquals(0.5f, MorphProportionMath.babyScaleProgress(0.5f, false), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.babyScaleProgress(1.0f, false), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.babyScaleProgress(0.0f, true), 1e-4f);
    }

    @Test
    void limblessDetectionAndDirectionalWipeCurvesAreMonotonic() {
        MorphProportionMath.PartBounds whole = new MorphProportionMath.PartBounds(-0.15f, 1.20f, -0.60f, 0.15f, 1.50f, 0.60f);
        MorphProportionMath.PartBounds head = new MorphProportionMath.PartBounds(-0.12f, 1.24f, -0.60f, 0.12f, 1.46f, -0.35f);
        MorphProportionMath.PartBounds torso = new MorphProportionMath.PartBounds(-0.15f, 1.20f, -0.35f, 0.15f, 1.50f, 0.60f);
        MorphProportionMath.TargetProportions snake = MorphProportionMath.computeProportions(
                whole, head, torso, MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY
        );
        assertTrue(snake.valid());
        assertTrue(snake.isLimbless());
        assertFalse(snake.hasSwappableLimbs());

        assertEquals(1.0f, MorphProportionMath.limbAbsorbVisibleFrac(0.0f), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.limbAbsorbVisibleFrac(0.48f), 1e-4f);
        assertTrue(MorphProportionMath.limbAbsorbVisibleFrac(0.71f) > 0.45f && MorphProportionMath.limbAbsorbVisibleFrac(0.71f) < 0.55f);
        assertEquals(0.0f, MorphProportionMath.limbAbsorbVisibleFrac(0.94f), 1e-4f);

        assertEquals(1.0f, MorphProportionMath.limbAbsorbCuffRetract(0.86f), 1e-4f);
        assertTrue(MorphProportionMath.limbAbsorbCuffRetract(0.92f) > 0.1f && MorphProportionMath.limbAbsorbCuffRetract(0.92f) < 0.9f);
        assertEquals(0.0f, MorphProportionMath.limbAbsorbCuffRetract(0.98f), 1e-4f);

        assertEquals(0.0f, MorphProportionMath.limbBudVisibleFrac(0.05f), 1e-4f);
        assertTrue(MorphProportionMath.limbBudVisibleFrac(0.49f) > 0.45f && MorphProportionMath.limbBudVisibleFrac(0.49f) < 0.55f);
        assertEquals(1.0f, MorphProportionMath.limbBudVisibleFrac(0.95f), 1e-4f);

        assertEquals(0.52f, MorphProportionMath.slideLimbAnchorY(0.06f, 0.52f, 1.0f), 1e-4f);
        assertEquals(0.06f, MorphProportionMath.slideLimbAnchorY(0.06f, 0.52f, 0.0f), 1e-4f);
    }

    @Test
    void tailGrowthAxisAndCurvesHandleVerticalParrotAndHorizontalQuadrupedTails() {
        assertEquals(MorphProportionMath.ClipAxis.Y, MorphProportionMath.pickTailClipAxis(4.0f, 1.0f));
        assertEquals(MorphProportionMath.ClipAxis.Z, MorphProportionMath.pickTailClipAxis(2.0f, 6.0f));
        assertEquals(MorphProportionMath.ClipAxis.Y, MorphProportionMath.pickTailClipAxis(2.0f, 2.0f));

        assertEquals(0.0f, MorphProportionMath.tailGrowthVisibleFrac(0.25f), 1e-4f);
        assertTrue(MorphProportionMath.tailGrowthVisibleFrac(0.61f) > 0.45f && MorphProportionMath.tailGrowthVisibleFrac(0.61f) < 0.55f);
        assertEquals(1.0f, MorphProportionMath.tailGrowthVisibleFrac(0.95f), 1e-4f);

        assertEquals(1.0f, MorphProportionMath.tailAbsorbVisibleFrac(0.10f), 1e-4f);
        assertTrue(MorphProportionMath.tailAbsorbVisibleFrac(0.50f) > 0.45f && MorphProportionMath.tailAbsorbVisibleFrac(0.50f) < 0.55f);
        assertEquals(0.0f, MorphProportionMath.tailAbsorbVisibleFrac(0.90f), 1e-4f);

        MorphProportionMath.PartBounds whole = new MorphProportionMath.PartBounds(-0.20f, 0.94f, -0.22f, 0.20f, 1.50f, 0.24f);
        MorphProportionMath.PartBounds tail = new MorphProportionMath.PartBounds(-0.05f, 1.32f, 0.08f, 0.05f, 1.56f, 0.14f);
        MorphProportionMath.TargetProportions withTail = MorphProportionMath.computeProportions(
                whole, MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY,
                MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY, tail
        );
        assertTrue(withTail.hasTailParts());
        MorphProportionMath.TargetProportions withoutTail = MorphProportionMath.computeProportions(
                whole, MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY,
                MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY
        );
        assertFalse(withoutTail.hasTailParts());
    }

    @Test
    void headAppendageDirectionsCurvesAndWolfBakedCubesWork() {
        assertEquals(
                MorphProportionMath.ClipDirection.NEG_Y,
                MorphProportionMath.pickHeadAppendageDirection("/head/left_ear", 2.0f, 5.0f, 1.0f, 2.0f)
        );
        assertEquals(
                MorphProportionMath.ClipDirection.NEG_Z,
                MorphProportionMath.pickHeadAppendageDirection("/head/snout", 3.0f, 3.0f, 3.0f, 0.0f)
        );
        assertEquals(
                MorphProportionMath.ClipDirection.POS_X,
                MorphProportionMath.pickHeadAppendageDirection("/head/left_gills", 3.0f, 2.0f, 1.0f, 4.0f)
        );
        assertEquals(
                MorphProportionMath.ClipDirection.NEG_X,
                MorphProportionMath.pickHeadAppendageDirection("/head/right_ear", 4.0f, 2.0f, 1.0f, -4.0f)
        );

        assertEquals(
                new MorphProportionMath.BakedAppendageMatch.Matched(MorphProportionMath.ClipDirection.NEG_Y),
                MorphProportionMath.detectBakedHeadAppendageDirection(-2.0f, -5.0f, 0.0f, 0.0f, -3.0f, 1.0f, -2.0f, -3.0f, -2.0f, 4.0f, 3.0f, 2.0f)
        );
        assertEquals(
                new MorphProportionMath.BakedAppendageMatch.Matched(MorphProportionMath.ClipDirection.NEG_Z),
                MorphProportionMath.detectBakedHeadAppendageDirection(-0.5f, 0.0f, -5.0f, 2.5f, 3.0f, -2.0f, -2.0f, -3.0f, -2.0f, 4.0f, 3.0f, 2.0f)
        );
        assertEquals(
                MorphProportionMath.BakedAppendageMatch.None.INSTANCE,
                MorphProportionMath.detectBakedHeadAppendageDirection(-2.0f, -3.0f, -2.0f, 4.0f, 3.0f, 2.0f, -2.0f, -3.0f, -2.0f, 4.0f, 3.0f, 2.0f)
        );

        assertEquals(0.0f, MorphProportionMath.headAppendageGrowthVisibleFrac(0.20f), 1e-4f);
        assertTrue(MorphProportionMath.headAppendageGrowthVisibleFrac(0.585f) > 0.45f && MorphProportionMath.headAppendageGrowthVisibleFrac(0.585f) < 0.55f);
        assertEquals(1.0f, MorphProportionMath.headAppendageGrowthVisibleFrac(0.95f), 1e-4f);

        assertEquals(1.0f, MorphProportionMath.headAppendageAbsorbVisibleFrac(0.10f), 1e-4f);
        assertTrue(MorphProportionMath.headAppendageAbsorbVisibleFrac(0.50f) > 0.45f && MorphProportionMath.headAppendageAbsorbVisibleFrac(0.50f) < 0.55f);
        assertEquals(0.0f, MorphProportionMath.headAppendageAbsorbVisibleFrac(0.90f), 1e-4f);

        MorphProportionMath.PartBounds whole = new MorphProportionMath.PartBounds(-0.20f, 0.94f, -0.22f, 0.20f, 1.50f, 0.24f);
        MorphProportionMath.PartBounds ear = new MorphProportionMath.PartBounds(-0.12f, 0.72f, -0.05f, 0.12f, 0.94f, 0.05f);
        MorphProportionMath.TargetProportions withEars = MorphProportionMath.computeProportions(
                whole, MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY,
                MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY, ear
        );
        assertTrue(withEars.hasHeadAppendages());
        MorphProportionMath.TargetProportions withoutEars = MorphProportionMath.computeProportions(
                whole, MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY,
                MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY
        );
        assertFalse(withoutEars.hasHeadAppendages());
    }

    @Test
    void swapVisualAlphaAndHeadScaleProgressPreventGhostingAndMismatch() {
        assertEquals(0.0f, MorphProportionMath.swapVisualAlpha(0.0f), 1e-4f);
        assertEquals(0.5f, MorphProportionMath.swapVisualAlpha(MorphProportionMath.HIDE_PLAYER_PART_THRESHOLD * 0.5f), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.swapVisualAlpha(MorphProportionMath.HIDE_PLAYER_PART_THRESHOLD), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.swapVisualAlpha(1.0f), 1e-4f);

        assertEquals(0.0f, MorphProportionMath.headScaleProgress(0.20f, 0.0f, true), 1e-4f);
        assertTrue(MorphProportionMath.headScaleProgress(0.80f, 0.0f, true) > 0.60f);
        assertEquals(0.85f, MorphProportionMath.headScaleProgress(1.0f, 0.0f, true), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.headScaleProgress(1.0f, 1.0f, true), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.headScaleProgress(1.0f, 0.0f, false), 1e-4f);

        MorphProportionMath.PartBounds giraffeWhole = new MorphProportionMath.PartBounds(-0.55f, -3.00f, -0.80f, 0.55f, 1.50f, 0.80f);
        MorphProportionMath.PartBounds giraffeTorso = new MorphProportionMath.PartBounds(-0.45f, -0.20f, -0.75f, 0.45f, 0.55f, 0.75f);
        MorphProportionMath.PartBounds giraffeLeg = new MorphProportionMath.PartBounds(-0.14f, 0.55f, -0.14f, 0.14f, 1.50f, 0.14f);
        MorphProportionMath.TargetProportions giraffeProps = MorphProportionMath.computeProportions(
                giraffeWhole, MorphProportionMath.PartBounds.EMPTY, giraffeTorso, MorphProportionMath.PartBounds.EMPTY, giraffeLeg, MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY, 4
        );
        assertTrue(giraffeProps.quadrupedModel());

        MorphProportionMath.PartBounds bipedWhole = new MorphProportionMath.PartBounds(-0.40f, -0.50f, -0.25f, 0.40f, 1.50f, 0.25f);
        MorphProportionMath.PartBounds bipedTorso = new MorphProportionMath.PartBounds(-0.25f, 0.00f, -0.125f, 0.25f, 0.75f, 0.125f);
        MorphProportionMath.PartBounds bipedLeg = new MorphProportionMath.PartBounds(-0.125f, 0.75f, -0.125f, 0.125f, 1.50f, 0.125f);
        MorphProportionMath.TargetProportions bipedProps = MorphProportionMath.computeProportions(
                bipedWhole, MorphProportionMath.PartBounds.EMPTY, bipedTorso, MorphProportionMath.PartBounds.EMPTY, bipedLeg, MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY, 2
        );
        assertFalse(bipedProps.quadrupedModel());

        assertTrue(MorphProportionMath.isNeckPartPath("root/body/neck"));
        assertTrue(MorphProportionMath.isNeckPartPath("root/body/neck/mane"));
        assertFalse(MorphProportionMath.isNeckPartPath("root/body/neck/head"));
        assertFalse(MorphProportionMath.isNeckPartPath("root/head"));
        assertFalse(MorphProportionMath.isNeckPartPath("root/body/torso"));

        MorphProportionMath.PartBounds allayWhole = new MorphProportionMath.PartBounds(-0.20f, 0.80f, -0.15f, 0.20f, 1.50f, 0.15f);
        MorphProportionMath.PartBounds allayArm = new MorphProportionMath.PartBounds(-0.12f, 1.05f, -0.05f, -0.04f, 1.30f, 0.05f);
        MorphProportionMath.TargetProportions allay = MorphProportionMath.computeProportions(
                allayWhole, MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY, allayArm, MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY, 0
        );
        assertTrue(allay.isLegless());
        assertFalse(allay.isArmless(false));
        assertFalse(allay.isLimbless());
    }

    @Test
    void headAlignFollowsTorsoNormalizationForShortNonQuadrupeds() {
        assertEquals(0.0f, MorphProportionMath.headAlignProgress(false, 0.0f, 0.0f, 0.0f, true), 1e-4f);
        assertTrue(MorphProportionMath.headAlignProgress(false, 0.0f, 0.50f, 0.0f, true) > 0.55f);
        assertEquals(1.0f, MorphProportionMath.headAlignProgress(false, 0.0f, 0.90f, 0.0f, true), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.headAlignProgress(false, 0.0f, 0.90f, 0.0f, false), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.headAlignProgress(true, 0.90f, 0.0f, 0.0f, true), 1e-4f);
    }

    @Test
    void classifiesSegmentedCubeShellAndSpikePartsWithoutHijackingWingsOrTails() {
        for (int i = 0; i < 12; i++) {
            assertEquals(MorphProportionMath.PartRegion.TORSO, MorphProportionMath.classifyPartPath("/part" + i));
            assertEquals(MorphProportionMath.PartRegion.HEAD_APPENDAGE, MorphProportionMath.classifyPartPath("/head/spike" + i));
        }
        for (int i = 0; i < 3; i++) {
            assertEquals(MorphProportionMath.PartRegion.TORSO, MorphProportionMath.classifyPartPath("/segment" + i));
        }
        for (int i = 3; i < 7; i++) {
            assertEquals(MorphProportionMath.PartRegion.TAIL, MorphProportionMath.classifyPartPath("/segment" + i));
        }
        for (int i = 0; i < 2; i++) {
            assertEquals(MorphProportionMath.PartRegion.TORSO, MorphProportionMath.classifyPartPath("/layer" + i));
        }
        assertEquals(MorphProportionMath.PartRegion.TAIL, MorphProportionMath.classifyPartPath("/layer2"));
        assertEquals(MorphProportionMath.PartRegion.TORSO, MorphProportionMath.classifyPartPath("/lid"));
        assertEquals(MorphProportionMath.PartRegion.TORSO, MorphProportionMath.classifyPartPath("/base"));
        assertEquals(MorphProportionMath.PartRegion.TORSO, MorphProportionMath.classifyPartPath("/cube"));
        assertEquals(MorphProportionMath.PartRegion.TAIL, MorphProportionMath.classifyPartPath("/body/tail_base"));
        assertEquals(MorphProportionMath.PartRegion.WINGS, MorphProportionMath.classifyPartPath("/body/left_wing_base"));
        assertEquals(MorphProportionMath.PartRegion.OTHER, MorphProportionMath.classifyPartPath("/part_extra"));
        assertEquals(MorphProportionMath.PartRegion.OTHER, MorphProportionMath.classifyPartPath("/segment"));
        assertEquals(MorphProportionMath.PartRegion.OTHER, MorphProportionMath.classifyPartPath("/layer"));
        assertEquals(MorphProportionMath.PartRegion.OTHER, MorphProportionMath.classifyPartPath("/spikes"));
    }

    @Test
    void speciesFlagsCoverSulfurCubeShulkerSilverfishEndermiteAndGuardians() {
        assertTrue(MorphProportionMath.isLimblessSpecies("sulfur_cube"));
        assertTrue(MorphProportionMath.isFusedBodySpecies("sulfur_cube"));
        assertFalse(MorphProportionMath.hasBodyFeaturesForSpecies("sulfur_cube"));
        assertFalse(MorphProportionMath.hasHeadFeaturesForSpecies("sulfur_cube"));

        assertTrue(MorphProportionMath.isLimblessSpecies("shulker"));
        assertTrue(MorphProportionMath.isFusedBodySpecies("shulker"));
        assertFalse(MorphProportionMath.hasBodyFeaturesForSpecies("shulker"));
        assertFalse(MorphProportionMath.hasHeadFeaturesForSpecies("shulker"));

        assertTrue(MorphProportionMath.hasBodyFeaturesForSpecies("silverfish"));
        assertTrue(MorphProportionMath.hasBodyFeaturesForSpecies("endermite"));
        assertEquals(MorphProportionMath.PartRegion.TORSO, MorphProportionMath.classifyPartPath("root/segment0"));
        assertEquals(MorphProportionMath.PartRegion.TORSO, MorphProportionMath.classifyPartPath("root/segment2"));
        assertEquals(MorphProportionMath.PartRegion.TAIL, MorphProportionMath.classifyPartPath("root/segment3"));
        assertEquals(MorphProportionMath.PartRegion.TAIL, MorphProportionMath.classifyPartPath("root/segment6"));
        assertEquals(MorphProportionMath.PartRegion.TAIL, MorphProportionMath.classifyPartPath("root/layer2"));

        assertTrue(MorphProportionMath.isLimblessSpecies("guardian"));
        assertTrue(MorphProportionMath.isLimblessSpecies("elder_guardian"));
        assertTrue(MorphProportionMath.hasHeadFeaturesForSpecies("guardian"));
        assertTrue(MorphProportionMath.hasHeadFeaturesForSpecies("elder_guardian"));
    }

    @Test
    void wingClipDirectionPrefersGeometryWhenOffsetAndCouplesWithTorsoScale() {
        assertEquals(
                MorphProportionMath.ClipDirection.POS_Z,
                MorphProportionMath.pickWingClipDirection("body/left_wing", 0.0f, 5.0f, 8.0f, 0.0f)
        );
        assertEquals(
                MorphProportionMath.ClipDirection.POS_X,
                MorphProportionMath.pickWingClipDirection("bone/left_wing", 9.0f, 0.0f, 6.0f, 4.5f)
        );
        assertEquals(
                MorphProportionMath.ClipDirection.NEG_X,
                MorphProportionMath.pickWingClipDirection("bone/right_wing", 9.0f, 0.0f, 6.0f, -4.5f)
        );
        assertEquals(
                MorphProportionMath.ClipDirection.NEG_X,
                MorphProportionMath.pickWingClipDirection("bone/left_wing", 9.0f, 0.0f, 6.0f, -4.5f)
        );
        assertEquals(
                MorphProportionMath.ClipDirection.POS_X,
                MorphProportionMath.pickWingClipDirection("bone/right_wing", 9.0f, 0.0f, 6.0f, 4.5f)
        );
        assertEquals(
                MorphProportionMath.ClipDirection.POS_X,
                MorphProportionMath.pickWingClipDirection("bone/left_wing", 9.0f, 0.0f, 6.0f, 0.0f)
        );
        assertEquals(
                MorphProportionMath.ClipDirection.NEG_X,
                MorphProportionMath.pickWingClipDirection("bone/right_wing", 9.0f, 0.0f, 6.0f, 0.0f)
        );

        assertTrue(MorphProportionMath.couplesWithTorsoScale(MorphProportionMath.PartRegion.TORSO));
        assertTrue(MorphProportionMath.couplesWithTorsoScale(MorphProportionMath.PartRegion.OTHER));
        assertTrue(MorphProportionMath.couplesWithTorsoScale(MorphProportionMath.PartRegion.WINGS));
        assertTrue(MorphProportionMath.couplesWithTorsoScale(MorphProportionMath.PartRegion.TAIL));
        assertFalse(MorphProportionMath.couplesWithTorsoScale(MorphProportionMath.PartRegion.HEAD));
        assertFalse(MorphProportionMath.couplesWithTorsoScale(MorphProportionMath.PartRegion.HEAD_APPENDAGE));
        assertFalse(MorphProportionMath.couplesWithTorsoScale(MorphProportionMath.PartRegion.ARMS_WINGS));
        assertFalse(MorphProportionMath.couplesWithTorsoScale(MorphProportionMath.PartRegion.LEGS));

        float pivot = 2.0f;
        float torsoAttach = 3.5f;
        float wingRoot = 3.5f;
        float scale = 0.78f;
        assertEquals(
                MorphProportionMath.scaleCoordinateAroundPivot(torsoAttach, pivot, scale),
                MorphProportionMath.scaleCoordinateAroundPivot(wingRoot, pivot, scale),
                1e-6f
        );
        assertEquals(pivot, MorphProportionMath.scaleCoordinateAroundPivot(pivot, pivot, scale), 1e-6f);
    }

    @Test
    void upperBodyOnlyModelsNormalizeToWaistAndResistDiagonalArmInflation() {
        MorphProportionMath.PartBounds whole = new MorphProportionMath.PartBounds(-0.35f, 0.825f, -0.15625f, 0.35f, 1.50f, 0.15625f);
        MorphProportionMath.PartBounds head = new MorphProportionMath.PartBounds(-0.15625f, 0.825f, -0.15625f, 0.15625f, 1.1375f, 0.15625f);
        MorphProportionMath.PartBounds torso = new MorphProportionMath.PartBounds(-0.09375f, 1.1375f, -0.0625f, 0.09375f, 1.50f, 0.0625f);
        MorphProportionMath.PartBounds rightArm = new MorphProportionMath.PartBounds(-0.35f, 1.14f, -0.0625f, -0.09f, 1.38f, 0.0625f);
        MorphProportionMath.PartBounds leftArm = new MorphProportionMath.PartBounds(0.09f, 1.14f, -0.0625f, 0.35f, 1.38f, 0.0625f);

        MorphProportionMath.TargetProportions vexProps = MorphProportionMath.computeProportions(
                whole, head, torso, leftArm, MorphProportionMath.PartBounds.EMPTY
        );
        assertTrue(MorphProportionMath.isUpperBodyOnlyModel(
                vexProps.hasTorsoParts(), vexProps.hasArmOrWingParts(), vexProps.hasLegParts()
        ));
        MorphProportionMath.ModelNormalization adultNorm = MorphProportionMath.resolveNormalization(vexProps, 1.0f);
        assertEquals(MorphProportionMath.PLAYER_UPPER_BODY_HEIGHT, adultNorm.referenceHeight(), 1e-4f);
        assertEquals(MorphProportionMath.PLAYER_WAIST_Y, adultNorm.anchorBottomY(), 1e-4f);
        assertEquals(1.25f / 0.675f, adultNorm.normScale(), 1e-4f);
        assertEquals(-0.50f, adultNorm.mapY(0.825f, vexProps.modelBottomY()), 1e-4f);
        assertEquals(0.75f, adultNorm.mapY(1.50f, vexProps.modelBottomY()), 1e-4f);
        assertEquals(vexProps.armZ(), vexProps.armX(), 1e-4f);

        MorphProportionMath.ModelNormalization babyNorm = MorphProportionMath.resolveNormalization(vexProps, 0.5f);
        assertEquals(1.125f, babyNorm.anchorBottomY(), 1e-4f);
        assertEquals(adultNorm.normScale() * 0.5f, babyNorm.normScale(), 1e-4f);

        MorphProportionMath.ModelNormalization bipedNorm = MorphProportionMath.resolveNormalization(true, true, true, 2.0f, 1.0f);
        assertEquals(MorphProportionMath.PLAYER_HEIGHT, bipedNorm.referenceHeight(), 1e-4f);
        assertEquals(MorphProportionMath.PLAYER_FLOOR_Y, bipedNorm.anchorBottomY(), 1e-4f);
        MorphProportionMath.ModelNormalization quadNorm = MorphProportionMath.resolveNormalization(true, false, true, 1.4f, 1.0f);
        assertEquals(MorphProportionMath.PLAYER_HEIGHT, quadNorm.referenceHeight(), 1e-4f);
        assertEquals(MorphProportionMath.PLAYER_FLOOR_Y, quadNorm.anchorBottomY(), 1e-4f);
        MorphProportionMath.ModelNormalization limblessNorm = MorphProportionMath.resolveNormalization(true, false, false, 0.8f, 1.0f);
        assertEquals(MorphProportionMath.PLAYER_HEIGHT, limblessNorm.referenceHeight(), 1e-4f);
        assertEquals(MorphProportionMath.PLAYER_FLOOR_Y, limblessNorm.anchorBottomY(), 1e-4f);

        var rawLayout = dev.biosplice.morph.RestraintAnchorMapper.measureFromParts(
                java.util.Map.of("right_arm", rightArm, "left_arm", leftArm),
                java.util.Map.of()
        );
        var uprightLayout = org.junit.jupiter.api.Assertions.assertInstanceOf(
                dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout.Measured.class,
                rawLayout.scaledToUpright(vexProps.modelBottomY(), adultNorm)
        );
        var uprightRu = org.junit.jupiter.api.Assertions.assertInstanceOf(
                dev.biosplice.morph.RestraintAnchorMapper.AnchorSlot.Anchored.class,
                uprightLayout.rightUpper()
        ).pose();
        var uprightLu = org.junit.jupiter.api.Assertions.assertInstanceOf(
                dev.biosplice.morph.RestraintAnchorMapper.AnchorSlot.Anchored.class,
                uprightLayout.leftUpper()
        ).pose();
        assertTrue(uprightRu.x() < rightArm.centerX() * adultNorm.normScale());
        assertTrue(uprightLu.x() > leftArm.centerX() * adultNorm.normScale());
        assertTrue(uprightRu.cuffHalf() < 0.18f);
        assertTrue(uprightLu.cuffHalf() < 0.18f);

        var playerAnchors = new dev.biosplice.morph.RestraintAnchorMapper.AnchorSet(
                new dev.biosplice.morph.RestraintAnchorMapper.AnchorPose(-0.35f, 0.52f, 0.0f, 0.15f, true),
                new dev.biosplice.morph.RestraintAnchorMapper.AnchorPose(0.35f, 0.52f, 0.0f, 0.15f, true),
                new dev.biosplice.morph.RestraintAnchorMapper.AnchorPose(-0.12f, 1.32f, 0.0f, 0.12f, false),
                new dev.biosplice.morph.RestraintAnchorMapper.AnchorPose(0.12f, 1.32f, 0.0f, 0.12f, false)
        );
        var vexAnatomy = dev.biosplice.morph.RigAnatomy.classify(vexProps, false, true, false);
        var vexSwapMid = dev.biosplice.morph.BodySwapPlan.evaluate(
                vexProps,
                vexAnatomy,
                new dev.biosplice.morph.StageProgresses(
                        dev.biosplice.type.UnitInterval.ONE,
                        dev.biosplice.type.UnitInterval.ONE,
                        new dev.biosplice.type.UnitInterval(0.60f),
                        dev.biosplice.type.UnitInterval.ZERO,
                        dev.biosplice.type.UnitInterval.ZERO
                )
        );
        var midResolved = dev.biosplice.morph.RestraintAnchorMapper.resolveFor("vex", playerAnchors, uprightLayout, vexSwapMid);
        assertEquals(playerAnchors.rightUpper().x(), midResolved.rightUpper().x(), 1e-5f);
        assertEquals(playerAnchors.rightUpper().y(), midResolved.rightUpper().y(), 1e-5f);
        var vexSwapDone = dev.biosplice.morph.BodySwapPlan.evaluate(
                vexProps,
                vexAnatomy,
                new dev.biosplice.morph.StageProgresses(
                        dev.biosplice.type.UnitInterval.ONE,
                        dev.biosplice.type.UnitInterval.ONE,
                        dev.biosplice.type.UnitInterval.ONE,
                        dev.biosplice.type.UnitInterval.ZERO,
                        dev.biosplice.type.UnitInterval.ZERO
                )
        );
        var doneResolved = dev.biosplice.morph.RestraintAnchorMapper.resolveFor("vex", playerAnchors, uprightLayout, vexSwapDone);
        assertEquals(uprightRu.x(), doneResolved.rightUpper().x(), 1e-5f);
        assertEquals(uprightRu.y(), doneResolved.rightUpper().y(), 1e-5f);

        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new MorphProportionMath.ModelNormalization(0.0f, 1.50f, 1.0f));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new MorphProportionMath.ModelNormalization(1.25f, Float.NaN, 1.0f));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new MorphProportionMath.ModelNormalization(1.25f, 0.75f, -1.0f));
    }

    @Test
    void horizontalQuadrupedTorsoSwapsAxesAndTracksCenterForAlignment() {
        MorphProportionMath.PartBounds whole = new MorphProportionMath.PartBounds(-0.21875f, 0.9375f, -0.3125f, 0.21875f, 1.50f, 0.3125f);
        MorphProportionMath.PartBounds torso = new MorphProportionMath.PartBounds(-0.21875f, 0.9375f, -0.3125f, 0.21875f, 1.375f, 0.3125f);
        MorphProportionMath.PartBounds leg = new MorphProportionMath.PartBounds(-0.21875f, 1.375f, -0.125f, 0.21875f, 1.50f, -0.125f);

        MorphProportionMath.TargetProportions beeProps = MorphProportionMath.computeProportions(
                whole, MorphProportionMath.PartBounds.EMPTY, torso, MorphProportionMath.PartBounds.EMPTY, leg
        );
        assertTrue(beeProps.valid());
        assertTrue(beeProps.quadrupedModel());
        assertTrue(beeProps.horizontalTorso());

        float norm = MorphProportionMath.PLAYER_HEIGHT / whole.sizeY();
        assertEquals(torso.sizeX() * norm, beeProps.torsoX() * MorphProportionMath.PLAYER_TORSO_W, 0.02f);
        assertEquals(torso.sizeZ() * norm, beeProps.torsoY() * MorphProportionMath.PLAYER_TORSO_H, 0.02f);
        assertEquals(torso.sizeY() * norm, beeProps.torsoZ() * MorphProportionMath.PLAYER_TORSO_D, 0.05f);
        assertEquals(torso.centerY(), beeProps.torsoCenterY(), 1e-4f);

        assertEquals(0.0f, MorphProportionMath.torsoAlignProgress(0.0f, true), 1e-4f);
        float mid = MorphProportionMath.torsoAlignProgress(0.45f, true);
        assertTrue(mid > 0.0f && mid < 1.0f);
        assertEquals(1.0f, MorphProportionMath.torsoAlignProgress(0.90f, true), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.torsoAlignProgress(0.90f, false), 1e-4f);
    }

    @Test
    void normalizesGhastAndCompensatesVisualToHitboxScaleBidirectionally() {
        MorphProportionMath.PartBounds ghastBody = new MorphProportionMath.PartBounds(-2.25f, 0.0f, -2.25f, 2.25f, 4.5f, 2.25f);
        MorphProportionMath.PartBounds ghastWhole = new MorphProportionMath.PartBounds(-2.25f, 0.0f, -2.25f, 2.25f, 7.8f, 2.25f);
        MorphProportionMath.TargetProportions ghastProps = MorphProportionMath.computeProportions(
                ghastWhole, MorphProportionMath.PartBounds.EMPTY, ghastBody,
                MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY,
                MorphProportionMath.PartBounds.EMPTY, MorphProportionMath.PartBounds.EMPTY,
                MorphProportionMath.PartBounds.EMPTY, 0,
                ghastBody, ghastBody
        );
        MorphProportionMath.ModelNormalization ghastNorm = MorphProportionMath.resolveNormalization(ghastProps, 1.0f);
        assertTrue(ghastNorm.normScale() < 0.35f);
        assertEquals(MorphProportionMath.PLAYER_HEIGHT / ghastProps.modelHeight(), ghastNorm.normScale(), 1e-4f);
        assertTrue(ghastProps.torsoX() > 2.0f);
        assertTrue(ghastProps.torsoZ() > 4.0f);

        float ghastRatio = MorphProportionMath.computeVisualHitboxRatio(ghastProps.modelHeight(), 4.0f, MorphProportionMath.PLAYER_HEIGHT);
        assertTrue(ghastRatio > 1.4f);
        assertEquals(1.0f, MorphProportionMath.lerpVisualFitScale(ghastRatio, 0.0f), 1e-5f);
        assertEquals(ghastRatio, MorphProportionMath.lerpVisualFitScale(ghastRatio, 1.0f), 1e-5f);
        float mid = MorphProportionMath.lerpVisualFitScale(ghastRatio, 0.5f);
        assertTrue(mid > 1.0f && mid < ghastRatio);

        float smallRatio = MorphProportionMath.computeVisualHitboxRatio(0.42f, 0.90f, MorphProportionMath.PLAYER_HEIGHT);
        assertTrue(smallRatio < 0.55f);

        assertEquals(1.0f, MorphProportionMath.computeVisualHitboxRatio(1.95f, 1.95f, MorphProportionMath.PLAYER_HEIGHT), 1e-5f);

        var ghastCuff = dev.biosplice.morph.RestraintRigKinematics.computeLimblessTorsoCuffDimensions(
                2.71f, 1.81f, 5.43f, 1.0f, dev.biosplice.morph.RestraintRigKinematics.CuffAxis.VERTICAL_Y
        );
        assertTrue(ghastCuff.halfX() > 0.60f);
        assertTrue(ghastCuff.halfZ() > 0.60f);
    }

    @Test
    void groupsHeadAppendageChainsAndPicksGeometricOutwardDirection() {
        assertEquals(
                "root/body/neck/head/ear_left",
                MorphProportionMath.headAppendageChainRootPath("root/body/neck/head/ear_left/ear2_right")
        );
        assertEquals(
                "root/body/neck/head/ear_right",
                MorphProportionMath.headAppendageChainRootPath("root/body/neck/head/ear_right/ear2_left")
        );
        assertEquals(
                new MorphProportionMath.OutwardDirection.Resolved(MorphProportionMath.ClipDirection.POS_X),
                MorphProportionMath.pickLocalOutwardDirection(0.45f, 0.05f, 0.0f, 5.0f, 2.0f, 1.0f)
        );
        assertEquals(
                new MorphProportionMath.OutwardDirection.Resolved(MorphProportionMath.ClipDirection.NEG_X),
                MorphProportionMath.pickLocalOutwardDirection(-0.45f, 0.05f, 0.0f, 5.0f, 2.0f, 1.0f)
        );
        assertEquals(
                new MorphProportionMath.OutwardDirection.Resolved(MorphProportionMath.ClipDirection.NEG_Y),
                MorphProportionMath.pickLocalOutwardDirection(0.05f, -0.50f, 0.0f, 1.0f, 4.0f, 1.0f)
        );
        assertEquals(
                new MorphProportionMath.OutwardDirection.Resolved(MorphProportionMath.ClipDirection.NEG_Z),
                MorphProportionMath.pickLocalOutwardDirection(0.0f, 0.0f, -0.40f, 2.0f, 2.0f, 4.0f)
        );
        assertEquals(
                MorphProportionMath.OutwardDirection.Indeterminate.INSTANCE,
                MorphProportionMath.pickLocalOutwardDirection(0.0f, 0.0f, 0.0f, 2.0f, 2.0f, 4.0f)
        );
    }

    @Test
    void classifiesNeckCollarPathsAndScalesMonotonicallyOutward() {
        assertTrue(MorphProportionMath.isNeckCollarPath("root/body/neck/mane_main"));
        assertTrue(MorphProportionMath.isNeckCollarPath("root/body/neck/mane_main/mane_back/manefur3"));
        assertTrue(MorphProportionMath.isNeckCollarPath("root/body/neck/neck_fur"));
        assertFalse(MorphProportionMath.isNeckCollarPath("root/body/neck"));
        assertFalse(MorphProportionMath.isNeckCollarPath("root/body/neck/head"));
        assertFalse(MorphProportionMath.isNeckCollarPath("root/body/neck/head/ear_left"));
        assertTrue(MorphProportionMath.isNeckCollarPath("meowstic_male/body/torso/chest/neck_fluff"));
        assertTrue(MorphProportionMath.isNeckCollarPath("meowstic_male/body/torso/chest/neck_fluff/neck_fluff_details/neck_fluff_front1"));
        assertFalse(MorphProportionMath.isNeckCollarPath("meowstic_male/body/torso/chest/neck_fluff/head"));
        assertFalse(MorphProportionMath.isNeckCollarPath("meowstic_male/body/torso/chest/neck_fluff/head/eyes/eye_left"));
        assertFalse(MorphProportionMath.isNeckCollarPath("buneary/body/ruff/torso/head"));
        assertFalse(MorphProportionMath.isNeckCollarPath("frosmoth/body/torso/collar/head"));
        assertFalse(MorphProportionMath.isNeckCollarPath("manectric/body/hips/torso/torso2/neck/head"));
        assertFalse(MorphProportionMath.isNeckCollarPath("frillish/body/head"));
        assertFalse(MorphProportionMath.isNeckCollarPath("rockruff/body/hips/torso/torso2/neck/head"));

        float s0 = MorphProportionMath.neckCollarScale(0.0f);
        float sMid = MorphProportionMath.neckCollarScale(0.5f);
        float s1 = MorphProportionMath.neckCollarScale(1.0f);
        assertEquals(0.02f, s0, 1e-6f);
        assertTrue(sMid > s0 && sMid < s1);
        assertEquals(1.0f, s1, 1e-6f);
    }

    @Test
    void clothingOverlayPartsExcludedFromQuadrupedLegCount() {
        assertTrue(MorphProportionMath.isClothingOverlayPart("left_pants"));
        assertTrue(MorphProportionMath.isClothingOverlayPart("body/right_pants"));
        assertTrue(MorphProportionMath.isClothingOverlayPart("left_sleeve"));
        assertTrue(MorphProportionMath.isClothingOverlayPart("jacket"));
        assertTrue(MorphProportionMath.isClothingOverlayPart("hat"));
        assertFalse(MorphProportionMath.isClothingOverlayPart("left_leg"));
        assertFalse(MorphProportionMath.isClothingOverlayPart("right_leg"));
        assertFalse(MorphProportionMath.isClothingOverlayPart("leg0"));
        assertFalse(MorphProportionMath.isClothingOverlayPart("front_left_leg"));
    }

    @Test
    void hoglinTorsoManeAndCamelHumpRouteToTailWhileHorseHeadManeStaysHead() {
        assertEquals(MorphProportionMath.PartRegion.TAIL, MorphProportionMath.classifyPartPath("body/mane"));
        assertEquals(MorphProportionMath.PartRegion.TAIL, MorphProportionMath.classifyPartPath("root/body/mane"));
        assertEquals(MorphProportionMath.PartRegion.TAIL, MorphProportionMath.classifyPartPath("body/hump"));
        assertEquals(MorphProportionMath.PartRegion.TAIL, MorphProportionMath.classifyPartPath("root/body/hump"));
        assertEquals(MorphProportionMath.PartRegion.HEAD, MorphProportionMath.classifyPartPath("head_parts/mane"));
        assertEquals(MorphProportionMath.PartRegion.HEAD, MorphProportionMath.classifyPartPath("head/mane"));
    }

    @Test
    void torsoEnvelopeShrinksSmoothlyDuringCrossfade() {
        dev.biosplice.morph.TorsoEnvelopePlan.InfusionPhase grow = dev.biosplice.morph.TorsoEnvelopePlan.evaluate(0.50f, true, true, true);
        dev.biosplice.morph.TorsoEnvelopePlan.InfusionPhase fadeMid = dev.biosplice.morph.TorsoEnvelopePlan.evaluate(0.87f, true, true, true);
        dev.biosplice.morph.TorsoEnvelopePlan.InfusionPhase replaced = dev.biosplice.morph.TorsoEnvelopePlan.evaluate(0.99f, true, true, true);
        assertEquals(1.0f, grow.playerEnvelopeShrink(), 1e-6f);
        assertTrue(fadeMid.playerEnvelopeShrink() < 1.0f && fadeMid.playerEnvelopeShrink() > 0.86f);
        assertEquals(0.86f, replaced.playerEnvelopeShrink(), 1e-6f);
    }

    @Test
    void quadrupedLegSwapWaitsForLimbFusionAndSpineTilt() {
        assertEquals(0.0f, MorphProportionMath.effectiveLimbSwapProgress(0.5f, 0.0f, true), 1e-6f);
        assertEquals(0.0f, MorphProportionMath.effectiveLimbSwapProgress(0.84f, 0.75f, true), 1e-6f);
        assertEquals(0.0f, MorphProportionMath.effectiveLimbSwapProgress(1.0f, 0.48f, true), 1e-6f);
        float mid = MorphProportionMath.effectiveLimbSwapProgress(1.0f, 0.70f, true);
        assertTrue(mid > 0.1f && mid < 0.9f, "Expected smooth mid-tilt quadruped leg swap, got " + mid);
        assertEquals(1.0f, MorphProportionMath.effectiveLimbSwapProgress(1.0f, 0.92f, true), 1e-6f);
    }

    @Test
    void headEnvelopeShrinksSmoothlyAndDetectsDownwardNeckStalk() {
        assertEquals(1.0f, MorphProportionMath.headEnvelopeShrink(0.0f), 1e-6f);
        float mid = MorphProportionMath.headEnvelopeShrink(0.5f);
        assertTrue(mid < 1.0f && mid > 0.86f);
        assertEquals(0.86f, MorphProportionMath.headEnvelopeShrink(1.0f), 1e-6f);

        MorphProportionMath.BakedAppendageMatch camelNeck = MorphProportionMath.detectBakedHeadAppendageDirection(
                -3.5f, -7.0f, -15.0f, 3.5f, 7.0f, -8.0f,
                -3.5f, -15.0f, -15.0f, 3.5f, -7.0f, 4.0f
        );
        assertEquals(new MorphProportionMath.BakedAppendageMatch.Matched(MorphProportionMath.ClipDirection.POS_Y), camelNeck);
        assertTrue(MorphProportionMath.isNeckPartPath("head_parts"));
        assertTrue(MorphProportionMath.isNeckPartPath("root/head_parts"));
        assertFalse(MorphProportionMath.isNeckPartPath("head_parts/head"));

        MorphProportionMath.LimbAttachmentOffsets neutral = MorphProportionMath.computeLimbAttachmentOffsets(1.0f, 1.0f);
        assertEquals(0.0f, neutral.armSpreadX(), 1e-6f);
        assertEquals(0.0f, neutral.legSpreadX(), 1e-6f);
        assertEquals(0.0f, neutral.hipStretchY(), 1e-6f);

        MorphProportionMath.LimbAttachmentOffsets horseTorso = MorphProportionMath.computeLimbAttachmentOffsets(1.5f, 2.0f);
        assertEquals(2.0f, horseTorso.armSpreadX(), 1e-6f);
        assertEquals(0.9f, horseTorso.legSpreadX(), 1e-6f);
        assertEquals(12.0f, horseTorso.hipStretchY(), 1e-6f);

        assertTrue(dev.biosplice.morph.CreativeVariantCatalog.supportsVariants("minecraft:sheep"));
        assertTrue(dev.biosplice.morph.CreativeVariantCatalog.supportsVariants("minecraft:horse"));
        assertTrue(dev.biosplice.morph.CreativeVariantCatalog.supportsVariants("minecraft:frog"));
        assertTrue(dev.biosplice.morph.CreativeVariantCatalog.supportsVariants("minecraft:slime"));
        assertTrue(dev.biosplice.morph.CreativeVariantCatalog.supportsVariants("minecraft:magma_cube"));
        assertTrue(dev.biosplice.morph.CreativeVariantCatalog.supportsVariants("biosplice:sulfur_cube"));
        assertEquals("orange", dev.biosplice.morph.CreativeVariantCatalog.stepVariant("sheep", "white", 1));
        assertEquals("black", dev.biosplice.morph.CreativeVariantCatalog.stepVariant("sheep", "white", -1));
        assertEquals(4, dev.biosplice.morph.CreativeVariantCatalog.parseCubeSize("large").orElseThrow());

        assertTrue(MorphProportionMath.shouldPromoteAppendageToHead("head/nose", 350.0f, 6.0f));
        assertFalse(MorphProportionMath.shouldPromoteAppendageToHead("head/left_horn", 28.0f, 6.0f));
        assertFalse(MorphProportionMath.shouldPromoteAppendageToHead("head/nose", 16.0f, 640.0f));
        assertTrue(MorphProportionMath.shouldPromoteAppendageToHead("head/snout", 120.0f, 0.0f));
    }
}

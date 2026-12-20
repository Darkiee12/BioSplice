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
                MorphProportionMath.PartBounds.EMPTY, null, null, null, null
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
        assertEquals(0.80f, MorphProportionMath.effectiveLimbSwapProgress(1.0f, 0.80f, true), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.effectiveLimbSwapProgress(1.0f, 0.0f, false), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.limbGeometryProgress(1.0f, 0.0f, true), 1e-4f);
        assertEquals(0.65f, MorphProportionMath.limbGeometryProgress(1.0f, 0.65f, true), 1e-4f);
        assertEquals(0.50f, MorphProportionMath.limbGeometryProgress(0.50f, 0.80f, false), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.swapFactor(1.0f), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.lerpScale(0.5f, 0.0f), 1e-4f);
        assertEquals(0.5f, MorphProportionMath.lerpScale(0.5f, 1.0f), 1e-4f);
    }

    @Test
    void spineTiltLivesInTorsoAndBabyScaleLivesInScale() {
        assertEquals(0.0f, MorphProportionMath.spineTiltProgress(0.0f, 0.0f), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.spineTiltProgress(0.50f, 0.0f), 1e-4f);
        assertEquals(0.12f, MorphProportionMath.spineTiltProgress(1.0f, 0.0f), 1e-4f);
        assertTrue(MorphProportionMath.spineTiltProgress(1.0f, 0.5f) > 0.50f);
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
        MorphProportionMath.TargetProportions snake = MorphProportionMath.computeProportions(whole, head, torso, null, null);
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
        MorphProportionMath.TargetProportions withTail = MorphProportionMath.computeProportions(whole, null, null, null, null, tail);
        assertTrue(withTail.hasTailParts());
        MorphProportionMath.TargetProportions withoutTail = MorphProportionMath.computeProportions(whole, null, null, null, null);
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
                MorphProportionMath.ClipDirection.NEG_Y,
                MorphProportionMath.detectBakedHeadAppendageDirection(-2.0f, -5.0f, 0.0f, 0.0f, -3.0f, 1.0f, -2.0f, -3.0f, -2.0f, 4.0f, 3.0f, 2.0f)
        );
        assertEquals(
                MorphProportionMath.ClipDirection.NEG_Z,
                MorphProportionMath.detectBakedHeadAppendageDirection(-0.5f, 0.0f, -5.0f, 2.5f, 3.0f, -2.0f, -2.0f, -3.0f, -2.0f, 4.0f, 3.0f, 2.0f)
        );
        assertEquals(
                null,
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
        MorphProportionMath.TargetProportions withEars = MorphProportionMath.computeProportions(whole, null, null, null, null, null, ear);
        assertTrue(withEars.hasHeadAppendages());
        MorphProportionMath.TargetProportions withoutEars = MorphProportionMath.computeProportions(whole, null, null, null, null, null, null);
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
                giraffeWhole, null, giraffeTorso, null, giraffeLeg, null, null, 4
        );
        assertTrue(giraffeProps.quadrupedModel());

        MorphProportionMath.PartBounds bipedWhole = new MorphProportionMath.PartBounds(-0.40f, -0.50f, -0.25f, 0.40f, 1.50f, 0.25f);
        MorphProportionMath.PartBounds bipedTorso = new MorphProportionMath.PartBounds(-0.25f, 0.00f, -0.125f, 0.25f, 0.75f, 0.125f);
        MorphProportionMath.PartBounds bipedLeg = new MorphProportionMath.PartBounds(-0.125f, 0.75f, -0.125f, 0.125f, 1.50f, 0.125f);
        MorphProportionMath.TargetProportions bipedProps = MorphProportionMath.computeProportions(
                bipedWhole, null, bipedTorso, null, bipedLeg, null, null, 2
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
                allayWhole, null, null, allayArm, null, null, null, 0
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
}

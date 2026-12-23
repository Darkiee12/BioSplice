package dev.biosplice;

import dev.biosplice.morph.ArmPoseArchetype;
import dev.biosplice.morph.ExtraLimbGrowthPlan;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.morph.MorphTopology;
import dev.biosplice.morph.RestraintAnchorMapper;
import dev.biosplice.morph.RestraintRigKinematics;
import dev.biosplice.morph.StageCommentary;
import dev.biosplice.morph.TorsoEnvelopePlan;
import dev.biosplice.morph.TransformStage;
import dev.biosplice.morph.VisionRemapSequence;
import dev.biosplice.type.UnitInterval;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExtraLimbAndVisionRemapTest {

    @Test
    void spiderEightLegClassificationSplitsPrimaryAndSupernumeraryPairs() {
        assertEquals(ExtraLimbGrowthPlan.LimbSlotRole.PRIMARY, ExtraLimbGrowthPlan.classifyLegPart("right_front_leg", 8));
        assertEquals(ExtraLimbGrowthPlan.LimbSlotRole.PRIMARY, ExtraLimbGrowthPlan.classifyLegPart("left_front_leg", 8));
        assertEquals(ExtraLimbGrowthPlan.LimbSlotRole.PRIMARY, ExtraLimbGrowthPlan.classifyLegPart("right_hind_leg", 8));
        assertEquals(ExtraLimbGrowthPlan.LimbSlotRole.PRIMARY, ExtraLimbGrowthPlan.classifyLegPart("left_hind_leg", 8));

        var midFront = assertInstanceOf(
                ExtraLimbGrowthPlan.LimbSlotRole.SupernumeraryLimb.class,
                ExtraLimbGrowthPlan.classifyLegPart("right_middle_front_leg", 8)
        );
        assertEquals(0, midFront.pairIndex());
        assertEquals(2, midFront.totalExtraPairs());

        var midHind = assertInstanceOf(
                ExtraLimbGrowthPlan.LimbSlotRole.SupernumeraryLimb.class,
                ExtraLimbGrowthPlan.classifyLegPart("left_middle_hind_leg", 8)
        );
        assertEquals(1, midHind.pairIndex());
        assertEquals(2, midHind.totalExtraPairs());
        assertTrue(midFront.window().start() < midHind.window().start());
        assertEquals(1.0f, midHind.window().end(), 1e-4f);
    }

    @Test
    void beeMiddleLegsAndNumberedArthropodLegsClassifyAsSupernumerary() {
        var beeMid = assertInstanceOf(
                ExtraLimbGrowthPlan.LimbSlotRole.SupernumeraryLimb.class,
                ExtraLimbGrowthPlan.classifyLegPart("body/middle_legs", 6)
        );
        assertEquals(0, beeMid.pairIndex());
        assertEquals(1, beeMid.totalExtraPairs());

        assertInstanceOf(
                ExtraLimbGrowthPlan.LimbSlotRole.SupernumeraryLimb.class,
                ExtraLimbGrowthPlan.classifyLegPart("left_leg_3", 6)
        );
        assertEquals(ExtraLimbGrowthPlan.LimbSlotRole.PRIMARY, ExtraLimbGrowthPlan.classifyLegPart("left_leg_2", 4));
        assertEquals(ExtraLimbGrowthPlan.LimbSlotRole.PRIMARY, ExtraLimbGrowthPlan.classifyLegPart("right_hind_leg", 4));
    }

    @Test
    void spiderLegsGrowOutwardFromTorsoAlongHorizontalAxes() {
        assertEquals(
                MorphProportionMath.ClipDirection.NEG_X,
                ExtraLimbGrowthPlan.pickOutwardLegDirection("right_middle_front_leg", -15.0f, -1.0f, -1.0f, 1.0f, 1.0f, 1.0f)
        );
        assertEquals(
                MorphProportionMath.ClipDirection.POS_X,
                ExtraLimbGrowthPlan.pickOutwardLegDirection("left_middle_front_leg", -1.0f, -1.0f, -1.0f, 15.0f, 1.0f, 1.0f)
        );
    }

    @Test
    void extraLimbGrowthStageAndPrimaryRevealFollowAdtStates() {
        assertEquals(
                ExtraLimbGrowthPlan.GrowthStage.HIDDEN,
                ExtraLimbGrowthPlan.GrowthStage.evaluate(UnitInterval.ZERO, true)
        );
        var growing = assertInstanceOf(
                ExtraLimbGrowthPlan.GrowthStage.GrowingBfs.class,
                ExtraLimbGrowthPlan.GrowthStage.evaluate(UnitInterval.ofClamped(0.45f), true)
        );
        assertEquals(0.45f, growing.progress().value(), 1e-4f);
        assertEquals(
                ExtraLimbGrowthPlan.GrowthStage.COMPLETE,
                ExtraLimbGrowthPlan.GrowthStage.evaluate(UnitInterval.ONE, true)
        );

        var primaryClip = assertInstanceOf(
                ExtraLimbGrowthPlan.PrimaryLimbReveal.OutwardClip.class,
                ExtraLimbGrowthPlan.evaluatePrimaryLimbReveal("right_front_leg", 8, 0.50f, -15.0f, -1.0f, -1.0f, 1.0f, 1.0f, 1.0f)
        );
        assertEquals(MorphProportionMath.ClipDirection.NEG_X, primaryClip.direction());
        assertEquals(
                ExtraLimbGrowthPlan.PrimaryLimbReveal.NORMAL_SWAP,
                ExtraLimbGrowthPlan.evaluatePrimaryLimbReveal("right_front_leg", 4, 0.50f, -2.0f, 0.0f, -2.0f, 2.0f, 12.0f, 2.0f)
        );

        assertTrue(MorphProportionMath.hasBodyFeaturesForSpecies("spider"));
        assertTrue(MorphProportionMath.hasBodyFeaturesForSpecies("cave_spider"));
    }

    @Test
    void headSocketAlignStaysWeldedDuringTorsoInfusion() {
        assertEquals(0.0f, MorphProportionMath.headSocketAlignProgress(0.0f, 0.0f, true), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.headSocketAlignProgress(0.50f, 0.0f, true), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.headSocketAlignProgress(0.79f, 0.0f, true), 1e-4f);
        assertTrue(MorphProportionMath.headSocketAlignProgress(0.92f, 0.0f, true) > 0.50f);
        assertEquals(1.0f, MorphProportionMath.headSocketAlignProgress(1.0f, 0.0f, true), 1e-4f);
        assertTrue(MorphProportionMath.headSocketAlignProgress(0.0f, 0.50f, false) > 0.50f);
    }

    @Test
    void creeperFirstPersonVisionRemapFollowsHumanToBlackoutToCreeperSequence() {
        var thirdPerson = VisionRemapSequence.evaluate(
                MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.50f, "creeper", "minecraft:creeper", false, true, false
        );
        assertEquals(VisionRemapSequence.VisionPhase.INACTIVE, thirdPerson);

        var earlyClose = assertInstanceOf(
                VisionRemapSequence.VisionPhase.ClosingEyes.class,
                VisionRemapSequence.evaluate(MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.08f, "creeper", "minecraft:creeper", true, true, false)
        );
        var lateClose = assertInstanceOf(
                VisionRemapSequence.VisionPhase.ClosingEyes.class,
                VisionRemapSequence.evaluate(MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.36f, "creeper", "minecraft:creeper", true, true, false)
        );
        assertEquals(VisionRemapSequence.VisionShaderSource.HUMAN, earlyClose.shaderSource());
        assertEquals(VisionRemapSequence.VisionShaderSource.HUMAN, lateClose.shaderSource());
        assertTrue(lateClose.darkness() > earlyClose.darkness());
        assertTrue(lateClose.blurIntensity() > earlyClose.blurIntensity());
        assertEquals(0, earlyClose.blinkIndex());
        assertEquals(2, lateClose.blinkIndex());

        var blackoutPreSwap = assertInstanceOf(
                VisionRemapSequence.VisionPhase.NoVision.class,
                VisionRemapSequence.evaluate(MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.46f, "creeper", "minecraft:creeper", true, true, false)
        );
        assertEquals(VisionRemapSequence.VisionShaderSource.HUMAN, blackoutPreSwap.shaderSource());

        var blackoutPostSwap = assertInstanceOf(
                VisionRemapSequence.VisionPhase.NoVision.class,
                VisionRemapSequence.evaluate(MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.54f, "creeper", "minecraft:creeper", true, true, false)
        );
        assertEquals(VisionRemapSequence.VisionShaderSource.TARGET_MOB, blackoutPostSwap.shaderSource());

        var earlyReopen = assertInstanceOf(
                VisionRemapSequence.VisionPhase.ReopeningTargetVision.class,
                VisionRemapSequence.evaluate(MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.62f, "creeper", "minecraft:creeper", true, true, false)
        );
        var lateReopen = assertInstanceOf(
                VisionRemapSequence.VisionPhase.ReopeningTargetVision.class,
                VisionRemapSequence.evaluate(MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.94f, "creeper", "minecraft:creeper", true, true, false)
        );
        assertEquals(VisionRemapSequence.VisionShaderSource.TARGET_MOB, earlyReopen.shaderSource());
        assertEquals(VisionRemapSequence.TargetTint.CREEPER_GREEN, earlyReopen.targetTint());
        assertTrue(earlyReopen.darkness() > lateReopen.darkness());
        assertTrue(earlyReopen.blurIntensity() > lateReopen.blurIntensity());
        assertEquals(0, earlyReopen.blinkIndex());
        assertEquals(2, lateReopen.blinkIndex());

        var postHead = assertInstanceOf(
                VisionRemapSequence.VisionPhase.TargetVisionActive.class,
                VisionRemapSequence.evaluate(MorphPhase.NEURAL_LOCK, TransformStage.FINALIZE, 1.0f, "creeper", "minecraft:creeper", true, true, false)
        );
        assertEquals(VisionRemapSequence.VisionShaderSource.TARGET_MOB, postHead.shaderSource());
        assertFalse(postHead.hasOverlay());
    }

    @Test
    void spiderAndComfortModeVisionRemapBehaveCorrectly() {
        var spiderReopen = assertInstanceOf(
                VisionRemapSequence.VisionPhase.ReopeningTargetVision.class,
                VisionRemapSequence.evaluate(MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.70f, "spider", "minecraft:spider", true, true, false)
        );
        assertEquals(VisionRemapSequence.TargetTint.SPIDER_COMPOUND, spiderReopen.targetTint());
        assertEquals(VisionRemapSequence.VisionShaderSource.TARGET_MOB, spiderReopen.shaderSource());

        var comfortHead = VisionRemapSequence.evaluate(
                MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.50f, "creeper", "minecraft:creeper", true, true, true
        );
        assertEquals(VisionRemapSequence.VisionPhase.INACTIVE, comfortHead);

        var comfortMorphed = assertInstanceOf(
                VisionRemapSequence.VisionPhase.TargetVisionActive.class,
                VisionRemapSequence.evaluate(MorphPhase.MORPHED, TransformStage.FINALIZE, 1.0f, "creeper", "minecraft:creeper", true, true, true)
        );
        assertEquals(VisionRemapSequence.VisionShaderSource.TARGET_MOB, comfortMorphed.shaderSource());
    }

    @Test
    void adaptiveBlinkCountScalesWithHeadStageDuration() {
        assertEquals(3, VisionRemapSequence.blinkCountForHeadDuration(120));
        assertEquals(3, VisionRemapSequence.blinkCountForHeadDuration(60));
        assertEquals(2, VisionRemapSequence.blinkCountForHeadDuration(59));
        assertEquals(2, VisionRemapSequence.blinkCountForHeadDuration(30));
        assertEquals(1, VisionRemapSequence.blinkCountForHeadDuration(29));
        assertEquals(1, VisionRemapSequence.blinkCountForHeadDuration(10));

        var twoBlinkCloseEnd = assertInstanceOf(
                VisionRemapSequence.VisionPhase.ClosingEyes.class,
                VisionRemapSequence.evaluate(MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.36f, "spider", "minecraft:spider", true, true, false, 45)
        );
        assertEquals(1, twoBlinkCloseEnd.blinkIndex());

        var oneBlinkCloseEarly = assertInstanceOf(
                VisionRemapSequence.VisionPhase.ClosingEyes.class,
                VisionRemapSequence.evaluate(MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.12f, "spider", "minecraft:spider", true, true, false, 20)
        );
        var oneBlinkCloseLate = assertInstanceOf(
                VisionRemapSequence.VisionPhase.ClosingEyes.class,
                VisionRemapSequence.evaluate(MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.36f, "spider", "minecraft:spider", true, true, false, 20)
        );
        assertEquals(0, oneBlinkCloseEarly.blinkIndex());
        assertEquals(0, oneBlinkCloseLate.blinkIndex());
        assertTrue(oneBlinkCloseLate.eyelidClosure() > oneBlinkCloseEarly.eyelidClosure());

        var oneBlinkReopenEarly = assertInstanceOf(
                VisionRemapSequence.VisionPhase.ReopeningTargetVision.class,
                VisionRemapSequence.evaluate(MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.64f, "spider", "minecraft:spider", true, true, false, 20)
        );
        var oneBlinkReopenLate = assertInstanceOf(
                VisionRemapSequence.VisionPhase.ReopeningTargetVision.class,
                VisionRemapSequence.evaluate(MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.92f, "spider", "minecraft:spider", true, true, false, 20)
        );
        assertEquals(0, oneBlinkReopenEarly.blinkIndex());
        assertEquals(0, oneBlinkReopenLate.blinkIndex());
        assertTrue(oneBlinkReopenEarly.eyelidClosure() > oneBlinkReopenLate.eyelidClosure());
    }

    @Test
    void torsoEnvelopePlanMatchesWideFlatMobWithoutPrematureShellPopIn() {
        var turtleShell = new MorphProportionMath.PartBounds(-0.59375f, 0.80f, -0.625f, 0.59375f, 1.175f, 0.625f);
        var envelope = TorsoEnvelopePlan.EnvelopeScaleTarget.matchMobTorso(turtleShell, 4.2f, true);
        assertTrue(envelope.xScale() > 9.0f);
        assertTrue(envelope.yScale() > 6.5f);
        assertTrue(envelope.zScale() > 6.0f);

        var painting = assertInstanceOf(
                TorsoEnvelopePlan.InfusionPhase.PaintingOrigin.class,
                TorsoEnvelopePlan.evaluate(0.20f, true, true, true)
        );
        assertEquals(0.0f, painting.playerScaleProgress(), 1e-4f);
        assertEquals(0.0f, painting.playerAlignProgress(), 1e-4f);
        assertTrue(painting.playerPaintProgress() > 0.40f);

        var midGrow = assertInstanceOf(
                TorsoEnvelopePlan.InfusionPhase.GrowingOutward.class,
                TorsoEnvelopePlan.evaluate(0.57f, true, true, true)
        );
        assertEquals(1.0f, midGrow.playerPaintProgress(), 1e-4f);
        assertEquals(0.0f, midGrow.mobTorsoAlpha(), 1e-4f);
        assertTrue(midGrow.playerScaleProgress() > 0.45f);

        var crossfade = assertInstanceOf(
                TorsoEnvelopePlan.InfusionPhase.CrossfadingMatched.class,
                TorsoEnvelopePlan.evaluate(0.86f, true, true, true)
        );
        assertEquals(1.0f, crossfade.playerScaleProgress(), 1e-4f);
        assertEquals(1.0f, crossfade.playerAlignProgress(), 1e-4f);
        assertTrue(crossfade.mobTorsoAlpha() > 0.30f);

        assertEquals(
                TorsoEnvelopePlan.InfusionPhase.REPLACED,
                TorsoEnvelopePlan.evaluate(0.99f, true, true, true)
        );
    }

    @Test
    void quadrupedFlippersPopulateUpperAnchorsWithHorizontalCuffOrientation() {
        Map<String, MorphProportionMath.PartBounds> legParts = Map.of(
                "right_front_leg", new MorphProportionMath.PartBounds(-1.10f, 1.30f, -0.50f, -0.30f, 1.37f, -0.18f),
                "left_front_leg", new MorphProportionMath.PartBounds(0.30f, 1.30f, -0.50f, 1.10f, 1.37f, -0.18f),
                "right_hind_leg", new MorphProportionMath.PartBounds(-0.35f, 1.30f, 0.40f, -0.10f, 1.48f, 0.65f),
                "left_hind_leg", new MorphProportionMath.PartBounds(0.10f, 1.30f, 0.40f, 0.35f, 1.48f, 0.65f)
        );
        RestraintAnchorMapper.TargetLimbLayout layout = RestraintAnchorMapper.measureFromParts(Map.of(), legParts);
        var measured = assertInstanceOf(RestraintAnchorMapper.TargetLimbLayout.Measured.class, layout);
        var ru = assertInstanceOf(RestraintAnchorMapper.AnchorSlot.Anchored.class, measured.rightUpper()).pose();
        var lu = assertInstanceOf(RestraintAnchorMapper.AnchorSlot.Anchored.class, measured.leftUpper()).pose();
        assertInstanceOf(RestraintAnchorMapper.AnchorSlot.Anchored.class, measured.rightLower());
        assertInstanceOf(RestraintAnchorMapper.AnchorSlot.Anchored.class, measured.leftLower());
        assertEquals(RestraintRigKinematics.CuffAxis.HORIZONTAL_X, ru.orientation().axis());
        assertEquals(RestraintRigKinematics.CuffAxis.HORIZONTAL_X, lu.orientation().axis());
        assertEquals(1.335f, ru.y(), 0.01f);
        assertTrue(ru.x() < -0.60f);
        assertTrue(lu.x() > 0.60f);
    }

    @Test
    void stageCommentaryBodyFeaturesUsesNonNullSubjectProportionsAndFeatureProfiles() {
        var humanToGeneric = new StageCommentary.TransitionSnapshot(
                TransformStage.BODY_FEATURES,
                MorphPhase.PARTIAL_MORPH,
                0.5f,
                100,
                "DarkNotPhoton",
                1.0f,
                MorphTopology.STANDARD_BIPED,
                StageCommentary.SubjectProportions.HUMAN,
                StageCommentary.SubjectProportions.UNMEASURED,
                StageCommentary.FeatureProfile.NONE,
                StageCommentary.FeatureProfile.NONE
        );
        var genericLine = assertInstanceOf(StageCommentary.Line.class, StageCommentary.resolve(humanToGeneric));
        assertEquals("BODY_FEATURES:GENERIC", genericLine.key());

        var spiderRaw = new MorphProportionMath.TargetProportions(
                true,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.5f, 1.0f,
                0.0f, 0.5f, 0.0f,
                true, true, false, true, false, false, false, true,
                0.0f, 0.75f, 0.0f,
                true, true, 1.0f,
                ArmPoseArchetype.HANGING_VERTICAL,
                8
        );
        var spiderProps = StageCommentary.SubjectProportions.fromMeasured(spiderRaw);
        var spiderFeatures = StageCommentary.FeatureProfile.from(spiderProps, false);

        var humanToSpider = new StageCommentary.TransitionSnapshot(
                TransformStage.BODY_FEATURES,
                MorphPhase.PARTIAL_MORPH,
                0.5f,
                100,
                "DarkNotPhoton",
                1.0f,
                MorphTopology.STANDARD_BIPED,
                StageCommentary.SubjectProportions.HUMAN,
                spiderProps,
                StageCommentary.FeatureProfile.NONE,
                spiderFeatures
        );
        var growLine = assertInstanceOf(StageCommentary.Line.class, StageCommentary.resolve(humanToSpider));
        assertEquals("BODY_FEATURES:GROW_EXTRA_LIMBS", growLine.key());

        var spiderToHuman = new StageCommentary.TransitionSnapshot(
                TransformStage.BODY_FEATURES,
                MorphPhase.PARTIAL_MORPH,
                0.5f,
                100,
                "DarkNotPhoton",
                1.0f,
                MorphTopology.STANDARD_BIPED,
                spiderProps,
                StageCommentary.SubjectProportions.HUMAN,
                spiderFeatures,
                StageCommentary.FeatureProfile.NONE
        );
        var retractLine = assertInstanceOf(StageCommentary.Line.class, StageCommentary.resolve(spiderToHuman));
        assertEquals("BODY_FEATURES:RETRACT_EXTRA_LIMBS", retractLine.key());
    }
}

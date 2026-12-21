package dev.biosplice.compat.cobblemon;

import dev.biosplice.compat.WalkAnimationSync;
import dev.biosplice.morph.MorphProportionMath;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CobblemonMorphAndMotionTest {
    @Test
    void motionPoseResolvesWalkFromDisplacementVelocityOrWalkSpeed() {
        var idle = CobblemonMotionPose.resolve(new CobblemonMotionPose.MotionSnapshot(
                false, false, false, false, 0.0, 0.0, 0.0f
        ));
        assertEquals(CobblemonMotionPose.STAND, idle.pose());
        assertFalse(idle.moving());
        assertFalse(idle.flying());

        var walkByDisplacement = CobblemonMotionPose.resolve(new CobblemonMotionPose.MotionSnapshot(
                false, false, false, false, 0.005, 0.0, 0.0f
        ));
        assertEquals(CobblemonMotionPose.WALK, walkByDisplacement.pose());
        assertTrue(walkByDisplacement.moving());

        var walkByVelocity = CobblemonMotionPose.resolve(new CobblemonMotionPose.MotionSnapshot(
                false, false, false, false, 0.0, 0.01, 0.0f
        ));
        assertEquals(CobblemonMotionPose.WALK, walkByVelocity.pose());
        assertTrue(walkByVelocity.moving());

        var walkByAnimSpeed = CobblemonMotionPose.resolve(new CobblemonMotionPose.MotionSnapshot(
                false, false, false, false, 0.0, 0.0, 0.25f
        ));
        assertEquals(CobblemonMotionPose.WALK, walkByAnimSpeed.pose());
        assertTrue(walkByAnimSpeed.moving());
    }

    @Test
    void motionPoseResolvesWaterFlightAndSleepStates() {
        var swim = CobblemonMotionPose.resolve(new CobblemonMotionPose.MotionSnapshot(
                false, true, false, false, 0.01, 0.0, 0.3f
        ));
        assertEquals(CobblemonMotionPose.SWIM, swim.pose());
        assertTrue(swim.moving());

        var floating = CobblemonMotionPose.resolve(new CobblemonMotionPose.MotionSnapshot(
                false, true, false, false, 0.0, 0.0, 0.0f
        ));
        assertEquals(CobblemonMotionPose.FLOAT, floating.pose());
        assertFalse(floating.moving());

        var glide = CobblemonMotionPose.resolve(new CobblemonMotionPose.MotionSnapshot(
                false, false, true, false, 0.05, 0.05, 0.0f
        ));
        assertEquals(CobblemonMotionPose.GLIDE, glide.pose());
        assertTrue(glide.flying());

        var fly = CobblemonMotionPose.resolve(new CobblemonMotionPose.MotionSnapshot(
                false, false, false, true, 0.02, 0.0, 0.0f
        ));
        assertEquals(CobblemonMotionPose.FLY, fly.pose());
        assertTrue(fly.flying());

        var hover = CobblemonMotionPose.resolve(new CobblemonMotionPose.MotionSnapshot(
                false, false, false, true, 0.0, 0.0, 0.0f
        ));
        assertEquals(CobblemonMotionPose.HOVER, hover.pose());
        assertTrue(hover.flying());

        var sleep = CobblemonMotionPose.resolve(new CobblemonMotionPose.MotionSnapshot(
                true, false, false, false, 0.1, 0.1, 0.8f
        ));
        assertEquals(CobblemonMotionPose.SLEEP, sleep.pose());
        assertFalse(sleep.moving());
    }

    @Test
    void effectiveWalkSpeedFallsBackToHorizontalDisplacementWhenAnimSpeedZero() {
        assertEquals(0.65f, CobblemonMotionPose.resolveEffectiveWalkSpeed(0.65f, 0.01), 0.0001f);
        assertEquals(0.0f, CobblemonMotionPose.resolveEffectiveWalkSpeed(0.0f, 0.0), 0.0001f);
        assertEquals(0.8f, CobblemonMotionPose.resolveEffectiveWalkSpeed(0.0f, 0.04), 0.0001f);
        assertEquals(1.0f, CobblemonMotionPose.resolveEffectiveWalkSpeed(0.0f, 1.0), 0.0001f);
    }

    @Test
    void classifiesEeveelutionAndNonEeveeCobblemonBonesGenerically() {
        assertEquals(MorphProportionMath.PartRegion.HEAD_APPENDAGE, MorphProportionMath.classifyPartPath("flareon/body/torso/head/ear_left"));
        assertEquals(MorphProportionMath.PartRegion.HEAD_APPENDAGE, MorphProportionMath.classifyPartPath("flareon/body/torso/head/ear_left/ear_scruff_left"));
        assertEquals(MorphProportionMath.PartRegion.HEAD_APPENDAGE, MorphProportionMath.classifyPartPath("flareon/body/torso/head/ear_right/ear2_left"));
        assertEquals(MorphProportionMath.PartRegion.HEAD_APPENDAGE, MorphProportionMath.classifyPartPath("umbreon/body/torso/head/ear_left/ear_ring_left"));
        assertEquals(MorphProportionMath.PartRegion.HEAD_APPENDAGE, MorphProportionMath.classifyPartPath("sylveon/body/torso/head/ear_left/ear_left2"));
        assertEquals(MorphProportionMath.PartRegion.HEAD_APPENDAGE, MorphProportionMath.classifyPartPath("jolteon/body/torso/head/muzzle"));
        assertEquals(MorphProportionMath.PartRegion.HEAD_APPENDAGE, MorphProportionMath.classifyPartPath("charizard/body/torso/neck/head/horns/horn_right"));
        assertEquals(MorphProportionMath.PartRegion.HEAD_APPENDAGE, MorphProportionMath.classifyPartPath("lucario/body/torso/head/snout"));

        assertEquals(MorphProportionMath.PartRegion.TAIL, MorphProportionMath.classifyPartPath("flareon/body/torso/tail/tail2/fur_tail_left1"));
        assertEquals(MorphProportionMath.PartRegion.TAIL, MorphProportionMath.classifyPartPath("flareon/body/torso/tail/tail2/tail3/tail4/fur4/fur_tip_right1"));
        assertEquals(MorphProportionMath.PartRegion.TAIL, MorphProportionMath.classifyPartPath("umbreon/body/torso/tail/tail3/tail_ring"));
        assertEquals(MorphProportionMath.PartRegion.TAIL, MorphProportionMath.classifyPartPath("vaporeon/body/torso/tail/tail5/locator_tail"));
        assertEquals(MorphProportionMath.PartRegion.TAIL, MorphProportionMath.classifyPartPath("mew/body/torso/tail/tail11/locator_tail_tip"));

        assertEquals(MorphProportionMath.PartRegion.ARMS_WINGS, MorphProportionMath.classifyPartPath("charizard/body/torso/arm_right/forearm_right/fingers_right/finger_right_index"));
        assertEquals(MorphProportionMath.PartRegion.ARMS_WINGS, MorphProportionMath.classifyPartPath("lucario/body/torso/arm_left/fingers_left"));
        assertEquals(MorphProportionMath.PartRegion.ARMS_WINGS, MorphProportionMath.classifyPartPath("gengar/body/arm_left/finger_left_middle"));

        assertEquals(MorphProportionMath.PartRegion.WINGS, MorphProportionMath.classifyPartPath("vaporeon/body/torso/head/fin"));
        assertEquals(MorphProportionMath.PartRegion.WINGS, MorphProportionMath.classifyPartPath("charizard/body/torso/wing_left"));
    }

    @Test
    void walkAnimationSyncCopiesRawStateWithoutDoubleInterpolation() {
        var source = new WalkAnimationSync.RawState(0.45f, 0.72f, 5.25f, 1.0f);
        var action = WalkAnimationSync.plan(source, 0.04, false, false);
        assertEquals(new WalkAnimationSync.SyncAction.CopyRaw(source), action);

        var copied = ((WalkAnimationSync.SyncAction.CopyRaw) action).state();
        for (float pt : new float[]{0.0f, 0.25f, 0.5f, 0.75f, 1.0f}) {
            float vanillaPos = (source.position() - source.speed() * (1.0f - pt)) * source.positionScale();
            float syncedPos = (copied.position() - copied.speed() * (1.0f - pt)) * copied.positionScale();
            assertEquals(vanillaPos, syncedPos, 0.00001f);
        }

        var babyAction = WalkAnimationSync.plan(source, 0.0, true, true);
        assertEquals(new WalkAnimationSync.SyncAction.CopyRaw(new WalkAnimationSync.RawState(0.45f, 0.72f, 5.25f, 3.0f)), babyAction);
    }

    @Test
    void walkAnimationSyncHandlesFallbackTickGatingAndIdleState() {
        var stalled = new WalkAnimationSync.RawState(0.0f, 0.0f, 2.5f, 1.0f);
        assertEquals(
                new WalkAnimationSync.SyncAction.AdvanceFallback(0.8f, 1.0f),
                WalkAnimationSync.plan(stalled, 0.04, true, false)
        );
        assertEquals(
                new WalkAnimationSync.SyncAction.KeepCurrent(),
                WalkAnimationSync.plan(stalled, 0.04, false, false)
        );
        assertEquals(
                new WalkAnimationSync.SyncAction.AdvanceFallback(0.8f, 3.0f),
                WalkAnimationSync.plan(stalled, 0.04, true, true)
        );
        assertEquals(
                new WalkAnimationSync.SyncAction.CopyRaw(new WalkAnimationSync.RawState(0.0f, 0.0f, 2.5f, 1.0f)),
                WalkAnimationSync.plan(stalled, 0.0, true, false)
        );
        assertEquals(
                new WalkAnimationSync.SyncAction.CopyRaw(new WalkAnimationSync.RawState(0.0f, 0.0f, 0.0f, 3.0f)),
                WalkAnimationSync.plan(new WalkAnimationSync.RawState(Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, 0.0f), Double.NaN, false, true)
        );
    }

    @Test
    void resolveSupportedFallsBackCleanlyForGroundFlyingAndStandOnlyPosers() {
        Set<CobblemonMotionPose> flareonPoses = EnumSet.of(
                CobblemonMotionPose.STAND,
                CobblemonMotionPose.WALK,
                CobblemonMotionPose.SWIM,
                CobblemonMotionPose.FLOAT
        );
        assertEquals(CobblemonMotionPose.WALK, CobblemonMotionPose.resolveSupported(CobblemonMotionPose.FLY, flareonPoses::contains));
        assertEquals(CobblemonMotionPose.WALK, CobblemonMotionPose.resolveSupported(CobblemonMotionPose.GLIDE, flareonPoses::contains));
        assertEquals(CobblemonMotionPose.FLOAT, CobblemonMotionPose.resolveSupported(CobblemonMotionPose.HOVER, flareonPoses::contains));
        assertEquals(CobblemonMotionPose.WALK, CobblemonMotionPose.resolveSupported(CobblemonMotionPose.WALK, flareonPoses::contains));
        assertEquals(CobblemonMotionPose.SWIM, CobblemonMotionPose.resolveSupported(CobblemonMotionPose.SWIM, flareonPoses::contains));
        assertEquals(CobblemonMotionPose.STAND, CobblemonMotionPose.resolveSupported(CobblemonMotionPose.SLEEP, flareonPoses::contains));

        Set<CobblemonMotionPose> noFloatGroundPoses = EnumSet.of(CobblemonMotionPose.STAND, CobblemonMotionPose.WALK);
        assertEquals(CobblemonMotionPose.STAND, CobblemonMotionPose.resolveSupported(CobblemonMotionPose.HOVER, noFloatGroundPoses::contains));
        assertEquals(CobblemonMotionPose.WALK, CobblemonMotionPose.resolveSupported(CobblemonMotionPose.SWIM, noFloatGroundPoses::contains));

        Set<CobblemonMotionPose> flyerPoses = EnumSet.of(
                CobblemonMotionPose.STAND,
                CobblemonMotionPose.WALK,
                CobblemonMotionPose.FLY,
                CobblemonMotionPose.HOVER
        );
        assertEquals(CobblemonMotionPose.FLY, CobblemonMotionPose.resolveSupported(CobblemonMotionPose.FLY, flyerPoses::contains));
        assertEquals(CobblemonMotionPose.HOVER, CobblemonMotionPose.resolveSupported(CobblemonMotionPose.HOVER, flyerPoses::contains));
        assertEquals(CobblemonMotionPose.FLY, CobblemonMotionPose.resolveSupported(CobblemonMotionPose.GLIDE, flyerPoses::contains));

        Set<CobblemonMotionPose> standOnly = EnumSet.of(CobblemonMotionPose.STAND);
        for (CobblemonMotionPose pose : CobblemonMotionPose.values()) {
            assertEquals(CobblemonMotionPose.STAND, CobblemonMotionPose.resolveSupported(pose, standOnly::contains));
        }
    }

    @Test
    void picksLocalTailClipDirectionFromOffsetAndLongestAxis() {
        assertEquals(MorphProportionMath.ClipDirection.POS_Z,
                MorphProportionMath.pickTailClipDirection(-5.0f, -5.0f, -0.5f, 5.0f, 5.0f, 5.5f));
        assertEquals(MorphProportionMath.ClipDirection.POS_Z,
                MorphProportionMath.pickTailClipDirection(-6.5f, -6.5f, -2.0f, 6.5f, 6.5f, 5.0f));
        assertEquals(MorphProportionMath.ClipDirection.NEG_X,
                MorphProportionMath.pickTailClipDirection(-3.0f, -5.5f, 0.0f, 0.0f, 5.5f, 0.0f));
        assertEquals(MorphProportionMath.ClipDirection.POS_X,
                MorphProportionMath.pickTailClipDirection(0.0f, -5.5f, 0.0f, 3.0f, 5.5f, 0.0f));
        assertEquals(MorphProportionMath.ClipDirection.NEG_Y,
                MorphProportionMath.pickTailClipDirection(-5.5f, -3.0f, 0.0f, 5.5f, 0.0f, 0.0f));
        assertEquals(MorphProportionMath.ClipDirection.POS_Y,
                MorphProportionMath.pickTailClipDirection(-5.5f, 0.0f, 0.0f, 5.5f, 3.0f, 0.0f));
        assertEquals(MorphProportionMath.ClipDirection.POS_Y,
                MorphProportionMath.pickTailClipDirection(-1.0f, 0.0f, -1.0f, 1.0f, 8.0f, 1.0f));
        assertEquals(MorphProportionMath.ClipDirection.NEG_Y,
                MorphProportionMath.pickTailClipDirection(-2.0f, -6.0f, 0.0f, 2.0f, 0.0f, 4.0f));
        assertEquals(MorphProportionMath.ClipDirection.POS_Z,
                MorphProportionMath.pickTailClipDirection(0.0f, -1.0f, 5.0f, 0.0f, 0.0f, 7.0f));
        assertEquals(MorphProportionMath.ClipDirection.POS_Z,
                MorphProportionMath.pickTailClipDirection(-5.0f, -0.5f, 0.0f, 5.0f, 0.5f, 6.0f));
        assertEquals(MorphProportionMath.ClipDirection.POS_Z,
                MorphProportionMath.pickTailClipDirection(-2.0f, -2.0f, -4.0f, 2.0f, 2.0f, 4.0f));
        assertEquals(MorphProportionMath.ClipDirection.POS_Z,
                MorphProportionMath.pickTailClipDirection(-2.0f, 14.0f, 7.0f, 2.0f, 18.0f, 15.0f));
        assertEquals(MorphProportionMath.ClipDirection.POS_Z,
                MorphProportionMath.pickTailClipDirection(0.0f, 14.0f, 0.0f, 3.0f, 17.0f, 7.0f));
        assertEquals(MorphProportionMath.ClipDirection.POS_Z,
                MorphProportionMath.pickTailClipDirection(0.0f, 14.0f, 0.0f, 2.0f, 16.0f, 6.0f));
        assertEquals(MorphProportionMath.ClipDirection.POS_Z,
                MorphProportionMath.pickTailClipDirection(1.0f, 10.5f, 3.0f, 2.0f, 19.5f, 12.0f));
    }

    @Test
    void extractsTailChainRootPathAcrossMultiSegmentAndTwinTails() {
        assertEquals("flareon/body/waist/torso/tail",
                MorphProportionMath.tailChainRootPath("flareon/body/waist/torso/tail/tail2/fur1/fur_tail_left1"));
        assertEquals("head/tail0",
                MorphProportionMath.tailChainRootPath("head/tail0/tail1/tail2"));
        assertEquals("tentacle0",
                MorphProportionMath.tailChainRootPath("tentacle0"));
        assertEquals("body/tail_left",
                MorphProportionMath.tailChainRootPath("body/tail_left/tail_left2"));
        assertEquals("body/tail_right",
                MorphProportionMath.tailChainRootPath("body/tail_right/tail_right2"));
        assertEquals("", MorphProportionMath.tailChainRootPath(""));
    }

    @Test
    void chainSegmentWindowGrowsFlareonTailSequentiallyFromBaseToTip() {
        float chainMin = -0.5f;
        float chainMax = 33.5f;
        var tail = MorphProportionMath.ChainSegmentWindow.fromArcBounds(-0.5f, 5.5f, chainMin, chainMax);
        var tail2 = MorphProportionMath.ChainSegmentWindow.fromArcBounds(1.5f, 8.5f, chainMin, chainMax);
        var tail3 = MorphProportionMath.ChainSegmentWindow.fromArcBounds(7.0f, 14.0f, chainMin, chainMax);
        var tail4 = MorphProportionMath.ChainSegmentWindow.fromArcBounds(11.0f, 21.0f, chainMin, chainMax);
        var tail5 = MorphProportionMath.ChainSegmentWindow.fromArcBounds(19.0f, 28.0f, chainMin, chainMax);
        var tail6 = MorphProportionMath.ChainSegmentWindow.fromArcBounds(27.0f, 33.5f, chainMin, chainMax);

        assertEquals(1.0f, tail.segmentGrowth(0.20f), 1e-4f);
        float t2At20 = tail2.segmentGrowth(0.20f);
        assertTrue(t2At20 > 0.0f && t2At20 < 1.0f);
        assertEquals(0.0f, tail5.segmentGrowth(0.20f), 1e-4f);
        assertEquals(0.0f, tail6.segmentGrowth(0.20f), 1e-4f);

        assertEquals(1.0f, tail.segmentGrowth(0.90f), 1e-4f);
        assertEquals(1.0f, tail2.segmentGrowth(0.90f), 1e-4f);
        assertEquals(1.0f, tail3.segmentGrowth(0.90f), 1e-4f);
        assertEquals(1.0f, tail4.segmentGrowth(0.90f), 1e-4f);
        assertEquals(1.0f, tail5.segmentGrowth(0.90f), 1e-4f);
        float t6At90 = tail6.segmentGrowth(0.90f);
        assertTrue(t6At90 > 0.0f && t6At90 < 1.0f);

        var single = MorphProportionMath.ChainSegmentWindow.fromArcBounds(0.0f, 10.0f, 0.0f, 10.0f);
        assertEquals(0.37f, single.segmentGrowth(0.37f), 1e-5f);
        assertEquals(0.0f, single.segmentGrowth(Float.NaN), 1e-5f);
        assertEquals(1.0f, single.segmentGrowth(1.25f), 1e-5f);
    }
}

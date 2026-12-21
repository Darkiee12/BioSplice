package dev.biosplice.compat.cobblemon;

import dev.biosplice.compat.WalkAnimationSync;
import dev.biosplice.morph.MorphProportionMath;
import org.junit.jupiter.api.Test;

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
}

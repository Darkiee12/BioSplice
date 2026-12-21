package dev.biosplice;

import dev.biosplice.morph.BodySwapPlan;
import dev.biosplice.morph.DirectionalSkinMath;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.morph.RestraintRigKinematics;
import dev.biosplice.morph.RigAnatomy;
import dev.biosplice.morph.StageProgresses;
import dev.biosplice.type.UnitInterval;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FusedHeadDissolveTest {
    private static final MorphProportionMath.TargetProportions FUSED_PROPS = new MorphProportionMath.TargetProportions(
            true,
            1.0f, 1.0f, 1.0f,
            1.0f, 0.9f, 1.6f,
            1.0f, 0.4f, 0.4f,
            1.0f, 0.4f, 0.4f,
            1.5f, 0.8f,
            0.0f, 0.0f, 0.0f,
            false, true, true, true, true, true, true, false
    );

    private static BodySwapPlan fusedPlanAt(float headProgress) {
        return BodySwapPlan.evaluate(
                FUSED_PROPS,
                RigAnatomy.LIMBLESS,
                new StageProgresses(UnitInterval.ONE, UnitInterval.ONE, UnitInterval.ONE, new UnitInterval(headProgress), UnitInterval.ZERO),
                true
        );
    }

    private static float meanSpread(int lxStart, int lxEnd, int lyStart, int lyEnd, DirectionalSkinMath.HeadSpreadOrigin origin) {
        float sum = 0.0f;
        int count = 0;
        for (int ly = lyStart; ly < lyEnd; ly++) {
            for (int lx = lxStart; lx < lxEnd; lx++) {
                DirectionalSkinMath.PixelMapping mapping = DirectionalSkinMath.lookup(
                        lx, ly, DirectionalSkinMath.TorsoSpreadOrigin.CENTER_SPINE, origin);
                assertEquals(DirectionalSkinMath.BodyRegion.HEAD, mapping.region());
                sum += mapping.spreadCoord();
                count++;
            }
        }
        return sum / count;
    }

    @Test
    void crownDownSpreadConvertsCrownBeforeBrowBeforeChin() {
        DirectionalSkinMath.HeadSpreadOrigin crownDown = DirectionalSkinMath.HeadSpreadOrigin.CROWN_DOWN;
        float crown = meanSpread(8, 16, 0, 8, crownDown);
        float brow = meanSpread(8, 16, 8, 10, crownDown);
        float chin = meanSpread(8, 16, 14, 16, crownDown);
        float neckFace = meanSpread(16, 24, 0, 8, crownDown);
        assertTrue(crown < brow);
        assertTrue(brow < chin);
        assertTrue(chin < neckFace);

        DirectionalSkinMath.HeadSpreadOrigin neckUp = DirectionalSkinMath.HeadSpreadOrigin.NECK_UP;
        assertTrue(meanSpread(16, 24, 0, 8, neckUp) < meanSpread(8, 16, 0, 8, neckUp));
        assertEquals(
                DirectionalSkinMath.lookup(40, 40, DirectionalSkinMath.TorsoSpreadOrigin.CENTER_SPINE),
                DirectionalSkinMath.lookup(40, 40, DirectionalSkinMath.TorsoSpreadOrigin.CENTER_SPINE, crownDown)
        );
    }

    @Test
    void skinReachesHalfHeadBeforeDirectionalDissolveStarts() {
        float startP = MorphProportionMath.FUSED_HEAD_DISSOLVE_START;
        assertEquals(0.5f, MorphProportionMath.fusedHeadSkinSpreadProgress(startP), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.fusedHeadSkinSpreadProgress(MorphProportionMath.FUSED_HEAD_SKIN_COMPLETE), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.fusedHeadSkinSpreadProgress(Float.NaN), 1e-6f);

        int upperHalfConverted = 0;
        int lowerHalfConverted = 0;
        float skinAtStart = MorphProportionMath.fusedHeadSkinSpreadProgress(startP);
        for (int y = 8; y < 16; y++) {
            for (int x = 8; x < 16; x++) {
                boolean converted = DirectionalSkinMath.isPixelConverted(
                        x, y, 0.0f, 0.0f, skinAtStart,
                        DirectionalSkinMath.TorsoSpreadOrigin.CENTER_SPINE,
                        DirectionalSkinMath.HeadSpreadOrigin.CROWN_DOWN);
                if (converted && y < 12) {
                    upperHalfConverted++;
                } else if (converted) {
                    lowerHalfConverted++;
                }
            }
        }
        assertTrue(upperHalfConverted > lowerHalfConverted);
        assertTrue(upperHalfConverted >= 24);

        BodySwapPlan spreading = fusedPlanAt(startP);
        assertInstanceOf(BodySwapPlan.RegionState.PlayerIntact.class, spreading.head());
        assertFalse(spreading.hidePlayerHead());
    }

    @Test
    void headDissolvesTowardTorsoThenMergesAndSwapsTorso() {
        BodySwapPlan early = fusedPlanAt(0.30f);
        BodySwapPlan late = fusedPlanAt(0.50f);
        BodySwapPlan.RegionState.MergingIntoCore earlyMerge =
                assertInstanceOf(BodySwapPlan.RegionState.MergingIntoCore.class, early.head());
        BodySwapPlan.RegionState.MergingIntoCore lateMerge =
                assertInstanceOf(BodySwapPlan.RegionState.MergingIntoCore.class, late.head());
        assertTrue(earlyMerge.visibleFraction().value() > lateMerge.visibleFraction().value());
        assertTrue(early.hidePlayerHead());
        assertInstanceOf(BodySwapPlan.RegionState.PlayerIntact.class, early.torso());

        BodySwapPlan merged = fusedPlanAt(MorphProportionMath.FUSED_HEAD_DISSOLVE_END);
        assertInstanceOf(BodySwapPlan.RegionState.Merged.class, merged.head());
        assertTrue(fusedPlanAt(0.80f).torso().targetSwapFactor() > 0.0f);
    }

    @Test
    void helmetHoldsDuringSpreadAndRetractsOnlyAsHeadVanishes() {
        assertEquals(1.0f, RestraintRigKinematics.resolveHelmetExtend(1.0f, fusedPlanAt(0.10f), false), 1e-5f);
        assertEquals(1.0f, RestraintRigKinematics.resolveHelmetExtend(1.0f, fusedPlanAt(0.30f), false), 1e-3f);
        float nearlyGone = RestraintRigKinematics.resolveHelmetExtend(1.0f, fusedPlanAt(0.54f), false);
        assertTrue(nearlyGone > 0.0f && nearlyGone < 1.0f);
        assertEquals(0.0f, RestraintRigKinematics.resolveHelmetExtend(1.0f, fusedPlanAt(0.70f), false), 1e-5f);
        assertEquals(1.0f, MorphProportionMath.fusedHeadHelmetRetract(1.0f), 1e-5f);
        assertEquals(0.0f, MorphProportionMath.fusedHeadHelmetRetract(0.0f), 1e-5f);
    }
}

package dev.biosplice;

import dev.biosplice.morph.BodySwapPlan;
import dev.biosplice.morph.DirectionalSkinMath;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.morph.MorphTopology;
import dev.biosplice.morph.RestraintRigKinematics;
import dev.biosplice.morph.RigAnatomy;
import dev.biosplice.morph.StageProgresses;
import dev.biosplice.morph.TopologyMorphPolicy;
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

    @Test
    void faceToBackSpreadConvertsFrontToBackAndMirrorsHatLayer() {
        DirectionalSkinMath.HeadSpreadOrigin origin = DirectionalSkinMath.HeadSpreadOrigin.FACE_TO_BACK;
        DirectionalSkinMath.TorsoSpreadOrigin torso = DirectionalSkinMath.TorsoSpreadOrigin.CENTER_SPINE;
        float front = DirectionalSkinMath.lookup(11, 11, torso, origin).spreadCoord();
        float back = DirectionalSkinMath.lookup(27, 11, torso, origin).spreadCoord();
        assertEquals(0.0f, front, 1e-6f);
        assertTrue(back >= 0.90f);

        assertTrue(DirectionalSkinMath.lookup(7, 11, torso, origin).spreadCoord()
                < DirectionalSkinMath.lookup(0, 11, torso, origin).spreadCoord());
        assertTrue(DirectionalSkinMath.lookup(16, 11, torso, origin).spreadCoord()
                < DirectionalSkinMath.lookup(23, 11, torso, origin).spreadCoord());
        assertTrue(DirectionalSkinMath.lookup(11, 7, torso, origin).spreadCoord()
                < DirectionalSkinMath.lookup(11, 0, torso, origin).spreadCoord());
        assertTrue(DirectionalSkinMath.lookup(19, 7, torso, origin).spreadCoord()
                < DirectionalSkinMath.lookup(19, 0, torso, origin).spreadCoord());

        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 32; x++) {
                assertEquals(
                        DirectionalSkinMath.lookup(x, y, torso, origin),
                        DirectionalSkinMath.lookup(x + 32, y, torso, origin)
                );
            }
        }
    }

    @Test
    void topologyPolicySelectsHeadSpreadAndClipDirectionBySpineAxis() {
        MorphProportionMath.TargetProportions verticalFused = new MorphProportionMath.TargetProportions(
                true, 1.0f, 1.0f, 1.0f, 1.0f, 1.2f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 0.0f, 0.0f, 0.0f,
                false, true, false, false, false, false, false, false,
                0.0f, 0.375f, 0.0f, false
        );
        TopologyMorphPolicy slimePolicy = TopologyMorphPolicy.derive(
                MorphTopology.classify("slime", verticalFused, false, true, true)
        );
        assertEquals(DirectionalSkinMath.HeadSpreadOrigin.CROWN_DOWN, slimePolicy.headSpreadOrigin());
        assertEquals(MorphProportionMath.ClipDirection.NEG_Y, slimePolicy.headDissolveClipDirection());

        TopologyMorphPolicy squidPolicy = TopologyMorphPolicy.derive(
                MorphTopology.classify("squid", verticalFused, false, true, true)
        );
        assertEquals(DirectionalSkinMath.HeadSpreadOrigin.CROWN_DOWN, squidPolicy.headSpreadOrigin());
        assertEquals(MorphProportionMath.ClipDirection.NEG_Y, squidPolicy.headDissolveClipDirection());

        MorphProportionMath.TargetProportions horizontalFused = new MorphProportionMath.TargetProportions(
                true, 1.0f, 1.0f, 1.0f, 1.0f, 0.9f, 1.6f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 0.0f, 0.0f, 0.0f,
                false, true, false, false, false, false, false, false,
                0.0f, 0.375f, 0.0f, true
        );
        for (String species : new String[]{"bee", "silverfish", "guardian"}) {
            TopologyMorphPolicy policy = TopologyMorphPolicy.derive(
                    MorphTopology.classify(species, horizontalFused, false, true, true)
            );
            assertEquals(DirectionalSkinMath.HeadSpreadOrigin.FACE_TO_BACK, policy.headSpreadOrigin());
            assertEquals(MorphProportionMath.ClipDirection.NEG_Z, policy.headDissolveClipDirection());
        }

        MorphProportionMath.TargetProportions separateHead = new MorphProportionMath.TargetProportions(
                true, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f,
                1.8f, 1.8f, 0.0f, 0.0f, 0.0f,
                true, true, true, true, false, false, false, false,
                0.0f, 0.375f, 0.0f, false
        );
        TopologyMorphPolicy zombiePolicy = TopologyMorphPolicy.derive(
                MorphTopology.classify("zombie", separateHead, false, false, false)
        );
        assertEquals(DirectionalSkinMath.HeadSpreadOrigin.NECK_UP, zombiePolicy.headSpreadOrigin());

        MorphProportionMath.TargetProportions axolotlSeparateHorizontal = new MorphProportionMath.TargetProportions(
                true, 3.8f, 2.4f, 2.4f, 3.8f, 2.2f, 2.5f, 0.7f, 0.7f, 0.7f, 0.7f, 0.7f, 0.7f,
                1.5f, 0.40f, 0.0f, 1.3f, -0.35f,
                true, true, false, true, true, true, false, true,
                0.0f, 1.3f, 0.0f, true
        );
        TopologyMorphPolicy axolotlPolicy = TopologyMorphPolicy.derive(
                MorphTopology.classify("axolotl", axolotlSeparateHorizontal, true, false, false)
        );
        assertEquals(DirectionalSkinMath.HeadSpreadOrigin.BACK_TO_FACE, axolotlPolicy.headSpreadOrigin());

        DirectionalSkinMath.HeadSpreadOrigin backToFace = DirectionalSkinMath.HeadSpreadOrigin.BACK_TO_FACE;
        assertEquals(0.0f, meanSpread(24, 32, 8, 16, backToFace), 1e-4f);
        assertEquals(0.95f, meanSpread(8, 16, 8, 16, backToFace), 1e-4f);
        assertTrue(meanSpread(0, 2, 8, 16, backToFace) < meanSpread(6, 8, 8, 16, backToFace));
        assertTrue(meanSpread(22, 24, 8, 16, backToFace) < meanSpread(16, 18, 8, 16, backToFace));
        assertTrue(meanSpread(8, 16, 0, 2, backToFace) < meanSpread(8, 16, 6, 8, backToFace));

        assertTrue(MorphProportionMath.needsHeadOutwardGrowth(axolotlSeparateHorizontal));
        assertEquals(1.0f, MorphProportionMath.headSkinSpreadProgress(MorphProportionMath.HEAD_PAINT_COMPLETE_FOR_GROWTH, true), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.headOutwardLayerProgress(0.30f, true), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.headOutwardLayerProgress(MorphProportionMath.SWAP_START, true), 1e-4f);
        assertEquals(1.0f, MorphProportionMath.headScaleProgress(1.0f, MorphProportionMath.SWAP_START, true, true), 1e-4f);
    }
}

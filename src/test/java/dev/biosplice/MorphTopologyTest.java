package dev.biosplice;

import dev.biosplice.morph.BodySwapPlan;
import dev.biosplice.morph.CubeMobKind;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.morph.MorphTopology;
import dev.biosplice.morph.RestraintRigKinematics;
import dev.biosplice.morph.StageProgresses;
import dev.biosplice.morph.TopologyMorphPolicy;
import dev.biosplice.type.UnitInterval;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MorphTopologyTest {
    @Test
    void classifiesModdedHeadAndTorsoSynonyms() {
        assertEquals(MorphProportionMath.PartRegion.HEAD, MorphProportionMath.classifyPartPath("root/face"));
        assertEquals(MorphProportionMath.PartRegion.HEAD, MorphProportionMath.classifyPartPath("root/skull"));
        assertEquals(MorphProportionMath.PartRegion.HEAD, MorphProportionMath.classifyPartPath("root/cranium"));
        assertEquals(MorphProportionMath.PartRegion.TORSO, MorphProportionMath.classifyPartPath("root/pelvis"));
        assertEquals(MorphProportionMath.PartRegion.TORSO, MorphProportionMath.classifyPartPath("root/waist"));
        assertEquals(MorphProportionMath.PartRegion.TORSO, MorphProportionMath.classifyPartPath("root/mantle"));
        assertEquals(MorphProportionMath.PartRegion.TORSO, MorphProportionMath.classifyPartPath("root/thorax"));
        assertEquals(MorphProportionMath.PartRegion.TORSO, MorphProportionMath.classifyPartPath("root/carapace"));
    }

    @Test
    void coreAnatomyFilterStripsAppendagesAndOrbitingRodsWhileKeepingCoreAndSegments() {
        assertFalse(MorphProportionMath.isCoreAnatomyPart("bone/left_wing", MorphProportionMath.PartRegion.WINGS));
        assertFalse(MorphProportionMath.isCoreAnatomyPart("body/tail", MorphProportionMath.PartRegion.TAIL));
        assertFalse(MorphProportionMath.isCoreAnatomyPart("head/left_ear", MorphProportionMath.PartRegion.HEAD_APPENDAGE));
        assertFalse(MorphProportionMath.isCoreAnatomyPart("head/spike0", MorphProportionMath.PartRegion.HEAD_APPENDAGE));
        assertFalse(MorphProportionMath.isCoreAnatomyPart("body/tentacle3", MorphProportionMath.PartRegion.TAIL));
        assertFalse(MorphProportionMath.isCoreAnatomyPart("root/part0", MorphProportionMath.PartRegion.TORSO));
        assertFalse(MorphProportionMath.isCoreAnatomyPart("root/part11", MorphProportionMath.PartRegion.TORSO));
        assertFalse(MorphProportionMath.isCoreAnatomyPart("root/rods/rod_1", MorphProportionMath.PartRegion.TORSO));
        assertFalse(MorphProportionMath.isCoreAnatomyPart("root/rod2", MorphProportionMath.PartRegion.OTHER));

        assertTrue(MorphProportionMath.isCoreAnatomyPart("root/head", MorphProportionMath.PartRegion.HEAD));
        assertTrue(MorphProportionMath.isCoreAnatomyPart("root/body", MorphProportionMath.PartRegion.TORSO));
        assertTrue(MorphProportionMath.isCoreAnatomyPart("root/left_arm", MorphProportionMath.PartRegion.ARMS_WINGS));
        assertTrue(MorphProportionMath.isCoreAnatomyPart("root/left_leg", MorphProportionMath.PartRegion.LEGS));
        assertTrue(MorphProportionMath.isCoreAnatomyPart("root/segment0", MorphProportionMath.PartRegion.TORSO));
        assertTrue(MorphProportionMath.isCoreAnatomyPart("root/segment6", MorphProportionMath.PartRegion.TORSO));
    }

    @Test
    void coreBoundsFilteringPreventsWingsAndHangingTentaclesFromSkewingAxisAndBottom() {
        MorphProportionMath.PartBounds phantomWholeWithWings = new MorphProportionMath.PartBounds(-1.50f, 1.15f, -0.50f, 1.50f, 1.55f, 1.10f);
        MorphProportionMath.PartBounds phantomCoreWhole = new MorphProportionMath.PartBounds(-0.18f, 1.1875f, -0.28125f, 0.18f, 1.50f, 0.28125f);
        MorphProportionMath.PartBounds phantomCoreTorso = new MorphProportionMath.PartBounds(-0.15625f, 1.1875f, -0.28125f, 0.15625f, 1.50f, 0.28125f);
        MorphProportionMath.PartBounds empty = MorphProportionMath.PartBounds.EMPTY;
        MorphProportionMath.TargetProportions phantomProps = MorphProportionMath.computeProportions(
                phantomWholeWithWings, empty, phantomCoreTorso, empty, empty, empty, empty, empty, 0,
                phantomCoreWhole, phantomCoreTorso
        );
        assertTrue(phantomProps.horizontalTorso());
        assertEquals(1.50f, phantomProps.modelBottomY(), 1e-4f);
        assertEquals(phantomCoreWhole.sizeY(), phantomProps.modelHeight(), 1e-4f);

        MorphProportionMath.PartBounds squidWhole = new MorphProportionMath.PartBounds(-0.375f, 0.25f, -0.375f, 0.375f, 2.25f, 0.375f);
        MorphProportionMath.PartBounds squidCoreWhole = new MorphProportionMath.PartBounds(-0.375f, 0.25f, -0.375f, 0.375f, 1.25f, 0.375f);
        MorphProportionMath.TargetProportions squidProps = MorphProportionMath.computeProportions(
                squidWhole, empty, squidCoreWhole, empty, empty, empty, empty, empty, 0,
                squidCoreWhole, squidCoreWhole
        );
        assertEquals(2.25f, squidProps.modelBottomY(), 1e-4f);
        assertEquals(squidWhole.sizeY() * 0.85f, squidProps.modelHeight(), 1e-4f);

        MorphProportionMath.PartBounds blazeWhole = new MorphProportionMath.PartBounds(-0.65f, 0.0f, -0.65f, 0.65f, 1.50f, 0.65f);
        MorphProportionMath.PartBounds blazeHead = new MorphProportionMath.PartBounds(-0.25f, 0.0f, -0.25f, 0.25f, 0.50f, 0.25f);
        MorphProportionMath.TargetProportions blazeProps = MorphProportionMath.computeProportions(
                blazeWhole, blazeHead, blazeWhole, empty, empty, empty, empty, empty, 0,
                blazeHead, empty
        );
        assertEquals(1.50f, blazeProps.modelBottomY(), 1e-4f);
        assertTrue(blazeProps.modelHeight() >= blazeWhole.sizeY() * 0.85f - 1e-4f);
    }

    @Test
    void derivesUnifiedTopologyAndPolicyForAllArchetypes() {
        MorphTopology cubeTopo = MorphTopology.classify("sulfur_cube", MorphProportionMath.TargetProportions.IDENTITY, false, true, true);
        TopologyMorphPolicy cubePolicy = TopologyMorphPolicy.derive(cubeTopo);
        assertTrue(cubeTopo.isProceduralCube());
        assertEquals(CubeMobKind.SULFUR_CUBE, cubeTopo.proceduralCubeKind().orElseThrow());
        assertEquals(TopologyMorphPolicy.NormalizationMode.PROCEDURAL_CUBE, cubePolicy.normalizationMode());
        assertEquals(TopologyMorphPolicy.HelmetPolicy.WRAP_CUBE_AT_HEAD, cubePolicy.helmetPolicy());
        assertFalse(cubePolicy.allowsPreHeadTorsoBlend());
        assertEquals(RestraintRigKinematics.CuffAxis.VERTICAL_Y, cubePolicy.resolveTorsoCuffAxis(true, 1.0f));

        MorphProportionMath.TargetProportions beeProps = props(false, true, true, true, true, true, 0.5625f);
        MorphTopology beeTopo = MorphTopology.classify("bee", beeProps, true, false, true);
        TopologyMorphPolicy beePolicy = TopologyMorphPolicy.derive(beeTopo);
        assertEquals(MorphTopology.LimbLayout.QUADRUPED_LIMBS, beeTopo.limbLayout());
        assertEquals(MorphTopology.BodyAxis.HORIZONTAL_Z, beeTopo.bodyAxis());
        assertEquals(MorphTopology.HeadCoupling.FUSED_INTO_TORSO, beeTopo.headCoupling());
        assertEquals(TopologyMorphPolicy.HelmetPolicy.RETRACT_ON_CRANIUM_MERGE, beePolicy.helmetPolicy());
        assertEquals(RestraintRigKinematics.CuffAxis.HORIZONTAL_Z, beePolicy.torsoCuffAxis());
        assertFalse(beePolicy.allowsPreHeadTorsoBlend());

        MorphProportionMath.TargetProportions floaterProps = props(true, true, true, false, false, false, 0.675f);
        MorphTopology haunterTopo = MorphTopology.classify("haunter", floaterProps, false, false, false);
        TopologyMorphPolicy haunterPolicy = TopologyMorphPolicy.derive(haunterTopo);
        assertEquals(MorphTopology.LimbLayout.ARMS_ONLY, haunterTopo.limbLayout());
        assertTrue(haunterTopo.isUpperBodyFloater());
        assertEquals(TopologyMorphPolicy.NormalizationMode.WAIST_UPPER_BODY, haunterPolicy.normalizationMode());
        assertEquals(TopologyMorphPolicy.HelmetPolicy.TRACK_HEAD, haunterPolicy.helmetPolicy());
        assertEquals(MorphProportionMath.PLAYER_WAIST_Y, haunterPolicy.normalization(0.675f, 1.0f).anchorBottomY(), 1e-4f);

        MorphProportionMath.TargetProportions crawlerProps = props(false, true, false, false, false, true, 0.35f);
        MorphTopology crawlerTopo = MorphTopology.classify("ekans", crawlerProps, false, false, false);
        TopologyMorphPolicy crawlerPolicy = TopologyMorphPolicy.derive(crawlerTopo);
        assertEquals(MorphTopology.LimbLayout.LIMBLESS, crawlerTopo.limbLayout());
        assertEquals(MorphTopology.BodyAxis.HORIZONTAL_Z, crawlerTopo.bodyAxis());
        assertEquals(MorphTopology.HeadCoupling.FUSED_INTO_TORSO, crawlerTopo.headCoupling());
        assertEquals(TopologyMorphPolicy.HelmetPolicy.RETRACT_ON_CRANIUM_MERGE, crawlerPolicy.helmetPolicy());
        assertEquals(RestraintRigKinematics.CuffAxis.HORIZONTAL_Z, crawlerPolicy.torsoCuffAxis());

        MorphProportionMath.TargetProportions monolithProps = props(false, true, false, false, false, false, 0.50f);
        MorphTopology voltorbTopo = MorphTopology.classify("voltorb", monolithProps, false, false, false);
        assertEquals(MorphTopology.HeadCoupling.FUSED_INTO_TORSO, voltorbTopo.headCoupling());
        assertEquals(TopologyMorphPolicy.HelmetPolicy.RETRACT_ON_CRANIUM_MERGE, TopologyMorphPolicy.derive(voltorbTopo).helmetPolicy());

        MorphProportionMath.TargetProportions radialProps = props(true, true, false, false, false, false, 1.50f);
        MorphTopology blazeTopo = MorphTopology.classify("blaze", radialProps, false, true, false);
        TopologyMorphPolicy blazePolicy = TopologyMorphPolicy.derive(blazeTopo);
        assertEquals(MorphTopology.LimbLayout.LIMBLESS, blazeTopo.limbLayout());
        assertEquals(MorphTopology.BodyAxis.VERTICAL_Y, blazeTopo.bodyAxis());
        assertEquals(MorphTopology.HeadCoupling.SEPARATE_HEAD, blazeTopo.headCoupling());
        assertEquals(TopologyMorphPolicy.HelmetPolicy.TRACK_HEAD, blazePolicy.helmetPolicy());

        MorphProportionMath.TargetProportions opaqueModdedProps = props(false, false, false, false, false, false, 1.20f);
        MorphTopology opaqueTopo = MorphTopology.classify("unknown_modded_entity", opaqueModdedProps, false, false, false);
        assertEquals(MorphTopology.HeadCoupling.SEPARATE_HEAD, opaqueTopo.headCoupling());
        assertEquals(TopologyMorphPolicy.HelmetPolicy.TRACK_HEAD, TopologyMorphPolicy.derive(opaqueTopo).helmetPolicy());

        BodySwapPlan mergedFused = BodySwapPlan.evaluate(
                beeProps,
                beeTopo.toRigAnatomy(true),
                new StageProgresses(UnitInterval.ONE, UnitInterval.ONE, UnitInterval.ONE, UnitInterval.ONE, UnitInterval.ZERO),
                beeTopo.isFusedHead()
        );
        assertEquals(0.0f, beePolicy.resolveHelmetExtend(1.0f, mergedFused), 1e-5f);
        assertEquals(1.0f, blazePolicy.resolveHelmetExtend(1.0f, mergedFused), 1e-5f);
    }

    @Test
    void rejectsNullTopologyComponents() {
        assertThrows(IllegalArgumentException.class, () -> new MorphTopology.CoreRenderMode.ProceduralCube(null));
        assertThrows(IllegalArgumentException.class, () -> new MorphTopology(
                null, MorphTopology.BodyAxis.VERTICAL_Y, MorphTopology.HeadCoupling.SEPARATE_HEAD, MorphTopology.CoreRenderMode.MODEL_PARTS
        ));
        assertThrows(IllegalArgumentException.class, () -> TopologyMorphPolicy.derive(null));
    }

    private static MorphProportionMath.TargetProportions props(
            boolean hasHead,
            boolean hasTorso,
            boolean hasArms,
            boolean hasLegs,
            boolean quadruped,
            boolean horizontalTorso,
            float modelHeight
    ) {
        return new MorphProportionMath.TargetProportions(
                true,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.50f, modelHeight,
                0.0f, 0.2f, 0.0f,
                hasHead, hasTorso, hasArms, hasLegs, false, false, false, quadruped,
                0.0f, 0.5f, 0.0f, horizontalTorso
        );
    }
}

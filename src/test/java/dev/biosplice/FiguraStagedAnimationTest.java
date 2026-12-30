package dev.biosplice;

import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.domain.rig.FiguraFeatureBfsPlan;
import dev.biosplice.domain.rig.FiguraNodeRole;
import dev.biosplice.domain.rig.FiguraStagedAnimationPlan;
import dev.biosplice.domain.rig.RegionVoxelCarveGrid;
import dev.biosplice.domain.rig.RigExecutionPolicy;
import dev.biosplice.morph.ArmPoseArchetype;
import dev.biosplice.morph.BfsPixelDiscovery;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.morph.RestraintAnchorMapper;
import dev.biosplice.morph.StageProgresses;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@NullMarked
class FiguraStagedAnimationTest {
    @Test
    void classifiesSonicModelPartsAndExcludesCosmetics() {
        FiguraNodeRole root = FiguraNodeRole.Container.INSTANCE;

        FiguraNodeRole head = FiguraNodeRole.classify("Head", "Head", "Sonic/Head", true, root);
        assertEquals(new FiguraNodeRole.CoreRegion(BodyRegion.HEAD), head);

        FiguraNodeRole torso = FiguraNodeRole.classify("None", "torso", "Sonic/torso", true, root);
        assertEquals(new FiguraNodeRole.CoreRegion(BodyRegion.TORSO), torso);
        assertEquals(
                new FiguraNodeRole.CoreRegion(BodyRegion.TORSO),
                FiguraNodeRole.classify("None", "chest", "Sonic/torso/chest", true, torso)
        );
        assertEquals(
                new FiguraNodeRole.CoreRegion(BodyRegion.LEFT_ARM),
                FiguraNodeRole.classify("None", "Leftarm", "Sonic/Leftarm", true, root)
        );
        assertEquals(
                new FiguraNodeRole.CoreRegion(BodyRegion.RIGHT_ARM),
                FiguraNodeRole.classify("None", "Rightarm", "Sonic/Rightarm", true, root)
        );
        assertEquals(
                new FiguraNodeRole.CoreRegion(BodyRegion.LEFT_LEG),
                FiguraNodeRole.classify("None", "Leftleg", "Sonic/Leftleg", true, root)
        );
        assertEquals(
                new FiguraNodeRole.CoreRegion(BodyRegion.RIGHT_LEG),
                FiguraNodeRole.classify("None", "Rightleg", "Sonic/Rightleg", true, root)
        );

        assertEquals(
                new FiguraNodeRole.CoreRegion(BodyRegion.LEFT_LEG),
                FiguraNodeRole.classify("None", "LeftShoe", "Sonic/LeftShoe", true, root)
        );
        assertEquals(
                new FiguraNodeRole.CoreRegion(BodyRegion.RIGHT_LEG),
                FiguraNodeRole.classify("None", "shoe_r", "Sonic/shoe_r", true, root)
        );
        assertEquals(
                new FiguraNodeRole.CoreRegion(BodyRegion.LEFT_ARM),
                FiguraNodeRole.classify("None", "LeftGlove", "Sonic/LeftGlove", true, root)
        );
        assertEquals(
                new FiguraNodeRole.CoreRegion(BodyRegion.RIGHT_ARM),
                FiguraNodeRole.classify("None", "glove_r", "Sonic/glove_r", true, root)
        );

        assertEquals(
                FiguraNodeRole.BodyFeature.INSTANCE,
                FiguraNodeRole.classify("None", "tail", "Sonic/torso/tail", true, torso)
        );
        assertEquals(
                FiguraNodeRole.BodyFeature.INSTANCE,
                FiguraNodeRole.classify("None", "backspineL", "Sonic/torso/backspineL", true, torso)
        );

        FiguraNodeRole topSpine = FiguraNodeRole.classify("None", "topspine", "Sonic/Head/topspine", true, head);
        assertEquals(FiguraNodeRole.HeadFeature.INSTANCE, topSpine);
        assertEquals(
                FiguraNodeRole.HeadFeature.INSTANCE,
                FiguraNodeRole.classify("None", "TSO", "Sonic/Head/topspine/TSO", true, topSpine)
        );
        assertEquals(
                FiguraNodeRole.HeadFeature.INSTANCE,
                FiguraNodeRole.classify("None", "ear_L", "Sonic/Head/ear_L", true, head)
        );
        assertEquals(
                FiguraNodeRole.HeadFeature.INSTANCE,
                FiguraNodeRole.classify("None", "shnoz", "Sonic/Head/shnoz", true, head)
        );

        assertEquals(
                FiguraNodeRole.CosmeticExcluded.INSTANCE,
                FiguraNodeRole.classify("None", "spinball", "Sonic/spinball", false, root)
        );
        assertEquals(
                FiguraNodeRole.CosmeticExcluded.INSTANCE,
                FiguraNodeRole.classify("None", "glider", "Sonic/glider", false, root)
        );
        assertEquals(
                FiguraNodeRole.CosmeticExcluded.INSTANCE,
                FiguraNodeRole.classify("None", "helmet", "Sonic/Head/helmet", true, head)
        );
        assertEquals(
                FiguraNodeRole.CosmeticExcluded.INSTANCE,
                FiguraNodeRole.classify("None", "RightPauldron", "Sonic/Rightarm/RightPauldron", true, root)
        );
        assertEquals(
                FiguraNodeRole.CosmeticExcluded.INSTANCE,
                FiguraNodeRole.classify("Hud", "overlay", "Hud/overlay", true, root)
        );
    }

    @Test
    void torsoStaysHiddenDuringOutwardGrowthAndCrossfadesAfter() {
        FiguraNodeRole torsoRole = new FiguraNodeRole.CoreRegion(BodyRegion.TORSO);
        StageProgresses outwardGrowing = StageProgresses.ofClamped(1.0f, 1.0f, 0.50f, 0.0f, 0.0f, 0.0f, 0.45f);
        FiguraStagedAnimationPlan.PartVisualState growingState = FiguraStagedAnimationPlan.evaluatePart(
                torsoRole,
                false,
                FiguraStagedAnimationPlan.ChainPosition.ROOT,
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                outwardGrowing,
                false,
                true,
                true
        );
        assertEquals(FiguraStagedAnimationPlan.PartVisualState.Hidden.INSTANCE, growingState);

        FiguraStagedAnimationPlan.CoreRegionOwners ownersDuringGrowth = FiguraStagedAnimationPlan.CoreRegionOwners.resolve(
                PartRegionMask.ALL_CORE,
                outwardGrowing,
                FiguraStagedAnimationPlan.AvatarVisualGeometry.UNMEASURED,
                true,
                true,
                FiguraStagedAnimationPlan.RegionHierarchyGates.ALL_INDEPENDENT,
                RegionVoxelCarveGrid.AvatarCarveVolumes.EMPTY
        );
        PartRegionMask hiddenDuringGrowth = FiguraStagedAnimationPlan.evaluateVanillaHiddenMask(
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                false,
                ownersDuringGrowth
        );
        assertTrue(hiddenDuringGrowth.contains(BodyRegion.LEFT_ARM));
        assertFalse(hiddenDuringGrowth.contains(BodyRegion.TORSO));
        assertFalse(hiddenDuringGrowth.contains(BodyRegion.HEAD));

        StageProgresses crossfading = StageProgresses.ofClamped(1.0f, 1.0f, 0.88f, 0.0f, 0.0f, 0.0f, 0.55f);
        FiguraStagedAnimationPlan.PartVisualState crossfadeState = FiguraStagedAnimationPlan.evaluatePart(
                torsoRole,
                false,
                FiguraStagedAnimationPlan.ChainPosition.ROOT,
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                crossfading,
                false,
                true,
                true
        );
        assertEquals(FiguraStagedAnimationPlan.PartVisualState.FullVisible.INSTANCE, crossfadeState);

        StageProgresses torsoDone = StageProgresses.ofClamped(1.0f, 1.0f, 1.0f, 0.0f, 0.0f, 0.0f, 0.60f);
        FiguraStagedAnimationPlan.CoreRegionOwners ownersAfterTorso = FiguraStagedAnimationPlan.CoreRegionOwners.resolve(
                PartRegionMask.ALL_CORE,
                torsoDone,
                FiguraStagedAnimationPlan.AvatarVisualGeometry.UNMEASURED,
                true,
                true,
                FiguraStagedAnimationPlan.RegionHierarchyGates.ALL_INDEPENDENT,
                RegionVoxelCarveGrid.AvatarCarveVolumes.EMPTY
        );
        PartRegionMask hiddenAfterTorso = FiguraStagedAnimationPlan.evaluateVanillaHiddenMask(
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                false,
                ownersAfterTorso
        );
        assertTrue(hiddenAfterTorso.contains(BodyRegion.TORSO));
        assertFalse(hiddenAfterTorso.contains(BodyRegion.HEAD));
    }

    @Test
    void limbsStayHiddenUntilVanillaHideThresholdThenEmergeWithoutOverlap() {
        FiguraNodeRole leftLeg = new FiguraNodeRole.CoreRegion(BodyRegion.LEFT_LEG);
        StageProgresses midLimbs = StageProgresses.ofClamped(1.0f, 0.45f, 0.0f, 0.0f, 0.0f, 0.0f, 0.25f);
        assertEquals(
                FiguraStagedAnimationPlan.PartVisualState.Hidden.INSTANCE,
                FiguraStagedAnimationPlan.evaluatePart(
                        leftLeg,
                        false,
                        FiguraStagedAnimationPlan.ChainPosition.ROOT,
                        MorphPhase.PARTIAL_MORPH,
                        RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                        midLimbs,
                        false,
                        true,
                        true
                )
        );
        FiguraStagedAnimationPlan.CoreRegionOwners midOwners = FiguraStagedAnimationPlan.CoreRegionOwners.resolve(
                PartRegionMask.ALL_CORE,
                midLimbs,
                FiguraStagedAnimationPlan.AvatarVisualGeometry.UNMEASURED,
                true,
                true,
                FiguraStagedAnimationPlan.RegionHierarchyGates.ALL_INDEPENDENT,
                RegionVoxelCarveGrid.AvatarCarveVolumes.EMPTY
        );
        assertFalse(FiguraStagedAnimationPlan.evaluateVanillaHiddenMask(
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                false,
                midOwners
        ).contains(BodyRegion.LEFT_LEG));

        StageProgresses handoffLimbs = StageProgresses.ofClamped(1.0f, 0.78f, 0.0f, 0.0f, 0.0f, 0.0f, 0.30f);
        assertEquals(
                FiguraStagedAnimationPlan.PartVisualState.FullVisible.INSTANCE,
                FiguraStagedAnimationPlan.evaluatePart(
                        leftLeg,
                        false,
                        FiguraStagedAnimationPlan.ChainPosition.ROOT,
                        MorphPhase.PARTIAL_MORPH,
                        RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                        handoffLimbs,
                        false,
                        true,
                        true
                )
        );
        FiguraStagedAnimationPlan.CoreRegionOwners handoffOwners = FiguraStagedAnimationPlan.CoreRegionOwners.resolve(
                PartRegionMask.ALL_CORE,
                handoffLimbs,
                FiguraStagedAnimationPlan.AvatarVisualGeometry.UNMEASURED,
                true,
                true,
                FiguraStagedAnimationPlan.RegionHierarchyGates.ALL_INDEPENDENT,
                RegionVoxelCarveGrid.AvatarCarveVolumes.EMPTY
        );
        assertTrue(FiguraStagedAnimationPlan.evaluateVanillaHiddenMask(
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                false,
                handoffOwners
        ).contains(BodyRegion.LEFT_LEG));
    }

    @Test
    void bfsFeatureChainStaggersGrowthAndLeavesCosmeticsAndSameCoreChildrenUnchanged() {
        StageProgresses midHeadFeatures = StageProgresses.ofClamped(1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 0.35f, 0.88f);
        FiguraStagedAnimationPlan.PartVisualState rootSeg = FiguraStagedAnimationPlan.evaluatePart(
                FiguraNodeRole.HeadFeature.INSTANCE,
                false,
                new FiguraStagedAnimationPlan.ChainPosition(0, 3),
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                midHeadFeatures,
                false,
                true,
                true
        );
        FiguraStagedAnimationPlan.PartVisualState tipSeg = FiguraStagedAnimationPlan.evaluatePart(
                FiguraNodeRole.HeadFeature.INSTANCE,
                false,
                new FiguraStagedAnimationPlan.ChainPosition(3, 3),
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                midHeadFeatures,
                false,
                true,
                true
        );
        float rootScale = switch (rootSeg) {
            case FiguraStagedAnimationPlan.PartVisualState.Emerging(_, float s) -> s;
            case FiguraStagedAnimationPlan.PartVisualState.FullVisible _ -> 1.0f;
            default -> 0.0f;
        };
        float tipScale = switch (tipSeg) {
            case FiguraStagedAnimationPlan.PartVisualState.Emerging(_, float s) -> s;
            case FiguraStagedAnimationPlan.PartVisualState.FullVisible _ -> 1.0f;
            default -> 0.0f;
        };
        assertTrue(rootScale > tipScale);

        assertEquals(
                FiguraStagedAnimationPlan.PartVisualState.Unchanged.INSTANCE,
                FiguraStagedAnimationPlan.evaluatePart(
                        FiguraNodeRole.CosmeticExcluded.INSTANCE,
                        false,
                        FiguraStagedAnimationPlan.ChainPosition.ROOT,
                        MorphPhase.PARTIAL_MORPH,
                        RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                        midHeadFeatures,
                        false,
                        true,
                        true
                )
        );
        assertEquals(
                FiguraStagedAnimationPlan.PartVisualState.Unchanged.INSTANCE,
                FiguraStagedAnimationPlan.evaluatePart(
                        new FiguraNodeRole.CoreRegion(BodyRegion.TORSO),
                        true,
                        FiguraStagedAnimationPlan.ChainPosition.ROOT,
                        MorphPhase.PARTIAL_MORPH,
                        RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                        midHeadFeatures,
                        false,
                        true,
                        true
                )
        );
    }

    @Test
    void exclusiveFeatureBfsMaskProtectsCorePixelsAndRevealsFeatureOutward() {
        int w = 8;
        int h = 4;
        int blue = 0xFF1D4ED8;
        int[] argb = new int[w * h];
        boolean[] coreUsed = new boolean[w * h];
        for (int i = 0; i < argb.length; i++) {
            argb[i] = blue;
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < 2; x++) {
                coreUsed[y * w + x] = true;
            }
        }
        List<FiguraFeatureBfsPlan.FeatureUvRect> headRects = List.of(
                new FiguraFeatureBfsPlan.FeatureUvRect(0, 0, 8, 4, BfsPixelDiscovery.SeedEdge.MIN_X, 0.0f, 1.0f)
        );
        FiguraFeatureBfsPlan.MaskState state = FiguraFeatureBfsPlan.build(w, h, argb, coreUsed, List.of(), headRects);
        FiguraFeatureBfsPlan.MaskState.Active active =
                assertInstanceOf(FiguraFeatureBfsPlan.MaskState.Active.class, state);

        assertEquals(blue, active.resolvePixelArgb(0, 0, 0.0f, 0.0f, false));
        assertEquals(blue, active.resolvePixelArgb(1, 2, 0.0f, 0.0f, false));
        assertEquals(0x00000000, active.resolvePixelArgb(2, 0, 0.0f, 0.0f, false));
        assertEquals(0x00000000, active.resolvePixelArgb(7, 0, 0.0f, 0.0f, false));

        assertEquals(blue, active.resolvePixelArgb(2, 0, 0.0f, 0.40f, false));
        assertEquals(0x00000000, active.resolvePixelArgb(7, 0, 0.0f, 0.40f, false));

        assertEquals(blue, active.resolvePixelArgb(7, 0, 0.0f, 1.0f, false));
        assertEquals(blue, active.resolvePixelArgb(7, 3, 0.0f, 0.0f, true));
    }

    @Test
    void coreRegionsAdvanceThroughTypedMorphSubPhasesUsingVisualGeometry() {
        MorphProportionMath.PartBounds shortSonicLeg = new MorphProportionMath.PartBounds(-0.20f, 1.05f, -0.14f, -0.02f, 1.50f, 0.14f);
        MorphProportionMath.PartBounds sonicArm = new MorphProportionMath.PartBounds(0.20f, 0.65f, -0.10f, 0.36f, 1.10f, 0.10f);
        MorphProportionMath.PartBounds sonicTorso = new MorphProportionMath.PartBounds(-0.18f, 0.58f, -0.12f, 0.18f, 1.05f, 0.12f);
        MorphProportionMath.PartBounds largeSonicHead = new MorphProportionMath.PartBounds(-0.34f, 0.02f, -0.34f, 0.34f, 0.58f, 0.34f);

        FiguraStagedAnimationPlan.AvatarVisualGeometry geom = FiguraStagedAnimationPlan.AvatarVisualGeometry.fromBounds(
                shortSonicLeg, sonicArm, sonicTorso, largeSonicHead
        );
        assertTrue(geom.hipJunctionDropY() > 0.25f);
        assertTrue(geom.legs().startingMorphScale() > 1.0f);
        assertTrue(geom.head().startingMorphScale() < 1.0f);

        StageProgresses limbsResizing = StageProgresses.ofClamped(1.0f, 0.52f, 0.0f, 0.0f, 0.0f, 0.0f, 0.20f);
        FiguraStagedAnimationPlan.RegionMorphSubPhase limbResize = FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                BodyRegion.LEFT_LEG, limbsResizing, geom, true, true
        );
        FiguraStagedAnimationPlan.RegionMorphSubPhase.ResizingToBounds resizeState =
                assertInstanceOf(FiguraStagedAnimationPlan.RegionMorphSubPhase.ResizingToBounds.class, limbResize);
        assertTrue(resizeState.junctionAlign().value() > 0.5f);
        assertEquals(
                FiguraStagedAnimationPlan.VanillaLayerVisibility.INNER_ONLY,
                FiguraStagedAnimationPlan.evaluateRegionRenderOwner(
                        true, resizeState, RegionVoxelCarveGrid.RegionCarveVolume.Unavailable.INSTANCE
                ).vanillaLayerVisibility()
        );

        StageProgresses limbsCarving = StageProgresses.ofClamped(1.0f, 0.78f, 0.0f, 0.0f, 0.0f, 0.0f, 0.28f);
        FiguraStagedAnimationPlan.RegionMorphSubPhase limbCarve = FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                BodyRegion.LEFT_LEG, limbsCarving, geom, true, true
        );
        FiguraStagedAnimationPlan.RegionMorphSubPhase.CarvingToMesh carveState =
                assertInstanceOf(FiguraStagedAnimationPlan.RegionMorphSubPhase.CarvingToMesh.class, limbCarve);
        assertTrue(carveState.carveProgress().value() > 0.1f && carveState.carveProgress().value() < 0.9f);
        assertEquals(
                FiguraStagedAnimationPlan.VanillaLayerVisibility.NONE,
                FiguraStagedAnimationPlan.evaluateRegionRenderOwner(
                        true, carveState, RegionVoxelCarveGrid.RegionCarveVolume.Unavailable.INSTANCE
                ).vanillaLayerVisibility()
        );
        assertTrue(carveState.revealsTargetMesh());

        StageProgresses headResizing = StageProgresses.ofClamped(1.0f, 1.0f, 1.0f, 1.0f, 0.50f, 0.0f, 0.72f);
        assertInstanceOf(
                FiguraStagedAnimationPlan.RegionMorphSubPhase.ResizingToBounds.class,
                FiguraStagedAnimationPlan.evaluateCoreSubPhase(BodyRegion.HEAD, headResizing, geom, true, true)
        );
        StageProgresses headCarving = StageProgresses.ofClamped(1.0f, 1.0f, 1.0f, 1.0f, 0.78f, 0.0f, 0.78f);
        FiguraStagedAnimationPlan.RegionMorphSubPhase.CarvingToMesh headCarve = assertInstanceOf(
                FiguraStagedAnimationPlan.RegionMorphSubPhase.CarvingToMesh.class,
                FiguraStagedAnimationPlan.evaluateCoreSubPhase(BodyRegion.HEAD, headCarving, geom, true, true)
        );
        assertTrue(headCarve.carveProgress().value() > 0.2f && headCarve.carveProgress().value() < 0.9f);
    }

    @Test
    void torsoGatedArmsStayVisibleDuringLimbsAndRotateSmoothly() {
        FiguraStagedAnimationPlan.RegionHierarchyGates sonicGates = new FiguraStagedAnimationPlan.RegionHierarchyGates(
                new FiguraStagedAnimationPlan.ParentRegionGate.GatedByAncestor(BodyRegion.TORSO),
                new FiguraStagedAnimationPlan.ParentRegionGate.GatedByAncestor(BodyRegion.TORSO),
                FiguraStagedAnimationPlan.ParentRegionGate.Independent.INSTANCE,
                FiguraStagedAnimationPlan.ParentRegionGate.Independent.INSTANCE,
                FiguraStagedAnimationPlan.ParentRegionGate.Independent.INSTANCE,
                FiguraStagedAnimationPlan.ParentRegionGate.Independent.INSTANCE
        );
        StageProgresses lateLimbs = StageProgresses.ofClamped(1.0f, 0.96f, 0.0f, 0.0f, 0.0f, 0.0f, 0.30f);
        FiguraStagedAnimationPlan.CoreRegionOwners lateLimbOwners = FiguraStagedAnimationPlan.CoreRegionOwners.resolve(
                PartRegionMask.ALL_CORE,
                lateLimbs,
                FiguraStagedAnimationPlan.AvatarVisualGeometry.UNMEASURED,
                true,
                true,
                sonicGates,
                RegionVoxelCarveGrid.AvatarCarveVolumes.EMPTY
        );
        PartRegionMask hidden = FiguraStagedAnimationPlan.evaluateVanillaHiddenMask(
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                false,
                lateLimbOwners
        );
        assertTrue(hidden.contains(BodyRegion.LEFT_LEG));
        assertTrue(hidden.contains(BodyRegion.RIGHT_LEG));
        assertFalse(hidden.contains(BodyRegion.LEFT_ARM));
        assertFalse(hidden.contains(BodyRegion.RIGHT_ARM));

        float midLimbRotate = FiguraStagedAnimationPlan.evaluateAvatarArmPoseBlend(
                StageProgresses.ofClamped(1.0f, 0.45f, 0.0f, 0.0f, 0.0f, 0.0f, 0.20f),
                sonicGates
        );
        assertTrue(midLimbRotate > 0.25f && midLimbRotate < 0.90f);

        StageProgresses torsoCarving = StageProgresses.ofClamped(1.0f, 1.0f, 0.85f, 0.0f, 0.0f, 0.0f, 0.55f);
        FiguraStagedAnimationPlan.CoreRegionOwners torsoCarvingOwners = FiguraStagedAnimationPlan.CoreRegionOwners.resolve(
                PartRegionMask.ALL_CORE,
                torsoCarving,
                FiguraStagedAnimationPlan.AvatarVisualGeometry.UNMEASURED,
                true,
                true,
                sonicGates,
                RegionVoxelCarveGrid.AvatarCarveVolumes.EMPTY
        );
        PartRegionMask hiddenDuringTorso = FiguraStagedAnimationPlan.evaluateVanillaHiddenMask(
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                false,
                torsoCarvingOwners
        );
        assertTrue(hiddenDuringTorso.contains(BodyRegion.LEFT_ARM));
        assertTrue(hiddenDuringTorso.contains(BodyRegion.RIGHT_ARM));
        assertTrue(hiddenDuringTorso.contains(BodyRegion.TORSO));
    }

    @Test
    void voxelCarveGridBuildsMarginCellsAndShrinksInwardToVanish() {
        MorphProportionMath.PartBounds legAabb = new MorphProportionMath.PartBounds(-0.20f, 1.00f, -0.20f, 0.20f, 1.50f, 0.20f);
        List<RegionVoxelCarveGrid.SamplePoint> slimLegSamples = List.of(
                new RegionVoxelCarveGrid.SamplePoint(0.0f, 1.12f, 0.0f, 0xFF1D4ED8),
                new RegionVoxelCarveGrid.SamplePoint(0.0f, 1.25f, 0.0f, 0xFF1D4ED8),
                new RegionVoxelCarveGrid.SamplePoint(0.0f, 1.44f, 0.14f, 0xFFDC2626)
        );
        RegionVoxelCarveGrid.RegionCarveVolume volume = RegionVoxelCarveGrid.build(
                legAabb, slimLegSamples, 0xFF1D4ED8, RegionVoxelCarveGrid.DEFAULT_GRID_RES
        );
        RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid grid =
                assertInstanceOf(RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid.class, volume);
        assertFalse(grid.cells().isEmpty());

        int visibleAtStart = 0;
        int visibleAtMid = 0;
        int visibleAtEnd = 0;
        for (RegionVoxelCarveGrid.CarveCell cell : grid.cells()) {
            if (cell.evaluate(0.0f) instanceof RegionVoxelCarveGrid.CellRenderState.Visible) {
                visibleAtStart++;
            }
            if (cell.evaluate(0.55f) instanceof RegionVoxelCarveGrid.CellRenderState.Visible) {
                visibleAtMid++;
            }
            if (cell.evaluate(1.0f) instanceof RegionVoxelCarveGrid.CellRenderState.Visible) {
                visibleAtEnd++;
            }
        }
        assertTrue(visibleAtStart > 0);
        assertTrue(visibleAtMid < visibleAtStart);
        assertEquals(0, visibleAtEnd);
    }

    @Test
    void envelopePaintAndScaleCompleteBeforeCarvingStarts() {
        StageProgresses paintingLimbs = StageProgresses.ofClamped(1.0f, 0.20f, 0.0f, 0.0f, 0.0f, 0.0f, 0.16f);
        FiguraStagedAnimationPlan.RegionMorphSubPhase legPainting = FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                BodyRegion.LEFT_LEG, paintingLimbs, FiguraStagedAnimationPlan.AvatarVisualGeometry.UNMEASURED, true, true
        );
        assertInstanceOf(FiguraStagedAnimationPlan.RegionMorphSubPhase.PaintingOrigin.class, legPainting);
        assertTrue(legPainting.envelopePaintProgress() > 0.2f && legPainting.envelopePaintProgress() < 0.9f);
        assertEquals(0.0f, legPainting.envelopeScaleProgress(), 1e-4f);
        assertEquals(0.0f, legPainting.junctionAlignProgress(), 1e-4f);
        assertEquals(
                FiguraStagedAnimationPlan.VanillaLayerVisibility.INNER_ONLY,
                FiguraStagedAnimationPlan.evaluateRegionRenderOwner(
                        true, legPainting, RegionVoxelCarveGrid.RegionCarveVolume.Unavailable.INSTANCE
                ).vanillaLayerVisibility()
        );

        StageProgresses justBeforeLimbCarve = StageProgresses.ofClamped(1.0f, 0.63f, 0.0f, 0.0f, 0.0f, 0.0f, 0.25f);
        FiguraStagedAnimationPlan.RegionMorphSubPhase legBeforeCarve = FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                BodyRegion.LEFT_LEG, justBeforeLimbCarve, FiguraStagedAnimationPlan.AvatarVisualGeometry.UNMEASURED, true, true
        );
        assertInstanceOf(FiguraStagedAnimationPlan.RegionMorphSubPhase.ResizingToBounds.class, legBeforeCarve);
        assertEquals(1.0f, legBeforeCarve.envelopePaintProgress(), 1e-4f);
        assertEquals(1.0f, legBeforeCarve.envelopeScaleProgress(), 1e-4f);
        assertEquals(
                FiguraStagedAnimationPlan.VanillaLayerVisibility.INNER_ONLY,
                FiguraStagedAnimationPlan.evaluateRegionRenderOwner(
                        true, legBeforeCarve, RegionVoxelCarveGrid.RegionCarveVolume.Unavailable.INSTANCE
                ).vanillaLayerVisibility()
        );

        StageProgresses justBeforeHeadCarve = StageProgresses.ofClamped(1.0f, 1.0f, 1.0f, 1.0f, 0.63f, 0.0f, 0.74f);
        FiguraStagedAnimationPlan.RegionMorphSubPhase headBeforeCarve = FiguraStagedAnimationPlan.evaluateCoreSubPhase(
                BodyRegion.HEAD, justBeforeHeadCarve, FiguraStagedAnimationPlan.AvatarVisualGeometry.UNMEASURED, true, true
        );
        assertInstanceOf(FiguraStagedAnimationPlan.RegionMorphSubPhase.ResizingToBounds.class, headBeforeCarve);
        assertEquals(1.0f, headBeforeCarve.envelopePaintProgress(), 1e-4f);
        assertEquals(1.0f, headBeforeCarve.envelopeScaleProgress(), 1e-4f);
        assertEquals(
                FiguraStagedAnimationPlan.VanillaLayerVisibility.INNER_ONLY,
                FiguraStagedAnimationPlan.evaluateRegionRenderOwner(
                        true, headBeforeCarve, RegionVoxelCarveGrid.RegionCarveVolume.Unavailable.INSTANCE
                ).vanillaLayerVisibility()
        );

        MorphProportionMath.PartBounds sonicLeftLeg = new MorphProportionMath.PartBounds(0.01f, 1.05f, -0.10f, 0.17f, 1.50f, 0.14f);
        RegionVoxelCarveGrid.RegionCarveVolume legVol = RegionVoxelCarveGrid.build(
                sonicLeftLeg,
                List.of(new RegionVoxelCarveGrid.SamplePoint(0.09f, 1.25f, 0.02f, 0xFF1D4ED8)),
                0xFF1D4ED8,
                RegionVoxelCarveGrid.DEFAULT_GRID_RES
        );
        FiguraStagedAnimationPlan.PartEnvelopeFit legFit = FiguraStagedAnimationPlan.computeRegionEnvelopeFit(
                BodyRegion.LEFT_LEG,
                legBeforeCarve,
                legVol,
                0.11875f,
                0.75f,
                0.0f,
                1.0f,
                1.0f,
                1.0f
        );
        assertEquals(0.09f, 0.11875f + legFit.dxBlocks(), 1e-4f);
        assertEquals(1.05f, 0.75f + legFit.dyBlocks(), 1e-4f);
        assertEquals(0.02f, legFit.dzBlocks(), 1e-4f);
        assertEquals(1.0f, legFit.rotStraighten(), 1e-4f);
        assertEquals((0.17f - 0.01f) / MorphProportionMath.PLAYER_LIMB_W, legFit.xScale(), 1e-4f);
        assertEquals((1.50f - 1.05f) / MorphProportionMath.PLAYER_LIMB_H, legFit.yScale(), 1e-4f);
        assertEquals((0.14f - (-0.10f)) / MorphProportionMath.PLAYER_LIMB_D, legFit.zScale(), 1e-4f);
    }

    @Test
    void figuraVisualLimbBoundsMeasureHandAndAnkleRestraintAnchors() {
        MorphProportionMath.PartBounds rightArm = new MorphProportionMath.PartBounds(-0.34f, 0.65f, -0.09f, -0.18f, 1.10f, 0.09f);
        MorphProportionMath.PartBounds leftArm = new MorphProportionMath.PartBounds(0.18f, 0.65f, -0.09f, 0.34f, 1.10f, 0.09f);
        MorphProportionMath.PartBounds rightLeg = new MorphProportionMath.PartBounds(-0.18f, 1.05f, -0.12f, -0.02f, 1.50f, 0.12f);
        MorphProportionMath.PartBounds leftLeg = new MorphProportionMath.PartBounds(0.02f, 1.05f, -0.12f, 0.18f, 1.50f, 0.12f);

        RestraintAnchorMapper.TargetLimbLayout layout = RestraintAnchorMapper.measureFromParts(
                Map.of("right_arm", rightArm, "left_arm", leftArm),
                Map.of("right_leg", rightLeg, "left_leg", leftLeg),
                ArmPoseArchetype.HANGING_VERTICAL
        );
        RestraintAnchorMapper.TargetLimbLayout.Measured measured =
                assertInstanceOf(RestraintAnchorMapper.TargetLimbLayout.Measured.class, layout);
        RestraintAnchorMapper.AnchorSlot.Anchored rightHand =
                assertInstanceOf(RestraintAnchorMapper.AnchorSlot.Anchored.class, measured.rightUpper());
        RestraintAnchorMapper.AnchorSlot.Anchored leftHand =
                assertInstanceOf(RestraintAnchorMapper.AnchorSlot.Anchored.class, measured.leftUpper());
        assertEquals(-0.26f, rightHand.pose().x(), 0.02f);
        assertEquals(0.26f, leftHand.pose().x(), 0.02f);
        assertEquals(1.055f, rightHand.pose().y(), 0.03f);
    }

    @Test
    void scanlineSweepClipsQuadsTopDownAndTracksRemainingBox() {
        MorphProportionMath.PartBounds headAabb = new MorphProportionMath.PartBounds(-0.25f, 0.00f, -0.25f, 0.25f, 0.80f, 0.25f);
        List<RegionVoxelCarveGrid.SamplePoint> headSamples = List.of(
                new RegionVoxelCarveGrid.SamplePoint(-0.15f, 0.10f, 0.0f, 0xFFFFFFFF),
                new RegionVoxelCarveGrid.SamplePoint(0.15f, 0.60f, 0.0f, 0xFFFFFFFF)
        );
        RegionVoxelCarveGrid.RegionCarveVolume headVol =
                RegionVoxelCarveGrid.build(headAabb, headSamples, 0xFFFFFFFF, RegionVoxelCarveGrid.DEFAULT_GRID_RES);

        dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning headMid = assertInstanceOf(
                dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning.class,
                dev.biosplice.domain.rig.RegionScanlineSweep.evaluate(
                        BodyRegion.HEAD,
                        dev.biosplice.domain.rig.RegionScanlineSweep.SpineOrientation.VERTICAL_STANDING,
                        headVol,
                        dev.biosplice.type.UnitInterval.ofClamped(0.5f),
                        0.008f
                )
        );
        assertEquals(dev.biosplice.domain.rig.RegionScanlineSweep.CarveDirection.TOP_TO_BOTTOM, headMid.direction());
        assertTrue(headMid.hasRemainingBox());
        assertEquals(headMid.fullBounds().minY() + (headMid.fullBounds().maxY() - headMid.fullBounds().minY()) * 0.5f, headMid.sweepCoord(), 1e-4f);
        assertEquals(0x00FFFFFF, headMid.proxyArgb() & 0x00FFFFFF);
        assertEquals(1, headMid.scanBands().size());
        assertInstanceOf(
                dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Inactive.class,
                dev.biosplice.domain.rig.RegionScanlineSweep.evaluate(
                        BodyRegion.HEAD,
                        dev.biosplice.domain.rig.RegionScanlineSweep.SpineOrientation.VERTICAL_STANDING,
                        headVol,
                        dev.biosplice.type.UnitInterval.ONE,
                        0.008f
                )
        );

        dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning quadHead = assertInstanceOf(
                dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning.class,
                dev.biosplice.domain.rig.RegionScanlineSweep.evaluate(
                        BodyRegion.HEAD,
                        dev.biosplice.domain.rig.RegionScanlineSweep.SpineOrientation.HORIZONTAL_FORWARD,
                        headVol,
                        dev.biosplice.type.UnitInterval.ofClamped(0.5f),
                        0.008f
                )
        );
        assertEquals(dev.biosplice.domain.rig.RegionScanlineSweep.CarveDirection.FRONT_TO_BACK, quadHead.direction());

        dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning legMid = assertInstanceOf(
                dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning.class,
                dev.biosplice.domain.rig.RegionScanlineSweep.evaluate(
                        BodyRegion.LEFT_LEG,
                        dev.biosplice.domain.rig.RegionScanlineSweep.SpineOrientation.VERTICAL_STANDING,
                        headVol,
                        dev.biosplice.type.UnitInterval.ofClamped(0.25f),
                        0.008f
                )
        );
        assertEquals(dev.biosplice.domain.rig.RegionScanlineSweep.CarveDirection.BOTTOM_TO_TOP, legMid.direction());
        assertEquals(headMid.fullBounds().maxY() - (headMid.fullBounds().maxY() - headMid.fullBounds().minY()) * 0.25f, legMid.sweepCoord(), 1e-4f);

        dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning torsoMid = assertInstanceOf(
                dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning.class,
                dev.biosplice.domain.rig.RegionScanlineSweep.evaluate(
                        BodyRegion.TORSO,
                        dev.biosplice.domain.rig.RegionScanlineSweep.SpineOrientation.VERTICAL_STANDING,
                        headVol,
                        dev.biosplice.type.UnitInterval.ofClamped(0.5f),
                        0.008f
                )
        );
        assertEquals(dev.biosplice.domain.rig.RegionScanlineSweep.CarveDirection.BOTTOM_TO_TOP, torsoMid.direction());
        assertFalse(torsoMid.remainingBoxes().isEmpty());
        assertEquals(1, torsoMid.scanBands().size());
        for (var box : torsoMid.remainingBoxes()) {
            assertTrue(box.bounds().minX() >= torsoMid.fullBounds().minX() - 1e-4f);
            assertTrue(box.bounds().maxX() <= torsoMid.fullBounds().maxX() + 1e-4f);
            assertTrue(box.bounds().minY() >= torsoMid.fullBounds().minY() - 1e-4f);
            assertTrue(box.bounds().maxY() <= torsoMid.sweepCoord() + 1e-4f);
            assertTrue(box.bounds().minZ() >= torsoMid.fullBounds().minZ() - 1e-4f);
            assertTrue(box.bounds().maxZ() <= torsoMid.fullBounds().maxZ() + 1e-4f);
        }

        dev.biosplice.domain.rig.RegionScanlineSweep.VertexSample v0 = new dev.biosplice.domain.rig.RegionScanlineSweep.VertexSample(0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
        dev.biosplice.domain.rig.RegionScanlineSweep.VertexSample v1 = new dev.biosplice.domain.rig.RegionScanlineSweep.VertexSample(1.0f, 0.0f, 0.0f, 1.0f, 0.0f);
        dev.biosplice.domain.rig.RegionScanlineSweep.VertexSample v2 = new dev.biosplice.domain.rig.RegionScanlineSweep.VertexSample(1.0f, 1.0f, 0.0f, 1.0f, 1.0f);
        dev.biosplice.domain.rig.RegionScanlineSweep.VertexSample v3 = new dev.biosplice.domain.rig.RegionScanlineSweep.VertexSample(0.0f, 1.0f, 0.0f, 0.0f, 1.0f);

        assertInstanceOf(
                dev.biosplice.domain.rig.RegionScanlineSweep.ClipResult.Culled.class,
                dev.biosplice.domain.rig.RegionScanlineSweep.clipQuadAbovePlane(v0, v1, v2, v3, -0.1f)
        );
        dev.biosplice.domain.rig.RegionScanlineSweep.ClipResult.SingleQuad clipped = assertInstanceOf(
                dev.biosplice.domain.rig.RegionScanlineSweep.ClipResult.SingleQuad.class,
                dev.biosplice.domain.rig.RegionScanlineSweep.clipQuadAbovePlane(v0, v1, v2, v3, 0.4f)
        );
        assertEquals(0.4f, clipped.v0().y(), 1e-4f);
        assertEquals(0.4f, clipped.v0().v(), 1e-4f);
        assertEquals(0.4f, clipped.v3().y(), 1e-4f);
        assertEquals(0.4f, clipped.v3().v(), 1e-4f);

        dev.biosplice.domain.rig.RegionScanlineSweep.VertexSample d0 = new dev.biosplice.domain.rig.RegionScanlineSweep.VertexSample(0.5f, 0.0f, 0.0f, 0.5f, 0.0f);
        dev.biosplice.domain.rig.RegionScanlineSweep.VertexSample d1 = new dev.biosplice.domain.rig.RegionScanlineSweep.VertexSample(1.0f, 0.5f, 0.0f, 1.0f, 0.5f);
        dev.biosplice.domain.rig.RegionScanlineSweep.VertexSample d2 = new dev.biosplice.domain.rig.RegionScanlineSweep.VertexSample(0.5f, 1.0f, 0.0f, 0.5f, 1.0f);
        dev.biosplice.domain.rig.RegionScanlineSweep.VertexSample d3 = new dev.biosplice.domain.rig.RegionScanlineSweep.VertexSample(0.0f, 0.5f, 0.0f, 0.0f, 0.5f);
        assertInstanceOf(
                dev.biosplice.domain.rig.RegionScanlineSweep.ClipResult.SplitPentagon.class,
                dev.biosplice.domain.rig.RegionScanlineSweep.clipQuadAbovePlane(d0, d1, d2, d3, 0.75f)
        );
    }

    @Test
    void planarZeroThicknessLimbProducesPaddedVoxelGridAndSmoothSweep() {
        MorphProportionMath.PartBounds planarLegBounds = new MorphProportionMath.PartBounds(
                0.125f, 0.70f, -0.0625f,
                0.125f, 1.64f, 0.0625f
        );
        List<dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint> samples = List.of(
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(0.125f, 0.75f, 0.0f, 0xFF1A1822),
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(0.125f, 1.20f, 0.0f, 0xFF1A1822),
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(0.125f, 1.60f, 0.0f, 0xFF1A1822)
        );
        dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid grid = assertInstanceOf(
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid.class,
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.build(planarLegBounds, samples, 0xFF1A1822, 4)
        );
        assertEquals(0.04f, grid.maxX() - grid.minX(), 1e-4f);
        assertEquals(0.125f, (grid.minX() + grid.maxX()) * 0.5f, 1e-4f);
        assertEquals(0.70f, grid.minY(), 1e-4f);
        assertEquals(1.64f, grid.maxY(), 1e-4f);

        dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning legScan = assertInstanceOf(
                dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning.class,
                dev.biosplice.domain.rig.RegionScanlineSweep.evaluate(
                        BodyRegion.LEFT_LEG,
                        dev.biosplice.domain.rig.RegionScanlineSweep.SpineOrientation.VERTICAL_STANDING,
                        grid,
                        dev.biosplice.type.UnitInterval.ofClamped(0.5f),
                        0.008f
                )
        );
        assertFalse(legScan.remainingBoxes().isEmpty());
        for (var box : legScan.remainingBoxes()) {
            assertEquals(0.04f, box.bounds().maxX() - box.bounds().minX(), 1e-4f);
            assertTrue(box.bounds().maxY() <= legScan.sweepCoord() + 1e-4f);
        }
    }

    @Test
    void flaredTorsoSlabsFollowCrossSectionAndStaggerInward() {
        MorphProportionMath.PartBounds skirtBounds = new MorphProportionMath.PartBounds(
                -0.48f, 0.10f, -0.46f,
                0.48f, 0.78f, 0.46f
        );
        List<dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint> samples = List.of(
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(-0.12f, 0.14f, -0.06f, 0xFF201824),
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(0.12f, 0.14f, 0.06f, 0xFF201824),
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(-0.48f, 0.74f, -0.46f, 0xFFC84B6E),
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(0.48f, 0.74f, 0.46f, 0xFFC84B6E)
        );
        dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid grid = assertInstanceOf(
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid.class,
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.build(skirtBounds, samples, 0xFFC84B6E, 4)
        );
        dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabGeometry.SteppedSlabs stepped = assertInstanceOf(
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabGeometry.SteppedSlabs.class,
                grid.slabGeometry()
        );
        assertEquals(4, stepped.slabs().size());
        dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabBounds topSlab = stepped.slabs().getFirst();
        dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabBounds bottomSlab = stepped.slabs().getLast();
        assertTrue((bottomSlab.maxX() - bottomSlab.minX()) > (topSlab.maxX() - topSlab.minX()) * 2.0f);

        dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning mid = assertInstanceOf(
                dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning.class,
                dev.biosplice.domain.rig.RegionScanlineSweep.evaluate(
                        BodyRegion.TORSO,
                        dev.biosplice.domain.rig.RegionScanlineSweep.SpineOrientation.VERTICAL_STANDING,
                        grid,
                        dev.biosplice.type.UnitInterval.ofClamped(0.45f),
                        0.008f
                )
        );
        assertEquals(dev.biosplice.domain.rig.RegionScanlineSweep.CarveDirection.BOTTOM_TO_TOP, mid.direction());
        assertEquals(3, mid.remainingBoxes().size());
        assertEquals(topSlab.maxX(), mid.remainingBoxes().getFirst().bounds().maxX(), 1e-4f);
        assertEquals(mid.sweepCoord(), mid.remainingBoxes().getLast().bounds().maxY(), 1e-4f);
    }

    @Test
    void regionRenderOwnerNeverDoubleRendersAcrossAllSubPhasesAndVolumes() {
        MorphProportionMath.PartBounds bounds = new MorphProportionMath.PartBounds(
                -0.25f, 0.0f, -0.125f,
                0.25f, 0.75f, 0.125f
        );
        List<dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint> samples = List.of(
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(-0.20f, 0.10f, -0.10f, 0xFF335577),
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(0.20f, 0.70f, 0.10f, 0xFF335577)
        );
        dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume grid =
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.build(bounds, samples, 0xFF335577, 4);
        dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume unavailable =
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.Unavailable.INSTANCE;

        BodyRegion[] regions = {
                BodyRegion.LEFT_LEG, BodyRegion.RIGHT_LEG,
                BodyRegion.LEFT_ARM, BodyRegion.RIGHT_ARM,
                BodyRegion.TORSO, BodyRegion.HEAD
        };
        FiguraStagedAnimationPlan.AvatarVisualGeometry geom = FiguraStagedAnimationPlan.AvatarVisualGeometry.UNMEASURED;
        FiguraStagedAnimationPlan.RegionHierarchyGates gates = new FiguraStagedAnimationPlan.RegionHierarchyGates(
                FiguraStagedAnimationPlan.ParentRegionGate.Independent.INSTANCE,
                FiguraStagedAnimationPlan.ParentRegionGate.Independent.INSTANCE,
                FiguraStagedAnimationPlan.ParentRegionGate.Independent.INSTANCE,
                FiguraStagedAnimationPlan.ParentRegionGate.Independent.INSTANCE,
                FiguraStagedAnimationPlan.ParentRegionGate.Independent.INSTANCE,
                FiguraStagedAnimationPlan.ParentRegionGate.Independent.INSTANCE
        );

        for (BodyRegion region : regions) {
            for (int step = 0; step <= 100; step++) {
                float p = step / 100.0f;
                StageProgresses sp = StageProgresses.ofClamped(p, p, p, p, p, p, p);
                FiguraStagedAnimationPlan.RegionMorphSubPhase subPhase =
                        FiguraStagedAnimationPlan.evaluateCoreSubPhase(region, sp, geom, true, true, gates);

                FiguraStagedAnimationPlan.RegionRenderOwner unmappedWithGrid =
                        FiguraStagedAnimationPlan.evaluateRegionRenderOwner(false, subPhase, grid);
                assertFalse(unmappedWithGrid.hasProxyShell());
                if (subPhase instanceof FiguraStagedAnimationPlan.RegionMorphSubPhase.CarvingToMesh
                        || subPhase instanceof FiguraStagedAnimationPlan.RegionMorphSubPhase.Completed) {
                    assertInstanceOf(FiguraStagedAnimationPlan.RegionRenderOwner.Absorbed.class, unmappedWithGrid);
                    assertFalse(unmappedWithGrid.showsVanillaInner());
                    assertFalse(unmappedWithGrid.showsVanillaOuterLayer());
                } else {
                    assertInstanceOf(FiguraStagedAnimationPlan.RegionRenderOwner.VanillaUnpainted.class, unmappedWithGrid);
                    assertTrue(unmappedWithGrid.showsVanillaInner());
                    assertTrue(unmappedWithGrid.showsVanillaOuterLayer());
                }

                FiguraStagedAnimationPlan.RegionRenderOwner mappedWithGrid =
                        FiguraStagedAnimationPlan.evaluateRegionRenderOwner(true, subPhase, grid);
                assertFalse(mappedWithGrid.showsDirectionalOverlay() && mappedWithGrid.hasProxyShell());
                assertFalse(mappedWithGrid.showsVanillaInner() && mappedWithGrid.hasProxyShell());
                if (!(subPhase instanceof FiguraStagedAnimationPlan.RegionMorphSubPhase.Awaiting)) {
                    assertFalse(mappedWithGrid.showsVanillaOuterLayer());
                }

                FiguraStagedAnimationPlan.RegionRenderOwner mappedUnavailable =
                        FiguraStagedAnimationPlan.evaluateRegionRenderOwner(true, subPhase, unavailable);
                assertFalse(mappedUnavailable.showsDirectionalOverlay() && mappedUnavailable.hasProxyShell());
                assertFalse(mappedUnavailable.showsVanillaInner() && mappedUnavailable.hasProxyShell());
                if (subPhase instanceof FiguraStagedAnimationPlan.RegionMorphSubPhase.ResizingToBounds) {
                    assertInstanceOf(FiguraStagedAnimationPlan.RegionRenderOwner.VanillaWithOverlay.class, mappedUnavailable);
                    assertTrue(mappedUnavailable.showsVanillaInner());
                    assertTrue(mappedUnavailable.showsDirectionalOverlay());
                }
            }
        }
    }

    @Test
    void steppedSlabsNeverExpandOrInvertStaggerAndHandleEmptyInteriorBands() {
        MorphProportionMath.PartBounds skirtBounds = new MorphProportionMath.PartBounds(
                -0.48f, 0.10f, -0.46f,
                0.48f, 0.78f, 0.46f
        );
        List<dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint> sparseSamples = List.of(
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(-0.12f, 0.14f, -0.06f, 0xFF201824),
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(0.12f, 0.14f, 0.06f, 0xFF201824),
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(-0.48f, 0.74f, -0.46f, 0xFFC84B6E),
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(0.48f, 0.74f, 0.46f, 0xFFC84B6E)
        );
        dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid grid = assertInstanceOf(
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid.class,
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.build(skirtBounds, sparseSamples, 0xFFC84B6E, 4)
        );
        dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabGeometry.SteppedSlabs stepped = assertInstanceOf(
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabGeometry.SteppedSlabs.class,
                grid.slabGeometry()
        );
        for (dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabBounds slab : stepped.slabs()) {
            assertTrue(Float.isFinite(slab.minX()) && Float.isFinite(slab.maxX()));
            assertTrue(Float.isFinite(slab.minY()) && Float.isFinite(slab.maxY()));
            assertTrue(Float.isFinite(slab.minZ()) && Float.isFinite(slab.maxZ()));
            assertTrue(slab.maxX() >= slab.minX());
            assertTrue(slab.maxY() >= slab.minY());
            assertTrue(slab.maxZ() >= slab.minZ());
        }

        for (int step = 5; step <= 95; step += 10) {
            float p = step / 100.0f;
            dev.biosplice.domain.rig.RegionScanlineSweep.SweepState state =
                    dev.biosplice.domain.rig.RegionScanlineSweep.evaluate(
                            BodyRegion.TORSO,
                            dev.biosplice.domain.rig.RegionScanlineSweep.SpineOrientation.VERTICAL_STANDING,
                            grid,
                            dev.biosplice.type.UnitInterval.ofClamped(p),
                            0.008f
                    );
            if (state instanceof dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning scanning) {
                for (var rb : scanning.remainingBoxes()) {
                    assertTrue(rb.bounds().minX() >= grid.minX() - 1e-4f);
                    assertTrue(rb.bounds().maxX() <= grid.maxX() + 1e-4f);
                    assertTrue(rb.bounds().minY() >= grid.minY() - 1e-4f);
                    assertTrue(rb.bounds().maxY() <= grid.maxY() + 1e-4f);
                    assertTrue(rb.bounds().minZ() >= grid.minZ() - 1e-4f);
                    assertTrue(rb.bounds().maxZ() <= grid.maxZ() + 1e-4f);
                }
            }
        }

        dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning mid = assertInstanceOf(
                dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning.class,
                dev.biosplice.domain.rig.RegionScanlineSweep.evaluate(
                        BodyRegion.TORSO,
                        dev.biosplice.domain.rig.RegionScanlineSweep.SpineOrientation.VERTICAL_STANDING,
                        grid,
                        dev.biosplice.type.UnitInterval.ofClamped(0.45f),
                        0.008f
                )
        );
        dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabBounds topInitial = stepped.slabs().getFirst();
        var topRemaining = mid.remainingBoxes().getFirst().bounds();
        var clippedLowest = mid.remainingBoxes().getLast().bounds();
        assertEquals(topInitial.minX(), topRemaining.minX(), 1e-4f);
        assertEquals(topInitial.maxX(), topRemaining.maxX(), 1e-4f);
        assertEquals(topInitial.maxY(), topRemaining.maxY(), 1e-4f);
        assertEquals(mid.sweepCoord(), clippedLowest.maxY(), 1e-4f);
        assertTrue(clippedLowest.maxY() < stepped.slabs().getLast().minY());

        assertInstanceOf(
                dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Inactive.class,
                dev.biosplice.domain.rig.RegionScanlineSweep.evaluate(
                        BodyRegion.TORSO,
                        dev.biosplice.domain.rig.RegionScanlineSweep.SpineOrientation.VERTICAL_STANDING,
                        grid,
                        dev.biosplice.type.UnitInterval.ofClamped(1.0f),
                        0.008f
                )
        );
    }

    @Test
    void degenerateVolumeAndSlabInputsFailFastOrStayInactive() {
        assertThrows(IllegalArgumentException.class, () ->
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabBounds(Float.NaN, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f, 0xFFFFFFFF));
        assertThrows(IllegalArgumentException.class, () ->
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabBounds(0.0f, 0.0f, 0.0f, Float.POSITIVE_INFINITY, 1.0f, 1.0f, 0xFFFFFFFF));
        assertThrows(IllegalArgumentException.class, () ->
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabBounds(1.0f, 0.0f, 0.0f, 0.5f, 1.0f, 1.0f, 0xFFFFFFFF));
        assertThrows(IllegalArgumentException.class, () ->
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabBounds(0.0f, 1.0f, 0.0f, 1.0f, 0.5f, 1.0f, 0xFFFFFFFF));
        assertThrows(IllegalArgumentException.class, () ->
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabBounds(0.0f, 0.0f, 1.0f, 1.0f, 1.0f, 0.5f, 0xFFFFFFFF));

        dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabBounds validSlab =
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabBounds(0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f, 0xFFFFFFFF);
        assertThrows(IllegalArgumentException.class, () ->
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabGeometry.SteppedSlabs(List.of()));
        assertThrows(IllegalArgumentException.class, () ->
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabGeometry.SteppedSlabs(List.of(validSlab)));

        MorphProportionMath.PartBounds validBounds = new MorphProportionMath.PartBounds(0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f);
        List<dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint> validSamples = List.of(
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(0.5f, 0.5f, 0.5f, 0xFF112233)
        );
        dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid fallbackGrid = assertInstanceOf(
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid.class,
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.build(validBounds, List.of(), 0x00112233, 4)
        );
        assertEquals(0xFF112233, fallbackGrid.dominantArgb());
        assertInstanceOf(
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.Unavailable.class,
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.build(MorphProportionMath.PartBounds.EMPTY, validSamples, 0xFF112233, 4)
        );
        assertInstanceOf(
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.Unavailable.class,
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.build(validBounds, validSamples, 0xFF112233, 1)
        );
        MorphProportionMath.PartBounds zeroBounds = new MorphProportionMath.PartBounds(0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f);
        assertInstanceOf(
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.Unavailable.class,
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.build(zeroBounds, validSamples, 0xFF112233, 4)
        );

        assertInstanceOf(
                dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Inactive.class,
                dev.biosplice.domain.rig.RegionScanlineSweep.evaluate(
                        BodyRegion.TORSO,
                        dev.biosplice.domain.rig.RegionScanlineSweep.SpineOrientation.VERTICAL_STANDING,
                        dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.Unavailable.INSTANCE,
                        dev.biosplice.type.UnitInterval.ofClamped(0.5f),
                        0.008f
                )
        );

        dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabGeometry singleGeom =
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabGeometry.SingleBox(validSlab);
        assertThrows(IllegalArgumentException.class, () ->
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid(
                        0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f, 0, 2, 2, 0xFFFFFFFF, List.of(), singleGeom));
        assertThrows(IllegalArgumentException.class, () ->
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid(
                        0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f, 2, -1, 2, 0xFFFFFFFF, List.of(), singleGeom));
        assertThrows(IllegalArgumentException.class, () ->
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid(
                        0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f, 2, 2, 0, 0xFFFFFFFF, List.of(), singleGeom));

        dev.biosplice.domain.rig.RegionScanlineSweep.BoxBounds sampleBox =
                new dev.biosplice.domain.rig.RegionScanlineSweep.BoxBounds(0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f);
        java.util.ArrayList<dev.biosplice.domain.rig.RegionScanlineSweep.ColoredBox> mutableBoxes = new java.util.ArrayList<>();
        mutableBoxes.add(new dev.biosplice.domain.rig.RegionScanlineSweep.ColoredBox(sampleBox, 0xFF112233));
        java.util.ArrayList<dev.biosplice.domain.rig.RegionScanlineSweep.BoxBounds> mutableBands = new java.util.ArrayList<>();
        mutableBands.add(sampleBox);
        dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning scanning =
                new dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning(
                        dev.biosplice.domain.rig.RegionScanlineSweep.CarveDirection.ALL_FOUR_INWARD,
                        sampleBox,
                        mutableBoxes,
                        mutableBands,
                        0.5f,
                        0xFF112233,
                        dev.biosplice.type.UnitInterval.ofClamped(0.5f)
                );
        mutableBoxes.clear();
        mutableBands.clear();
        assertEquals(1, scanning.remainingBoxes().size());
        assertEquals(1, scanning.scanBands().size());
        assertThrows(UnsupportedOperationException.class, () -> scanning.remainingBoxes().clear());
    }

    @Test
    void collectResizeBoxesInterpolatesSteppedSlabsAndSingleBox() {
        MorphProportionMath.PartBounds skirtBounds = new MorphProportionMath.PartBounds(
                -0.48f, 0.10f, -0.46f,
                0.48f, 0.78f, 0.46f
        );
        List<dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint> samples = List.of(
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(-0.12f, 0.14f, -0.06f, 0xFF201824),
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(0.12f, 0.14f, 0.06f, 0xFF201824),
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(-0.48f, 0.74f, -0.46f, 0xFFC84B6E),
                new dev.biosplice.domain.rig.RegionVoxelCarveGrid.SamplePoint(0.48f, 0.74f, 0.46f, 0xFFC84B6E)
        );
        dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid grid = assertInstanceOf(
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid.class,
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.build(skirtBounds, samples, 0xFFC84B6E, 4)
        );
        dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabGeometry.SteppedSlabs stepped = assertInstanceOf(
                dev.biosplice.domain.rig.RegionVoxelCarveGrid.SlabGeometry.SteppedSlabs.class,
                grid.slabGeometry()
        );
        dev.biosplice.domain.rig.RegionScanlineSweep.BoxBounds vanillaStart =
                new dev.biosplice.domain.rig.RegionScanlineSweep.BoxBounds(-0.25f, 0.0f, -0.125f, 0.25f, 0.75f, 0.125f);

        java.util.ArrayList<dev.biosplice.domain.rig.RegionScanlineSweep.ColoredBox> torsoEnd = new java.util.ArrayList<>();
        dev.biosplice.domain.rig.RegionScanlineSweep.collectResizeBoxes(
                BodyRegion.TORSO, vanillaStart, dev.biosplice.type.UnitInterval.ofClamped(1.0f), grid, torsoEnd
        );
        assertEquals(stepped.slabs().size(), torsoEnd.size());
        for (int i = 0; i < stepped.slabs().size(); i++) {
            var slab = stepped.slabs().get(i);
            var box = torsoEnd.get(i).bounds();
            assertEquals(slab.minX(), box.minX(), 1e-4f);
            assertEquals(slab.maxX(), box.maxX(), 1e-4f);
            assertEquals(slab.minY(), box.minY(), 1e-4f);
            assertEquals(slab.maxY(), box.maxY(), 1e-4f);
            assertEquals(slab.minZ(), box.minZ(), 1e-4f);
            assertEquals(slab.maxZ(), box.maxZ(), 1e-4f);
        }

        java.util.ArrayList<dev.biosplice.domain.rig.RegionScanlineSweep.ColoredBox> torsoMid = new java.util.ArrayList<>();
        dev.biosplice.domain.rig.RegionScanlineSweep.collectResizeBoxes(
                BodyRegion.TORSO, vanillaStart, dev.biosplice.type.UnitInterval.ofClamped(0.5f), grid, torsoMid
        );
        assertEquals(stepped.slabs().size(), torsoMid.size());
        assertTrue(torsoMid.getLast().bounds().maxX() > vanillaStart.maxX());
        assertTrue(torsoMid.getLast().bounds().maxX() < stepped.slabs().getLast().maxX());

        java.util.ArrayList<dev.biosplice.domain.rig.RegionScanlineSweep.ColoredBox> legMid = new java.util.ArrayList<>();
        dev.biosplice.domain.rig.RegionScanlineSweep.collectResizeBoxes(
                BodyRegion.LEFT_LEG, vanillaStart, dev.biosplice.type.UnitInterval.ofClamped(0.5f), grid, legMid
        );
        assertEquals(1, legMid.size());
        assertEquals((vanillaStart.maxX() + grid.maxX()) * 0.5f, legMid.getFirst().bounds().maxX(), 1e-4f);

        FiguraStagedAnimationPlan.CoreRegionOwners owners = new FiguraStagedAnimationPlan.CoreRegionOwners(
                FiguraStagedAnimationPlan.RegionRenderOwner.VanillaWithOverlay.INSTANCE,
                FiguraStagedAnimationPlan.RegionRenderOwner.AvatarMeshOnly.INSTANCE,
                FiguraStagedAnimationPlan.RegionRenderOwner.VanillaUnpainted.INSTANCE,
                FiguraStagedAnimationPlan.RegionRenderOwner.VanillaWithOverlay.INSTANCE,
                new FiguraStagedAnimationPlan.RegionRenderOwner.ResizeProxy(dev.biosplice.type.UnitInterval.ofClamped(0.5f), grid),
                new FiguraStagedAnimationPlan.RegionRenderOwner.CarveProxyAndMesh(dev.biosplice.type.UnitInterval.ofClamped(0.5f), grid)
        );
        assertEquals(owners.leftLeg(), owners.forRegion(BodyRegion.LEFT_LEG));
        assertEquals(owners.rightLeg(), owners.forRegion(BodyRegion.RIGHT_LEG));
        assertEquals(owners.leftArm(), owners.forRegion(BodyRegion.LEFT_ARM));
        assertEquals(owners.rightArm(), owners.forRegion(BodyRegion.RIGHT_ARM));
        assertEquals(owners.torso(), owners.forRegion(BodyRegion.TORSO));
        assertEquals(owners.head(), owners.forRegion(BodyRegion.HEAD));
    }

    @Test
    void evaluateVanillaHiddenMaskHidesMappedRegionsDuringResizeProxy() {
        MorphProportionMath.PartBounds bounds = new MorphProportionMath.PartBounds(
                -0.25f, 0.0f, -0.125f,
                0.25f, 0.75f, 0.125f
        );
        List<RegionVoxelCarveGrid.SamplePoint> samples = List.of(
                new RegionVoxelCarveGrid.SamplePoint(-0.20f, 0.10f, -0.10f, 0xFF884466),
                new RegionVoxelCarveGrid.SamplePoint(0.20f, 0.70f, 0.10f, 0xFF884466)
        );
        RegionVoxelCarveGrid.RegionCarveVolume grid =
                RegionVoxelCarveGrid.build(bounds, samples, 0xFF884466, 4);
        RegionVoxelCarveGrid.AvatarCarveVolumes volumes = new RegionVoxelCarveGrid.AvatarCarveVolumes(
                grid,
                grid,
                RegionVoxelCarveGrid.RegionCarveVolume.Unavailable.INSTANCE,
                RegionVoxelCarveGrid.RegionCarveVolume.Unavailable.INSTANCE,
                grid,
                grid
        );
        StageProgresses resizeStage = StageProgresses.ofClamped(1.0f, 0.55f, 0.55f, 0.55f, 0.55f);
        FiguraStagedAnimationPlan.CoreRegionOwners ownersWithVolumes = FiguraStagedAnimationPlan.CoreRegionOwners.resolve(
                PartRegionMask.ALL_CORE,
                resizeStage,
                FiguraStagedAnimationPlan.AvatarVisualGeometry.UNMEASURED,
                true,
                true,
                FiguraStagedAnimationPlan.RegionHierarchyGates.ALL_INDEPENDENT,
                volumes
        );
        PartRegionMask hiddenWithVolumes = FiguraStagedAnimationPlan.evaluateVanillaHiddenMask(
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                false,
                ownersWithVolumes
        );
        assertTrue(hiddenWithVolumes.contains(BodyRegion.LEFT_LEG));
        assertTrue(hiddenWithVolumes.contains(BodyRegion.RIGHT_LEG));
        assertTrue(hiddenWithVolumes.contains(BodyRegion.TORSO));
        assertTrue(hiddenWithVolumes.contains(BodyRegion.HEAD));
        assertFalse(hiddenWithVolumes.contains(BodyRegion.LEFT_ARM));
        assertFalse(hiddenWithVolumes.contains(BodyRegion.RIGHT_ARM));

        FiguraStagedAnimationPlan.CoreRegionOwners ownersWithoutVolumes = FiguraStagedAnimationPlan.CoreRegionOwners.resolve(
                PartRegionMask.ALL_CORE,
                resizeStage,
                FiguraStagedAnimationPlan.AvatarVisualGeometry.UNMEASURED,
                true,
                true,
                FiguraStagedAnimationPlan.RegionHierarchyGates.ALL_INDEPENDENT,
                RegionVoxelCarveGrid.AvatarCarveVolumes.EMPTY
        );
        PartRegionMask hiddenWithoutVolumes = FiguraStagedAnimationPlan.evaluateVanillaHiddenMask(
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                false,
                ownersWithoutVolumes
        );
        assertFalse(hiddenWithoutVolumes.contains(BodyRegion.LEFT_LEG));
        assertFalse(hiddenWithoutVolumes.contains(BodyRegion.TORSO));
        assertFalse(hiddenWithoutVolumes.contains(BodyRegion.HEAD));

        PartRegionMask outerHiddenWithoutVolumes = FiguraStagedAnimationPlan.evaluateVanillaOuterHiddenMask(
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                false,
                ownersWithoutVolumes
        );
        assertTrue(outerHiddenWithoutVolumes.contains(BodyRegion.LEFT_LEG));
        assertTrue(outerHiddenWithoutVolumes.contains(BodyRegion.TORSO));
        assertTrue(outerHiddenWithoutVolumes.contains(BodyRegion.HEAD));

        PartRegionMask noArms = PartRegionMask.of(BodyRegion.LEFT_LEG, BodyRegion.RIGHT_LEG, BodyRegion.TORSO, BodyRegion.HEAD);
        StageProgresses armsDone = StageProgresses.ofClamped(1.0f, 1.0f, 0.0f, 0.0f, 0.0f);
        FiguraStagedAnimationPlan.CoreRegionOwners absorbedArmOwners = FiguraStagedAnimationPlan.CoreRegionOwners.resolve(
                noArms,
                armsDone,
                FiguraStagedAnimationPlan.AvatarVisualGeometry.UNMEASURED,
                true,
                true,
                FiguraStagedAnimationPlan.RegionHierarchyGates.ALL_INDEPENDENT,
                RegionVoxelCarveGrid.AvatarCarveVolumes.EMPTY
        );
        assertEquals(FiguraStagedAnimationPlan.RegionRenderOwner.Absorbed.INSTANCE, absorbedArmOwners.leftArm());
        assertEquals(FiguraStagedAnimationPlan.VanillaLayerVisibility.NONE, absorbedArmOwners.layerVisibility(BodyRegion.LEFT_ARM));
        assertTrue(absorbedArmOwners.vanillaHiddenMask().contains(BodyRegion.LEFT_ARM));
        assertTrue(absorbedArmOwners.vanillaOuterHiddenMask().contains(BodyRegion.LEFT_ARM));
    }

    @Test
    void contouredHeadResizeAndTopDownCarvePreserveSteppedSlabsContinuity() {
        MorphProportionMath.PartBounds falcoHeadBounds = new MorphProportionMath.PartBounds(
                -0.18f, -0.50f, -0.38f,
                0.18f, 0.08f, 0.23f
        );
        List<RegionVoxelCarveGrid.SamplePoint> headSamples = List.of(
                new RegionVoxelCarveGrid.SamplePoint(-0.10f, -0.46f, -0.12f, 0xFF1E3A8A),
                new RegionVoxelCarveGrid.SamplePoint(0.10f, -0.46f, 0.14f, 0xFF1E3A8A),
                new RegionVoxelCarveGrid.SamplePoint(-0.16f, -0.26f, -0.22f, 0xFFDC2626),
                new RegionVoxelCarveGrid.SamplePoint(0.16f, -0.26f, 0.20f, 0xFFDC2626),
                new RegionVoxelCarveGrid.SamplePoint(-0.15f, -0.08f, -0.38f, 0xFFEAB308),
                new RegionVoxelCarveGrid.SamplePoint(0.15f, -0.08f, 0.10f, 0xFFEAB308),
                new RegionVoxelCarveGrid.SamplePoint(-0.12f, 0.04f, -0.16f, 0xFFF8FAFC),
                new RegionVoxelCarveGrid.SamplePoint(0.12f, 0.04f, 0.12f, 0xFFF8FAFC)
        );
        int headRes = Math.min(6, RegionVoxelCarveGrid.DEFAULT_GRID_RES + 2);
        RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid grid = assertInstanceOf(
                RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid.class,
                RegionVoxelCarveGrid.build(falcoHeadBounds, headSamples, 0xFF1E3A8A, headRes)
        );
        RegionVoxelCarveGrid.SlabGeometry.SteppedSlabs stepped = assertInstanceOf(
                RegionVoxelCarveGrid.SlabGeometry.SteppedSlabs.class,
                grid.slabGeometry()
        );
        assertEquals(6, stepped.slabs().size());

        dev.biosplice.domain.rig.RegionScanlineSweep.BoxBounds vanillaHead =
                new dev.biosplice.domain.rig.RegionScanlineSweep.BoxBounds(-0.25f, -0.50f, -0.25f, 0.25f, 0.0f, 0.25f);
        java.util.ArrayList<dev.biosplice.domain.rig.RegionScanlineSweep.ColoredBox> resizedEnd = new java.util.ArrayList<>();
        dev.biosplice.domain.rig.RegionScanlineSweep.collectResizeBoxes(
                BodyRegion.HEAD, vanillaHead, dev.biosplice.type.UnitInterval.ONE, grid, resizedEnd
        );
        assertEquals(stepped.slabs().size(), resizedEnd.size());

        dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning carveStart = assertInstanceOf(
                dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning.class,
                dev.biosplice.domain.rig.RegionScanlineSweep.evaluate(
                        BodyRegion.HEAD,
                        dev.biosplice.domain.rig.RegionScanlineSweep.SpineOrientation.VERTICAL_STANDING,
                        grid,
                        dev.biosplice.type.UnitInterval.ZERO,
                        0.008f
                )
        );
        assertEquals(resizedEnd.size(), carveStart.remainingBoxes().size());
        for (int i = 0; i < resizedEnd.size(); i++) {
            var expected = resizedEnd.get(i).bounds();
            var actual = carveStart.remainingBoxes().get(i).bounds();
            assertEquals(expected.minX(), actual.minX(), 1e-5f);
            assertEquals(expected.minY(), actual.minY(), 1e-5f);
            assertEquals(expected.minZ(), actual.minZ(), 1e-5f);
            assertEquals(expected.maxX(), actual.maxX(), 1e-5f);
            assertEquals(expected.maxY(), actual.maxY(), 1e-5f);
            assertEquals(expected.maxZ(), actual.maxZ(), 1e-5f);
            assertEquals(resizedEnd.get(i).argb(), carveStart.remainingBoxes().get(i).argb());
        }

        dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning carveMid = assertInstanceOf(
                dev.biosplice.domain.rig.RegionScanlineSweep.SweepState.Scanning.class,
                dev.biosplice.domain.rig.RegionScanlineSweep.evaluate(
                        BodyRegion.HEAD,
                        dev.biosplice.domain.rig.RegionScanlineSweep.SpineOrientation.VERTICAL_STANDING,
                        grid,
                        dev.biosplice.type.UnitInterval.ofClamped(0.55f),
                        0.008f
                )
        );
        assertEquals(dev.biosplice.domain.rig.RegionScanlineSweep.CarveDirection.TOP_TO_BOTTOM, carveMid.direction());
        assertTrue(carveMid.remainingBoxes().size() < stepped.slabs().size());
        assertFalse(carveMid.remainingBoxes().isEmpty());
        assertEquals(carveMid.sweepCoord(), carveMid.remainingBoxes().getFirst().bounds().minY(), 1e-4f);
        assertEquals(stepped.slabs().getLast().maxY(), carveMid.remainingBoxes().getLast().bounds().maxY(), 1e-4f);
        assertTrue(carveMid.scanBands().getFirst().maxX() - carveMid.scanBands().getFirst().minX()
                < (falcoHeadBounds.maxX() - falcoHeadBounds.minX()) + 0.02f);
    }

    @Test
    void cuffCrossSectionBoundsHugSlimAnkleAndExcludeHolsterAndBootToe() {
        MorphProportionMath.PartBounds fullRightLeg = new MorphProportionMath.PartBounds(
                0.001f, 0.503f, -0.420f,
                0.314f, 1.504f, 0.148f
        );
        List<RegionVoxelCarveGrid.SamplePoint> legSamples = List.of(
                new RegionVoxelCarveGrid.SamplePoint(0.21f, 0.65f, -0.10f, 0xFF334155),
                new RegionVoxelCarveGrid.SamplePoint(0.31f, 0.85f, 0.14f, 0xFF334155),
                new RegionVoxelCarveGrid.SamplePoint(0.06f, 1.20f, -0.11f, 0xFF1D4ED8),
                new RegionVoxelCarveGrid.SamplePoint(0.18f, 1.22f, 0.05f, 0xFF1D4ED8),
                new RegionVoxelCarveGrid.SamplePoint(0.07f, 1.26f, -0.12f, 0xFF1D4ED8),
                new RegionVoxelCarveGrid.SamplePoint(0.19f, 1.28f, 0.05f, 0xFF1D4ED8),
                new RegionVoxelCarveGrid.SamplePoint(0.01f, 1.25f, -0.40f, 0x00000000),
                new RegionVoxelCarveGrid.SamplePoint(0.02f, 1.42f, -0.42f, 0xFF1E293B),
                new RegionVoxelCarveGrid.SamplePoint(0.23f, 1.48f, 0.08f, 0xFF1E293B)
        );
        MorphProportionMath.PartBounds cuffBounds = RegionVoxelCarveGrid.measureCuffCrossSectionBounds(
                fullRightLeg, legSamples, false, 24
        );
        assertEquals(fullRightLeg.minY(), cuffBounds.minY(), 1e-5f);
        assertEquals(fullRightLeg.maxY(), cuffBounds.maxY(), 1e-5f);
        assertEquals(0.06f, cuffBounds.minX(), 1e-4f);
        assertEquals(0.19f, cuffBounds.maxX(), 1e-4f);
        assertEquals(-0.12f, cuffBounds.minZ(), 1e-4f);
        assertEquals(0.05f, cuffBounds.maxZ(), 1e-4f);
        assertTrue(cuffBounds.sizeX() < fullRightLeg.sizeX() * 0.6f);
        assertTrue(cuffBounds.sizeZ() < fullRightLeg.sizeZ() * 0.4f);

        MorphProportionMath.PartBounds sparseFallback = RegionVoxelCarveGrid.measureCuffCrossSectionBounds(
                fullRightLeg, legSamples.subList(0, 2), false, 24
        );
        assertEquals(fullRightLeg, sparseFallback);
    }
}

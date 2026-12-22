package dev.biosplice;

import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.domain.rig.FiguraFeatureBfsPlan;
import dev.biosplice.domain.rig.FiguraNodeRole;
import dev.biosplice.domain.rig.FiguraStagedAnimationPlan;
import dev.biosplice.domain.rig.RigExecutionPolicy;
import dev.biosplice.morph.BfsPixelDiscovery;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.StageProgresses;
import org.jspecify.annotations.NullMarked;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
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

        PartRegionMask hiddenDuringGrowth = FiguraStagedAnimationPlan.evaluateVanillaHiddenMask(
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                PartRegionMask.ALL_CORE,
                outwardGrowing,
                false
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
        FiguraStagedAnimationPlan.PartVisualState.Emerging emerging =
                assertInstanceOf(FiguraStagedAnimationPlan.PartVisualState.Emerging.class, crossfadeState);
        assertTrue(emerging.alpha().value() > 0.1f && emerging.alpha().value() < 1.0f);

        StageProgresses torsoDone = StageProgresses.ofClamped(1.0f, 1.0f, 1.0f, 0.0f, 0.0f, 0.0f, 0.60f);
        PartRegionMask hiddenAfterTorso = FiguraStagedAnimationPlan.evaluateVanillaHiddenMask(
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                PartRegionMask.ALL_CORE,
                torsoDone,
                false
        );
        assertTrue(hiddenAfterTorso.contains(BodyRegion.TORSO));
        assertFalse(hiddenAfterTorso.contains(BodyRegion.HEAD));
    }

    @Test
    void limbsStayHiddenUntilVanillaHideThresholdThenEmergeWithoutOverlap() {
        FiguraNodeRole leftLeg = new FiguraNodeRole.CoreRegion(BodyRegion.LEFT_LEG);
        StageProgresses midLimbs = StageProgresses.ofClamped(1.0f, 0.85f, 0.0f, 0.0f, 0.0f, 0.0f, 0.25f);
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
        assertFalse(FiguraStagedAnimationPlan.evaluateVanillaHiddenMask(
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                PartRegionMask.ALL_CORE,
                midLimbs,
                false
        ).contains(BodyRegion.LEFT_LEG));

        StageProgresses handoffLimbs = StageProgresses.ofClamped(1.0f, 0.92f, 0.0f, 0.0f, 0.0f, 0.0f, 0.30f);
        assertInstanceOf(
                FiguraStagedAnimationPlan.PartVisualState.Emerging.class,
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
        assertTrue(FiguraStagedAnimationPlan.evaluateVanillaHiddenMask(
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                PartRegionMask.ALL_CORE,
                handoffLimbs,
                false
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
}

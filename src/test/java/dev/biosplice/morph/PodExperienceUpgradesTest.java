package dev.biosplice.morph;

import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.item.CreativeBioSwabItem;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PodExperienceUpgradesTest {

    private static MorphProportionMath.TargetProportions props(
            boolean valid,
            float headScale,
            float torsoScale,
            float armScale,
            float legScale,
            boolean hasHead,
            boolean hasTorso,
            boolean hasArms,
            boolean hasLegs,
            boolean hasTail,
            boolean hasHeadApp,
            boolean hasWings,
            boolean quad,
            boolean horiz
    ) {
        return new MorphProportionMath.TargetProportions(
                valid,
                headScale, headScale, headScale,
                torsoScale, torsoScale, torsoScale,
                armScale, armScale, armScale,
                legScale, legScale, legScale,
                1.5f, 2.0f,
                0.0f, 0.0f, 0.0f,
                hasHead, hasTorso, hasArms, hasLegs,
                hasTail, hasHeadApp, hasWings, quad,
                0.0f, 0.375f, 0.0f, horiz
        );
    }

    @Test
    void stageCommentaryCoversShrinkingArmsGrowingWingsAndTail() {
        MorphProportionMath.TargetProportions smallArms = props(true, 1.0f, 1.0f, 0.55f, 1.0f, true, true, true, true, true, false, true, false, false);
        StageCommentary.SubjectProportions targetProps = StageCommentary.SubjectProportions.fromMeasured(smallArms);
        StageCommentary.FeatureProfile targetFeatures = StageCommentary.FeatureProfile.from(targetProps, false);
        StageCommentary.TransitionSnapshot armsSnap = new StageCommentary.TransitionSnapshot(
                TransformStage.LIMBS, MorphPhase.PARTIAL_MORPH, 0.25f, 140,
                "Alex", 0.7f, MorphTopology.STANDARD_BIPED,
                StageCommentary.SubjectProportions.HUMAN, targetProps,
                StageCommentary.FeatureProfile.NONE, targetFeatures
        );
        StageCommentary.Line armsLine = assertInstanceOf(StageCommentary.Line.class, StageCommentary.resolve(armsSnap));
        assertEquals("[Pod]: Shrinking the arms of Alex", armsLine.text());

        StageCommentary.TransitionSnapshot wingsSnap = new StageCommentary.TransitionSnapshot(
                TransformStage.BODY_FEATURES, MorphPhase.PARTIAL_MORPH, 0.20f, 100,
                "Alex", 0.7f, MorphTopology.STANDARD_BIPED,
                StageCommentary.SubjectProportions.HUMAN, targetProps,
                StageCommentary.FeatureProfile.NONE, targetFeatures
        );
        StageCommentary.Line wingsLine = assertInstanceOf(StageCommentary.Line.class, StageCommentary.resolve(wingsSnap));
        assertEquals("[Pod]: Growing wings on Alex", wingsLine.text());

        StageCommentary.TransitionSnapshot tailSnap = new StageCommentary.TransitionSnapshot(
                TransformStage.BODY_FEATURES, MorphPhase.PARTIAL_MORPH, 0.75f, 100,
                "Alex", 0.7f, MorphTopology.STANDARD_BIPED,
                StageCommentary.SubjectProportions.HUMAN, targetProps,
                StageCommentary.FeatureProfile.NONE, targetFeatures
        );
        StageCommentary.Line tailLine = assertInstanceOf(StageCommentary.Line.class, StageCommentary.resolve(tailSnap));
        assertEquals("[Pod]: Growing tail on Alex", tailLine.text());
    }

    @Test
    void stageCommentaryCoversLimblessAndFusedHeadSlime() {
        MorphTopology slimeTopology = MorphTopology.classify("slime", MorphProportionMath.TargetProportions.IDENTITY, false, true, true);
        StageCommentary.TransitionSnapshot limbsSecondHalf = new StageCommentary.TransitionSnapshot(
                TransformStage.LIMBS, MorphPhase.PARTIAL_MORPH, 0.70f, 210,
                "Steve", 0.8f, slimeTopology,
                StageCommentary.SubjectProportions.HUMAN, StageCommentary.SubjectProportions.UNMEASURED,
                StageCommentary.FeatureProfile.NONE, StageCommentary.FeatureProfile.NONE
        );
        StageCommentary.Line legsLine = assertInstanceOf(StageCommentary.Line.class, StageCommentary.resolve(limbsSecondHalf));
        assertEquals("[Pod]: Deforming the legs of Steve", legsLine.text());

        StageCommentary.TransitionSnapshot headEarly = new StageCommentary.TransitionSnapshot(
                TransformStage.HEAD, MorphPhase.PARTIAL_MORPH, 0.20f, 120,
                "Steve", 0.8f, slimeTopology,
                StageCommentary.SubjectProportions.HUMAN, StageCommentary.SubjectProportions.UNMEASURED,
                StageCommentary.FeatureProfile.NONE, StageCommentary.FeatureProfile.NONE
        );
        StageCommentary.Line deformHead = assertInstanceOf(StageCommentary.Line.class, StageCommentary.resolve(headEarly));
        assertEquals("[Pod]: Deforming the head of Steve", deformHead.text());

        StageCommentary.TransitionSnapshot headLate = new StageCommentary.TransitionSnapshot(
                TransformStage.HEAD, MorphPhase.PARTIAL_MORPH, 0.70f, 120,
                "Steve", 0.8f, slimeTopology,
                StageCommentary.SubjectProportions.HUMAN, StageCommentary.SubjectProportions.UNMEASURED,
                StageCommentary.FeatureProfile.NONE, StageCommentary.FeatureProfile.NONE
        );
        StageCommentary.Line fuseHead = assertInstanceOf(StageCommentary.Line.class, StageCommentary.resolve(headLate));
        assertEquals("[Pod]: Fusing the cranium of Steve", fuseHead.text());
    }

    @Test
    void stageCommentaryGatesSecondaryCuesAtHighSpeedAndFallsBackSafely() {
        MorphTopology slimeTopology = MorphTopology.classify("slime", MorphProportionMath.TargetProportions.IDENTITY, false, true, true);
        StageCommentary.TransitionSnapshot fastLimbs = new StageCommentary.TransitionSnapshot(
                TransformStage.LIMBS, MorphPhase.PARTIAL_MORPH, 0.80f, 45,
                "Steve", 1.0f, slimeTopology,
                StageCommentary.SubjectProportions.HUMAN, StageCommentary.SubjectProportions.UNMEASURED,
                StageCommentary.FeatureProfile.NONE, StageCommentary.FeatureProfile.NONE
        );
        StageCommentary.Line singleLimb = assertInstanceOf(StageCommentary.Line.class, StageCommentary.resolve(fastLimbs));
        assertEquals("[Pod]: Deforming the limbs of Steve", singleLimb.text());

        MorphProportionMath.TargetProportions invalidProps = props(false, 0.2f, 0.2f, 0.2f, 0.2f, true, true, true, true, false, false, false, false, false);
        StageCommentary.SubjectProportions invalidWrapped = StageCommentary.SubjectProportions.fromMeasured(invalidProps);
        assertEquals(StageCommentary.SubjectProportions.UNMEASURED, invalidWrapped);
        StageCommentary.TransitionSnapshot fallbackSnap = new StageCommentary.TransitionSnapshot(
                TransformStage.LIMBS, MorphPhase.PARTIAL_MORPH, 0.20f, 140,
                "Pikachu", 1.0f, MorphTopology.STANDARD_BIPED,
                StageCommentary.SubjectProportions.HUMAN, invalidWrapped,
                StageCommentary.FeatureProfile.NONE, StageCommentary.FeatureProfile.NONE
        );
        StageCommentary.Line fallbackLine = assertInstanceOf(StageCommentary.Line.class, StageCommentary.resolve(fallbackSnap));
        assertEquals("[Pod]: Restructuring the arms of Pikachu", fallbackLine.text());
    }

    @Test
    void craniumVisionCueRespectsStageCouplingAndComfortMode() {
        assertEquals(CraniumVisionCue.NONE, CraniumVisionCue.evaluate(
                MorphPhase.PARTIAL_MORPH, TransformStage.TORSO, 0.5f,
                MorphTopology.HeadCoupling.SEPARATE_HEAD, 0x22D3EE, true, false));

        assertEquals(CraniumVisionCue.NONE, CraniumVisionCue.evaluate(
                MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.5f,
                MorphTopology.HeadCoupling.FUSED_INTO_TORSO, 0x22D3EE, true, true));

        CraniumVisionCue.EdgeVignette separate = assertInstanceOf(CraniumVisionCue.EdgeVignette.class,
                CraniumVisionCue.evaluate(MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.5f,
                        MorphTopology.HeadCoupling.SEPARATE_HEAD, 0x22D3EE, true, false));
        CraniumVisionCue.EdgeVignette fused = assertInstanceOf(CraniumVisionCue.EdgeVignette.class,
                CraniumVisionCue.evaluate(MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.5f,
                        MorphTopology.HeadCoupling.FUSED_INTO_TORSO, 0x22D3EE, true, false));

        assertTrue(fused.alpha() > separate.alpha());
        assertTrue(fused.thicknessPx() > separate.thicknessPx());
    }

    @Test
    void acousticPlanDeduplicatesWorldCuesAndKeepsHeartbeatSubjectOnly() {
        List<AcousticPlan.WorldCue> scaleCues = AcousticPlan.evaluateWorldTick(
                TransformStage.SCALE, TransformStage.LOCKING, MorphPhase.INJECTING,
                28, true, false, false, false, false
        );
        assertEquals(2, scaleCues.size());
        assertEquals(AcousticPlan.WorldSound.BREWING_STAND_BREW, scaleCues.get(0).sound());
        assertEquals(AcousticPlan.WorldSound.BUBBLE_COLUMN, scaleCues.get(1).sound());

        Optional<AcousticPlan.SubjectCue> hb = AcousticPlan.evaluateClientHeartbeat(
                MorphPhase.INJECTING, TransformStage.SCALE, 0.0f, 0.1f, 28, true
        );
        assertTrue(hb.isPresent());
        assertTrue(AcousticPlan.evaluateClientHeartbeat(
                MorphPhase.INJECTING, TransformStage.SCALE, 0.0f, 0.1f, 28, false
        ).isEmpty());
        assertTrue(AcousticPlan.evaluateClientHeartbeat(
                MorphPhase.STABILIZING, TransformStage.FINALIZE, 1.0f, 0.95f, 28, true
        ).isEmpty());
    }

    @Test
    void acclimationStateTicksAndDecaysCameraSettleCleanly() {
        AcclimationState state = AcclimationState.start("wolf", "Wolf");
        assertTrue(state.isActive());
        float initialOffset = state.cameraSettleOffsetFov(0.0f, 0.35f, true);
        assertTrue(initialOffset > 0.5f);
        assertEquals(0.0f, state.cameraSettleOffsetFov(0.0f, 0.0f, true));
        assertEquals(0.0f, state.cameraSettleOffsetFov(0.0f, 0.35f, false));

        for (int i = 0; i < AcclimationState.CAMERA_SETTLE_TICKS; i++) {
            state = state.tick();
        }
        assertEquals(0.0f, state.cameraSettleOffsetFov(0.0f, 0.35f, true));
        assertTrue(state.isActive());

        BioSpliceConfig cfg = new BioSpliceConfig();
        cfg.applyPreset(BioSpliceConfig.Preset.COMFORT);
        assertFalse(cfg.enableVisionTransitions);
        assertFalse(cfg.enableAcclimationEffect);
        assertTrue(cfg.enablePodCommentary);
        assertTrue(cfg.enablePodAcoustics);
    }

    @Test
    void creativeBioSwabCyclesModesAndResolvesLifeStages() {
        CreativeBioSwabItem.SwabMode mode = CreativeBioSwabItem.SwabMode.ADULT;
        assertEquals(DnaLifeStage.ADULT, mode.resolveStageFor(true));

        mode = mode.next();
        assertEquals(CreativeBioSwabItem.SwabMode.BABY, mode);
        assertEquals(DnaLifeStage.BABY, mode.resolveStageFor(true));
        assertEquals(DnaLifeStage.ADULT, mode.resolveStageFor(false));

        mode = mode.next();
        assertEquals(CreativeBioSwabItem.SwabMode.BABY_PERMANENT, mode);
        assertEquals(DnaLifeStage.BABY_LOCKED, mode.resolveStageFor(true));
        assertEquals(DnaLifeStage.ADULT, mode.resolveStageFor(false));

        assertEquals(CreativeBioSwabItem.SwabMode.ADULT, mode.next());
        assertEquals(CreativeBioSwabItem.SwabMode.BABY_PERMANENT,
                CreativeBioSwabItem.SwabMode.fromWireId(CreativeBioSwabItem.SwabMode.BABY_PERMANENT.wireId()));
    }

    @Test
    void podCameraCinematicsHandlesHelmetLockDollyZoomEyeShiftAndComfortMode() {
        PodCameraCinematics.CameraSample locked = PodCameraCinematics.evaluateTransformCamera(
                MorphPhase.LOCKING, TransformStage.LOCKING,
                0.0f, 0.0f, 1.0f, 0.0f,
                0.5f, false, 15.0f, 1.0f, false
        );
        assertTrue(locked.fovOffsetDeg() < -3.0f);
        assertTrue(locked.eyeHeightOffsetBlocks() < 0.0f);

        PodCameraCinematics.CameraSample smallMob = PodCameraCinematics.evaluateTransformCamera(
                MorphPhase.PARTIAL_MORPH, TransformStage.SCALE,
                1.0f, 0.0f, 1.0f, 0.2f,
                0.4f, false, 40.0f, 1.0f, false
        );
        PodCameraCinematics.CameraSample largeMob = PodCameraCinematics.evaluateTransformCamera(
                MorphPhase.PARTIAL_MORPH, TransformStage.SCALE,
                1.0f, 0.0f, 1.0f, 0.2f,
                2.2f, false, 40.0f, 1.0f, false
        );
        assertTrue(smallMob.fovOffsetDeg() > largeMob.fovOffsetDeg());
        assertTrue(smallMob.eyeHeightOffsetBlocks() < largeMob.eyeHeightOffsetBlocks());

        PodCameraCinematics.CameraSample quadSpine = PodCameraCinematics.evaluateTransformCamera(
                MorphPhase.PARTIAL_MORPH, TransformStage.TORSO,
                1.0f, 1.0f, 1.0f, 0.5f,
                1.0f, true, 60.0f, 1.0f, false
        );
        PodCameraCinematics.CameraSample bipedSpine = PodCameraCinematics.evaluateTransformCamera(
                MorphPhase.PARTIAL_MORPH, TransformStage.TORSO,
                1.0f, 1.0f, 1.0f, 0.5f,
                1.0f, false, 60.0f, 1.0f, false
        );
        assertTrue(quadSpine.eyeHeightOffsetBlocks() < bipedSpine.eyeHeightOffsetBlocks());

        PodCameraCinematics.CameraSample comfort = PodCameraCinematics.evaluateTransformCamera(
                MorphPhase.PARTIAL_MORPH, TransformStage.HEAD,
                1.0f, 1.0f, 1.0f, 0.8f,
                0.5f, true, 80.0f, 1.0f, true
        );
        assertTrue(comfort.isNeutral());
    }

    @Test
    void craniumSensoryVisionClassifiesSpeciesAndBlendsPastHalfway() {
        assertEquals(CraniumVisionCue.SensoryProfile.COMPOUND_HEX,
                CraniumVisionCue.SensoryProfile.classify("bee", "minecraft:bee"));
        assertEquals(CraniumVisionCue.SensoryProfile.THERMAL_AMBER,
                CraniumVisionCue.SensoryProfile.classify("blaze", "minecraft:blaze"));
        assertEquals(CraniumVisionCue.SensoryProfile.THERMAL_AMBER,
                CraniumVisionCue.SensoryProfile.classify("flareon", "cobblemon:flareon"));
        assertEquals(CraniumVisionCue.SensoryProfile.AQUATIC_CLARITY,
                CraniumVisionCue.SensoryProfile.classify("squid", "minecraft:squid"));
        assertEquals(CraniumVisionCue.SensoryProfile.NOCTURNAL_LOWLIGHT,
                CraniumVisionCue.SensoryProfile.classify("bat", "minecraft:bat"));
        assertEquals(CraniumVisionCue.SensoryProfile.DEFAULT,
                CraniumVisionCue.SensoryProfile.classify("villager", "minecraft:villager"));

        CraniumVisionCue.SensoryVignette early = assertInstanceOf(CraniumVisionCue.SensoryVignette.class,
                CraniumVisionCue.evaluateSensory(
                        MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.35f,
                        MorphTopology.HeadCoupling.SEPARATE_HEAD, "bee", "minecraft:bee",
                        0x22D3EE, true, false
                ));
        assertEquals(0.0f, early.sensoryBlend());

        CraniumVisionCue.SensoryVignette late = assertInstanceOf(CraniumVisionCue.SensoryVignette.class,
                CraniumVisionCue.evaluateSensory(
                        MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.85f,
                        MorphTopology.HeadCoupling.SEPARATE_HEAD, "bee", "minecraft:bee",
                        0x22D3EE, true, false
                ));
        assertEquals(CraniumVisionCue.SensoryProfile.COMPOUND_HEX, late.profile());
        assertTrue(late.sensoryBlend() > 0.65f);
        assertTrue(late.thicknessPx() > early.thicknessPx());
    }

    @Test
    void firstPersonHandPlanHandlesLimblessWingsFinsAndClaws() {
        FirstPersonHandPlan.HandPreviewState blazeLate = FirstPersonHandPlan.evaluate(
                MorphPhase.PARTIAL_MORPH, 0.95f, 0.8f, 0.8f,
                MorphProportionMath.TargetProportions.IDENTITY, RigAnatomy.STANDARD_BIPED, "blaze", false, 40
        );
        assertInstanceOf(FirstPersonHandPlan.HandMorphStyle.DissolveLimbless.class, blazeLate.style());
        assertTrue(blazeLate.isCompletelyHidden());

        FirstPersonHandPlan.HandPreviewState parrot = FirstPersonHandPlan.evaluate(
                MorphPhase.PARTIAL_MORPH, 0.75f, 0.4f, 0.5f,
                MorphProportionMath.TargetProportions.IDENTITY, RigAnatomy.STANDARD_BIPED, "parrot", false, 20
        );
        assertInstanceOf(FirstPersonHandPlan.HandMorphStyle.SproutWing.class, parrot.style());
        assertTrue(parrot.featureGrowth() > 0.5f);
        assertFalse(parrot.isCompletelyHidden());

        FirstPersonHandPlan.HandPreviewState dolphin = FirstPersonHandPlan.evaluate(
                MorphPhase.PARTIAL_MORPH, 0.75f, 0.4f, 0.5f,
                MorphProportionMath.TargetProportions.IDENTITY, RigAnatomy.STANDARD_BIPED, "dolphin", false, 20
        );
        assertInstanceOf(FirstPersonHandPlan.HandMorphStyle.SproutFin.class, dolphin.style());

        FirstPersonHandPlan.HandPreviewState flareon = FirstPersonHandPlan.evaluate(
                MorphPhase.PARTIAL_MORPH, 0.75f, 0.4f, 0.5f,
                MorphProportionMath.TargetProportions.IDENTITY, RigAnatomy.STANDARD_BIPED, "flareon", false, 20
        );
        assertInstanceOf(FirstPersonHandPlan.HandMorphStyle.SproutClaws.class, flareon.style());
        assertTrue(flareon.pitchDeg() < 0.0f);
    }

    @Test
    void chamberCondensationThickensInTorsoAndPurgesInStabilizing() {
        ChamberCondensation.CondensationSample locking = ChamberCondensation.evaluate(
                MorphPhase.LOCKING, TransformStage.LOCKING, 0.0f, 0.0f, 0x22D3EE
        );
        ChamberCondensation.CondensationSample torsoPeak = ChamberCondensation.evaluate(
                MorphPhase.PARTIAL_MORPH, TransformStage.TORSO, 1.0f, 0.0f, 0x22D3EE
        );
        ChamberCondensation.CondensationSample purgeStart = ChamberCondensation.evaluate(
                MorphPhase.STABILIZING, TransformStage.FINALIZE, 1.0f, 0.1f, 0x22D3EE
        );
        ChamberCondensation.CondensationSample purgeEnd = ChamberCondensation.evaluate(
                MorphPhase.STABILIZING, TransformStage.FINALIZE, 1.0f, 1.0f, 0x22D3EE
        );

        assertTrue(locking.isVisible());
        assertTrue(torsoPeak.fogAlpha() > locking.fogAlpha());
        assertTrue(torsoPeak.dropletAlpha() > locking.dropletAlpha());
        assertTrue(purgeStart.purgeSteamAlpha() > 0.3f);
        assertFalse(purgeEnd.isVisible());
    }

    @Test
    void acclimationProvidesBlinkRollMovementRampAndSpeciesMotorBeats() {
        assertEquals(AcclimationState.MotorBeat.SLIME_BOUNCE, AcclimationState.MotorBeat.classify("slime"));
        assertEquals(AcclimationState.MotorBeat.WING_FLUTTER, AcclimationState.MotorBeat.classify("parrot"));
        assertEquals(AcclimationState.MotorBeat.TAIL_WAG, AcclimationState.MotorBeat.classify("flareon"));
        assertEquals(AcclimationState.MotorBeat.QUADRUPED_STRIDE, AcclimationState.MotorBeat.classify("horse"));
        assertEquals(AcclimationState.MotorBeat.NONE, AcclimationState.MotorBeat.classify("human"));

        AcclimationState state = AcclimationState.start("slime", "Slime");
        assertTrue(state.movementRampMultiplier(true) < 0.70f);
        assertEquals(1.0f, state.movementRampMultiplier(false));

        for (int i = 0; i < 13; i++) {
            state = state.tick();
        }
        assertTrue(state.blinkOverlayAlpha(0.0f, true) > 0.5f);
        assertTrue(Math.abs(state.headTiltRollDeg(0.0f, 0.5f, true)) > 0.2f);

        for (int i = 0; i < 15; i++) {
            state = state.tick();
        }
        assertTrue(state.motorBeatImpulse(0.0f, true) > 0.5f);

        for (int i = 0; i < 20; i++) {
            state = state.tick();
        }
        assertEquals(1.0f, state.movementRampMultiplier(true));
        assertEquals(0.0f, state.blinkOverlayAlpha(0.0f, true));
    }
}

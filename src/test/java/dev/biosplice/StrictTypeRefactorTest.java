package dev.biosplice;

import dev.biosplice.block.BioLinkStatus;
import dev.biosplice.block.ConveyorStage;
import dev.biosplice.block.FusionStage;
import dev.biosplice.block.LabCameraMath;
import dev.biosplice.block.PodStatus;
import dev.biosplice.chimera.ChimeraArchetype;
import dev.biosplice.chimera.ChimeraSlot;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.SampleDecay;
import dev.biosplice.dna.SplicedVialComponent;
import dev.biosplice.identity.SkinPngSanitizer;
import dev.biosplice.morph.BodySwapPlan;
import dev.biosplice.morph.CopperOxidation;
import dev.biosplice.morph.LeashTarget;
import dev.biosplice.morph.MobInteractionProfile;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.morph.RigAnatomy;
import dev.biosplice.morph.SequenceMilestones;
import dev.biosplice.morph.StageProgresses;
import dev.biosplice.morph.TransformProgress;
import dev.biosplice.morph.TransformProgressEngine;
import dev.biosplice.morph.TransformStage;
import dev.biosplice.network.GlobalBioLinkSynthesizePayload;
import dev.biosplice.network.LabMonitorOpenPayload;
import dev.biosplice.network.LeashSyncPayload;
import dev.biosplice.network.LocalSkinSyncPayload;
import dev.biosplice.network.MobMorphSyncPayload;
import dev.biosplice.network.MorphSyncPayload;
import dev.biosplice.network.MountSteerApplyPayload;
import dev.biosplice.network.MountSteerInputPayload;
import dev.biosplice.network.PlayerDisguiseSyncPayload;
import dev.biosplice.network.SynthesizeMode;
import dev.biosplice.type.IndexedState;
import dev.biosplice.type.Purity;
import dev.biosplice.type.RenderOpacity;
import dev.biosplice.type.RgbColor;
import dev.biosplice.type.SignedUnit;
import dev.biosplice.type.UnitInterval;
import dev.biosplice.type.YawDegrees;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StrictTypeRefactorTest {
    @Test
    void unitIntervalEnforcesBoundsAndSanitizesSpecialFloats() {
        assertEquals(0.0f, UnitInterval.ofClamped(Float.NaN).value());
        assertEquals(0.0f, UnitInterval.ofClamped(Float.NEGATIVE_INFINITY).value());
        assertEquals(0.0f, UnitInterval.ofClamped(Float.POSITIVE_INFINITY).value());
        assertEquals(0.0f, UnitInterval.ofClamped(-5.0f).value());
        assertEquals(1.0f, UnitInterval.ofClamped(5.0f).value());
        assertEquals(Float.floatToRawIntBits(0.0f), Float.floatToRawIntBits(new UnitInterval(-0.0f).value()));

        assertTrue(UnitInterval.ZERO.isZero());
        assertTrue(UnitInterval.ONE.isComplete());
        assertEquals(50, new UnitInterval(0.5f).percent());

        assertThrows(IllegalArgumentException.class, () -> new UnitInterval(-0.01f));
        assertThrows(IllegalArgumentException.class, () -> new UnitInterval(1.01f));
        assertThrows(IllegalArgumentException.class, () -> new UnitInterval(Float.NaN));
    }

    @Test
    void purityEnforcesZeroToHundredInvariant() {
        assertEquals(0, Purity.clamped(-10).value());
        assertEquals(100, Purity.clamped(150).value());
        assertEquals(0.75f, Purity.clamped(75).asFraction(), 1e-5f);
        assertTrue(Purity.FULL.isPure());
        assertTrue(Purity.FULL.isPositive());
        assertFalse(Purity.ZERO.isPure());
        assertFalse(Purity.ZERO.isPositive());

        assertThrows(IllegalArgumentException.class, () -> new Purity(-1));
        assertThrows(IllegalArgumentException.class, () -> new Purity(101));
    }

    @Test
    void rgbColorMasksUpperByteAndPacksArgbSafely() {
        RgbColor color = new RgbColor(0xFF123456);
        assertEquals(0x123456, color.rgb());
        assertEquals(0x12, color.red());
        assertEquals(0x34, color.green());
        assertEquals(0x56, color.blue());
        assertEquals(0xFF123456, color.argb(0xFF));
        assertEquals(0x80123456, color.argb(0x80));
        assertEquals(0x00123456, color.argb(0));
    }

    @Test
    void renderOpacityAndDrawBucketMatchAcrossThresholds() {
        assertInstanceOf(RenderOpacity.Hidden.class, RenderOpacity.from(0.0f));
        assertInstanceOf(RenderOpacity.Hidden.class, RenderOpacity.from(0.02f));
        assertInstanceOf(RenderOpacity.Fading.class, RenderOpacity.from(0.021f));
        assertInstanceOf(RenderOpacity.Fading.class, RenderOpacity.from(0.5f));
        assertInstanceOf(RenderOpacity.Fading.class, RenderOpacity.from(0.989f));
        assertInstanceOf(RenderOpacity.Opaque.class, RenderOpacity.from(0.99f));
        assertInstanceOf(RenderOpacity.Opaque.class, RenderOpacity.from(1.0f));
        assertThrows(IllegalArgumentException.class, () -> new RenderOpacity.Fading(new UnitInterval(0.02f)));
        assertThrows(IllegalArgumentException.class, () -> new RenderOpacity.Fading(new UnitInterval(0.99f)));

        float[] samples = {-1.0f, 0.0f, 0.02f, 0.021f, 0.5f, 0.989f, 0.99f, 1.0f, 2.0f, Float.NaN};
        for (float alpha : samples) {
            RenderOpacity opacity = RenderOpacity.from(alpha);
            RenderOpacity.DrawBucket expected = switch (opacity) {
                case RenderOpacity.Hidden h -> RenderOpacity.DrawBucket.SKIP;
                case RenderOpacity.Fading f -> RenderOpacity.DrawBucket.TRANSLUCENT;
                case RenderOpacity.Opaque o -> RenderOpacity.DrawBucket.CUTOUT;
            };
            assertEquals(expected, RenderOpacity.DrawBucket.classify(alpha));
        }
    }

    @Test
    void dnaLifeStagePreservesLegacyPlayerSerialization() {
        assertEquals("PLAYER", DnaLifeStage.HUMAN.getSerializedName());
        assertEquals("BABY", DnaLifeStage.BABY.getSerializedName());
        assertEquals("ADULT", DnaLifeStage.ADULT.getSerializedName());
        assertEquals("BABY_LOCKED", DnaLifeStage.BABY_LOCKED.getSerializedName());

        assertEquals(DnaLifeStage.HUMAN, DnaLifeStage.parseOrAdult("PLAYER"));
        assertEquals(DnaLifeStage.HUMAN, DnaLifeStage.parseOrAdult("HUMAN"));
        assertEquals(DnaLifeStage.BABY, DnaLifeStage.parseOrAdult("baby"));
        assertEquals(DnaLifeStage.BABY_LOCKED, DnaLifeStage.parseOrAdult("BABY_LOCKED"));
        assertEquals(DnaLifeStage.ADULT, DnaLifeStage.parseOrAdult(null));
        assertEquals(DnaLifeStage.ADULT, DnaLifeStage.parseOrAdult("UNKNOWN"));
        assertTrue(DnaLifeStage.fromLegacyString("INVALID").isError());

        Set<Integer> wireIds = new HashSet<>();
        for (DnaLifeStage s : DnaLifeStage.values()) {
            assertTrue(wireIds.add(s.wireId()));
            assertEquals(s, DnaLifeStage.fromWireId(s.wireId()));
        }
        assertEquals(DnaLifeStage.ADULT, DnaLifeStage.fromWireId(-1));
        assertEquals(DnaLifeStage.ADULT, DnaLifeStage.fromWireId(99));

        assertTrue(DnaLifeStage.BABY.isBaby());
        assertTrue(DnaLifeStage.BABY_LOCKED.isBaby());
        assertFalse(DnaLifeStage.ADULT.isBaby());
        assertFalse(DnaLifeStage.HUMAN.isBaby());
    }

    @Test
    void morphPhaseAndTransformStageWireIdsRoundTripAndFallback() {
        Set<Integer> phaseIds = new HashSet<>();
        for (MorphPhase p : MorphPhase.values()) {
            assertTrue(phaseIds.add(p.wireId()));
            assertEquals(p, MorphPhase.fromWireId(p.wireId()));
        }
        assertEquals(MorphPhase.IDLE, MorphPhase.fromWireId(-1));
        assertEquals(MorphPhase.IDLE, MorphPhase.fromWireId(999));

        Set<Integer> stageIds = new HashSet<>();
        for (TransformStage s : TransformStage.values()) {
            assertTrue(stageIds.add(s.wireId()));
            assertEquals(s, TransformStage.fromWireId(s.wireId()));
        }
        assertEquals(TransformStage.IDLE, TransformStage.fromWireId(-1));
        assertEquals(TransformStage.IDLE, TransformStage.fromWireId(999));
    }

    @Test
    void indexedMachineStatesHaveUniqueIdsAndSafeFallbacks() {
        assertUniqueIndexedStates(BioLinkStatus.values());
        for (BioLinkStatus s : BioLinkStatus.values()) {
            assertEquals(s, BioLinkStatus.fromId(s.id()));
        }
        assertEquals(BioLinkStatus.MISSING_ROUTER, BioLinkStatus.fromId(-1));
        assertEquals(BioLinkStatus.MISSING_ROUTER, BioLinkStatus.fromId(99));

        assertUniqueIndexedStates(FusionStage.values());
        for (FusionStage s : FusionStage.values()) {
            assertEquals(s, FusionStage.fromId(s.id()));
        }
        assertEquals(FusionStage.IDLE, FusionStage.fromId(-1));
        assertEquals(FusionStage.IDLE, FusionStage.fromId(99));
        assertFalse(FusionStage.IDLE.isActive());
        assertTrue(FusionStage.DONOR_DISSOLUTION.isInjecting());
        assertTrue(FusionStage.CONDUIT_TRANSFER.isTransferringOrGrafting());

        assertUniqueIndexedStates(ConveyorStage.values());
        for (ConveyorStage s : ConveyorStage.values()) {
            assertEquals(s, ConveyorStage.fromId(s.id()));
        }
        assertEquals(ConveyorStage.IDLE, ConveyorStage.fromId(-1));
        assertEquals(ConveyorStage.IDLE, ConveyorStage.fromId(99));
        assertTrue(ConveyorStage.BEAM.isInBooth());
        assertTrue(ConveyorStage.DISSOLVING.isInBooth());
        assertFalse(ConveyorStage.CONVEYING.isInBooth());

        assertUniqueIndexedStates(PodStatus.values());
        for (PodStatus s : PodStatus.values()) {
            assertEquals(s, PodStatus.fromId(s.id()));
        }
        assertEquals(PodStatus.STANDBY, PodStatus.fromId(-1));
        assertEquals(PodStatus.STANDBY, PodStatus.fromId(999));
        assertTrue(PodStatus.STANDBY.isIdleOrReady());
        assertTrue(PodStatus.READY.isIdleOrReady());
        assertFalse(PodStatus.DNA_MISMATCH.isIdleOrReady());
        assertTrue(PodStatus.INJECTING.isActiveOperation());
        assertEquals(0xFF4ADE80, PodStatus.READY.hudColor());
        assertEquals(0xFF38BDF8, PodStatus.TRANSFORMING.hudColor());
        assertEquals(0xFF94A3B8, PodStatus.STANDBY.hudColor());
        assertEquals(0xFFF87171, PodStatus.WALL_GAP_DETECTED.hudColor());
    }

    @Test
    void stageProgressesClampAllChannels() {
        StageProgresses p = StageProgresses.ofClamped(-1.0f, 0.25f, 0.5f, 0.75f, 2.0f);
        assertEquals(0.0f, p.scale().value());
        assertEquals(0.25f, p.limbs().value(), 1e-5f);
        assertEquals(0.5f, p.torso().value(), 1e-5f);
        assertEquals(0.75f, p.head().value(), 1e-5f);
        assertEquals(1.0f, p.overall().value());
    }

    @Test
    void transformProgressEnforcesMonotonicStageInvariants() {
        TransformProgress torsoMid = new TransformProgress.InfusingTorso(new UnitInterval(0.5f));
        assertEquals(TransformStage.TORSO, torsoMid.stage());
        assertEquals(MorphPhase.PARTIAL_MORPH, torsoMid.toMorphPhase());
        assertEquals(1.0f, torsoMid.locking().value());
        assertEquals(1.0f, torsoMid.scale().value());
        assertEquals(1.0f, torsoMid.limbs().value());
        assertEquals(0.5f, torsoMid.torso().value(), 1e-5f);
        assertEquals(0.0f, torsoMid.head().value());
        assertEquals(0.0f, torsoMid.finalizeStage().value());
        assertFalse(torsoMid.isCompleted());
        assertFalse(torsoMid.isTimedOut());

        TransformProgressEngine engine = new TransformProgressEngine();
        BioSpliceConfig cfg = new BioSpliceConfig();
        for (int i = 0; i < 1500 && !engine.isCompleted(); i++) {
            engine.tick(cfg);
            TransformProgress s = engine.state();
            if (s instanceof TransformProgress.InfusingTorso) {
                assertEquals(1.0f, engine.limbsProgress());
                assertEquals(0.0f, engine.bodyFeaturesProgress());
                assertEquals(0.0f, engine.headProgress());
            } else if (s instanceof TransformProgress.DevelopingBodyFeatures) {
                assertEquals(1.0f, engine.torsoProgress());
                assertEquals(0.0f, engine.headProgress());
            } else if (s instanceof TransformProgress.RemappingHead) {
                assertEquals(1.0f, engine.torsoProgress());
                assertEquals(1.0f, engine.bodyFeaturesProgress());
                assertEquals(0.0f, engine.headFeaturesProgress());
                assertEquals(0.0f, engine.finalizeProgress());
            } else if (s instanceof TransformProgress.DevelopingHeadFeatures) {
                assertEquals(1.0f, engine.headProgress());
                assertEquals(0.0f, engine.finalizeProgress());
            }
        }
        assertTrue(engine.isCompleted());
        assertFalse(engine.isTimedOut());
        assertEquals(1.0f, engine.overallProgress(), 1e-5f);
        assertInstanceOf(TransformProgress.Completed.class, engine.state());
    }

    @Test
    void rigAnatomyAndBodySwapPlanPreventLimbAndTorsoDesyncs() {
        MorphProportionMath.TargetProportions allayProps = new MorphProportionMath.TargetProportions(
                true,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.5f, 1.0f,
                0.0f, 0.2f, 0.0f,
                true, true, true, false, false, false, false
        );
        RigAnatomy allayAnatomy = RigAnatomy.classify(allayProps, false, true, false);
        assertInstanceOf(RigAnatomy.Legless.class, allayAnatomy);
        assertTrue(allayAnatomy.isLegless());
        assertFalse(allayAnatomy.isArmless());

        BodySwapPlan allayPlan = BodySwapPlan.evaluate(
                allayProps,
                allayAnatomy,
                StageProgresses.ofClamped(1.0f, 0.5f, 0.0f, 0.0f, 0.4f)
        );
        assertInstanceOf(BodySwapPlan.LimbState.Absorbing.class, allayPlan.legs());
        assertTrue(allayPlan.hidePlayerLegs());
        assertFalse(allayPlan.arms().isAbsorbing());

        RigAnatomy slimeAnatomy = RigAnatomy.classify(MorphProportionMath.TargetProportions.IDENTITY, false, false, true);
        assertInstanceOf(RigAnatomy.Limbless.class, slimeAnatomy);
        BodySwapPlan slimeEarlyPlan = BodySwapPlan.evaluate(
                MorphProportionMath.TargetProportions.IDENTITY,
                slimeAnatomy,
                StageProgresses.ofClamped(1.0f, 0.4f, 0.0f, 0.0f, 0.35f)
        );
        assertInstanceOf(BodySwapPlan.LimbState.PlayerIntact.class, slimeEarlyPlan.arms());
        assertInstanceOf(BodySwapPlan.LimbState.PlayerIntact.class, slimeEarlyPlan.legs());
        assertFalse(slimeEarlyPlan.hidePlayerArms());
        assertFalse(slimeEarlyPlan.hidePlayerLegs());

        BodySwapPlan slimePlan = BodySwapPlan.evaluate(
                MorphProportionMath.TargetProportions.IDENTITY,
                slimeAnatomy,
                StageProgresses.ofClamped(1.0f, 0.65f, 0.0f, 0.0f, 0.35f)
        );
        assertInstanceOf(BodySwapPlan.LimbState.Absorbing.class, slimePlan.arms());
        assertInstanceOf(BodySwapPlan.LimbState.Absorbing.class, slimePlan.legs());
        assertTrue(slimePlan.hidePlayerArms());
        assertTrue(slimePlan.hidePlayerLegs());

        MorphProportionMath.TargetProportions giraffeProps = new MorphProportionMath.TargetProportions(
                true,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.5f, 3.0f,
                0.0f, -1.2f, -0.5f,
                true, true, false, true, true, true, true
        );
        RigAnatomy giraffeAnatomy = RigAnatomy.classify(giraffeProps, true, false, false);
        assertInstanceOf(RigAnatomy.Quadruped.class, giraffeAnatomy);
        BodySwapPlan giraffeLimbsOnly = BodySwapPlan.evaluate(
                giraffeProps,
                giraffeAnatomy,
                StageProgresses.ofClamped(1.0f, 0.9f, 0.0f, 0.0f, 0.45f)
        );
        assertEquals(0.0f, giraffeLimbsOnly.effectiveLimbSwap().value(), 1e-5f);
        assertFalse(giraffeLimbsOnly.hidePlayerArms());
        assertFalse(giraffeLimbsOnly.hidePlayerLegs());

        BodySwapPlan giraffeHeadEarly = BodySwapPlan.evaluate(
                giraffeProps,
                giraffeAnatomy,
                StageProgresses.ofClamped(1.0f, 1.0f, 1.0f, 0.75f, 0.85f)
        );
        assertFalse(giraffeHeadEarly.hidePlayerHead());

        BodySwapPlan giraffeHeadStage = BodySwapPlan.evaluate(
                giraffeProps,
                giraffeAnatomy,
                StageProgresses.ofClamped(1.0f, 1.0f, 1.0f, 0.92f, 0.92f)
        );
        assertInstanceOf(BodySwapPlan.RegionState.Replaced.class, giraffeHeadStage.torso());
        assertTrue(giraffeHeadStage.hidePlayerTorso());
        assertTrue(giraffeHeadStage.hidePlayerHead());
    }

    @Test
    void copperOxidationEncodesWeatheringWaxingAndStatueInvariants() {
        CopperOxidation initial = CopperOxidation.initial(WeatheringCopper.WeatherState.UNAFFECTED, false);
        CopperOxidation.Unscheduled unscheduled = assertInstanceOf(CopperOxidation.Unscheduled.class, initial);
        assertEquals(CopperOxidation.LEGACY_UNSET_TICK, unscheduled.toLegacyNextTick());
        assertFalse(unscheduled.isWaxed());
        assertFalse(unscheduled.isStatueLocked());
        assertTrue(unscheduled.scrapePrevious().isEmpty());

        CopperOxidation.Scheduled exposedSched = assertInstanceOf(
                CopperOxidation.Scheduled.class,
                unscheduled.schedule(1000L).advance(500L)
        );
        assertEquals(WeatheringCopper.WeatherState.EXPOSED, exposedSched.weatherState());
        assertEquals(1500L, exposedSched.nextWeatheringTick());
        assertEquals(1500L, exposedSched.toLegacyNextTick());

        CopperOxidation.Scheduled weatheredSched = assertInstanceOf(
                CopperOxidation.Scheduled.class,
                exposedSched.advance(500L)
        );
        assertEquals(WeatheringCopper.WeatherState.WEATHERED, weatheredSched.weatherState());
        assertEquals(2000L, weatheredSched.nextWeatheringTick());

        CopperOxidation.Oxidized oxidized = assertInstanceOf(
                CopperOxidation.Oxidized.class,
                weatheredSched.advance(500L)
        );
        assertEquals(WeatheringCopper.WeatherState.OXIDIZED, oxidized.weatherState());
        assertEquals(CopperOxidation.LEGACY_OXIDIZED_TICK, oxidized.toLegacyNextTick());
        assertFalse(oxidized.isStatueLocked());

        CopperOxidation.Oxidized locked = oxidized.locked();
        assertTrue(locked.isStatueLocked());
        assertFalse(locked.unlockStatue().isStatueLocked());

        CopperOxidation.Waxed waxed = locked.wax();
        assertTrue(waxed.isWaxed());
        assertFalse(waxed.isStatueLocked());
        assertEquals(WeatheringCopper.WeatherState.OXIDIZED, waxed.weatherState());
        assertEquals(CopperOxidation.LEGACY_IGNORE_TICK, waxed.toLegacyNextTick());

        CopperOxidation unwaxed = waxed.unwax();
        assertInstanceOf(CopperOxidation.Oxidized.class, unwaxed);
        assertFalse(unwaxed.isStatueLocked());

        CopperOxidation scraped = unwaxed.scrapePrevious().orElseThrow();
        assertInstanceOf(CopperOxidation.Unscheduled.class, scraped);
        assertEquals(WeatheringCopper.WeatherState.WEATHERED, scraped.weatherState());

        assertInstanceOf(CopperOxidation.Waxed.class, CopperOxidation.fromLegacy(WeatheringCopper.WeatherState.EXPOSED, true, 999L));
        assertInstanceOf(CopperOxidation.Waxed.class, CopperOxidation.fromLegacy(WeatheringCopper.WeatherState.EXPOSED, false, CopperOxidation.LEGACY_IGNORE_TICK));
        assertInstanceOf(CopperOxidation.Unscheduled.class, CopperOxidation.fromLegacy(WeatheringCopper.WeatherState.EXPOSED, false, CopperOxidation.LEGACY_UNSET_TICK));
        assertInstanceOf(CopperOxidation.Scheduled.class, CopperOxidation.fromLegacy(WeatheringCopper.WeatherState.EXPOSED, false, 12345L));
        assertInstanceOf(CopperOxidation.Oxidized.class, CopperOxidation.fromLegacy(WeatheringCopper.WeatherState.OXIDIZED, false, 0L));

        assertThrows(IllegalArgumentException.class, () -> new CopperOxidation.Unscheduled(WeatheringCopper.WeatherState.OXIDIZED));
        assertThrows(IllegalArgumentException.class, () -> new CopperOxidation.Scheduled(WeatheringCopper.WeatherState.OXIDIZED, 100L));
        assertThrows(IllegalArgumentException.class, () -> new CopperOxidation.Scheduled(WeatheringCopper.WeatherState.EXPOSED, -1L));
    }

    @Test
    void sequenceMilestonesEnforceOneShotLatchesAndStabilizeOrdering() {
        SequenceMilestones milestones = new SequenceMilestones();
        assertFalse(milestones.hasReached(SequenceMilestones.Milestone.SCALE_APPLIED));
        assertThrows(IllegalStateException.class, () -> milestones.triggerOnce(SequenceMilestones.Milestone.STABILIZE_ENTERED));

        assertTrue(milestones.triggerOnce(SequenceMilestones.Milestone.SCALE_APPLIED));
        assertFalse(milestones.triggerOnce(SequenceMilestones.Milestone.SCALE_APPLIED));
        assertTrue(milestones.hasReached(SequenceMilestones.Milestone.SCALE_APPLIED));

        assertTrue(milestones.triggerOnce(SequenceMilestones.Milestone.VOICE_PLAYED));
        assertFalse(milestones.triggerOnce(SequenceMilestones.Milestone.VOICE_PLAYED));

        assertTrue(milestones.triggerOnce(SequenceMilestones.Milestone.SHAPE_SWAPPED));
        assertFalse(milestones.triggerOnce(SequenceMilestones.Milestone.SHAPE_SWAPPED));

        assertTrue(milestones.triggerOnce(SequenceMilestones.Milestone.STABILIZE_ENTERED));
        assertFalse(milestones.triggerOnce(SequenceMilestones.Milestone.STABILIZE_ENTERED));
    }

    @Test
    void sampleDecayNeverRaisesLowPurityOrOverflowsOnLargeTicks() {
        assertEquals(10, SampleDecay.apply(Purity.clamped(10), 100L, 100_000L).value());
        assertEquals(15, SampleDecay.apply(Purity.clamped(80), 100L, Long.MAX_VALUE).value());
        assertEquals(80, SampleDecay.apply(Purity.clamped(80), 100L, 6100L).value());
        assertEquals(79, SampleDecay.apply(Purity.clamped(80), 100L, 7300L).value());

        CompoundTag extra = new CompoundTag();
        extra.putString(DnaVialComponent.KEY_SKIN_URL, "https://textures.minecraft.net/texture/test");
        DnaVialComponent blood = new DnaVialComponent(
                DnaVialComponent.HUMAN_DNA_ID, 5.0, 68, "uuid-1", DnaLifeStage.BABY, 100L, "Alex", extra
        );
        DnaVialComponent addedNaN = blood.addPlayerBlood(Double.NaN, 200L);
        assertEquals(5.0, addedNaN.sampleUnits(), 1e-6);
        assertTrue(addedNaN.purity() > 0);
        assertEquals("https://textures.minecraft.net/texture/test", addedNaN.customSkinUrl());

        DnaVialComponent addedInf = blood.addPlayerBlood(Double.POSITIVE_INFINITY, 200L);
        assertEquals(5.0, addedInf.sampleUnits(), 1e-6);

        DnaVialComponent lowBlood = new DnaVialComponent(
                DnaVialComponent.HUMAN_DNA_ID, 0.5, 10, "uuid-2", DnaLifeStage.BABY, 100L, "Steve", new CompoundTag()
        );
        assertEquals(10, lowBlood.effectivePurity(500_000L));

        SplicedVialComponent spliced = new SplicedVialComponent(lowBlood, lowBlood, 100L);
        assertEquals(10, spliced.combinedPurity(500_000L));
        assertEquals(0L, new SplicedVialComponent(lowBlood, lowBlood, -50L).splicedAtTick());
        assertThrows(NullPointerException.class, () -> new SplicedVialComponent(null, lowBlood, 0L));
        assertThrows(NullPointerException.class, () -> new SplicedVialComponent(lowBlood, null, 0L));
    }

    @Test
    void chimeraEnumWireIdsRoundTripAndFallback() {
        Set<Integer> archIds = new HashSet<>();
        for (ChimeraArchetype a : ChimeraArchetype.values()) {
            assertTrue(archIds.add(a.wireId()));
            assertEquals(a, ChimeraArchetype.fromWireId(a.wireId()));
        }
        assertEquals(ChimeraArchetype.QUADRUPED, ChimeraArchetype.fromWireId(-1));
        assertEquals(ChimeraArchetype.QUADRUPED, ChimeraArchetype.fromWireId(99));

        Set<Integer> slotIds = new HashSet<>();
        for (ChimeraSlot s : ChimeraSlot.values()) {
            assertTrue(slotIds.add(s.wireId()));
            assertEquals(s, ChimeraSlot.fromWireId(s.wireId()));
        }
        assertEquals(ChimeraSlot.HEAD_CREST, ChimeraSlot.fromWireId(-1));
        assertEquals(ChimeraSlot.HEAD_CREST, ChimeraSlot.fromWireId(99));
    }

    @Test
    void signedUnitAndYawDegreesSanitizeMultiplayerSteerPayloads() {
        assertEquals(0.0f, SignedUnit.ofClamped(Float.NaN).value());
        assertEquals(0.0f, SignedUnit.ofClamped(Float.POSITIVE_INFINITY).value());
        assertEquals(0.0f, SignedUnit.ofClamped(Float.NEGATIVE_INFINITY).value());
        assertEquals(-1.0f, SignedUnit.ofClamped(-5.0f).value());
        assertEquals(1.0f, SignedUnit.ofClamped(5.0f).value());
        assertEquals(Float.floatToRawIntBits(0.0f), Float.floatToRawIntBits(new SignedUnit(-0.0f).value()));
        assertThrows(IllegalArgumentException.class, () -> new SignedUnit(-1.01f));
        assertThrows(IllegalArgumentException.class, () -> new SignedUnit(1.01f));
        assertThrows(IllegalArgumentException.class, () -> new SignedUnit(Float.NaN));

        assertEquals(0.0f, YawDegrees.ofWrapped(Float.NaN).value());
        assertEquals(0.0f, YawDegrees.ofWrapped(Float.POSITIVE_INFINITY).value());
        assertEquals(0.0f, YawDegrees.ofWrapped(Float.NEGATIVE_INFINITY).value());
        assertEquals(-180.0f, YawDegrees.ofWrapped(180.0f).value(), 1e-5f);
        assertEquals(-180.0f, YawDegrees.ofWrapped(540.0f).value(), 1e-5f);
        assertEquals(90.0f, YawDegrees.ofWrapped(-270.0f).value(), 1e-5f);
        assertEquals(Float.floatToRawIntBits(0.0f), Float.floatToRawIntBits(YawDegrees.ofWrapped(-0.0f).value()));
        assertThrows(IllegalArgumentException.class, () -> new YawDegrees(180.0f));
        assertThrows(IllegalArgumentException.class, () -> new YawDegrees(-180.01f));
        assertThrows(IllegalArgumentException.class, () -> new YawDegrees(Float.NaN));

        FriendlyByteBuf malicious = new FriendlyByteBuf(Unpooled.buffer());
        malicious.writeFloat(Float.NaN);
        malicious.writeFloat(999.0f);
        malicious.writeFloat(Float.POSITIVE_INFINITY);
        malicious.writeBoolean(true);
        MountSteerInputPayload decoded = MountSteerInputPayload.STREAM_CODEC.decode(malicious);
        assertEquals(0.0f, decoded.forward().value());
        assertEquals(1.0f, decoded.strafe().value());
        assertEquals(0.0f, decoded.yaw().value());
        assertTrue(decoded.jumping());
        assertFalse(MountSteerApplyPayload.INACTIVE.active());
    }

    @Test
    void synthesizeModeAndLeashPayloadsEnforceMultiplayerWireBounds() {
        Set<Integer> modeIds = new HashSet<>();
        for (SynthesizeMode mode : SynthesizeMode.values()) {
            assertTrue(modeIds.add(mode.wireId()));
            assertEquals(mode, SynthesizeMode.fromWireId(mode.wireId()));
        }
        assertThrows(IllegalArgumentException.class, () -> SynthesizeMode.fromWireId(-1));
        assertThrows(IllegalArgumentException.class, () -> SynthesizeMode.fromWireId(99));

        byte[] sourcePng = new byte[]{1, 2, 3};
        GlobalBioLinkSynthesizePayload synth = new GlobalBioLinkSynthesizePayload(
                BlockPos.ZERO, SynthesizeMode.LOCAL, null, null, true, sourcePng
        );
        sourcePng[0] = 99;
        assertEquals(1, synth.pngBytes()[0]);
        assertEquals("", synth.input());
        assertEquals("", synth.subjectName());
        assertThrows(IllegalArgumentException.class, () -> new GlobalBioLinkSynthesizePayload(
                BlockPos.ZERO, SynthesizeMode.LOCAL, "", "", false, new byte[SkinPngSanitizer.MAX_OUTPUT_BYTES + 1]
        ));
        assertThrows(NullPointerException.class, () -> new GlobalBioLinkSynthesizePayload(
                BlockPos.ZERO, null, "", "", false, new byte[0]
        ));

        LeashSyncPayload.LeashLink sanitizedLink = new LeashSyncPayload.LeashLink(
                1, 2, true, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY
        );
        assertEquals(0.0, sanitizedLink.anchorX());
        assertEquals(0.0, sanitizedLink.anchorY());
        assertEquals(0.0, sanitizedLink.anchorZ());

        List<LeashSyncPayload.LeashLink> tooMany = new ArrayList<>();
        for (int i = 0; i <= LeashSyncPayload.MAX_LINKS; i++) {
            tooMany.add(sanitizedLink);
        }
        assertThrows(IllegalArgumentException.class, () -> new LeashSyncPayload(tooMany));

        RegistryFriendlyByteBuf negativeCount = new RegistryFriendlyByteBuf(Unpooled.buffer(), null);
        negativeCount.writeVarInt(-1);
        assertThrows(IllegalArgumentException.class, () -> LeashSyncPayload.STREAM_CODEC.decode(negativeCount));

        RegistryFriendlyByteBuf hugeCount = new RegistryFriendlyByteBuf(Unpooled.buffer(), null);
        hugeCount.writeVarInt(LeashSyncPayload.MAX_LINKS + 1);
        assertThrows(IllegalArgumentException.class, () -> LeashSyncPayload.STREAM_CODEC.decode(hugeCount));
    }

    @Test
    void morphPhasePredicatesAndImmediateCompletionPreserveStateInvariants() {
        assertTrue(MorphPhase.LOCKING.isTransforming());
        assertTrue(MorphPhase.INJECTING.isTransforming());
        assertTrue(MorphPhase.PARTIAL_MORPH.isTransforming());
        assertTrue(MorphPhase.NEURAL_LOCK.isTransforming());
        assertTrue(MorphPhase.STABILIZING.isTransforming());
        assertFalse(MorphPhase.IDLE.isTransforming());
        assertFalse(MorphPhase.MORPHED.isTransforming());
        assertFalse(MorphPhase.REVERTING.isTransforming());
        assertFalse(MorphPhase.FAILED.isTransforming());

        assertTrue(MorphPhase.MORPHED.isMorphed());
        assertFalse(MorphPhase.FAILED.isMorphed());
        assertTrue(MorphPhase.LOCKING.canAbort());
        assertFalse(MorphPhase.INJECTING.canAbort());
        assertTrue(MorphPhase.IDLE.isTerminal());
        assertTrue(MorphPhase.FAILED.isTerminal());
        assertFalse(MorphPhase.MORPHED.isTerminal());

        TransformProgressEngine engine = new TransformProgressEngine();
        engine.completeImmediately();
        assertTrue(engine.isCompleted());
        assertFalse(engine.isTimedOut());
        assertEquals(TransformStage.FINALIZE, engine.stage());
        assertEquals(1.0f, engine.scaleProgress());
        assertEquals(1.0f, engine.limbsProgress());
        assertEquals(1.0f, engine.torsoProgress());
        assertEquals(1.0f, engine.headProgress());
        assertEquals(1.0f, engine.overallProgress());
    }

    @Test
    void skinDisguiseMonitorAndMorphSyncPayloadsEnforceMultiplayerBounds() {
        byte[] skinBytes = new byte[]{7, 8, 9};
        LocalSkinSyncPayload skin = new LocalSkinSyncPayload("local:abc", skinBytes);
        skinBytes[0] = 42;
        assertEquals(7, skin.pngBytes()[0]);
        assertThrows(NullPointerException.class, () -> new LocalSkinSyncPayload(null, new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> new LocalSkinSyncPayload(
                "local:big", new byte[SkinPngSanitizer.MAX_OUTPUT_BYTES + 1]
        ));

        UUID id = UUID.randomUUID();
        PlayerDisguiseSyncPayload disguise = new PlayerDisguiseSyncPayload(id, true, null, null, false, false);
        assertEquals("", disguise.displayName());
        assertEquals("", disguise.skinUrl());
        assertThrows(NullPointerException.class, () -> new PlayerDisguiseSyncPayload(null, false, "", "", false, false));

        MorphSyncPayload morph = new MorphSyncPayload(
                10, MorphPhase.MORPHED, null, null, "minecraft:wolf", "Wolf", null, null, false,
                Purity.FULL, -5, 0, UnitInterval.ONE, false,
                Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NaN,
                TransformStage.FINALIZE, StageProgresses.ofClamped(1f, 1f, 1f, 1f, 1f)
        );
        assertEquals(0, morph.elapsedTicks());
        assertEquals(1, morph.totalTicks());
        assertEquals(0.0, morph.chamberX());
        assertEquals(0.0, morph.chamberY());
        assertEquals(0.0, morph.chamberZ());
        assertEquals(0.0, morph.helmetY());
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), null);
        MorphSyncPayload.STREAM_CODEC.encode(buf, morph);
        MorphSyncPayload decoded = MorphSyncPayload.STREAM_CODEC.decode(buf);
        assertEquals(MorphPhase.MORPHED, decoded.phase());
        assertEquals(TransformStage.FINALIZE, decoded.stage());
        assertEquals(0, decoded.elapsedTicks());
        assertEquals(1, decoded.totalTicks());

        List<LabCameraMath.CameraEntry> tooManyCams = new ArrayList<>();
        for (int i = 0; i <= LabCameraMath.MAX_MONITOR_CAMERAS; i++) {
            tooManyCams.add(new LabCameraMath.CameraEntry(BlockPos.ZERO, Direction.NORTH, i + 1));
        }
        assertThrows(IllegalArgumentException.class, () -> new LabMonitorOpenPayload(BlockPos.ZERO, tooManyCams));
    }

    @Test
    void mobMorphSyncPayloadAndRestraintPredicatesEnforceBoundsAndInvariants() {
        assertThrows(NullPointerException.class, () -> new MobMorphSyncPayload(
                1, null, MorphPhase.LOCKING, "minecraft:pig", "", false, 0, 200, 64.0
        ));

        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos(10, 70, -5);
        String longId = "a".repeat(MobMorphSyncPayload.MAX_ID_LENGTH + 40);
        String longVariant = "v".repeat(MobMorphSyncPayload.MAX_VARIANT_LENGTH + 40);
        MobMorphSyncPayload payload = new MobMorphSyncPayload(
                42, mutable, null, longId, longVariant, true, -10, 0, Double.NaN
        );
        mutable.set(999, 999, 999);
        assertEquals(new BlockPos(10, 70, -5), payload.podPos());
        assertEquals(MorphPhase.IDLE, payload.phase());
        assertEquals(MobMorphSyncPayload.MAX_ID_LENGTH, payload.targetMobId().length());
        assertEquals(MobMorphSyncPayload.MAX_VARIANT_LENGTH, payload.targetVariant().length());
        assertEquals(0, payload.elapsedTicks());
        assertEquals(1, payload.totalTicks());
        assertEquals(0.0, payload.helmetY());

        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), null);
        MobMorphSyncPayload.STREAM_CODEC.encode(buf, payload);
        MobMorphSyncPayload decoded = MobMorphSyncPayload.STREAM_CODEC.decode(buf);
        assertEquals(payload, decoded);

        assertTrue(MorphPhase.LOCKING.isRestrained());
        assertTrue(MorphPhase.INJECTING.isRestrained());
        assertTrue(MorphPhase.PARTIAL_MORPH.isRestrained());
        assertTrue(MorphPhase.NEURAL_LOCK.isRestrained());
        assertFalse(MorphPhase.STABILIZING.isRestrained());
        assertFalse(MorphPhase.IDLE.isRestrained());
        assertFalse(MorphPhase.MORPHED.isRestrained());
        assertFalse(MorphPhase.REVERTING.isRestrained());
        assertFalse(MorphPhase.FAILED.isRestrained());

        assertFalse(MorphPhase.LOCKING.isActivelyMorphing());
        assertTrue(MorphPhase.INJECTING.isActivelyMorphing());
        assertTrue(MorphPhase.PARTIAL_MORPH.isActivelyMorphing());
        assertTrue(MorphPhase.NEURAL_LOCK.isActivelyMorphing());
        assertFalse(MorphPhase.STABILIZING.isActivelyMorphing());
        assertFalse(MorphPhase.IDLE.isActivelyMorphing());
        assertFalse(MorphPhase.MORPHED.isActivelyMorphing());
        assertFalse(MorphPhase.REVERTING.isActivelyMorphing());
        assertFalse(MorphPhase.FAILED.isActivelyMorphing());
    }

    @Test
    void mobInteractionProfileAndLeashTargetEnforceVanillaInteractionInvariants() {
        MobInteractionProfile horse = MobInteractionProfile.forMobPath("horse");
        assertTrue(horse.leashable());
        assertTrue(horse.canEquipSaddle());
        assertTrue(horse.isRideable());
        assertTrue(horse.canMountWithoutSaddle());
        assertEquals(1, horse.maxRiders());
        assertFalse(horse.hasSaddlebag());
        assertEquals(MobInteractionProfile.BodyArmorKind.HORSE_ARMOR, horse.bodyArmorKind());

        MobInteractionProfile camel = MobInteractionProfile.forMobPath("camel");
        assertEquals(2, camel.maxRiders());
        assertTrue(camel.hasSaddlebag());
        assertTrue(camel.canMountWithoutSaddle());

        MobInteractionProfile mule = MobInteractionProfile.forMobPath("mule");
        assertTrue(mule.hasSaddlebag());
        assertTrue(mule.canEquipSaddle());

        MobInteractionProfile pig = MobInteractionProfile.forMobPath("pig");
        assertTrue(pig.leashable());
        assertTrue(pig.canEquipSaddle());
        assertTrue(pig.isRideable());
        assertFalse(pig.canMountWithoutSaddle());

        MobInteractionProfile wolf = MobInteractionProfile.forMobPath("wolf");
        assertTrue(wolf.leashable());
        assertFalse(wolf.isRideable());
        assertEquals(MobInteractionProfile.BodyArmorKind.WOLF_ARMOR, wolf.bodyArmorKind());

        assertFalse(MobInteractionProfile.forMobPath("human").leashable());
        assertFalse(MobInteractionProfile.forMobPath("ender_dragon").leashable());
        assertFalse(MobInteractionProfile.forMobPath("warden").leashable());
        assertFalse(MobInteractionProfile.forMobPath("villager").leashable());
        assertFalse(MobInteractionProfile.forMobPath(null).leashable());
        assertTrue(MobInteractionProfile.forMobPath("cow").leashable());

        ResourceKey<Level> overworld = ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("overworld"));
        assertThrows(NullPointerException.class, () -> new LeashTarget.HeldByPlayer(null));
        assertThrows(NullPointerException.class, () -> new LeashTarget.TiedToFence(null, BlockPos.ZERO));
        assertThrows(NullPointerException.class, () -> new LeashTarget.TiedToFence(overworld, null));

        BlockPos.MutableBlockPos fenceMutable = new BlockPos.MutableBlockPos(4, 65, -8);
        LeashTarget.TiedToFence fenceTarget = new LeashTarget.TiedToFence(overworld, fenceMutable);
        fenceMutable.set(100, 100, 100);
        assertEquals(new BlockPos(4, 65, -8), fenceTarget.fencePos());

        Vec3 anchor = new Vec3(0.0, 64.0, 0.0);
        Vec3 closePos = new Vec3(2.0, 64.0, 0.0);
        Vec3 movingOut = new Vec3(0.5, 0.0, 0.0);
        assertEquals(movingOut, LeashTarget.computeTetherVelocity(closePos, anchor, movingOut, true, false));

        Vec3 farPos = new Vec3(4.8, 64.0, 0.0);
        Vec3 pulled = LeashTarget.computeTetherVelocity(farPos, anchor, movingOut, true, false);
        assertTrue(pulled.x < 0.0);

        Vec3 beyondFence = new Vec3(10.0, 64.0, 0.0);
        Vec3 clamped = LeashTarget.clampToRadius(beyondFence, anchor, LeashTarget.MAX_FENCE_RADIUS);
        assertEquals(LeashTarget.MAX_FENCE_RADIUS, clamped.distanceTo(anchor), 1e-6);
        assertEquals(closePos, LeashTarget.clampToRadius(closePos, anchor, LeashTarget.MAX_FENCE_RADIUS));
    }

    @Test
    void phobiaRuleAndSpeciesTraitsEnforceVanillaMagneticRepulsion() {
        dev.biosplice.morph.PhobiaRule creeperPhobia = dev.biosplice.morph.MorphSpeciesTraits.forSpecies("creeper").phobia();
        assertTrue(creeperPhobia.isActive());
        assertTrue(creeperPhobia.fears("cat"));
        assertTrue(creeperPhobia.fears("ocelot"));
        assertFalse(creeperPhobia.fears("wolf"));

        dev.biosplice.morph.PhobiaRule spiderPhobia = dev.biosplice.morph.MorphSpeciesTraits.forSpecies("spider").phobia();
        assertTrue(spiderPhobia.fears("armadillo"));
        assertTrue(dev.biosplice.morph.MorphSpeciesTraits.forSpecies("cave_spider").phobia().fears("armadillo"));

        for (String skeletal : List.of("skeleton", "stray", "bogged", "wither_skeleton")) {
            dev.biosplice.morph.PhobiaRule rule = dev.biosplice.morph.MorphSpeciesTraits.forSpecies(skeletal).phobia();
            assertTrue(rule.isActive());
            assertTrue(rule.fears("wolf"));
        }

        assertFalse(dev.biosplice.morph.MorphSpeciesTraits.forSpecies("cow").phobia().isActive());
        assertThrows(IllegalArgumentException.class, () -> new dev.biosplice.morph.PhobiaRule(Set.of("cat"), -1.0, 0.4));
        assertThrows(IllegalArgumentException.class, () -> new dev.biosplice.morph.PhobiaRule(Set.of("cat"), 6.0, Double.NaN));

        Vec3 subjectPos = new Vec3(2.0, 64.0, 0.0);
        Vec3 threatOrigin = new Vec3(0.0, 64.0, 0.0);
        Vec3 walkingToward = new Vec3(-0.25, -0.08, 0.0);
        Vec3 repelled = dev.biosplice.morph.PhobiaRule.computeMagneticRepulsion(
                walkingToward, subjectPos, List.of(threatOrigin), creeperPhobia
        );
        assertTrue(repelled.x > 0.0);
        assertEquals(walkingToward.y, repelled.y, 1e-9);

        Vec3 closerPos = new Vec3(0.8, 64.0, 0.0);
        Vec3 repelledCloser = dev.biosplice.morph.PhobiaRule.computeMagneticRepulsion(
                Vec3.ZERO, closerPos, List.of(threatOrigin), creeperPhobia
        );
        Vec3 repelledFurther = dev.biosplice.morph.PhobiaRule.computeMagneticRepulsion(
                Vec3.ZERO, new Vec3(5.0, 64.0, 0.0), List.of(threatOrigin), creeperPhobia
        );
        assertTrue(repelledCloser.x > repelledFurther.x);
        assertTrue(Math.hypot(repelledCloser.x, repelledCloser.z) <= creeperPhobia.maxPushSpeed() + 1e-9);

        Vec3 outOfRange = new Vec3(8.0, 64.0, 0.0);
        assertEquals(walkingToward, dev.biosplice.morph.PhobiaRule.computeMagneticRepulsion(
                walkingToward, outOfRange, List.of(threatOrigin), creeperPhobia
        ));

        Vec3 undergroundThreat = new Vec3(0.0, 50.0, 0.0);
        assertEquals(walkingToward, dev.biosplice.morph.PhobiaRule.computeMagneticRepulsion(
                walkingToward, subjectPos, List.of(undergroundThreat), creeperPhobia
        ));

        Vec3 subjectAtTwelve = new Vec3(12.0, 64.0, 0.0);
        List<dev.biosplice.morph.PhobiaRule.ThreatPoint> mixedThreats = List.of(
                new dev.biosplice.morph.PhobiaRule.ThreatPoint(threatOrigin, 8.0),
                new dev.biosplice.morph.PhobiaRule.ThreatPoint(threatOrigin, 15.0)
        );
        Vec3 repelledByLongRange = dev.biosplice.morph.PhobiaRule.computeMagneticRepulsionWithDistances(
                Vec3.ZERO, subjectAtTwelve, mixedThreats, dev.biosplice.morph.PhobiaRule.DEFAULT_MAX_PUSH_SPEED
        );
        assertTrue(repelledByLongRange.x > 0.0);
        Vec3 onlyShortRange = dev.biosplice.morph.PhobiaRule.computeMagneticRepulsionWithDistances(
                Vec3.ZERO, subjectAtTwelve, List.of(new dev.biosplice.morph.PhobiaRule.ThreatPoint(threatOrigin, 8.0)),
                dev.biosplice.morph.PhobiaRule.DEFAULT_MAX_PUSH_SPEED
        );
        assertEquals(Vec3.ZERO, onlyShortRange);
    }

    @Test
    void temptRuleEnforcesResistibleCropPullAndStopRadius() {
        assertTrue(dev.biosplice.morph.TemptRule.DEFAULT.isActive());
        assertThrows(IllegalArgumentException.class, () -> new dev.biosplice.morph.TemptRule(-1.0, 0.1));
        assertThrows(IllegalArgumentException.class, () -> new dev.biosplice.morph.TemptRule(8.0, Double.NaN));

        Vec3 lure = new Vec3(5.0, 64.0, 0.0);
        Vec3 subject = new Vec3(0.0, 64.0, 0.0);
        Vec3 pulled = dev.biosplice.morph.TemptRule.computeMagneticTemptation(
                Vec3.ZERO, subject, List.of(lure), dev.biosplice.morph.TemptRule.DEFAULT
        );
        assertTrue(pulled.x > 0.0);
        assertTrue(pulled.x <= dev.biosplice.morph.TemptRule.DEFAULT.maxPullSpeed() + 1e-9);
        assertEquals(0.0, pulled.y, 1e-9);

        Vec3 resisting = new Vec3(-0.30, 0.0, 0.0);
        Vec3 resisted = dev.biosplice.morph.TemptRule.computeMagneticTemptation(
                resisting, subject, List.of(lure), dev.biosplice.morph.TemptRule.DEFAULT
        );
        assertTrue(resisted.x < 0.0);
        assertTrue(resisted.x > resisting.x);

        Vec3 tooClose = new Vec3(4.0, 64.0, 0.0);
        assertEquals(Vec3.ZERO, dev.biosplice.morph.TemptRule.computeMagneticTemptation(
                Vec3.ZERO, tooClose, List.of(lure), dev.biosplice.morph.TemptRule.DEFAULT
        ));

        Vec3 outOfRange = new Vec3(-5.0, 64.0, 0.0);
        assertEquals(Vec3.ZERO, dev.biosplice.morph.TemptRule.computeMagneticTemptation(
                Vec3.ZERO, outOfRange, List.of(lure), dev.biosplice.morph.TemptRule.DEFAULT
        ));

        Vec3 farAbove = new Vec3(0.0, 72.0, 0.0);
        assertEquals(Vec3.ZERO, dev.biosplice.morph.TemptRule.computeMagneticTemptation(
                Vec3.ZERO, farAbove, List.of(lure), dev.biosplice.morph.TemptRule.DEFAULT
        ));
    }

    @Test
    void morphConversionResolvesAllVanillaTransformations() {
        assertInstanceOf(
                dev.biosplice.morph.MorphConversion.ConversionOutcome.ChargeCreeper.class,
                dev.biosplice.morph.MorphConversion.resolveLightning("creeper")
        );
        assertInstanceOf(
                dev.biosplice.morph.MorphConversion.ConversionOutcome.DeoxidizeCopperGolem.class,
                dev.biosplice.morph.MorphConversion.resolveLightning("copper_golem")
        );
        dev.biosplice.morph.MorphConversion.ConversionOutcome.MorphToSpecies witch = assertInstanceOf(
                dev.biosplice.morph.MorphConversion.ConversionOutcome.MorphToSpecies.class,
                dev.biosplice.morph.MorphConversion.resolveLightning("villager")
        );
        assertEquals(Identifier.withDefaultNamespace("witch"), witch.targetMobId());
        assertEquals(dev.biosplice.morph.MorphConversion.ConversionCause.LIGHTNING, witch.cause());

        dev.biosplice.morph.MorphConversion.ConversionOutcome.MorphToSpecies pigman = assertInstanceOf(
                dev.biosplice.morph.MorphConversion.ConversionOutcome.MorphToSpecies.class,
                dev.biosplice.morph.MorphConversion.resolveLightning("pig")
        );
        assertEquals(Identifier.withDefaultNamespace("zombified_piglin"), pigman.targetMobId());
        assertInstanceOf(
                dev.biosplice.morph.MorphConversion.ConversionOutcome.None.class,
                dev.biosplice.morph.MorphConversion.resolveLightning("cow")
        );

        assertInstanceOf(
                dev.biosplice.morph.MorphConversion.ConversionOutcome.None.class,
                dev.biosplice.morph.MorphConversion.resolvePowderSnowFreeze("skeleton", 299)
        );
        dev.biosplice.morph.MorphConversion.ConversionOutcome.MorphToSpecies stray = assertInstanceOf(
                dev.biosplice.morph.MorphConversion.ConversionOutcome.MorphToSpecies.class,
                dev.biosplice.morph.MorphConversion.resolvePowderSnowFreeze("skeleton", 300)
        );
        assertEquals(Identifier.withDefaultNamespace("stray"), stray.targetMobId());
        assertEquals(dev.biosplice.morph.MorphConversion.ConversionCause.POWDER_SNOW, stray.cause());

        assertInstanceOf(
                dev.biosplice.morph.MorphConversion.ConversionOutcome.None.class,
                dev.biosplice.morph.MorphConversion.resolveDimensionZombification("piglin", true, 400)
        );
        assertInstanceOf(
                dev.biosplice.morph.MorphConversion.ConversionOutcome.None.class,
                dev.biosplice.morph.MorphConversion.resolveDimensionZombification("piglin", false, 299)
        );
        dev.biosplice.morph.MorphConversion.ConversionOutcome.MorphToSpecies zPiglin = assertInstanceOf(
                dev.biosplice.morph.MorphConversion.ConversionOutcome.MorphToSpecies.class,
                dev.biosplice.morph.MorphConversion.resolveDimensionZombification("piglin", false, 300)
        );
        assertEquals(Identifier.withDefaultNamespace("zombified_piglin"), zPiglin.targetMobId());
        dev.biosplice.morph.MorphConversion.ConversionOutcome.MorphToSpecies zBrute = assertInstanceOf(
                dev.biosplice.morph.MorphConversion.ConversionOutcome.MorphToSpecies.class,
                dev.biosplice.morph.MorphConversion.resolveDimensionZombification("piglin_brute", false, 300)
        );
        assertEquals(Identifier.withDefaultNamespace("zombified_piglin"), zBrute.targetMobId());
        dev.biosplice.morph.MorphConversion.ConversionOutcome.MorphToSpecies zoglin = assertInstanceOf(
                dev.biosplice.morph.MorphConversion.ConversionOutcome.MorphToSpecies.class,
                dev.biosplice.morph.MorphConversion.resolveDimensionZombification("hoglin", false, 300)
        );
        assertEquals(Identifier.withDefaultNamespace("zoglin"), zoglin.targetMobId());

        dev.biosplice.morph.MorphConversion.ConversionOutcome.MorphToSpecies zVillager = assertInstanceOf(
                dev.biosplice.morph.MorphConversion.ConversionOutcome.MorphToSpecies.class,
                dev.biosplice.morph.MorphConversion.resolveZombieInfection("villager", "zombie")
        );
        assertEquals(Identifier.withDefaultNamespace("zombie_villager"), zVillager.targetMobId());
        assertInstanceOf(
                dev.biosplice.morph.MorphConversion.ConversionOutcome.MorphToSpecies.class,
                dev.biosplice.morph.MorphConversion.resolveZombieInfection("villager", "drowned")
        );
        assertInstanceOf(
                dev.biosplice.morph.MorphConversion.ConversionOutcome.None.class,
                dev.biosplice.morph.MorphConversion.resolveZombieInfection("villager", "skeleton")
        );
        assertInstanceOf(
                dev.biosplice.morph.MorphConversion.ConversionOutcome.None.class,
                dev.biosplice.morph.MorphConversion.resolveZombieInfection("cow", "zombie")
        );
    }

    @Test
    void injectorStrikePoseFollowsHelixStrikeAndForcefulYankPhases() {
        var idle = dev.biosplice.morph.RestraintRigKinematics.computeStrikePose(0.0f, 0.0f, false);
        assertEquals(dev.biosplice.morph.RestraintRigKinematics.InjectorMotion.IDLE, idle.motion());

        var extending = dev.biosplice.morph.RestraintRigKinematics.computeStrikePose(0.95f, 0.0f, false);
        assertEquals(dev.biosplice.morph.RestraintRigKinematics.InjectorMotion.EXTENDING, extending.motion());
        assertTrue(extending.rearBack() > 0.0f);
        assertEquals(0.0f, extending.lunge(), 1e-4f);

        var rearing = dev.biosplice.morph.RestraintRigKinematics.computeStrikePose(1.0f, 0.35f, false);
        assertEquals(dev.biosplice.morph.RestraintRigKinematics.InjectorMotion.STRIKING, rearing.motion());
        assertTrue(rearing.rearBack() > 0.7f);
        assertEquals(0.0f, rearing.lunge(), 1e-4f);

        var lunging = dev.biosplice.morph.RestraintRigKinematics.computeStrikePose(1.0f, 0.70f, false);
        assertEquals(dev.biosplice.morph.RestraintRigKinematics.InjectorMotion.STRIKING, lunging.motion());
        assertTrue(lunging.lunge() > 0.8f);
        assertTrue(lunging.pinExpose() > 0.8f);

        var injecting = dev.biosplice.morph.RestraintRigKinematics.computeStrikePose(1.0f, 1.0f, false);
        assertEquals(dev.biosplice.morph.RestraintRigKinematics.InjectorMotion.INJECTING, injecting.motion());
        assertEquals(1.0f, injecting.lunge(), 1e-4f);

        var yanking = dev.biosplice.morph.RestraintRigKinematics.computeStrikePose(1.0f, 0.45f, true);
        assertEquals(dev.biosplice.morph.RestraintRigKinematics.InjectorMotion.YANKING_OUT, yanking.motion());
        assertTrue(yanking.recoil() > 0.5f);
        assertTrue(yanking.lunge() < 0.8f);

        var retracting = dev.biosplice.morph.RestraintRigKinematics.computeStrikePose(0.50f, 0.0f, true);
        assertEquals(dev.biosplice.morph.RestraintRigKinematics.InjectorMotion.RETRACTING, retracting.motion());
        assertEquals(0.0f, retracting.lunge(), 1e-4f);
    }

    @Test
    void allayProfileGrantsPassiveRegenerationAndSlowFall() {
        var allay = dev.biosplice.morph.MorphSpeciesTraits.forSpecies("allay");
        assertTrue(allay.hasTalent(dev.biosplice.morph.MorphSpeciesTraits.Talent.PASSIVE_REGEN));
        assertTrue(allay.hasTalent(dev.biosplice.morph.MorphSpeciesTraits.Talent.SLOW_FALL));
        var chicken = dev.biosplice.morph.MorphSpeciesTraits.forSpecies("chicken");
        assertFalse(chicken.hasTalent(dev.biosplice.morph.MorphSpeciesTraits.Talent.PASSIVE_REGEN));
    }

    @Test
    void featureDevelopmentStagesRunOrSkipBySpeciesAndRespectConfigSpeed() {
        BioSpliceConfig cfg = new BioSpliceConfig();
        cfg.overallSpeedMultiplier = 2.0;
        cfg.bodyFeaturesStageSpeed = 2.0;
        cfg.headFeaturesStageSpeed = 2.0;

        TransformProgressEngine full = new TransformProgressEngine(true, true);
        boolean sawBodyFeatures = false;
        boolean sawHeadFeatures = false;
        for (int i = 0; i < 800 && !full.isCompleted(); i++) {
            full.tick(cfg);
            if (full.stage() == TransformStage.BODY_FEATURES) {
                sawBodyFeatures = true;
            }
            if (full.stage() == TransformStage.HEAD_FEATURES) {
                sawHeadFeatures = true;
            }
        }
        assertTrue(full.isCompleted());
        assertTrue(sawBodyFeatures);
        assertTrue(sawHeadFeatures);

        TransformProgressEngine skipped = new TransformProgressEngine(false, false);
        boolean skippedSawBody = false;
        boolean skippedSawHead = false;
        for (int i = 0; i < 800 && !skipped.isCompleted(); i++) {
            skipped.tick(cfg);
            if (skipped.stage() == TransformStage.BODY_FEATURES) {
                skippedSawBody = true;
            }
            if (skipped.stage() == TransformStage.HEAD_FEATURES) {
                skippedSawHead = true;
            }
        }
        assertTrue(skipped.isCompleted());
        assertFalse(skippedSawBody);
        assertFalse(skippedSawHead);
    }

    @Test
    void restraintPhysicsUseDampedHarmonicSpringAndApertureBeforeLaunch() {
        assertEquals(0.0f, dev.biosplice.morph.RestraintRigKinematics.dampedHarmonic(0.0f, 0.42f, 9.0f), 1e-4f);
        assertEquals(1.0f, dev.biosplice.morph.RestraintRigKinematics.dampedHarmonic(1.0f, 0.42f, 9.0f), 1e-4f);
        float peak = 0.0f;
        for (int i = 1; i < 40; i++) {
            peak = Math.max(peak, dev.biosplice.morph.RestraintRigKinematics.dampedHarmonic(i / 40.0f, 0.42f, 9.0f));
        }
        assertTrue(peak > 1.05f);

        assertTrue(dev.biosplice.morph.RestraintRigKinematics.inertialAccelerate(0.5f) < 0.30f);
        assertTrue(dev.biosplice.morph.RestraintRigKinematics.inertialDecelerate(0.5f) > 0.80f);

        var apertureOpening = dev.biosplice.morph.RestraintRigKinematics.evaluatePodRig(
                MorphPhase.LOCKING, TransformStage.LOCKING, 28, 0.0f
        );
        assertTrue(apertureOpening.apertureOpen() > 0.25f);
        assertEquals(0.0f, apertureOpening.boxExtend(), 1e-4f);

        var midFlight = dev.biosplice.morph.RestraintRigKinematics.evaluatePodRig(
                MorphPhase.LOCKING, TransformStage.LOCKING, 48, 0.0f
        );
        assertTrue(midFlight.boxExtend() > 0.25f);
        assertTrue(midFlight.hookSpread() > 0.20f);
        assertInstanceOf(dev.biosplice.morph.RestraintRigKinematics.RigPhase.HookLaunching.class, midFlight.phase());
    }

    @Test
    void subjectNameEnforcesAnvilValidationAndWireRoundTrip() {
        assertEquals(50, dev.biosplice.type.SubjectName.MAX_LENGTH);
        var empty = dev.biosplice.type.SubjectName.parse("   ");
        assertInstanceOf(dev.biosplice.type.SubjectName.ParseResult.Valid.class, empty);
        assertEquals(dev.biosplice.type.SubjectName.DEFAULT, ((dev.biosplice.type.SubjectName.ParseResult.Valid) empty).name());

        var valid = dev.biosplice.type.SubjectName.parse("  Subject-01  ");
        var validResult = assertInstanceOf(dev.biosplice.type.SubjectName.ParseResult.Valid.class, valid);
        assertEquals("Subject-01", validResult.name().wireValue());
        assertEquals("Subject-01", validResult.name().resolveDisplayName("Wolf"));
        assertEquals("Wolf", dev.biosplice.type.SubjectName.DEFAULT.resolveDisplayName("Wolf"));

        var tooLong = dev.biosplice.type.SubjectName.parse("A".repeat(dev.biosplice.type.SubjectName.MAX_LENGTH + 1));
        var tooLongResult = assertInstanceOf(dev.biosplice.type.SubjectName.ParseResult.TooLong.class, tooLong);
        assertEquals(51, tooLongResult.actualLength());
        assertEquals(50, tooLongResult.maxLength());
        assertInstanceOf(
                dev.biosplice.type.SubjectName.ParseResult.TooLong.class,
                dev.biosplice.type.SubjectName.parse("   " + "A".repeat(dev.biosplice.type.SubjectName.MAX_LENGTH))
        );

        var invalidChars = dev.biosplice.type.SubjectName.parse("Test\u00a7cName\n");
        var invalidResult = assertInstanceOf(dev.biosplice.type.SubjectName.ParseResult.InvalidCharacters.class, invalidChars);
        assertEquals("TestcName", invalidResult.sanitized().wireValue());

        assertTrue(dev.biosplice.type.SubjectName.isAllowedInput("Normal Name 123"));
        assertFalse(dev.biosplice.type.SubjectName.isAllowedInput("Bad\u00a7Name"));
        assertFalse(dev.biosplice.type.SubjectName.isAllowedInput("X".repeat(51)));

        assertThrows(IllegalArgumentException.class, () -> new dev.biosplice.type.SubjectName.Custom("   "));
        assertThrows(IllegalArgumentException.class, () -> new dev.biosplice.type.SubjectName.Custom("Bad\u00a7Char"));
        assertThrows(IllegalArgumentException.class, () -> new dev.biosplice.type.SubjectName.Custom("A".repeat(51)));

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        dev.biosplice.type.SubjectName.STREAM_CODEC.encode(buf, validResult.name());
        dev.biosplice.type.SubjectName decoded = dev.biosplice.type.SubjectName.STREAM_CODEC.decode(buf);
        assertEquals(validResult.name(), decoded);
    }

    @Test
    void speciesFeatureProfileFeatureGrowthAndLimblessCoreRigMaintainTypeInvariants() {
        var bee = dev.biosplice.morph.SpeciesFeatureProfile.forSpecies("minecraft:bee");
        assertTrue(bee.hasBodyFeatures());
        assertTrue(bee.hasHeadFeatures());
        assertFalse(bee.limbless());
        var slime = dev.biosplice.morph.SpeciesFeatureProfile.forSpecies("minecraft:slime");
        assertFalse(slime.hasBodyFeatures());
        assertFalse(slime.hasHeadFeatures());
        assertTrue(slime.limbless());
        var endermite = dev.biosplice.morph.SpeciesFeatureProfile.forSpecies("minecraft:endermite");
        assertTrue(endermite.hasBodyFeatures());
        assertFalse(endermite.hasHeadFeatures());
        assertTrue(endermite.limbless());

        var limblessEngine = new dev.biosplice.morph.TransformProgressEngine(endermite);
        var normalEngine = new dev.biosplice.morph.TransformProgressEngine(bee);
        var cfg = new dev.biosplice.config.BioSpliceConfig();
        int limblessLimbTicks = 0;
        int normalLimbTicks = 0;
        for (int i = 0; i < 600; i++) {
            limblessEngine.tick(cfg);
            if (limblessEngine.stage() == dev.biosplice.morph.TransformStage.LIMBS) limblessLimbTicks++;
            normalEngine.tick(cfg);
            if (normalEngine.stage() == dev.biosplice.morph.TransformStage.LIMBS) normalLimbTicks++;
        }
        assertTrue(limblessLimbTicks > normalLimbTicks);

        var centerFront = dev.biosplice.morph.DirectionalSkinMath.lookup(23, 25, dev.biosplice.morph.DirectionalSkinMath.TorsoSpreadOrigin.CENTER_SPINE);
        var sideMid = dev.biosplice.morph.DirectionalSkinMath.lookup(16, 25, dev.biosplice.morph.DirectionalSkinMath.TorsoSpreadOrigin.CENTER_SPINE);
        var topCap = dev.biosplice.morph.DirectionalSkinMath.lookup(22, 17, dev.biosplice.morph.DirectionalSkinMath.TorsoSpreadOrigin.CENTER_SPINE);
        assertTrue(centerFront.spreadCoord() < sideMid.spreadCoord());
        assertTrue(sideMid.spreadCoord() < topCap.spreadCoord());

        var growth = new dev.biosplice.morph.FeatureGrowth(
                new UnitInterval(0.5f), new UnitInterval(0.25f), new UnitInterval(0.75f)
        );
        assertEquals(0.5f, growth.wings().value(), 1e-5f);
        assertEquals(0.25f, growth.tail().value(), 1e-5f);
        assertEquals(0.75f, growth.headAppendages().value(), 1e-5f);

        var tinyDims = dev.biosplice.morph.RestraintRigKinematics.computeLimblessCoreDimensions(0.20f, 0.20f);
        assertEquals(0.135f * 0.38f, tinyDims.halfX(), 1e-4f);
        var hugeDims = dev.biosplice.morph.RestraintRigKinematics.computeLimblessCoreDimensions(3.0f, 3.0f);
        assertEquals(0.135f * 1.50f, hugeDims.halfX(), 1e-4f);

        var coreStowed = dev.biosplice.morph.RestraintRigKinematics.evaluateLimblessCoreRig(
                true, 0.20f, MorphPhase.PARTIAL_MORPH, 0.0f
        );
        assertInstanceOf(dev.biosplice.morph.RestraintRigKinematics.RigPhase.Stowed.class, coreStowed.phase());

        var coreInjecting = dev.biosplice.morph.RestraintRigKinematics.evaluateLimblessCoreRig(
                true, 1.0f, MorphPhase.PARTIAL_MORPH, 0.0f
        );
        assertInstanceOf(dev.biosplice.morph.RestraintRigKinematics.RigPhase.Injecting.class, coreInjecting.phase());
        assertEquals(1.0f, coreInjecting.pinDepth(), 1e-4f);

        var coreRetracting = dev.biosplice.morph.RestraintRigKinematics.evaluateLimblessCoreRig(
                true, 1.0f, MorphPhase.STABILIZING, 0.80f
        );
        assertInstanceOf(dev.biosplice.morph.RestraintRigKinematics.RigPhase.Retracting.class, coreRetracting.phase());
    }

    @Test
    void labMonitorTelemetryAbsorbedLimbArmsAndContainerVialHierarchyHoldInvariants() throws Exception {
        assertEquals("Shrinking the body of Steve", dev.biosplice.morph.LabMonitorTelemetry.formatScaleStatus("Steve", 0.45f));
        assertEquals("Growing the body of Steve", dev.biosplice.morph.LabMonitorTelemetry.formatScaleStatus("Steve", 1.85f));
        assertEquals("Adjusting the body of Steve", dev.biosplice.morph.LabMonitorTelemetry.formatScaleStatus("Steve", 1.0f));

        var armIdle = dev.biosplice.morph.LabMonitorTelemetry.evaluateArmTelemetry(
                MorphPhase.IDLE, TransformStage.IDLE, 0.0f, 0.0f, 0.0f, false,
                dev.biosplice.morph.LabMonitorTelemetry.ArmRole.LEFT_ARM, "Steve", "Endermite"
        );
        assertEquals(dev.biosplice.morph.LabMonitorTelemetry.TrafficLight.GREEN, armIdle.light());

        var armGrab = dev.biosplice.morph.LabMonitorTelemetry.evaluateArmTelemetry(
                MorphPhase.LOCKING, TransformStage.LOCKING, 0.0f, 0.0f, 0.5f, false,
                dev.biosplice.morph.LabMonitorTelemetry.ArmRole.RIGHT_ARM, "Steve", "Wolf"
        );
        assertEquals(dev.biosplice.morph.LabMonitorTelemetry.TrafficLight.YELLOW, armGrab.light());
        assertTrue(armGrab.detailLine().contains("Steve"));

        var armInject = dev.biosplice.morph.LabMonitorTelemetry.evaluateArmTelemetry(
                MorphPhase.PARTIAL_MORPH, TransformStage.LIMBS, 0.5f, 0.0f, 0.5f, false,
                dev.biosplice.morph.LabMonitorTelemetry.ArmRole.LEFT_ARM, "Steve", "Wolf"
        );
        assertEquals(dev.biosplice.morph.LabMonitorTelemetry.TrafficLight.RED, armInject.light());
        assertEquals("Injecting DNA of Wolf to Steve", armInject.detailLine());

        var limblessLimbArmAfterAbsorb = dev.biosplice.morph.LabMonitorTelemetry.evaluateArmTelemetry(
                MorphPhase.PARTIAL_MORPH, TransformStage.TORSO, 1.0f, 0.5f, 0.6f, true,
                dev.biosplice.morph.LabMonitorTelemetry.ArmRole.LEFT_ARM, "Steve", "Endermite"
        );
        assertEquals(dev.biosplice.morph.LabMonitorTelemetry.TrafficLight.GREEN, limblessLimbArmAfterAbsorb.light());

        var limblessTorsoArm = dev.biosplice.morph.LabMonitorTelemetry.evaluateArmTelemetry(
                MorphPhase.PARTIAL_MORPH, TransformStage.TORSO, 1.0f, 0.5f, 0.6f, true,
                dev.biosplice.morph.LabMonitorTelemetry.ArmRole.TORSO, "Steve", "Endermite"
        );
        assertEquals(dev.biosplice.morph.LabMonitorTelemetry.TrafficLight.RED, limblessTorsoArm.light());
        assertEquals("Injecting DNA of Endermite to Steve", limblessTorsoArm.detailLine());

        var helmetActive = dev.biosplice.morph.LabMonitorTelemetry.evaluateHelmetTelemetry(
                MorphPhase.PARTIAL_MORPH, TransformStage.HEAD, 0.5f, 0.7f, "Steve", "Endermite"
        );
        assertEquals(dev.biosplice.morph.LabMonitorTelemetry.TrafficLight.RED, helmetActive.light());
        assertEquals("Rewriting neural matrix of Steve", helmetActive.detailLine());

        var absorbedPlan = dev.biosplice.morph.BodySwapPlan.evaluate(
                dev.biosplice.morph.MorphProportionMath.TargetProportions.IDENTITY,
                dev.biosplice.morph.RigAnatomy.LIMBLESS,
                new dev.biosplice.morph.StageProgresses(
                        UnitInterval.ONE, UnitInterval.ONE, new UnitInterval(0.5f), UnitInterval.ZERO, new UnitInterval(0.6f)
                )
        );
        assertInstanceOf(dev.biosplice.morph.BodySwapPlan.LimbState.Absorbed.class, absorbedPlan.arms());
        assertInstanceOf(dev.biosplice.morph.BodySwapPlan.LimbState.Absorbed.class, absorbedPlan.legs());
        assertEquals(0.0f, absorbedPlan.arms().cuffRetractFactor(), 1e-5f);
        assertEquals(0.0f, dev.biosplice.morph.RestraintRigKinematics.resolveLimbArmExtend(0.85f, absorbedPlan.arms()), 1e-5f);
        assertEquals(0.85f, dev.biosplice.morph.RestraintRigKinematics.resolveLimbArmExtend(0.85f, dev.biosplice.morph.BodySwapPlan.LimbState.PLAYER_INTACT), 1e-5f);

        var saveMethod = dev.biosplice.block.BioContainerBlockEntity.class.getDeclaredMethod("saveAdditional", net.minecraft.world.level.storage.ValueOutput.class);
        var loadMethod = dev.biosplice.block.BioContainerBlockEntity.class.getDeclaredMethod("loadAdditional", net.minecraft.world.level.storage.ValueInput.class);
        assertTrue(java.lang.reflect.Modifier.isFinal(saveMethod.getModifiers()));
        assertTrue(java.lang.reflect.Modifier.isFinal(loadMethod.getModifiers()));
        assertTrue(dev.biosplice.block.BioContainerBlockEntity.class.isAssignableFrom(dev.biosplice.block.VialPurifierBlockEntity.class));
        assertTrue(dev.biosplice.block.BioContainerBlockEntity.class.isAssignableFrom(dev.biosplice.block.DnaSplicerBlockEntity.class));
        assertTrue(dev.biosplice.block.BioContainerBlockEntity.class.isAssignableFrom(dev.biosplice.block.DnaAnalyzerBlockEntity.class));
        assertTrue(dev.biosplice.block.BioContainerBlockEntity.class.isAssignableFrom(dev.biosplice.block.CryoFreezerBlockEntity.class));
        assertTrue(dev.biosplice.block.BioContainerBlockEntity.class.isAssignableFrom(dev.biosplice.block.BioConveyorControllerBlockEntity.class));
        assertTrue(dev.biosplice.block.BioContainerBlockEntity.class.isAssignableFrom(dev.biosplice.block.DnaReconfiguratorBlockEntity.class));

        assertTrue(dev.biosplice.item.PurifiableVial.class.isAssignableFrom(dev.biosplice.item.PurifiableMaterialItem.class));
        assertFalse(dev.biosplice.item.DecayableVial.class.isAssignableFrom(dev.biosplice.item.PurifiableMaterialItem.class));
        assertFalse(dev.biosplice.item.PurifiableVial.class.isAssignableFrom(dev.biosplice.item.BioMaterialItem.class));
        assertTrue(dev.biosplice.item.DecayableVial.class.isAssignableFrom(dev.biosplice.item.DnaVialItem.class));
        assertTrue(dev.biosplice.item.DecayableVial.class.isAssignableFrom(dev.biosplice.item.SplicedVialItem.class));
        assertTrue(dev.biosplice.item.PurifiableVial.class.isAssignableFrom(dev.biosplice.item.DecayableVial.class));

        assertEquals(dev.biosplice.morph.MorphProportionMath.PartRegion.TAIL,
                dev.biosplice.morph.MorphProportionMath.classifyPartPath("root/tentacle0"));
        assertTrue(dev.biosplice.morph.SpeciesFeatureProfile.forSpecies("minecraft:squid").hasBodyFeatures());
        assertTrue(dev.biosplice.morph.SpeciesFeatureProfile.forSpecies("minecraft:ghast").hasBodyFeatures());

        var center = new net.minecraft.world.phys.Vec3(0.5, 0.0, 0.5);
        var arm1 = new net.minecraft.core.BlockPos(-2, 0, 0);
        var arm2 = new net.minecraft.core.BlockPos(2, 0, 0);
        var arm3 = new net.minecraft.core.BlockPos(-2, 2, 0);
        var arm4 = new net.minecraft.core.BlockPos(2, 2, 0);
        var arm5 = new net.minecraft.core.BlockPos(0, 1, 2);
        var fiveArms = java.util.List.of(arm1, arm2, arm3, arm4, arm5);
        assertEquals(dev.biosplice.morph.LabMonitorTelemetry.ArmRole.LEFT_LEG,
                dev.biosplice.morph.LabMonitorTelemetry.classifyArmRole(arm1, fiveArms, center, true, TransformStage.LIMBS, 0.20f));
        assertEquals(dev.biosplice.morph.LabMonitorTelemetry.ArmRole.TORSO,
                dev.biosplice.morph.LabMonitorTelemetry.classifyArmRole(arm4, fiveArms, center, true, TransformStage.LIMBS, 0.55f));
        assertEquals(dev.biosplice.morph.LabMonitorTelemetry.ArmRole.TORSO,
                dev.biosplice.morph.LabMonitorTelemetry.classifyArmRole(arm4, fiveArms, center, true, TransformStage.TORSO, 0.0f));
    }

    @Test
    void fusedBodyStagePlanAndWingExtrusionClip() {
        var squidProfile = dev.biosplice.morph.SpeciesFeatureProfile.forSpecies("minecraft:squid");
        assertTrue(squidProfile.fusedBody());
        assertTrue(squidProfile.hasBodyFeatures());
        var squidPlan = squidProfile.stagePlan();
        assertTrue(squidPlan.indexOf(TransformStage.HEAD) < squidPlan.indexOf(TransformStage.BODY_FEATURES));

        var allayProfile = dev.biosplice.morph.SpeciesFeatureProfile.forSpecies("minecraft:allay");
        assertFalse(allayProfile.fusedBody());
        var allayPlan = allayProfile.stagePlan();
        assertTrue(allayPlan.indexOf(TransformStage.BODY_FEATURES) < allayPlan.indexOf(TransformStage.HEAD));

        dev.biosplice.config.BioSpliceConfig cfg = new dev.biosplice.config.BioSpliceConfig();
        var engine = new dev.biosplice.morph.TransformProgressEngine(squidProfile);
        float prevOverall = 0.0f;
        boolean sawHead = false;
        boolean sawBodyFeaturesAfterHead = false;
        for (int i = 0; i < 6000 && !engine.isCompleted(); i++) {
            engine.tick(cfg);
            float overall = engine.overallProgress();
            assertTrue(overall >= prevOverall - 1e-5f);
            prevOverall = overall;
            var progresses = engine.toStageProgresses();
            if (engine.stage() == TransformStage.HEAD) {
                sawHead = true;
                assertEquals(0.0f, progresses.bodyFeatures().value(), 1e-5f);
            }
            if (engine.stage() == TransformStage.BODY_FEATURES) {
                assertTrue(sawHead);
                assertEquals(1.0f, progresses.head().value(), 1e-5f);
                sawBodyFeaturesAfterHead = true;
            }
        }
        assertTrue(engine.isCompleted());
        assertTrue(sawHead);
        assertTrue(sawBodyFeaturesAfterHead);
        assertEquals(1.0f, engine.overallProgress(), 1e-5f);

        var swappableProps = new MorphProportionMath.TargetProportions(
                true,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.5f, 1.0f,
                0.0f, 0.2f, 0.0f,
                false, true, false, false, true, false, false
        );
        var duringTorso = dev.biosplice.morph.BodySwapPlan.evaluate(
                swappableProps,
                dev.biosplice.morph.RigAnatomy.LIMBLESS,
                new dev.biosplice.morph.StageProgresses(
                        UnitInterval.ONE, UnitInterval.ONE, UnitInterval.ONE, UnitInterval.ZERO, UnitInterval.ZERO
                ),
                true
        );
        assertInstanceOf(dev.biosplice.morph.BodySwapPlan.RegionState.PlayerIntact.class, duringTorso.torso());
        assertInstanceOf(dev.biosplice.morph.BodySwapPlan.RegionState.PlayerIntact.class, duringTorso.head());

        var duringCraniumMerge = dev.biosplice.morph.BodySwapPlan.evaluate(
                swappableProps,
                dev.biosplice.morph.RigAnatomy.LIMBLESS,
                new dev.biosplice.morph.StageProgresses(
                        UnitInterval.ONE, UnitInterval.ONE, UnitInterval.ONE, new UnitInterval(0.25f), UnitInterval.ZERO
                ),
                true
        );
        assertInstanceOf(dev.biosplice.morph.BodySwapPlan.RegionState.MergingIntoCore.class, duringCraniumMerge.head());
        assertInstanceOf(dev.biosplice.morph.BodySwapPlan.RegionState.PlayerIntact.class, duringCraniumMerge.torso());

        var duringFusedSwap = dev.biosplice.morph.BodySwapPlan.evaluate(
                swappableProps,
                dev.biosplice.morph.RigAnatomy.LIMBLESS,
                new dev.biosplice.morph.StageProgresses(
                        UnitInterval.ONE, UnitInterval.ONE, UnitInterval.ONE, new UnitInterval(0.85f), UnitInterval.ZERO
                ),
                true
        );
        assertInstanceOf(dev.biosplice.morph.BodySwapPlan.RegionState.Merged.class, duringFusedSwap.head());
        assertTrue(duringFusedSwap.hidePlayerHead());
        assertTrue(duringFusedSwap.torso().targetSwapFactor() > 0.0f);

        assertEquals(dev.biosplice.morph.MorphProportionMath.ClipDirection.POS_Z,
                dev.biosplice.morph.MorphProportionMath.pickWingClipDirection("root/left_wing", 0.0f, 5.0f, 5.0f, 0.0f));
        assertEquals(dev.biosplice.morph.MorphProportionMath.ClipDirection.POS_Z,
                dev.biosplice.morph.MorphProportionMath.pickWingClipDirection("root/right_wing", 0.0f, 5.0f, 5.0f, 0.0f));
        assertEquals(dev.biosplice.morph.MorphProportionMath.ClipDirection.POS_X,
                dev.biosplice.morph.MorphProportionMath.pickWingClipDirection("root/left_wing", 8.0f, 1.0f, 4.0f, 2.0f));
    }

    @Test
    void restraintAnchorMapperTracksCreeperFrontLegsAndCustomOverrides() {
        var armParts = java.util.Map.of(
                "right_front_leg", new MorphProportionMath.PartBounds(-0.25f, 1.125f, -0.375f, 0.0f, 1.50f, -0.125f),
                "left_front_leg", new MorphProportionMath.PartBounds(0.0f, 1.125f, -0.375f, 0.25f, 1.50f, -0.125f)
        );
        var legParts = java.util.Map.of(
                "right_hind_leg", new MorphProportionMath.PartBounds(-0.25f, 1.125f, 0.125f, 0.0f, 1.50f, 0.375f),
                "left_hind_leg", new MorphProportionMath.PartBounds(0.0f, 1.125f, 0.125f, 0.25f, 1.50f, 0.375f)
        );
        var rawLayout = dev.biosplice.morph.RestraintAnchorMapper.measureFromParts(armParts, legParts);
        assertTrue(rawLayout.valid());
        var uprightLayout = assertInstanceOf(
                dev.biosplice.morph.RestraintAnchorMapper.TargetLimbLayout.Measured.class,
                rawLayout.scaledToUpright(1.50f, 1.625f, 1.0f)
        );
        var uprightRu = assertInstanceOf(
                dev.biosplice.morph.RestraintAnchorMapper.AnchorSlot.Anchored.class,
                uprightLayout.rightUpper()
        ).pose();
        assertTrue(uprightRu.y() > 1.25f);
        assertFalse(uprightRu.verticalCuff());

        var playerAnchors = new dev.biosplice.morph.RestraintAnchorMapper.AnchorSet(
                new dev.biosplice.morph.RestraintAnchorMapper.AnchorPose(-0.35f, 0.52f, 0.0f, 0.16f, true),
                new dev.biosplice.morph.RestraintAnchorMapper.AnchorPose(0.35f, 0.52f, 0.0f, 0.16f, true),
                new dev.biosplice.morph.RestraintAnchorMapper.AnchorPose(-0.12f, 1.32f, 0.0f, 0.13f, false),
                new dev.biosplice.morph.RestraintAnchorMapper.AnchorPose(0.12f, 1.32f, 0.0f, 0.13f, false)
        );
        var creeperProps = new MorphProportionMath.TargetProportions(
                true,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.5f, 1.625f,
                0.0f, 0.2f, 0.0f,
                true, true, true, true, false, false, false
        );
        var swapDone = dev.biosplice.morph.BodySwapPlan.evaluate(
                creeperProps,
                RigAnatomy.classify(creeperProps, false, false, false),
                new dev.biosplice.morph.StageProgresses(
                        UnitInterval.ONE, UnitInterval.ONE, UnitInterval.ONE, UnitInterval.ZERO, UnitInterval.ZERO
                )
        );
        var resolved = dev.biosplice.morph.RestraintAnchorMapper.resolveFor("creeper", playerAnchors, uprightLayout, swapDone);
        assertTrue(resolved.rightUpper().y() > 1.25f);
        assertTrue(resolved.leftUpper().y() > 1.25f);
        assertTrue(resolved.rightUpper().z() < 0.0f);
        assertTrue(resolved.rightLower().z() > 0.0f);
        assertFalse(resolved.rightUpper().verticalCuff());

        dev.biosplice.morph.RestraintAnchorMapper custom = new dev.biosplice.morph.RestraintAnchorMapper() {
            @Override
            public boolean supports(String mobPath, RigAnatomy anatomy) {
                return "custom_test_mob".equals(mobPath);
            }

            @Override
            public AnchorSet resolve(AnchorSet pa, TargetLimbLayout tl, BodySwapPlan sp) {
                AnchorPose pinned = new AnchorPose(0.0f, 0.99f, 0.0f, 0.10f, false);
                return new AnchorSet(pinned, pinned, pinned, pinned);
            }
        };
        dev.biosplice.morph.RestraintAnchorMapper.register(custom);
        try {
            var customResolved = dev.biosplice.morph.RestraintAnchorMapper.resolveFor("custom_test_mob", playerAnchors, uprightLayout, swapDone);
            assertEquals(0.99f, customResolved.rightUpper().y(), 1e-5f);
        } finally {
            dev.biosplice.morph.RestraintAnchorMapper.unregister(custom);
        }
    }

    private static void assertUniqueIndexedStates(IndexedState[] states) {
        Set<Integer> ids = new HashSet<>();
        for (IndexedState s : states) {
            assertTrue(ids.add(s.id()));
            assertFalse(s.displayText().isBlank());
        }
    }
}

package dev.biosplice.client;

import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.domain.eggchamber.EggChamberCodec;
import dev.biosplice.domain.eggchamber.MobMorphProfile;
import dev.biosplice.domain.eggchamber.MobMorphProfileRegistry;
import dev.biosplice.domain.eggchamber.TargetMobId;
import dev.biosplice.domain.eggchamber.TransformationState;
import dev.biosplice.morph.EggStageVisualMath;
import dev.biosplice.network.EggStageSyncPayload;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.NullMarked;

import java.util.Optional;
import java.util.UUID;

@NullMarked
public final class ClientEggState {
    public sealed interface EggView permits EggView.Inactive, EggView.Active {
        enum Inactive implements EggView { INSTANCE }

        record Active(
                EggStageVisualMath.EggVisualPhase phase,
                String speciesId,
                BlockPos eggPos,
                BlockPos subjectPos,
                BlockPos helmetPos,
                boolean hasHelmet,
                BlockPos armPos,
                boolean hasArm,
                int phaseTicks,
                int phaseDuration,
                int crackPercent,
                int crackStage,
                int strainPercent,
                boolean overheated,
                int exertionPulse,
                TransformationState chamberState
        ) implements EggView {
            public float phaseProgress(float partialTicks) {
                if (phaseDuration <= 0) {
                    return 0.0f;
                }
                return EggStageVisualMath.clamp01((phaseTicks + partialTicks) / (float) phaseDuration);
            }
        }
    }

    private static EggView current = EggView.Inactive.INSTANCE;
    private static float exertionImpulse = 0.0f;
    private static float prevExertionImpulse = 0.0f;
    private static float overheatFlash = 0.0f;
    private static int animTicks = 0;
    private static CameraType savedCameraType = CameraType.FIRST_PERSON;
    private static CameraType lastObservedCameraType = CameraType.FIRST_PERSON;
    private static boolean autoSwitchedThirdPerson = false;
    private static boolean userCameraOverride = false;

    private ClientEggState() {}

    public static void update(EggStageSyncPayload payload) {
        if (!payload.active()) {
            reset();
            return;
        }
        boolean wasInactive = !(current instanceof EggView.Active);
        int prevPulse = current instanceof EggView.Active active ? active.exertionPulse() : -1;
        boolean wasOverheated = current instanceof EggView.Active active && active.overheated();
        EggStageVisualMath.EggVisualPhase phase = EggStageVisualMath.EggVisualPhase.fromOrdinal(payload.phaseOrdinal());
        TransformationState decoded = payload.stateBytes().length > 0
                ? EggChamberCodec.decodeOrIdle(EggChamberCodec.decodeBytes(payload.stateBytes()))
                : TransformationState.Idle.INSTANCE;

        current = new EggView.Active(
                phase,
                payload.speciesId(),
                payload.eggPos(),
                payload.subjectPos(),
                payload.helmetPos(),
                payload.hasHelmet(),
                payload.armPos(),
                payload.hasArm(),
                payload.phaseTicks(),
                Math.max(1, payload.phaseDuration()),
                Math.max(0, Math.min(100, payload.crackPercent())),
                Math.max(0, Math.min(2, payload.crackStage())),
                Math.max(0, Math.min(100, payload.strainPercent())),
                payload.overheated(),
                payload.exertionPulse(),
                decoded
        );
        if (wasInactive && BioSpliceConfig.get().autoThirdPersonInPod) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.options != null) {
                savedCameraType = mc.options.getCameraType();
                if (savedCameraType.isFirstPerson()) {
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    autoSwitchedThirdPerson = true;
                    userCameraOverride = false;
                    lastObservedCameraType = CameraType.THIRD_PERSON_BACK;
                } else {
                    autoSwitchedThirdPerson = false;
                    userCameraOverride = false;
                    lastObservedCameraType = savedCameraType;
                }
            }
        }
        if (prevPulse >= 0 && payload.exertionPulse() > prevPulse) {
            exertionImpulse = Math.max(exertionImpulse, 0.92f);
        }
        if (payload.overheated() && !wasOverheated) {
            overheatFlash = 1.0f;
        }
    }

    public static void triggerLocalExertion(boolean isHit) {
        if (!(current instanceof EggView.Active active) || active.phase() != EggStageVisualMath.EggVisualPhase.INCUBATING) {
            return;
        }
        if (active.overheated()) {
            overheatFlash = Math.max(overheatFlash, 0.75f);
            exertionImpulse = Math.max(exertionImpulse, 0.25f);
            return;
        }
        exertionImpulse = Math.max(exertionImpulse, isHit ? 1.0f : 0.72f);
    }

    public static void clientTick(Minecraft mc) {
        if (!(current instanceof EggView.Active active)) {
            return;
        }
        if (mc.player == null || mc.level == null) {
            reset();
            return;
        }
        if (mc.options != null) {
            CameraType curCam = mc.options.getCameraType();
            if (autoSwitchedThirdPerson && !userCameraOverride && curCam != lastObservedCameraType) {
                userCameraOverride = true;
            }
            lastObservedCameraType = curCam;
        }
        animTicks++;
        prevExertionImpulse = exertionImpulse;
        exertionImpulse = Math.max(0.0f, exertionImpulse * 0.76f - 0.02f);
        if (active.overheated()) {
            overheatFlash = Math.max(overheatFlash * 0.90f, 0.35f);
        } else {
            overheatFlash = Math.max(0.0f, overheatFlash * 0.84f - 0.02f);
        }
        if (active.chamberState() instanceof TransformationState.Idle
                && (active.phase().isTransforming() || active.phase() == EggStageVisualMath.EggVisualPhase.HATCHING)) {
            int nextTicks = Math.min(active.phaseDuration(), active.phaseTicks() + 1);
            current = new EggView.Active(
                    active.phase(),
                    active.speciesId(),
                    active.eggPos(),
                    active.subjectPos(),
                    active.helmetPos(),
                    active.hasHelmet(),
                    active.armPos(),
                    active.hasArm(),
                    nextTicks,
                    active.phaseDuration(),
                    active.crackPercent(),
                    active.crackStage(),
                    active.strainPercent(),
                    active.overheated(),
                    active.exertionPulse(),
                    active.chamberState()
            );
        }
    }

    public static void reset() {
        if (autoSwitchedThirdPerson && !userCameraOverride) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.options != null) {
                mc.options.setCameraType(savedCameraType);
            }
        }
        autoSwitchedThirdPerson = false;
        userCameraOverride = false;
        current = EggView.Inactive.INSTANCE;
        exertionImpulse = 0.0f;
        prevExertionImpulse = 0.0f;
        overheatFlash = 0.0f;
        animTicks = 0;
    }

    public static EggView view() {
        return current;
    }

    public static TransformationState chamberState() {
        return current instanceof EggView.Active active
                ? active.chamberState()
                : TransformationState.Idle.INSTANCE;
    }

    public static boolean isChamberSequenceActive() {
        return current instanceof EggView.Active active
                && !(active.chamberState() instanceof TransformationState.Idle);
    }

    public static boolean isSubject(UUID playerUuid) {
        if (!(current instanceof EggView.Active active)) {
            return false;
        }
        return switch (active.chamberState()) {
            case TransformationState.Idle _ -> false;
            case TransformationState.LockIn s -> s.playerId().equals(playerUuid);
            case TransformationState.Encapsulate s -> s.playerId().equals(playerUuid);
            case TransformationState.BuildEgg s -> s.playerId().equals(playerUuid);
            case TransformationState.SubmergeAndPartialMorph s -> s.playerId().equals(playerUuid);
            case TransformationState.Dissolve s -> s.playerId().equals(playerUuid);
            case TransformationState.PipeTransfer s -> s.playerId().equals(playerUuid);
            case TransformationState.ArmInject s -> s.playerId().equals(playerUuid);
            case TransformationState.IncubationDelay s -> s.playerId().equals(playerUuid);
            case TransformationState.HatchComplete s -> s.playerId().equals(playerUuid);
        };
    }

    public static float activeMorphFactor(UUID playerUuid) {
        if (!isSubject(playerUuid)) {
            return 0.0f;
        }
        return switch (chamberState()) {
            case TransformationState.SubmergeAndPartialMorph s -> s.morphFactor().value();
            case TransformationState.Dissolve _ -> 1.0f;
            case TransformationState.Idle _,
                 TransformationState.LockIn _,
                 TransformationState.Encapsulate _,
                 TransformationState.BuildEgg _,
                 TransformationState.PipeTransfer _,
                 TransformationState.ArmInject _,
                 TransformationState.IncubationDelay _,
                 TransformationState.HatchComplete _ -> 0.0f;
        };
    }

    public static float activePlayerAlpha(UUID playerUuid) {
        if (!isSubject(playerUuid)) {
            return 1.0f;
        }
        return switch (chamberState()) {
            case TransformationState.SubmergeAndPartialMorph s ->
                    Math.max(0.0f, Math.min(1.0f, 1.0f - s.fluidLevel().value() * 1.04f));
            case TransformationState.Dissolve _,
                 TransformationState.PipeTransfer _,
                 TransformationState.ArmInject _,
                 TransformationState.IncubationDelay _ -> 0.0f;
            case TransformationState.Idle _,
                 TransformationState.LockIn _,
                 TransformationState.Encapsulate _,
                 TransformationState.BuildEgg _,
                 TransformationState.HatchComplete _ -> 1.0f;
        };
    }

    public static float activeSubmergeDissolveVisibility(UUID playerUuid) {
        return activePlayerAlpha(playerUuid);
    }

    public static boolean shouldSuppressVanillaPlayerModel(UUID playerUuid) {
        if (!isSubject(playerUuid)) {
            return false;
        }
        return switch (chamberState()) {
            case TransformationState.SubmergeAndPartialMorph s -> s.fluidLevel().value() >= 0.96f;
            case TransformationState.Dissolve _,
                 TransformationState.PipeTransfer _,
                 TransformationState.ArmInject _,
                 TransformationState.IncubationDelay _ -> true;
            case TransformationState.Idle _,
                 TransformationState.LockIn _,
                 TransformationState.Encapsulate _,
                 TransformationState.BuildEgg _,
                 TransformationState.HatchComplete _ -> false;
        };
    }

    public static Optional<MobMorphProfile> activeMorphProfile(UUID playerUuid) {
        if (!isSubject(playerUuid)) {
            return Optional.empty();
        }
        return switch (chamberState()) {
            case TransformationState.Idle _ -> Optional.empty();
            case TransformationState.LockIn s -> Optional.of(MobMorphProfileRegistry.resolveOrDefault(s.targetMob()));
            case TransformationState.Encapsulate s -> Optional.of(MobMorphProfileRegistry.resolveOrDefault(s.targetMob()));
            case TransformationState.BuildEgg s -> Optional.of(MobMorphProfileRegistry.resolveOrDefault(s.targetMob()));
            case TransformationState.SubmergeAndPartialMorph s -> Optional.of(MobMorphProfileRegistry.resolveOrDefault(s.targetMob()));
            case TransformationState.Dissolve s -> Optional.of(MobMorphProfileRegistry.resolveOrDefault(s.targetMob()));
            case TransformationState.PipeTransfer s -> Optional.of(MobMorphProfileRegistry.resolveOrDefault(s.targetMob()));
            case TransformationState.ArmInject s -> Optional.of(MobMorphProfileRegistry.resolveOrDefault(s.targetMob()));
            case TransformationState.IncubationDelay s -> Optional.of(MobMorphProfileRegistry.resolveOrDefault(s.targetMob()));
            case TransformationState.HatchComplete s -> Optional.of(MobMorphProfileRegistry.resolveOrDefault(s.targetMob()));
        };
    }

    public static float activeCameraBlend() {
        return switch (chamberState()) {
            case TransformationState.Idle _ -> 0.0f;
            case TransformationState.LockIn s -> s.cameraBlend().value();
            case TransformationState.Encapsulate _,
                 TransformationState.BuildEgg _,
                 TransformationState.SubmergeAndPartialMorph _,
                 TransformationState.Dissolve _,
                 TransformationState.PipeTransfer _,
                 TransformationState.ArmInject _,
                 TransformationState.IncubationDelay _ -> 1.0f;
            case TransformationState.HatchComplete s -> 1.0f - s.cameraReturnBlend().value();
        };
    }

    public static float chamberOverallProgress(float partialTicks) {
        TransformationState state = chamberState();
        if (state instanceof TransformationState.Idle) {
            return 0.0f;
        }
        int pipeDur = state instanceof TransformationState.PipeTransfer p
                ? p.duration().value()
                : TransformationState.PIPE_TRANSFER_DURATION.value();
        int d1 = TransformationState.LOCK_IN_DURATION.value();
        int d2 = TransformationState.ENCAPSULATE_DURATION.value();
        int d3 = TransformationState.BUILD_EGG_DURATION.value();
        int d4 = TransformationState.SUBMERGE_DURATION.value();
        int d5 = TransformationState.DISSOLVE_DURATION.value();
        int d6 = pipeDur;
        int d7 = TransformationState.ARM_INJECT_DURATION.value();
        int d8 = TransformationState.INCUBATION_DELAY_DURATION.value();
        int d9 = TransformationState.HATCH_COMPLETE_DURATION.value();
        int total = Math.max(1, d1 + d2 + d3 + d4 + d5 + d6 + d7 + d8 + d9);
        int prior = switch (state) {
            case TransformationState.Idle _ -> 0;
            case TransformationState.LockIn _ -> 0;
            case TransformationState.Encapsulate _ -> d1;
            case TransformationState.BuildEgg _ -> d1 + d2;
            case TransformationState.SubmergeAndPartialMorph _ -> d1 + d2 + d3;
            case TransformationState.Dissolve _ -> d1 + d2 + d3 + d4;
            case TransformationState.PipeTransfer _ -> d1 + d2 + d3 + d4 + d5;
            case TransformationState.ArmInject _ -> d1 + d2 + d3 + d4 + d5 + d6;
            case TransformationState.IncubationDelay _ -> d1 + d2 + d3 + d4 + d5 + d6 + d7;
            case TransformationState.HatchComplete _ -> d1 + d2 + d3 + d4 + d5 + d6 + d7 + d8;
        };
        float inState = Math.min(state.stateDuration().value(), state.stateTicks().value() + partialTicks);
        return EggStageVisualMath.clamp01((prior + inState) / (float) total);
    }

    public static String chamberStageLabel() {
        return switch (chamberState()) {
            case TransformationState.Idle _ -> "";
            case TransformationState.LockIn _ -> "Chamber Containment";
            case TransformationState.Encapsulate _ -> "Bio-Encapsulation";
            case TransformationState.BuildEgg _ -> "Calcifying Shell";
            case TransformationState.SubmergeAndPartialMorph _ -> "Cellular Dissolution";
            case TransformationState.Dissolve _ -> "Bio-Homogenization";
            case TransformationState.PipeTransfer _ -> "Helical Siphoning";
            case TransformationState.ArmInject _ -> "Embryonic Infusion";
            case TransformationState.IncubationDelay _ -> "Decoupling Rig";
            case TransformationState.HatchComplete _ -> "Eclosion";
        };
    }

    public static boolean isActive() {
        return current instanceof EggView.Active;
    }

    public static boolean isIncubating() {
        return current instanceof EggView.Active active
                && active.chamberState() instanceof TransformationState.Idle
                && active.phase() == EggStageVisualMath.EggVisualPhase.INCUBATING;
    }

    public static float exertionImpulse(float partialTicks) {
        return EggStageVisualMath.lerp(prevExertionImpulse, exertionImpulse, partialTicks);
    }

    public static float overheatFlash() {
        return overheatFlash;
    }

    public static float timeTicks(float partialTicks) {
        return animTicks + partialTicks;
    }

    public static MobMorphProfile resolveProfileForSpecies(String speciesId) {
        return TargetMobId.parse(speciesId)
                .map(MobMorphProfileRegistry::resolveOrDefault)
                .orElse(MobMorphProfileRegistry.BABY_TURTLE);
    }
}

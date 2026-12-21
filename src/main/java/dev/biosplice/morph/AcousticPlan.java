package dev.biosplice.morph;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class AcousticPlan {
    public enum WorldSound {
        PISTON_CONTRACT,
        IRON_TRAPDOOR_CLOSE,
        BEACON_ACTIVATE,
        BREWING_STAND_BREW,
        BUBBLE_COLUMN,
        BEACON_AMBIENT,
        SLIME_SQUISH,
        BONE_MEAL,
        BEACON_POWER_SELECT,
        FIRE_EXTINGUISH,
        IRON_DOOR_OPEN,
        SPECIES_VOICE_SOFT,
        SPECIES_VOICE_FULL
    }

    public sealed interface AcousticCue permits WorldCue, SubjectCue {}

    public record WorldCue(WorldSound sound, float volume, float pitch) implements AcousticCue {
        public WorldCue {
            if (sound == null) {
                throw new IllegalArgumentException("sound must not be null");
            }
        }
    }

    public record SubjectCue(float volume, float pitch) implements AcousticCue {}

    private AcousticPlan() {}

    public static List<WorldCue> evaluateWorldTick(
            TransformStage stage,
            TransformStage prevStage,
            MorphPhase phase,
            int elapsedTicks,
            boolean scaleJustApplied,
            boolean voiceTriggerReady,
            boolean shapeJustSwapped,
            boolean stabilizeJustEntered,
            boolean completed
    ) {
        List<WorldCue> cues = new ArrayList<>();
        if (elapsedTicks == 18) {
            cues.add(new WorldCue(WorldSound.PISTON_CONTRACT, 0.9f, 1.3f));
            cues.add(new WorldCue(WorldSound.IRON_TRAPDOOR_CLOSE, 0.9f, 0.8f));
        }
        if (elapsedTicks == 38) {
            cues.add(new WorldCue(WorldSound.BEACON_ACTIVATE, 0.7f, 1.4f));
        }

        if (stage == TransformStage.SCALE) {
            if (scaleJustApplied) {
                cues.add(new WorldCue(WorldSound.BREWING_STAND_BREW, 1.0f, 0.85f));
                cues.add(new WorldCue(WorldSound.BUBBLE_COLUMN, 0.9f, 1.1f));
            }
        } else if (stage == TransformStage.LIMBS
                || stage == TransformStage.TORSO
                || stage == TransformStage.BODY_FEATURES
                || stage == TransformStage.HEAD
                || stage == TransformStage.HEAD_FEATURES) {
            if (prevStage == TransformStage.SCALE || prevStage == TransformStage.LOCKING) {
                cues.add(new WorldCue(WorldSound.BEACON_AMBIENT, 1.0f, 0.7f));
            }
            if (stage != prevStage) {
                cues.add(new WorldCue(WorldSound.SLIME_SQUISH, 0.65f, 0.75f));
                cues.add(new WorldCue(WorldSound.BONE_MEAL, 0.7f, 0.65f));
            }
            if (stage == TransformStage.HEAD && voiceTriggerReady) {
                cues.add(new WorldCue(WorldSound.SPECIES_VOICE_SOFT, 0.45f, 0.82f));
            }
        } else if (stage == TransformStage.FINALIZE) {
            if (shapeJustSwapped) {
                cues.add(new WorldCue(WorldSound.BEACON_POWER_SELECT, 1.0f, 1.4f));
                cues.add(new WorldCue(WorldSound.SPECIES_VOICE_FULL, 0.9f, 1.0f));
            }
            if (phase == MorphPhase.STABILIZING) {
                if (stabilizeJustEntered) {
                    cues.add(new WorldCue(WorldSound.FIRE_EXTINGUISH, 0.8f, 1.15f));
                } else if (elapsedTicks % 16 == 0) {
                    cues.add(new WorldCue(WorldSound.PISTON_CONTRACT, 0.65f, 1.45f));
                }
            }
            if (completed) {
                cues.add(new WorldCue(WorldSound.IRON_DOOR_OPEN, 1.0f, 0.85f));
            }
        }
        return cues;
    }

    public static Optional<SubjectCue> evaluateClientHeartbeat(
            MorphPhase phase,
            TransformStage stage,
            float scaleProgress,
            float overallProgress,
            int elapsedTicks,
            boolean enabled
    ) {
        if (!enabled || elapsedTicks <= 0 || phase == null || stage == null) {
            return Optional.empty();
        }
        if (phase != MorphPhase.INJECTING && phase != MorphPhase.PARTIAL_MORPH) {
            return Optional.empty();
        }
        float sp = Float.isFinite(scaleProgress) ? Math.max(0.0f, Math.min(1.0f, scaleProgress)) : 0.0f;
        float op = Float.isFinite(overallProgress) ? Math.max(0.0f, Math.min(1.0f, overallProgress)) : 0.0f;

        if (stage == TransformStage.SCALE) {
            int interval = Math.max(14, Math.round(28.0f - sp * 14.0f));
            if (elapsedTicks % interval == 0) {
                return Optional.of(new SubjectCue(0.60f, 0.95f + sp * 0.40f));
            }
            return Optional.empty();
        }
        if (stage == TransformStage.LIMBS
                || stage == TransformStage.TORSO
                || stage == TransformStage.BODY_FEATURES
                || stage == TransformStage.HEAD
                || stage == TransformStage.HEAD_FEATURES) {
            int interval = Math.max(16, Math.round(36.0f - op * 16.0f));
            if (elapsedTicks % interval == 0) {
                return Optional.of(new SubjectCue(0.55f + op * 0.20f, 1.05f + op * 0.25f));
            }
        }
        return Optional.empty();
    }
}

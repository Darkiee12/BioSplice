package dev.biosplice.domain.trait;

import org.jspecify.annotations.NullMarked;

@NullMarked
public final class TraitChamberTimelineMath {
    private TraitChamberTimelineMath() {}

    public static float armClampProgress01(TraitChamberState.Phase phase, float u) {
        return switch (phase) {
            case IDLE -> 0.0f;
            case ANALYZING -> u < 0.05f ? 0.0f : Math.min(1.0f, (u - 0.05f) / 0.20f);
            case ANALYZED_READY, TRAINING, PURGING -> 1.0f;
            case ABORTING -> Math.max(0.0f, Math.min(1.0f, 1.0f - Math.max(0.0f, u - 0.30f) * 1.6f));
        };
    }

    public static float helmetDropProgress01(TraitChamberState.Phase phase, float u) {
        return switch (phase) {
            case IDLE -> 0.0f;
            case ANALYZING -> u < 0.03f ? 0.0f : Math.min(1.0f, (u - 0.03f) / 0.22f);
            case ANALYZED_READY, TRAINING, PURGING -> 1.0f;
            case ABORTING -> Math.max(0.0f, Math.min(1.0f, 1.0f - u * 1.2f));
        };
    }

    public static float injectionShakeProgress01(TraitChamberState.Phase phase, float u) {
        if (phase != TraitChamberState.Phase.TRAINING || u < 0.42f || u > 0.84f) {
            return 0.0f;
        }
        return (u - 0.42f) / 0.42f;
    }

    public static float physicalVialFluidLevel01(TraitChamberState.Phase phase, float u) {
        float c = clamp01(u);
        if (phase == TraitChamberState.Phase.ANALYZED_READY) {
            return 1.0f;
        }
        if (phase != TraitChamberState.Phase.TRAINING) {
            return 0.0f;
        }
        if (c < 0.26f) return 1.0f;
        if (c < 0.42f) return 1.0f - ((c - 0.26f) / 0.16f) * 0.25f;
        if (c < 0.84f) return 0.75f * (1.0f - ((c - 0.42f) / 0.42f));
        return 0.0f;
    }

    public static float milkPurgeFluidLevel01(TraitChamberState.Phase phase, float u) {
        float c = clamp01(u);
        if (phase == TraitChamberState.Phase.ANALYZED_READY) {
            return 1.0f;
        }
        if (phase == TraitChamberState.Phase.PURGING) {
            return Math.max(0.0f, 1.0f - c);
        }
        return 0.0f;
    }

    public static float conduitFlowSpeed(TraitChamberState.Phase phase, boolean hasReagent, boolean traitSelected) {
        return switch (phase) {
            case TRAINING -> 1.0f;
            case PURGING -> -1.4f;
            case ANALYZED_READY -> (hasReagent && traitSelected) ? 0.35f : (hasReagent ? 0.12f : 0.0f);
            default -> 0.0f;
        };
    }

    private static float clamp01(float u) {
        if (!Float.isFinite(u)) {
            return 0.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, u));
    }

    public static float fluidFillLevel(TraitChamberState.Phase phase, float u) {
        return switch (phase) {
            case ANALYZING -> (u >= 0.38f && u <= 0.80f) ? Math.min(1.0f, (u - 0.38f) / 0.12f) : 0.0f;
            case TRAINING -> u < 0.26f ? 0.0f : (u < 0.42f ? (u - 0.26f) / 0.16f : (u < 0.84f ? 1.0f : Math.max(0.0f, 1.0f - (u - 0.84f) / 0.16f)));
            case PURGING -> Math.max(0.0f, 1.0f - u);
            default -> 0.0f;
        };
    }

    public static float spineTiltProgress(int activeSpineTransition, float u) {
        if (activeSpineTransition == 0) {
            return -1.0f;
        }
        float t = Math.max(0.0f, Math.min(1.0f, (u - 0.42f) / 0.42f));
        return activeSpineTransition > 0 ? t : 1.0f - t;
    }
}

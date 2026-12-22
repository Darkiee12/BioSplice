package dev.biosplice.drone;

import org.jspecify.annotations.NullMarked;

@NullMarked
public final class DroneGripAnimation {
    private DroneGripAnimation() {
    }

    public sealed interface GripPose permits
            GripPose.Stowed,
            GripPose.Deploying,
            GripPose.Holding,
            GripPose.Injecting,
            GripPose.Retracting {

        record Stowed() implements GripPose {
        }

        record Deploying(float dropFraction) implements GripPose {
        }

        record Holding() implements GripPose {
        }

        record Injecting(float helixFillFraction, float flowPhase, float crownGlow) implements GripPose {
        }

        record Retracting(float dropFraction) implements GripPose {
        }
    }

    public static GripPose evaluate(
            DroneMissionState.WireState wireState,
            boolean hasTarget,
            float syncedProgress,
            float ageTicks
    ) {
        if (!hasTarget) {
            return new GripPose.Stowed();
        }
        float clamped = Math.clamp(syncedProgress, 0.0f, 1.0f);
        return switch (wireState) {
            case CAPTURING -> new GripPose.Deploying(smoothstep(clamped));
            case TRANSPORTING -> new GripPose.Holding();
            case INJECTING -> {
                float fill = smoothstep(Math.clamp(clamped / 0.35f, 0.0f, 1.0f));
                float flowPhase = (ageTicks * 0.065f) % 1.0f;
                float crownGlow = smoothstep(Math.clamp((clamped - 0.25f) / 0.30f, 0.0f, 1.0f));
                yield new GripPose.Injecting(fill, flowPhase, crownGlow);
            }
            case RETRACTING -> {
                float drop = smoothstep(clamped);
                yield drop <= 0.02f ? new GripPose.Stowed() : new GripPose.Retracting(drop);
            }
            case IDLE, SEARCHING, APPROACHING, EXITING, LOADING_VIAL, RETURNING -> new GripPose.Stowed();
        };
    }

    public static float smoothstep(float t) {
        float x = Math.clamp(t, 0.0f, 1.0f);
        return x * x * (3.0f - 2.0f * x);
    }
}

package dev.biosplice.morph;

import java.util.Locale;

public record AcclimationState(int remainingTicks, int totalTicks, String mobPath, String targetName) {
    public static final int DEFAULT_DURATION_TICKS = 140;
    public static final int CAMERA_SETTLE_TICKS = 36;
    public static final int BLINK_DURATION_TICKS = 26;
    public static final int MOVEMENT_RAMP_TICKS = 40;
    public static final int MOTOR_BEAT_START_TICK = 14;
    public static final int MOTOR_BEAT_END_TICK = 54;
    public static final AcclimationState INACTIVE = new AcclimationState(0, 0, "", "");

    public enum MotorBeat {
        NONE,
        WING_FLUTTER,
        TAIL_WAG,
        SLIME_BOUNCE,
        QUADRUPED_STRIDE;

        public static MotorBeat classify(String mobPath) {
            String low = mobPath == null ? "" : mobPath.toLowerCase(Locale.ROOT);
            if (low.isEmpty() || "human".equals(low)) {
                return NONE;
            }
            if (low.contains("slime") || low.contains("magma_cube") || low.contains("sulfur_cube")) {
                return SLIME_BOUNCE;
            }
            if (low.contains("parrot") || low.contains("chicken") || low.contains("bat")
                    || low.contains("bee") || low.contains("allay") || low.contains("vex")
                    || low.contains("phantom") || low.contains("ghast") || low.contains("blaze")) {
                return WING_FLUTTER;
            }
            if (low.contains("wolf") || low.contains("fox") || low.contains("cat")
                    || low.contains("ocelot") || low.contains("flareon") || low.contains("eevee")
                    || low.contains("vaporeon") || low.contains("jolteon") || low.contains("umbreon")
                    || low.contains("espeon") || low.contains("dolphin") || low.contains("axolotl")) {
                return TAIL_WAG;
            }
            if (low.contains("horse") || low.contains("cow") || low.contains("pig")
                    || low.contains("sheep") || low.contains("goat") || low.contains("camel")
                    || low.contains("llama") || low.contains("spider") || low.contains("panda")) {
                return QUADRUPED_STRIDE;
            }
            return NONE;
        }
    }

    public AcclimationState {
        remainingTicks = Math.max(0, remainingTicks);
        totalTicks = Math.max(0, totalTicks);
        mobPath = mobPath != null ? mobPath : "";
        targetName = targetName != null ? targetName : "";
    }

    public static AcclimationState start(String mobPath, String targetName) {
        return new AcclimationState(DEFAULT_DURATION_TICKS, DEFAULT_DURATION_TICKS, mobPath, targetName);
    }

    public boolean isActive() {
        return remainingTicks > 0 && totalTicks > 0;
    }

    public AcclimationState tick() {
        if (remainingTicks <= 1) {
            return INACTIVE;
        }
        return new AcclimationState(remainingTicks - 1, totalTicks, mobPath, targetName);
    }

    public float hudFadeFraction() {
        if (!isActive()) {
            return 0.0f;
        }
        return Math.min(1.0f, remainingTicks / 120.0f);
    }

    public float cameraSettleOffsetFov(float partialTicks, float cameraShakeScale, boolean enabled) {
        if (!enabled || !isActive() || !Float.isFinite(cameraShakeScale) || cameraShakeScale <= 0.001f) {
            return 0.0f;
        }
        float pt = Float.isFinite(partialTicks) ? Math.max(0.0f, Math.min(1.0f, partialTicks)) : 0.0f;
        float elapsed = (totalTicks - remainingTicks) + pt;
        if (elapsed >= CAMERA_SETTLE_TICKS || elapsed < 0.0f) {
            return 0.0f;
        }
        float u = 1.0f - (elapsed / CAMERA_SETTLE_TICKS);
        float scale = Math.min(1.0f, cameraShakeScale);
        return 2.2f * u * u * scale;
    }

    public int elapsedTicks() {
        if (!isActive()) {
            return 0;
        }
        return Math.max(0, totalTicks - remainingTicks);
    }

    public MotorBeat motorBeat() {
        return isActive() ? MotorBeat.classify(mobPath) : MotorBeat.NONE;
    }

    public float blinkOverlayAlpha(float partialTicks, boolean enabled) {
        if (!enabled || !isActive()) {
            return 0.0f;
        }
        float pt = Float.isFinite(partialTicks) ? Math.max(0.0f, Math.min(1.0f, partialTicks)) : 0.0f;
        float elapsed = elapsedTicks() + pt;
        if (elapsed < 0.0f || elapsed >= BLINK_DURATION_TICKS) {
            return 0.0f;
        }
        float u = elapsed / BLINK_DURATION_TICKS;
        return (float) Math.sin(u * Math.PI) * 0.72f;
    }

    public float headTiltRollDeg(float partialTicks, float cameraShakeScale, boolean enabled) {
        if (!enabled || !isActive() || !Float.isFinite(cameraShakeScale) || cameraShakeScale <= 0.001f) {
            return 0.0f;
        }
        float pt = Float.isFinite(partialTicks) ? Math.max(0.0f, Math.min(1.0f, partialTicks)) : 0.0f;
        float elapsed = elapsedTicks() + pt;
        if (elapsed < 0.0f || elapsed >= 44.0f) {
            return 0.0f;
        }
        float u = elapsed / 44.0f;
        float decay = (1.0f - u) * (1.0f - u);
        float scale = Math.min(1.0f, cameraShakeScale);
        return (float) Math.sin(u * Math.PI * 1.5) * 2.8f * decay * scale;
    }

    public float movementRampMultiplier(boolean enabled) {
        if (!enabled || !isActive()) {
            return 1.0f;
        }
        int elapsed = elapsedTicks();
        if (elapsed >= MOVEMENT_RAMP_TICKS) {
            return 1.0f;
        }
        float u = Math.max(0.0f, Math.min(1.0f, elapsed / (float) MOVEMENT_RAMP_TICKS));
        float eased = u * u * (3.0f - 2.0f * u);
        return 0.62f + 0.38f * eased;
    }

    public float motorBeatImpulse(float partialTicks, boolean enabled) {
        if (!enabled || !isActive() || motorBeat() == MotorBeat.NONE) {
            return 0.0f;
        }
        float pt = Float.isFinite(partialTicks) ? Math.max(0.0f, Math.min(1.0f, partialTicks)) : 0.0f;
        float elapsed = elapsedTicks() + pt;
        if (elapsed < MOTOR_BEAT_START_TICK || elapsed > MOTOR_BEAT_END_TICK) {
            return 0.0f;
        }
        float u = (elapsed - MOTOR_BEAT_START_TICK) / (float) (MOTOR_BEAT_END_TICK - MOTOR_BEAT_START_TICK);
        return (float) Math.sin(u * Math.PI);
    }
}

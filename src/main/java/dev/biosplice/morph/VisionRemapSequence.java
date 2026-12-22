package dev.biosplice.morph;

import java.util.Locale;

public final class VisionRemapSequence {
    public static final float CLOSE_START = 0.02f;
    public static final float BLACKOUT_START = 0.42f;
    public static final float SHADER_SWAP_POINT = 0.50f;
    public static final float REOPEN_START = 0.58f;
    public static final float REOPEN_END = 0.98f;
    public static final int BLINK_COUNT = 3;

    private VisionRemapSequence() {}

    public enum VisionShaderSource {
        HUMAN,
        TARGET_MOB
    }

    public enum TargetTint {
        NONE(0x050810),
        CREEPER_GREEN(0x0D3B16),
        SPIDER_COMPOUND(0x2B1410),
        ENDERMAN_VOID(0x240C38),
        AQUATIC_CYAN(0x072B36),
        THERMAL_AMBER(0x361A08),
        NOCTURNAL_VIOLET(0x160E2E);

        private final int rgb;

        TargetTint(int rgb) {
            this.rgb = rgb & 0x00FFFFFF;
        }

        public int rgb() {
            return rgb;
        }

        public static TargetTint classify(String mobPath, String mobId) {
            String p = mobPath == null ? "" : mobPath.toLowerCase(Locale.ROOT);
            String id = mobId == null ? "" : mobId.toLowerCase(Locale.ROOT);
            String combined = p + " " + id;
            if (combined.contains("creeper")) {
                return CREEPER_GREEN;
            }
            if (combined.contains("spider")) {
                return SPIDER_COMPOUND;
            }
            if (combined.contains("enderman")) {
                return ENDERMAN_VOID;
            }
            CraniumVisionCue.SensoryProfile profile = CraniumVisionCue.SensoryProfile.classify(mobPath, mobId);
            return switch (profile) {
                case COMPOUND_HEX -> SPIDER_COMPOUND;
                case THERMAL_AMBER -> THERMAL_AMBER;
                case AQUATIC_CLARITY -> AQUATIC_CYAN;
                case NOCTURNAL_LOWLIGHT -> NOCTURNAL_VIOLET;
                case DEFAULT -> NONE;
            };
        }
    }

    public sealed interface VisionPhase permits
            VisionPhase.Inactive,
            VisionPhase.ClosingEyes,
            VisionPhase.NoVision,
            VisionPhase.ReopeningTargetVision,
            VisionPhase.TargetVisionActive {

        Inactive INACTIVE = new Inactive();

        record Inactive() implements VisionPhase {}

        record ClosingEyes(
                float eyelidClosure,
                float darkness,
                float blurIntensity,
                int blinkIndex
        ) implements VisionPhase {
            public ClosingEyes {
                eyelidClosure = clamp01(eyelidClosure);
                darkness = clamp01(darkness);
                blurIntensity = clamp01(blurIntensity);
                blinkIndex = Math.max(0, Math.min(BLINK_COUNT - 1, blinkIndex));
            }
        }

        record NoVision(VisionShaderSource shaderSource, float neuralPulse) implements VisionPhase {
            public NoVision {
                shaderSource = shaderSource != null ? shaderSource : VisionShaderSource.HUMAN;
                neuralPulse = clamp01(neuralPulse);
            }
        }

        record ReopeningTargetVision(
                float eyelidClosure,
                float darkness,
                float blurIntensity,
                int blinkIndex,
                TargetTint targetTint
        ) implements VisionPhase {
            public ReopeningTargetVision {
                eyelidClosure = clamp01(eyelidClosure);
                darkness = clamp01(darkness);
                blurIntensity = clamp01(blurIntensity);
                blinkIndex = Math.max(0, Math.min(BLINK_COUNT - 1, blinkIndex));
                targetTint = targetTint != null ? targetTint : TargetTint.NONE;
            }
        }

        record TargetVisionActive(TargetTint targetTint) implements VisionPhase {
            public TargetVisionActive {
                targetTint = targetTint != null ? targetTint : TargetTint.NONE;
            }
        }

        default VisionShaderSource shaderSource() {
            return switch (this) {
                case Inactive _ -> VisionShaderSource.HUMAN;
                case ClosingEyes _ -> VisionShaderSource.HUMAN;
                case NoVision(VisionShaderSource src, _) -> src;
                case ReopeningTargetVision _ -> VisionShaderSource.TARGET_MOB;
                case TargetVisionActive _ -> VisionShaderSource.TARGET_MOB;
            };
        }

        default boolean hasOverlay() {
            return switch (this) {
                case Inactive _, TargetVisionActive _ -> false;
                case ClosingEyes _, NoVision _, ReopeningTargetVision _ -> true;
            };
        }
    }

    public static int blinkCountForHeadDuration(int headDurationTicks) {
        if (headDurationTicks >= 60) {
            return BLINK_COUNT;
        }
        if (headDurationTicks >= 30) {
            return 2;
        }
        return 1;
    }

    public static VisionPhase evaluate(
            MorphPhase phase,
            TransformStage stage,
            float headProgress,
            String mobPath,
            String mobId,
            boolean isFirstPerson,
            boolean visionTransitionsEnabled,
            boolean comfortMode
    ) {
        return evaluate(
                phase,
                stage,
                headProgress,
                mobPath,
                mobId,
                isFirstPerson,
                visionTransitionsEnabled,
                comfortMode,
                Math.round(TransformProgressEngine.HEAD_BASE_TICKS)
        );
    }

    public static VisionPhase evaluate(
            MorphPhase phase,
            TransformStage stage,
            float headProgress,
            String mobPath,
            String mobId,
            boolean isFirstPerson,
            boolean visionTransitionsEnabled,
            boolean comfortMode,
            int headDurationTicks
    ) {
        if (!isFirstPerson || phase == null) {
            return VisionPhase.INACTIVE;
        }
        TargetTint tint = TargetTint.classify(mobPath, mobId);
        if (phase == MorphPhase.MORPHED) {
            return new VisionPhase.TargetVisionActive(tint);
        }
        if (phase == MorphPhase.NEURAL_LOCK || phase == MorphPhase.STABILIZING) {
            return visionTransitionsEnabled && !comfortMode
                    ? new VisionPhase.TargetVisionActive(tint)
                    : VisionPhase.INACTIVE;
        }
        if (phase != MorphPhase.PARTIAL_MORPH) {
            return VisionPhase.INACTIVE;
        }
        if (stage == TransformStage.HEAD_FEATURES) {
            return visionTransitionsEnabled && !comfortMode
                    ? new VisionPhase.TargetVisionActive(tint)
                    : VisionPhase.INACTIVE;
        }
        if (stage != TransformStage.HEAD || !visionTransitionsEnabled || comfortMode) {
            return VisionPhase.INACTIVE;
        }
        float p = clamp01(headProgress);
        if (p < CLOSE_START) {
            return VisionPhase.INACTIVE;
        }
        int blinkCount = blinkCountForHeadDuration(headDurationTicks);
        if (p < BLACKOUT_START) {
            float t = (p - CLOSE_START) / (BLACKOUT_START - CLOSE_START);
            return evaluateClosing(t, blinkCount);
        }
        if (p < REOPEN_START) {
            float u = (p - BLACKOUT_START) / (REOPEN_START - BLACKOUT_START);
            VisionShaderSource src = p >= SHADER_SWAP_POINT
                    ? VisionShaderSource.TARGET_MOB
                    : VisionShaderSource.HUMAN;
            float pulse = (float) (0.5 + 0.5 * Math.sin(u * Math.PI * 2.0));
            return new VisionPhase.NoVision(src, pulse);
        }
        if (p < REOPEN_END) {
            float t = (p - REOPEN_START) / (REOPEN_END - REOPEN_START);
            return evaluateReopening(t, tint, blinkCount);
        }
        return new VisionPhase.TargetVisionActive(tint);
    }

    private static VisionPhase.ClosingEyes evaluateClosing(float t, int blinkCount) {
        float clamped = clamp01(t);
        float smooth = smoothstep(clamped);
        if (blinkCount <= 1) {
            float closure = smooth;
            float darkness = clamp01(0.14f + 0.86f * smooth * 0.78f + closure * 0.32f);
            float blur = clamp01(0.16f + 0.84f * smooth * 0.74f + closure * 0.30f);
            return new VisionPhase.ClosingEyes(closure, darkness, blur, 0);
        }
        float cycle = clamped * blinkCount;
        int blinkIdx = Math.min(blinkCount - 1, (int) Math.floor(cycle));
        float u = cycle - blinkIdx;
        float baseDroop = smooth * 0.72f;
        float blinkPeak = blinkCount == 2
                ? (blinkIdx == 0 ? 0.74f : 1.0f)
                : switch (blinkIdx) {
                    case 0 -> 0.62f;
                    case 1 -> 0.86f;
                    default -> 1.0f;
                };
        float closure;
        if (blinkIdx == blinkCount - 1 && u >= 0.45f) {
            float seal = smoothstep((u - 0.45f) / 0.55f);
            closure = Math.max(baseDroop + (1.0f - baseDroop) * (0.65f + 0.35f * seal), 0.78f + 0.22f * seal);
        } else {
            float wave = (float) Math.pow(Math.sin(Math.min(1.0f, u) * Math.PI), 1.45);
            closure = Math.max(baseDroop, baseDroop + (blinkPeak - baseDroop) * wave);
        }
        float darkness = clamp01(0.14f + 0.86f * smooth * 0.78f + closure * 0.32f);
        float blur = clamp01(0.16f + 0.84f * smooth * 0.74f + closure * 0.30f);
        return new VisionPhase.ClosingEyes(closure, darkness, blur, blinkIdx);
    }

    private static VisionPhase.ReopeningTargetVision evaluateReopening(float t, TargetTint tint, int blinkCount) {
        float clamped = clamp01(t);
        float mirror = 1.0f - clamped;
        float smoothRemaining = smoothstep(mirror);
        if (blinkCount <= 1) {
            float closure = smoothRemaining;
            float darkness = clamp01(0.86f * smoothRemaining * 0.78f + closure * 0.30f);
            float blur = clamp01(0.84f * smoothRemaining * 0.76f + closure * 0.28f);
            return new VisionPhase.ReopeningTargetVision(closure, darkness, blur, 0, tint);
        }
        float cycle = clamped * blinkCount;
        int blinkIdx = Math.min(blinkCount - 1, (int) Math.floor(cycle));
        float u = cycle - blinkIdx;
        float baseDroop = smoothRemaining * 0.72f;
        float blinkDepth = blinkCount == 2
                ? (blinkIdx == 0 ? 0.86f : 0.48f)
                : switch (blinkIdx) {
                    case 0 -> 0.90f;
                    case 1 -> 0.68f;
                    default -> 0.42f;
                };
        float closure;
        if (blinkIdx == 0 && u < 0.35f) {
            float crack = smoothstep(u / 0.35f);
            closure = 1.0f - 0.32f * crack;
        } else if (blinkIdx == blinkCount - 1 && u > 0.65f) {
            float clear = smoothstep((u - 0.65f) / 0.35f);
            closure = baseDroop * (1.0f - clear);
        } else {
            float wave = (float) Math.pow(Math.sin(Math.min(1.0f, u) * Math.PI), 1.45);
            closure = Math.max(baseDroop, baseDroop + (blinkDepth - baseDroop) * wave);
        }
        float darkness = clamp01(0.86f * smoothRemaining * 0.78f + closure * 0.30f);
        float blur = clamp01(0.84f * smoothRemaining * 0.76f + closure * 0.28f);
        return new VisionPhase.ReopeningTargetVision(closure, darkness, blur, blinkIdx, tint);
    }

    private static float smoothstep(float x) {
        float c = clamp01(x);
        return c * c * (3.0f - 2.0f * c);
    }

    private static float clamp01(float v) {
        if (!Float.isFinite(v)) {
            return 0.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, v));
    }
}

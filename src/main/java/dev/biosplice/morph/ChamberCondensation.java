package dev.biosplice.morph;

import org.jspecify.annotations.NullMarked;

@NullMarked
public final class ChamberCondensation {
    private ChamberCondensation() {
    }

    public record CondensationSample(
            float fogAlpha,
            float mistHeightFraction,
            float dropletAlpha,
            float purgeSteamAlpha,
            int tintRgb
    ) {
        public static final CondensationSample CLEAR = new CondensationSample(0.0f, 0.0f, 0.0f, 0.0f, 0xCFE8F7);

        public CondensationSample {
            fogAlpha = clamp01(fogAlpha);
            mistHeightFraction = clamp01(mistHeightFraction);
            dropletAlpha = clamp01(dropletAlpha);
            purgeSteamAlpha = clamp01(purgeSteamAlpha);
            tintRgb = tintRgb & 0x00FFFFFF;
        }

        public boolean isVisible() {
            return fogAlpha > 0.01f || purgeSteamAlpha > 0.01f;
        }
    }

    public static CondensationSample evaluate(
            MorphPhase phase,
            TransformStage stage,
            float torsoProgress,
            float stabilizeProgress,
            int accentRgb
    ) {
        if (phase == MorphPhase.IDLE || phase == MorphPhase.MORPHED || phase == MorphPhase.FAILED) {
            return CondensationSample.CLEAR;
        }
        float tp = clamp01(torsoProgress);
        float sp = clamp01(stabilizeProgress);
        int mistTint = blendRgb(0xD8F1FF, accentRgb & 0x00FFFFFF, 0.22f);

        return switch (phase) {
            case LOCKING -> new CondensationSample(0.14f, 0.58f, 0.10f, 0.0f, mistTint);
            case INJECTING -> new CondensationSample(0.20f, 0.78f, 0.18f, 0.0f, mistTint);
            case PARTIAL_MORPH -> {
                TransformStage st = stage;
                yield switch (st) {
                    case IDLE -> CondensationSample.CLEAR;
                    case LOCKING, SCALE -> new CondensationSample(0.20f, 0.80f, 0.18f, 0.0f, mistTint);
                    case LIMBS -> new CondensationSample(0.25f, 0.88f, 0.24f, 0.0f, mistTint);
                    case TORSO, BODY_FEATURES -> {
                        float thick = 0.26f + 0.18f * smoothstep(tp);
                        yield new CondensationSample(thick, 0.94f + 0.06f * tp, 0.30f + 0.18f * tp, 0.0f, mistTint);
                    }
                    case HEAD, HEAD_FEATURES, FINALIZE -> new CondensationSample(0.42f, 1.0f, 0.44f, 0.0f, mistTint);
                };
            }
            case NEURAL_LOCK -> new CondensationSample(0.36f, 1.0f, 0.36f, 0.0f, mistTint);
            case STABILIZING -> {
                float clear = 1.0f - sp;
                float steam = (float) Math.pow(clear, 1.4) * 0.52f;
                yield new CondensationSample(0.30f * clear * clear, 0.85f * clear, 0.18f * clear, steam, 0xF1F5F9);
            }
            default -> CondensationSample.CLEAR;
        };
    }

    private static int blendRgb(int baseRgb, int targetRgb, float t) {
        float c = clamp01(t);
        int br = (baseRgb >>> 16) & 0xFF;
        int bg = (baseRgb >>> 8) & 0xFF;
        int bb = baseRgb & 0xFF;
        int tr = (targetRgb >>> 16) & 0xFF;
        int tg = (targetRgb >>> 8) & 0xFF;
        int tb = targetRgb & 0xFF;
        int r = Math.round(br + (tr - br) * c);
        int g = Math.round(bg + (tg - bg) * c);
        int b = Math.round(bb + (tb - bb) * c);
        return (r << 16) | (g << 8) | b;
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

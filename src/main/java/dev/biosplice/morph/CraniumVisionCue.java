package dev.biosplice.morph;

import java.util.Locale;

public sealed interface CraniumVisionCue permits CraniumVisionCue.None, CraniumVisionCue.EdgeVignette, CraniumVisionCue.SensoryVignette {
    None NONE = new None();

    enum SensoryProfile {
        DEFAULT,
        COMPOUND_HEX,
        THERMAL_AMBER,
        AQUATIC_CLARITY,
        NOCTURNAL_LOWLIGHT;

        public static SensoryProfile classify(String mobPath, String mobId) {
            String p = mobPath == null ? "" : mobPath.toLowerCase(Locale.ROOT);
            String id = mobId == null ? "" : mobId.toLowerCase(Locale.ROOT);
            String combined = p + " " + id;
            if (containsAny(combined, "bee", "spider", "silverfish", "endermite", "ant", "beetle", "mantis", "wasp", "butterfly", "moth", "scizor", "scyther", "beedrill", "butterfree", "heracross")) {
                return COMPOUND_HEX;
            }
            if (containsAny(combined, "blaze", "magma_cube", "strider", "ghast", "piglin", "hoglin", "zoglin", "flareon", "charmander", "charmeleon", "charizard", "cyndaquil", "torchic", "chimchar", "tepig", "fennekin", "litten", "scorbunny", "fuecoco", "vulpix", "growlithe", "ponyta", "magmar", "entei", "moltres")) {
                return THERMAL_AMBER;
            }
            if (containsAny(combined, "squid", "guardian", "axolotl", "dolphin", "cod", "salmon", "pufferfish", "tropical_fish", "turtle", "tadpole", "frog", "vaporeon", "squirtle", "magikarp", "gyarados", "lapras")) {
                return AQUATIC_CLARITY;
            }
            if (containsAny(combined, "bat", "cat", "ocelot", "enderman", "warden", "fox", "wolf", "phantom", "allay", "vex", "umbreon", "zubat", "gastly", "haunter", "gengar", "absol", "sneasel")) {
                return NOCTURNAL_LOWLIGHT;
            }
            return DEFAULT;
        }

        private static boolean containsAny(String value, String... tokens) {
            for (String token : tokens) {
                if (value.contains(token)) {
                    return true;
                }
            }
            return false;
        }
    }

    record None() implements CraniumVisionCue {}

    record EdgeVignette(int rgb, float alpha, int thicknessPx, float scanlineAlpha) implements CraniumVisionCue {
        public EdgeVignette {
            rgb = rgb & 0x00FFFFFF;
            alpha = Float.isFinite(alpha) ? Math.max(0.0f, Math.min(1.0f, alpha)) : 0.0f;
            thicknessPx = Math.max(2, thicknessPx);
            scanlineAlpha = Float.isFinite(scanlineAlpha) ? Math.max(0.0f, Math.min(1.0f, scanlineAlpha)) : 0.0f;
        }
    }

    record SensoryVignette(
            SensoryProfile profile,
            int primaryRgb,
            int secondaryRgb,
            float alpha,
            int thicknessPx,
            float scanlineAlpha,
            float sensoryBlend
    ) implements CraniumVisionCue {
        public SensoryVignette {
            profile = profile != null ? profile : SensoryProfile.DEFAULT;
            primaryRgb = primaryRgb & 0x00FFFFFF;
            secondaryRgb = secondaryRgb & 0x00FFFFFF;
            alpha = Float.isFinite(alpha) ? Math.max(0.0f, Math.min(1.0f, alpha)) : 0.0f;
            thicknessPx = Math.max(2, thicknessPx);
            scanlineAlpha = Float.isFinite(scanlineAlpha) ? Math.max(0.0f, Math.min(1.0f, scanlineAlpha)) : 0.0f;
            sensoryBlend = Float.isFinite(sensoryBlend) ? Math.max(0.0f, Math.min(1.0f, sensoryBlend)) : 0.0f;
        }
    }

    static CraniumVisionCue evaluateSensory(
            MorphPhase phase,
            TransformStage stage,
            float headProgress,
            MorphTopology.HeadCoupling coupling,
            String mobPath,
            String mobId,
            int accentRgb,
            boolean enabled,
            boolean comfortMode
    ) {
        CraniumVisionCue base = evaluate(phase, stage, headProgress, coupling, accentRgb, enabled, comfortMode);
        if (!(base instanceof EdgeVignette(int rgb, float alpha, int thickness, float scanAlpha))) {
            return base;
        }
        float p = Float.isFinite(headProgress) ? Math.max(0.0f, Math.min(1.0f, headProgress)) : 0.0f;
        float rawBlend = Math.max(0.0f, Math.min(1.0f, (p - 0.50f) / 0.50f));
        float sensoryBlend = rawBlend * rawBlend * (3.0f - 2.0f * rawBlend);
        SensoryProfile profile = SensoryProfile.classify(mobPath, mobId);
        int primary = switch (profile) {
            case COMPOUND_HEX -> 0xF59E0B;
            case THERMAL_AMBER -> 0xEA580C;
            case AQUATIC_CLARITY -> 0x06B6D4;
            case NOCTURNAL_LOWLIGHT -> 0xA855F7;
            case DEFAULT -> rgb;
        };
        int secondary = switch (profile) {
            case COMPOUND_HEX -> 0xFDE047;
            case THERMAL_AMBER -> 0xFBBF24;
            case AQUATIC_CLARITY -> 0x67E8F9;
            case NOCTURNAL_LOWLIGHT -> 0x34D399;
            case DEFAULT -> 0xE0F2FE;
        };
        int blendedPrimary = sensoryBlend > 0.001f ? blendRgb(rgb, primary, sensoryBlend) : rgb;
        float boostedAlpha = Math.min(0.55f, alpha + sensoryBlend * 0.14f);
        int boostedThickness = thickness + Math.round(sensoryBlend * 10.0f);
        return new SensoryVignette(profile, blendedPrimary, secondary, boostedAlpha, boostedThickness, scanAlpha, sensoryBlend);
    }

    private static int blendRgb(int a, int b, float t) {
        int ar = (a >>> 16) & 0xFF;
        int ag = (a >>> 8) & 0xFF;
        int ab = a & 0xFF;
        int br = (b >>> 16) & 0xFF;
        int bg = (b >>> 8) & 0xFF;
        int bb = b & 0xFF;
        int r = Math.round(ar + (br - ar) * t);
        int g = Math.round(ag + (bg - ag) * t);
        int bl = Math.round(ab + (bb - ab) * t);
        return (r << 16) | (g << 8) | bl;
    }

    static CraniumVisionCue evaluate(
            MorphPhase phase,
            TransformStage stage,
            float headProgress,
            MorphTopology.HeadCoupling coupling,
            int accentRgb,
            boolean enabled,
            boolean comfortMode
    ) {
        if (!enabled || comfortMode || phase != MorphPhase.PARTIAL_MORPH || stage != TransformStage.HEAD) {
            return NONE;
        }
        float p = Float.isFinite(headProgress) ? Math.max(0.0f, Math.min(1.0f, headProgress)) : 0.0f;
        if (p <= 0.02f) {
            return NONE;
        }
        MorphTopology.HeadCoupling safeCoupling = coupling != null ? coupling : MorphTopology.HeadCoupling.SEPARATE_HEAD;
        if (safeCoupling == MorphTopology.HeadCoupling.FUSED_INTO_TORSO) {
            float envelope = (float) Math.sin(Math.min(1.0f, p / 0.92f) * Math.PI);
            float intensity = Math.max(0.15f * p, envelope);
            float alpha = Math.min(0.48f, 0.14f + intensity * 0.34f);
            int thickness = 10 + Math.round(intensity * 18.0f);
            float scanAlpha = Math.min(0.18f, intensity * 0.18f);
            return new EdgeVignette(accentRgb, alpha, thickness, scanAlpha);
        }
        float envelope = (float) Math.sin(p * Math.PI);
        float alpha = Math.min(0.32f, 0.08f + envelope * 0.24f);
        int thickness = 6 + Math.round(envelope * 12.0f);
        float scanAlpha = Math.min(0.10f, envelope * 0.10f);
        return new EdgeVignette(accentRgb, alpha, thickness, scanAlpha);
    }
}

package dev.biosplice.domain.eggchamber;

public record ScaleCurve(float startMorph, float endMorph, float startScale, float endScale, float easePower) {
    public ScaleCurve {
        if (!Float.isFinite(startMorph) || !Float.isFinite(endMorph) || startMorph < 0.0f || endMorph > 1.0f || startMorph >= endMorph) {
            throw new IllegalArgumentException("Invalid morph window: " + startMorph + " .. " + endMorph);
        }
        if (!Float.isFinite(startScale) || !Float.isFinite(endScale) || startScale < 0.0f || endScale < 0.0f) {
            throw new IllegalArgumentException("Scale values must be finite and >= 0");
        }
        if (!Float.isFinite(easePower) || easePower <= 0.0f) {
            throw new IllegalArgumentException("easePower must be finite and > 0");
        }
    }

    public float sample(MorphFactor factor) {
        float m = factor.value();
        if (m <= startMorph) {
            return 0.0f;
        }
        float u = Math.min(1.0f, Math.max(0.0f, (m - startMorph) / (endMorph - startMorph)));
        float eased = (float) Math.pow(u, easePower);
        return startScale + (endScale - startScale) * eased;
    }
}

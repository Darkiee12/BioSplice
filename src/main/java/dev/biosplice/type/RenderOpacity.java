package dev.biosplice.type;

public sealed interface RenderOpacity permits RenderOpacity.Hidden, RenderOpacity.Fading, RenderOpacity.Opaque {
    float HIDDEN_THRESHOLD = 0.02f;
    float OPAQUE_THRESHOLD = 0.99f;

    Hidden HIDDEN = new Hidden();
    Opaque OPAQUE = new Opaque();

    static RenderOpacity from(UnitInterval alpha) {
        return from(alpha.value());
    }

    static RenderOpacity from(float rawAlpha) {
        if (!Float.isFinite(rawAlpha) || rawAlpha <= HIDDEN_THRESHOLD) {
            return HIDDEN;
        }
        if (rawAlpha >= OPAQUE_THRESHOLD) {
            return OPAQUE;
        }
        return new Fading(new UnitInterval(rawAlpha));
    }

    enum DrawBucket {
        SKIP,
        CUTOUT,
        TRANSLUCENT;

        public static DrawBucket classify(float rawAlpha) {
            if (!Float.isFinite(rawAlpha) || rawAlpha <= HIDDEN_THRESHOLD) {
                return SKIP;
            }
            if (rawAlpha >= OPAQUE_THRESHOLD) {
                return CUTOUT;
            }
            return TRANSLUCENT;
        }
    }

    record Hidden() implements RenderOpacity {}

    record Fading(UnitInterval alpha) implements RenderOpacity {
        public Fading {
            float v = alpha.value();
            if (v <= HIDDEN_THRESHOLD || v >= OPAQUE_THRESHOLD) {
                throw new IllegalArgumentException("Fading alpha must lie in (0.02, 0.99), got: " + v);
            }
        }
    }

    record Opaque() implements RenderOpacity {}
}

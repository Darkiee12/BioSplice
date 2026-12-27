package dev.biosplice.domain.eggchamber;

import java.util.Objects;

public record CameraBlend(NormalizedProgress blend) {
    public static final CameraBlend FIRST_PERSON = new CameraBlend(NormalizedProgress.ZERO);
    public static final CameraBlend CINEMATIC = new CameraBlend(NormalizedProgress.ONE);

    public CameraBlend {
        Objects.requireNonNull(blend, "blend");
    }

    public static CameraBlend of(float value) {
        return new CameraBlend(new NormalizedProgress(value));
    }

    public float value() {
        return blend.value();
    }
}

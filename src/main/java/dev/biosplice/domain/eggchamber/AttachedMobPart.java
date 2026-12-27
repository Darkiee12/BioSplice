package dev.biosplice.domain.eggchamber;

import java.util.Objects;

public sealed interface AttachedMobPart permits AttachedMobPart.None, AttachedMobPart.GrowingPart {
    enum None implements AttachedMobPart {
        INSTANCE
    }

    record GrowingPart(ModelPartId partId, ScaleCurve scaleCurve) implements AttachedMobPart {
        public GrowingPart {
            Objects.requireNonNull(partId, "partId");
            Objects.requireNonNull(scaleCurve, "scaleCurve");
        }
    }
}

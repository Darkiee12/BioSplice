package dev.biosplice.morph;

import dev.biosplice.type.UnitInterval;
import org.jspecify.annotations.NullMarked;

@NullMarked
public record FeatureGrowth(
        UnitInterval wings,
        UnitInterval tail,
        UnitInterval headAppendages,
        UnitInterval extraLimbs
) {
    public static final FeatureGrowth NONE = new FeatureGrowth(UnitInterval.ZERO, UnitInterval.ZERO, UnitInterval.ZERO, UnitInterval.ZERO);

    public FeatureGrowth(UnitInterval wings, UnitInterval tail, UnitInterval headAppendages) {
        this(wings, tail, headAppendages, wings);
    }

    public static FeatureGrowth fromProgresses(StageProgresses progresses) {
        UnitInterval body = progresses.bodyFeatures();
        return new FeatureGrowth(body, body, progresses.headFeatures(), body);
    }
}

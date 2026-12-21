package dev.biosplice.morph;

import dev.biosplice.type.UnitInterval;

public record FeatureGrowth(
        UnitInterval wings,
        UnitInterval tail,
        UnitInterval headAppendages,
        UnitInterval extraLimbs
) {
    public static final FeatureGrowth NONE = new FeatureGrowth(UnitInterval.ZERO, UnitInterval.ZERO, UnitInterval.ZERO, UnitInterval.ZERO);

    public FeatureGrowth {
        wings = wings == null ? UnitInterval.ZERO : wings;
        tail = tail == null ? UnitInterval.ZERO : tail;
        headAppendages = headAppendages == null ? UnitInterval.ZERO : headAppendages;
        extraLimbs = extraLimbs == null ? UnitInterval.ZERO : extraLimbs;
    }

    public FeatureGrowth(UnitInterval wings, UnitInterval tail, UnitInterval headAppendages) {
        this(wings, tail, headAppendages, wings);
    }

    public static FeatureGrowth fromProgresses(StageProgresses progresses) {
        if (progresses == null) {
            return NONE;
        }
        UnitInterval body = progresses.bodyFeatures();
        return new FeatureGrowth(body, body, progresses.headFeatures(), body);
    }
}

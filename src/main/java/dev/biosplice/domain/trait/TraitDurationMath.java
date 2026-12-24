package dev.biosplice.domain.trait;

public final class TraitDurationMath {
    public static final int DEFAULT_BASE_TRAINING_TICKS = 200;
    public static final int MIN_TRAINING_TICKS = 20;
    public static final int MAX_TRAINING_TICKS = 72000;
    public static final int DEFAULT_BASE_ANALYZE_TICKS = 120;
    public static final int MIN_ANALYZE_TICKS = 30;
    public static final int MAX_ANALYZE_TICKS = 1200;
    public static final double MIN_SPEED = 0.10;

    private TraitDurationMath() {}

    public static int computeTrainingTicks(
            float traitTimeMultiplier,
            int baseTrainingTicks,
            double traitSpliceSpeed,
            double categoryMultiplier,
            int minTicks,
            int maxTicks
    ) {
        double safeTraitMult = Float.isFinite(traitTimeMultiplier)
                ? Math.max(TraitDefinition.MIN_MULTIPLIER, Math.min(TraitDefinition.MAX_MULTIPLIER, traitTimeMultiplier))
                : 1.0;
        double safeCatMult = Double.isFinite(categoryMultiplier)
                ? Math.max(0.10, Math.min(10.0, categoryMultiplier))
                : 1.0;
        double safeSpeed = Double.isFinite(traitSpliceSpeed)
                ? Math.max(MIN_SPEED, traitSpliceSpeed)
                : 1.0;
        int safeBase = Math.max(1, baseTrainingTicks);
        int safeMin = Math.max(1, minTicks);
        int safeMax = Math.max(safeMin, maxTicks);
        long computed = Math.round((safeBase * safeTraitMult * safeCatMult) / safeSpeed);
        if (computed < safeMin) {
            return safeMin;
        }
        if (computed > safeMax) {
            return safeMax;
        }
        return (int) computed;
    }

    public static int computeAnalyzeTicks(int baseAnalyzeTicks, double traitSpliceSpeed) {
        double safeSpeed = Double.isFinite(traitSpliceSpeed) ? Math.max(MIN_SPEED, traitSpliceSpeed) : 1.0;
        int safeBase = Math.max(1, baseAnalyzeTicks);
        long computed = Math.round(safeBase / safeSpeed);
        if (computed < MIN_ANALYZE_TICKS) {
            return MIN_ANALYZE_TICKS;
        }
        if (computed > MAX_ANALYZE_TICKS) {
            return MAX_ANALYZE_TICKS;
        }
        return (int) computed;
    }
}

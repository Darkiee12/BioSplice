package dev.biosplice.dna;

import dev.biosplice.type.Purity;

import java.util.Objects;

public final class SampleDecay {
    public static final long GRACE_TICKS = 6000L;
    public static final long TICKS_PER_PURITY_POINT = 1200L;
    public static final int DECAY_FLOOR = 15;

    private SampleDecay() {}

    public static Purity apply(Purity basePurity, long extractedAtTick, long currentGameTime) {
        Objects.requireNonNull(basePurity, "basePurity");
        int base = basePurity.value();
        if (extractedAtTick <= 0L || currentGameTime <= extractedAtTick) {
            return basePurity;
        }
        long elapsed = currentGameTime - extractedAtTick;
        if (elapsed <= GRACE_TICKS) {
            return basePurity;
        }
        if (base <= DECAY_FLOOR) {
            return basePurity;
        }
        long rawDecay = (elapsed - GRACE_TICKS) / TICKS_PER_PURITY_POINT;
        int clampedDecay = (int) Math.min(Purity.MAX, rawDecay);
        return Purity.clamped(Math.max(DECAY_FLOOR, base - clampedDecay));
    }

    public static double sanitizeNonNegativeFinite(double value) {
        if (!Double.isFinite(value) || value <= 0.0) {
            return 0.0;
        }
        return value;
    }

    public static double addUnits(double currentUnits, double addedUnits) {
        double safeCurrent = sanitizeNonNegativeFinite(currentUnits);
        double safeAdded = sanitizeNonNegativeFinite(addedUnits);
        double sum = safeCurrent + safeAdded;
        return Double.isFinite(sum) ? sum : safeCurrent;
    }
}

package dev.biosplice.dna;

import dev.biosplice.type.Purity;
import net.minecraft.util.RandomSource;

import java.util.Objects;

public final class PurityMath {
    private static final double LN_10 = Math.log(10.0);
    private static final double SNAP_THRESHOLD = 99.0;
    private static final double MAX_FAIL_CHANCE = 0.75;
    private static final double FAIL_EXPONENT = 2.2;
    private static final double BIO_SWAB_FACTOR = 0.15;
    public static final int MIN_DISSOLUTION_PURITY = 35;
    public static final int MAX_DISSOLUTION_PURITY = 95;
    public static final double DISSOLUTION_BABY_CHANCE = 0.25;

    private PurityMath() {}

    public static double kForTarget90(double target90) {
        if (target90 <= 0.0 || !Double.isFinite(target90)) {
            throw new IllegalArgumentException("target90 must be positive and finite");
        }
        return LN_10 / target90;
    }

    public static double rawPurity(double sampleUnits, double target90) {
        if (sampleUnits <= 0.0) {
            return 0.0;
        }
        double k = kForTarget90(target90);
        return 100.0 * (1.0 - Math.exp(-k * sampleUnits));
    }

    public static int purityPercent(double sampleUnits, double target90) {
        if (sampleUnits <= 0.0) {
            return 0;
        }
        double raw = rawPurity(sampleUnits, target90);
        if (raw >= SNAP_THRESHOLD) {
            return 100;
        }
        return Math.max(1, Math.min(100, (int) Math.round(raw)));
    }

    public static double unitsForPurity(int targetPurity, double target90) {
        kForTarget90(target90);
        if (targetPurity <= 0) {
            return 0.0;
        }
        if (targetPurity >= 100) {
            return target90 * 2.1;
        }
        double fraction = Math.max(0.01, Math.min(0.985, targetPurity / 100.0));
        return -target90 * Math.log(1.0 - fraction) / LN_10;
    }

    public static int rollDissolutionPurity(RandomSource random) {
        return MIN_DISSOLUTION_PURITY + random.nextInt(MAX_DISSOLUTION_PURITY - MIN_DISSOLUTION_PURITY + 1);
    }

    public static boolean rollDissolutionBaby(boolean supportsBaby, RandomSource random) {
        return supportsBaby && random.nextDouble() < DISSOLUTION_BABY_CHANCE;
    }

    public static int refinePurity(int purityA, int purityB) {
        int a = Math.max(0, Math.min(100, purityA));
        int b = Math.max(0, Math.min(100, purityB));
        if (a <= 0 || b <= 0) {
            return Math.max(a, b);
        }
        int hi = Math.max(a, b);
        int lo = Math.min(a, b);
        if (hi >= 100) {
            return 100;
        }
        int boost = Math.max(1, (int) Math.round(lo * 0.45));
        return Math.min(100, hi + boost);
    }

    public static double failChance(Purity purity) {
        return failChance(Objects.requireNonNull(purity, "purity").value());
    }

    public static double failChance(int purity) {
        if (purity >= 99) {
            return 0.0;
        }
        double clamped = Math.max(0.0, Math.min(100.0, purity));
        double normalizedDeficit = 1.0 - (clamped / 100.0);
        double chance = Math.pow(normalizedDeficit, FAIL_EXPONENT) * MAX_FAIL_CHANCE;
        return Math.max(0.0, Math.min(MAX_FAIL_CHANCE, chance));
    }

    public static double bioSwabUnits(double target90) {
        kForTarget90(target90);
        return target90 * BIO_SWAB_FACTOR;
    }

    public static boolean isImperfectMorph(int purity) {
        return purity < 75;
    }

    public static MorphRiskTier riskTier(int purity) {
        if (purity >= 99) {
            return MorphRiskTier.PURE;
        }
        if (purity >= 89) {
            return MorphRiskTier.LOW;
        }
        if (purity >= 70) {
            return MorphRiskTier.CAUTION;
        }
        if (purity >= 50) {
            return MorphRiskTier.RISKY;
        }
        return MorphRiskTier.CRITICAL;
    }

    public enum MorphRiskTier {
        PURE("Pure"),
        LOW("Low Risk"),
        CAUTION("Caution"),
        RISKY("Risky"),
        CRITICAL("Critical");

        private final String label;

        MorphRiskTier(String label) {
            this.label = Objects.requireNonNull(label);
        }

        public String label() {
            return label;
        }
    }
}

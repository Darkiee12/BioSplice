package dev.biosplice.morph;

import net.minecraft.resources.Identifier;

import java.util.Set;

public enum MorphPhase {
    IDLE,
    LOCKING,
    INJECTING,
    PARTIAL_MORPH,
    NEURAL_LOCK,
    STABILIZING,
    MORPHED,
    REVERTING,
    FAILED;

    public static final int TOTAL_DURATION_TICKS = 1200;

    private static final Set<String> SMALL_MOBS = Set.of(
            "chicken", "parrot", "rabbit", "bat", "bee", "allay", "cat", "fox", "axolotl", "silverfish", "endermite", "frog", "slime",
            "salmon", "pufferfish", "vex", "armadillo"
    );
    private static final Set<String> LARGE_MOBS = Set.of(
            "enderman", "iron_golem", "horse", "donkey", "mule", "camel", "polar_bear", "ravager", "warden", "wither_skeleton",
            "elder_guardian"
    );

    public static int totalTicksFor(Identifier mobId) {
        if (mobId == null) {
            return TOTAL_DURATION_TICKS;
        }
        String path = mobId.getPath();
        if (SMALL_MOBS.contains(path)) {
            return 1000;
        }
        if (LARGE_MOBS.contains(path)) {
            return 1440;
        }
        return TOTAL_DURATION_TICKS;
    }

    public static int lockingEnd(int totalTicks) { return Math.max(40, (int) Math.round(totalTicks * 0.12)); }
    public static int injectingEnd(int totalTicks) { return Math.max(80, (int) Math.round(totalTicks * 0.28)); }
    public static int partialEnd(int totalTicks) { return Math.max(160, (int) Math.round(totalTicks * 0.78)); }
    public static int neuralEnd(int totalTicks) { return Math.max(200, (int) Math.round(totalTicks * 0.90)); }

    public static MorphPhase forElapsedTick(int tick, int totalTicks) {
        if (tick < 0) return IDLE;
        if (tick < lockingEnd(totalTicks)) return LOCKING;
        if (tick < injectingEnd(totalTicks)) return INJECTING;
        if (tick < partialEnd(totalTicks)) return PARTIAL_MORPH;
        if (tick < neuralEnd(totalTicks)) return NEURAL_LOCK;
        if (tick < totalTicks) return STABILIZING;
        return MORPHED;
    }

    public static MorphPhase forElapsedTick(int tick) {
        return forElapsedTick(tick, TOTAL_DURATION_TICKS);
    }

    public boolean canAbortSafely(int elapsedTick) {
        return elapsedTick < injectingEnd(TOTAL_DURATION_TICKS);
    }
}

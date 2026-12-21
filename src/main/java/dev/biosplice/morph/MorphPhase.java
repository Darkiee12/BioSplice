package dev.biosplice.morph;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import java.util.Set;

public enum MorphPhase {
    IDLE(0),
    LOCKING(1),
    INJECTING(2),
    PARTIAL_MORPH(3),
    NEURAL_LOCK(4),
    STABILIZING(5),
    MORPHED(6),
    REVERTING(7),
    FAILED(8);

    public static final int TOTAL_DURATION_TICKS = 1200;

    public static final StreamCodec<ByteBuf, MorphPhase> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(MorphPhase::fromWireId, MorphPhase::wireId);

    private static final Set<String> SMALL_MOBS = Set.of(
            "chicken", "parrot", "rabbit", "bat", "bee", "allay", "cat", "fox", "axolotl", "silverfish", "endermite", "frog", "slime", "magma_cube", "sulfur_cube",
            "salmon", "pufferfish", "vex", "armadillo"
    );
    private static final Set<String> LARGE_MOBS = Set.of(
            "enderman", "iron_golem", "horse", "donkey", "mule", "camel", "polar_bear", "ravager", "warden", "wither_skeleton",
            "elder_guardian"
    );

    private final int wireId;

    MorphPhase(int wireId) {
        this.wireId = wireId;
    }

    public int wireId() {
        return wireId;
    }

    public static MorphPhase fromWireId(int id) {
        return switch (id) {
            case 0 -> IDLE;
            case 1 -> LOCKING;
            case 2 -> INJECTING;
            case 3 -> PARTIAL_MORPH;
            case 4 -> NEURAL_LOCK;
            case 5 -> STABILIZING;
            case 6 -> MORPHED;
            case 7 -> REVERTING;
            case 8 -> FAILED;
            default -> IDLE;
        };
    }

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

    public boolean isTransforming() {
        return switch (this) {
            case LOCKING, INJECTING, PARTIAL_MORPH, NEURAL_LOCK, STABILIZING -> true;
            case IDLE, MORPHED, REVERTING, FAILED -> false;
        };
    }

    public boolean isRestrained() {
        return switch (this) {
            case LOCKING, INJECTING, PARTIAL_MORPH, NEURAL_LOCK -> true;
            case IDLE, STABILIZING, MORPHED, REVERTING, FAILED -> false;
        };
    }

    public boolean isActivelyMorphing() {
        return switch (this) {
            case INJECTING, PARTIAL_MORPH, NEURAL_LOCK -> true;
            case IDLE, LOCKING, STABILIZING, MORPHED, REVERTING, FAILED -> false;
        };
    }

    public boolean isMorphed() {
        return this == MORPHED;
    }

    public boolean canAbort() {
        return this == LOCKING;
    }

    public boolean isTerminal() {
        return this == IDLE || this == FAILED;
    }

    public boolean canAbortSafely(int elapsedTick) {
        return elapsedTick < injectingEnd(TOTAL_DURATION_TICKS);
    }
}

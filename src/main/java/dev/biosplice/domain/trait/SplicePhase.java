package dev.biosplice.domain.trait;

public enum SplicePhase {
    IDLE(0, 0, "Standby"),
    SEALING(1, 30, "Sealing Chamber"),
    CALIBRATING(2, 40, "Calibrating Helix"),
    INFUSING(3, 60, "Infusing Sequence"),
    SCULPTING(4, 40, "Sculpting Genome"),
    STABILIZING(5, 20, "Stabilizing"),
    COMPLETE(6, 10, "Complete");

    public static final int TOTAL_TICKS = 200;
    public static final int ATOMIC_COMMIT_TICK = 170;

    private final int id;
    private final int durationTicks;
    private final String displayText;

    SplicePhase(int id, int durationTicks, String displayText) {
        this.id = id;
        this.durationTicks = durationTicks;
        this.displayText = displayText;
    }

    public int id() {
        return id;
    }

    public int durationTicks() {
        return durationTicks;
    }

    public String displayText() {
        return displayText;
    }

    public boolean isActive() {
        return this != IDLE;
    }

    public static SplicePhase fromId(int id) {
        for (SplicePhase phase : values()) {
            if (phase.id == id) {
                return phase;
            }
        }
        return IDLE;
    }

    public static SplicePhase phaseForElapsedTick(int elapsedTick) {
        if (elapsedTick < 0 || elapsedTick >= TOTAL_TICKS) {
            return IDLE;
        }
        if (elapsedTick < 30) return SEALING;
        if (elapsedTick < 70) return CALIBRATING;
        if (elapsedTick < 130) return INFUSING;
        if (elapsedTick < 170) return SCULPTING;
        if (elapsedTick < 190) return STABILIZING;
        return COMPLETE;
    }

    public static boolean shouldCommitAtTick(int elapsedTick) {
        return elapsedTick == ATOMIC_COMMIT_TICK;
    }

    public static int progressPercent(int elapsedTick) {
        if (elapsedTick <= 0) return 0;
        if (elapsedTick >= TOTAL_TICKS) return 100;
        return Math.min(100, Math.max(0, (elapsedTick * 100) / TOTAL_TICKS));
    }
}

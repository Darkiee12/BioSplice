package dev.biosplice.domain.faithfulness;

public record WardenBurrowState(
        int anger,
        int calmTicks,
        boolean burrowed,
        int shriekCount,
        long lastShriekTick
) {
    public static final int MAX_ANGER = 150;
    public static final int CALM_BURROW_TICKS = 1200;
    public static final int SHRIEK_COOLDOWN_TICKS = 200;
    public static final int SHRIEKS_TO_AWAKEN = 4;

    public static final WardenBurrowState INITIAL = new WardenBurrowState(0, 0, false, 0, -SHRIEK_COOLDOWN_TICKS);

    public WardenBurrowState tickCalm(int deltaTicks, boolean hasNameTag) {
        int safeDelta = Math.max(0, deltaTicks);
        if (burrowed) {
            return this;
        }
        if (anger > 0) {
            int decayed = Math.max(0, anger - (safeDelta / 20));
            return new WardenBurrowState(decayed, 0, false, shriekCount, lastShriekTick);
        }
        int nextCalm = calmTicks + safeDelta;
        boolean shouldBurrow = !hasNameTag && nextCalm >= CALM_BURROW_TICKS;
        return new WardenBurrowState(0, nextCalm, shouldBurrow, 0, lastShriekTick);
    }

    public WardenBurrowState onVibration(int angerDelta) {
        int nextAnger = Math.min(MAX_ANGER, anger + Math.max(0, angerDelta));
        return new WardenBurrowState(nextAnger, 0, false, 0, lastShriekTick);
    }

    public WardenBurrowState onSculkShriek(long currentTick) {
        if (!burrowed) {
            return this;
        }
        if ((currentTick - lastShriekTick) < SHRIEK_COOLDOWN_TICKS) {
            return this;
        }
        int nextShrieks = shriekCount + 1;
        if (nextShrieks >= SHRIEKS_TO_AWAKEN) {
            return new WardenBurrowState(35, 0, false, 0, currentTick);
        }
        return new WardenBurrowState(0, calmTicks, true, nextShrieks, currentTick);
    }
}

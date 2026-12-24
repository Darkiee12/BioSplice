package dev.biosplice.domain.containment;

public final class EggCrackRules {
    public static final int INPUT_COOLDOWN_TICKS = 4;
    public static final int WINDOW_TICKS = 20;
    public static final int FULL_VALUE_INPUTS_PER_WINDOW = 4;
    public static final double DECAY_BASE = 0.65;
    public static final double MIN_DECAY_MULTIPLIER = 0.25;
    public static final int HEAT_PER_INPUT = 18;
    public static final int COOL_PER_TICK = 2;
    public static final int MAX_HEAT = 100;
    public static final int OVERHEAT_LOCKOUT_TICKS = 30;
    public static final int BASE_PROGRESS_PER_INPUT = 40;

    private EggCrackRules() {}

    public record ExertionState(
            long lastInputTick,
            int recentInputsInWindow,
            long windowStartTick,
            int heat,
            int lockoutTicks
    ) {
        public static final ExertionState INITIAL = new ExertionState(-100L, 0, -100L, 0, 0);

        public ExertionState {
            if (recentInputsInWindow < 0) {
                throw new IllegalArgumentException("recentInputsInWindow must be >= 0");
            }
            if (heat < 0 || heat > MAX_HEAT) {
                throw new IllegalArgumentException("heat must be in 0.." + MAX_HEAT);
            }
            if (lockoutTicks < 0) {
                throw new IllegalArgumentException("lockoutTicks must be >= 0");
            }
        }
    }

    public sealed interface ExertionOutcome permits
            ExertionOutcome.Accepted,
            ExertionOutcome.Cooldown,
            ExertionOutcome.Overheated {
        ExertionState nextState();

        record Accepted(ExertionState nextState, int progressGain, boolean triggeredOverheat) implements ExertionOutcome {}
        record Cooldown(ExertionState nextState) implements ExertionOutcome {}
        record Overheated(ExertionState nextState, int remainingLockoutTicks) implements ExertionOutcome {}
    }

    public static ExertionState tickCool(ExertionState state, int deltaTicks) {
        int safeDelta = Math.max(0, deltaTicks);
        if (safeDelta == 0) {
            return state;
        }
        int nextHeat = Math.max(0, state.heat() - safeDelta * COOL_PER_TICK);
        int nextLockout = Math.max(0, state.lockoutTicks() - safeDelta);
        return new ExertionState(
                state.lastInputTick(),
                state.recentInputsInWindow(),
                state.windowStartTick(),
                nextHeat,
                nextLockout
        );
    }

    public static ExertionOutcome applyExertion(ExertionState state, long currentTick) {
        if (state.lockoutTicks() > 0) {
            return new ExertionOutcome.Overheated(state, state.lockoutTicks());
        }
        if (currentTick - state.lastInputTick() < INPUT_COOLDOWN_TICKS) {
            return new ExertionOutcome.Cooldown(state);
        }

        long windowStart = state.windowStartTick();
        int inputsInWindow = state.recentInputsInWindow();
        if (currentTick - windowStart >= WINDOW_TICKS) {
            windowStart = currentTick;
            inputsInWindow = 0;
        }
        int nextInputs = inputsInWindow + 1;

        double multiplier = 1.0;
        if (nextInputs > FULL_VALUE_INPUTS_PER_WINDOW) {
            int excess = nextInputs - FULL_VALUE_INPUTS_PER_WINDOW;
            multiplier = Math.max(MIN_DECAY_MULTIPLIER, Math.pow(DECAY_BASE, excess));
        }
        int gain = Math.max(1, (int) Math.round(BASE_PROGRESS_PER_INPUT * multiplier));

        int rawHeat = state.heat() + HEAT_PER_INPUT;
        boolean overheated = rawHeat >= MAX_HEAT;
        int nextHeat = Math.min(MAX_HEAT, rawHeat);
        int nextLockout = overheated ? OVERHEAT_LOCKOUT_TICKS : 0;

        ExertionState nextState = new ExertionState(
                currentTick,
                nextInputs,
                windowStart,
                nextHeat,
                nextLockout
        );
        return new ExertionOutcome.Accepted(nextState, gain, overheated);
    }
}

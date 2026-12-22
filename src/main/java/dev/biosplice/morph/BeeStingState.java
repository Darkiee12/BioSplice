package dev.biosplice.morph;

import net.minecraft.world.Difficulty;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class BeeStingState {
    public static final int EASY_POISON_TICKS = 100;
    public static final int NORMAL_POISON_TICKS = 200;
    public static final int HARD_POISON_TICKS = 360;

    private BeeStingState() {}

    public sealed interface StingOutcome permits StingOutcome.None, StingOutcome.ApplyPoison {
        enum None implements StingOutcome {
            INSTANCE
        }

        record ApplyPoison(int durationTicks, int amplifier, boolean embedStinger) implements StingOutcome {
            public ApplyPoison {
                durationTicks = Math.max(1, durationTicks);
                amplifier = Math.max(0, amplifier);
            }
        }
    }

    public static StingOutcome evaluateSting(
            boolean directMelee,
            boolean attackerIsBeeMorph,
            boolean attackerSheltered,
            boolean targetIsSelf,
            boolean targetAlive,
            boolean blocked,
            float damageTaken,
            Difficulty difficulty
    ) {
        if (!directMelee || !attackerIsBeeMorph || attackerSheltered || targetIsSelf || !targetAlive || blocked || damageTaken <= 0.0f) {
            return StingOutcome.None.INSTANCE;
        }
        int durationTicks = switch (difficulty) {
            case PEACEFUL, EASY -> EASY_POISON_TICKS;
            case NORMAL -> NORMAL_POISON_TICKS;
            case HARD -> HARD_POISON_TICKS;
        };
        return new StingOutcome.ApplyPoison(durationTicks, 0, true);
    }
}

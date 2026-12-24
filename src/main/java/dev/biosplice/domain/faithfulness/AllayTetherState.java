package dev.biosplice.domain.faithfulness;

import java.util.Objects;
import java.util.UUID;

public record AllayTetherState(
        UUID bondedPlayerId,
        String itemId,
        long expiresAtTick,
        long noteBlockRedirectUntilTick
) {
    public static final long DEFAULT_DURATION_TICKS = 2400L;
    public static final long NOTE_BLOCK_REDIRECT_TICKS = 600L;
    public static final double MAX_FOLLOW_DISTANCE = 64.0;
    public static final double NOTE_BLOCK_HEAR_DISTANCE = 16.0;

    public AllayTetherState {
        Objects.requireNonNull(bondedPlayerId, "bondedPlayerId");
        Objects.requireNonNull(itemId, "itemId");
    }

    public static AllayTetherState bind(UUID bondedPlayerId, String itemId, long currentTick) {
        return new AllayTetherState(bondedPlayerId, itemId, currentTick + DEFAULT_DURATION_TICKS, 0L);
    }

    public AllayTetherState withNoteBlockRedirect(long currentTick) {
        return new AllayTetherState(bondedPlayerId, itemId, expiresAtTick, currentTick + NOTE_BLOCK_REDIRECT_TICKS);
    }

    public boolean isExpired(long currentTick, double distanceToBonded) {
        return currentTick >= expiresAtTick || distanceToBonded > MAX_FOLLOW_DISTANCE;
    }

    public boolean isRedirectedToNoteBlock(long currentTick) {
        return currentTick < noteBlockRedirectUntilTick;
    }
}

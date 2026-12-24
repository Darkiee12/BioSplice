package dev.biosplice.domain.containment;

import java.util.Objects;
import java.util.UUID;

public record ContainmentToken(UUID playerId, UUID nonce, long generation, long issuedAtTick) {
    public ContainmentToken {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(nonce, "nonce");
        if (generation < 1L) {
            throw new IllegalArgumentException("generation must be >= 1");
        }
        if (issuedAtTick < 0L) {
            throw new IllegalArgumentException("issuedAtTick must be >= 0");
        }
    }

    public static ContainmentToken initial(UUID playerId, long tick) {
        return new ContainmentToken(playerId, UUID.randomUUID(), 1L, tick);
    }

    public ContainmentToken nextGeneration(long tick) {
        return new ContainmentToken(playerId, UUID.randomUUID(), generation + 1L, Math.max(issuedAtTick, tick));
    }

    public boolean matches(ContainmentToken candidate) {
        return playerId.equals(candidate.playerId)
                && nonce.equals(candidate.nonce)
                && generation == candidate.generation;
    }
}

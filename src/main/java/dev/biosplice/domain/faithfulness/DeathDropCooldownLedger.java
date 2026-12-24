package dev.biosplice.domain.faithfulness;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class DeathDropCooldownLedger {
    public static final long SPECIES_COOLDOWN_TICKS = 6000L;

    public sealed interface DropVerdict permits DropVerdict.Allowed, DropVerdict.Blocked {
        record Allowed(String mobId, boolean guaranteedNetherStar) implements DropVerdict {}
        record Blocked(String reason) implements DropVerdict {}
    }

    private record PlayerSpeciesKey(UUID playerId, String mobId) {}

    private final Map<PlayerSpeciesKey, Long> lastDropTick = new HashMap<>();
    private final Map<UUID, UUID> lastConsumedSessionByPlayer = new HashMap<>();

    public DropVerdict evaluateAndConsume(UUID playerId, UUID morphSessionId, String mobId, boolean isBabyMorph, boolean selfInflicted, long currentTick) {
        if (isBabyMorph) return new DropVerdict.Blocked("Baby morphs do not drop loot");
        if (selfInflicted) return new DropVerdict.Blocked("Self-inflicted deaths do not drop mob loot");
        if (morphSessionId.equals(lastConsumedSessionByPlayer.get(playerId))) {
            return new DropVerdict.Blocked("Morph session already dropped loot");
        }
        PlayerSpeciesKey key = new PlayerSpeciesKey(playerId, mobId);
        if (lastDropTick.get(key) instanceof Long previous && currentTick >= previous && (currentTick - previous) < SPECIES_COOLDOWN_TICKS) {
            return new DropVerdict.Blocked("Per-species death drop cooldown active");
        }
        lastConsumedSessionByPlayer.put(playerId, morphSessionId);
        lastDropTick.put(key, currentTick);
        return new DropVerdict.Allowed(mobId, "minecraft:wither".equals(mobId));
    }

    public void pruneExpired(long currentTick) {
        lastDropTick.entrySet().removeIf(entry -> currentTick < entry.getValue() || (currentTick - entry.getValue()) >= SPECIES_COOLDOWN_TICKS);
    }

    public void onMorphSessionEnded(UUID playerId) {
        lastConsumedSessionByPlayer.remove(playerId);
    }

    public void clear() {
        lastDropTick.clear();
        lastConsumedSessionByPlayer.clear();
    }
}

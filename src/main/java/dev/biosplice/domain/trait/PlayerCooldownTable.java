package dev.biosplice.domain.trait;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class PlayerCooldownTable<K extends Enum<K>> {
    public sealed interface CooldownStatus permits CooldownStatus.Ready, CooldownStatus.CoolingDown {
        enum Ready implements CooldownStatus { INSTANCE }

        record CoolingDown(long remainingTicks) implements CooldownStatus {
            public CoolingDown {
                if (remainingTicks <= 0L) {
                    throw new IllegalArgumentException("remainingTicks must be positive: " + remainingTicks);
                }
            }

            public long remainingSeconds() {
                return Math.max(1L, (remainingTicks + 19L) / 20L);
            }
        }
    }

    private final Class<K> keyType;
    private final Map<UUID, EnumMap<K, Long>> entries = new HashMap<>();

    public PlayerCooldownTable(Class<K> keyType) {
        this.keyType = keyType;
    }

    public CooldownStatus status(UUID playerId, K key, long now) {
        EnumMap<K, Long> perPlayer = entries.get(playerId);
        if (perPlayer == null) {
            return CooldownStatus.Ready.INSTANCE;
        }
        Long until = perPlayer.get(key);
        if (until == null || now >= until) {
            return CooldownStatus.Ready.INSTANCE;
        }
        return new CooldownStatus.CoolingDown(until - now);
    }

    public boolean isActiveWindow(UUID playerId, K key, long now) {
        EnumMap<K, Long> perPlayer = entries.get(playerId);
        if (perPlayer == null) {
            return false;
        }
        Long until = perPlayer.get(key);
        return until != null && now <= until;
    }

    public boolean consumeActiveWindow(UUID playerId, K key, long now) {
        EnumMap<K, Long> perPlayer = entries.get(playerId);
        if (perPlayer == null) {
            return false;
        }
        Long until = perPlayer.remove(key);
        if (perPlayer.isEmpty()) {
            entries.remove(playerId);
        }
        return until != null && now <= until;
    }

    public void startCooldown(UUID playerId, K key, long now, long durationTicks) {
        if (durationTicks <= 0L) {
            throw new IllegalArgumentException("durationTicks must be positive: " + durationTicks);
        }
        setUntil(playerId, key, now + durationTicks);
    }

    public void setUntil(UUID playerId, K key, long untilTick) {
        entries.computeIfAbsent(playerId, ignored -> new EnumMap<>(keyType)).put(key, untilTick);
    }

    public void clear(UUID playerId, K key) {
        EnumMap<K, Long> perPlayer = entries.get(playerId);
        if (perPlayer == null) {
            return;
        }
        perPlayer.remove(key);
        if (perPlayer.isEmpty()) {
            entries.remove(playerId);
        }
    }

    public void clearPlayer(UUID playerId) {
        entries.remove(playerId);
    }

    public void clearAll() {
        entries.clear();
    }
}

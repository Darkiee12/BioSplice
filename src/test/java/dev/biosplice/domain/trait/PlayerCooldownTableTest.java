package dev.biosplice.domain.trait;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerCooldownTableTest {
    private enum Key {
        ALPHA,
        BETA
    }

    @Test
    void freshPlayerAndExpiredCooldownAreReady() {
        PlayerCooldownTable<Key> table = new PlayerCooldownTable<>(Key.class);
        UUID player = UUID.randomUUID();
        assertEquals(PlayerCooldownTable.CooldownStatus.Ready.INSTANCE, table.status(player, Key.ALPHA, 100L));

        table.startCooldown(player, Key.ALPHA, 100L, 40L);
        var cooling = assertInstanceOf(PlayerCooldownTable.CooldownStatus.CoolingDown.class, table.status(player, Key.ALPHA, 100L));
        assertEquals(40L, cooling.remainingTicks());
        assertEquals(2L, cooling.remainingSeconds());

        var oneTickLeft = assertInstanceOf(PlayerCooldownTable.CooldownStatus.CoolingDown.class, table.status(player, Key.ALPHA, 139L));
        assertEquals(1L, oneTickLeft.remainingTicks());
        assertEquals(1L, oneTickLeft.remainingSeconds());

        assertEquals(PlayerCooldownTable.CooldownStatus.Ready.INSTANCE, table.status(player, Key.ALPHA, 140L));
    }

    @Test
    void rejectsNonPositiveCooldownDurationAndRemainingTicks() {
        PlayerCooldownTable<Key> table = new PlayerCooldownTable<>(Key.class);
        UUID player = UUID.randomUUID();
        assertThrows(IllegalArgumentException.class, () -> table.startCooldown(player, Key.ALPHA, 100L, 0L));
        assertThrows(IllegalArgumentException.class, () -> table.startCooldown(player, Key.ALPHA, 100L, -10L));
        assertThrows(IllegalArgumentException.class, () -> new PlayerCooldownTable.CooldownStatus.CoolingDown(0L));
        assertThrows(IllegalArgumentException.class, () -> new PlayerCooldownTable.CooldownStatus.CoolingDown(-1L));
    }

    @Test
    void doesNotLeakAcrossKeysOrPlayers() {
        PlayerCooldownTable<Key> table = new PlayerCooldownTable<>(Key.class);
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();

        table.startCooldown(p1, Key.ALPHA, 50L, 200L);
        assertEquals(PlayerCooldownTable.CooldownStatus.Ready.INSTANCE, table.status(p1, Key.BETA, 50L));
        assertEquals(PlayerCooldownTable.CooldownStatus.Ready.INSTANCE, table.status(p2, Key.ALPHA, 50L));

        table.startCooldown(p2, Key.ALPHA, 50L, 200L);
        table.clearPlayer(p1);
        assertEquals(PlayerCooldownTable.CooldownStatus.Ready.INSTANCE, table.status(p1, Key.ALPHA, 60L));
        assertInstanceOf(PlayerCooldownTable.CooldownStatus.CoolingDown.class, table.status(p2, Key.ALPHA, 60L));

        table.clearAll();
        assertEquals(PlayerCooldownTable.CooldownStatus.Ready.INSTANCE, table.status(p2, Key.ALPHA, 60L));
    }

    @Test
    void activeWindowExpiresAndConsumeIsOneShot() {
        PlayerCooldownTable<Key> table = new PlayerCooldownTable<>(Key.class);
        UUID player = UUID.randomUUID();
        assertFalse(table.isActiveWindow(player, Key.BETA, 10L));
        assertFalse(table.consumeActiveWindow(player, Key.BETA, 10L));

        table.setUntil(player, Key.BETA, 100L);
        assertTrue(table.isActiveWindow(player, Key.BETA, 100L));
        assertFalse(table.isActiveWindow(player, Key.BETA, 101L));

        assertTrue(table.consumeActiveWindow(player, Key.BETA, 90L));
        assertFalse(table.consumeActiveWindow(player, Key.BETA, 90L));
        assertFalse(table.isActiveWindow(player, Key.BETA, 90L));
    }
}

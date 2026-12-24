package dev.biosplice;

import dev.biosplice.domain.containment.BlockPosKey;
import dev.biosplice.domain.containment.BoundForm;
import dev.biosplice.domain.containment.ContainmentExitReason;
import dev.biosplice.domain.containment.ContainmentLedger;
import dev.biosplice.domain.containment.CopperStatuePose;
import dev.biosplice.domain.faithfulness.DeathDropCooldownLedger;
import dev.biosplice.domain.faithfulness.ShulkerMorphRules;
import dev.biosplice.domain.trait.AnatomySculpt;
import dev.biosplice.domain.trait.BuiltInTraits;
import dev.biosplice.domain.trait.PlayerTraitProfile;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShulkerMorphRulesTest {
    @Test
    void shulkerMovementIsLockedUnlessSpectator() {
        assertTrue(ShulkerMorphRules.isMovementLocked(true, false));
        assertFalse(ShulkerMorphRules.isMovementLocked(true, true));
        assertFalse(ShulkerMorphRules.isMovementLocked(false, false));
    }

    @Test
    void shulkerAttachesToWallsAndCeilingsNotOnlyFloor() {
        ShulkerMorphRules.AttachResult wall = ShulkerMorphRules.findAttachFace(
                0, 5, 0,
                (x, y, z) -> x == 0 && y == 5 && z == 0,
                (x, y, z) -> x == 1 && y == 5 && z == 0
        );
        ShulkerMorphRules.AttachResult.Attached attachedWall = assertInstanceOf(ShulkerMorphRules.AttachResult.Attached.class, wall);
        assertEquals(ShulkerMorphRules.BlockFace.EAST, attachedWall.face());
        assertTrue(attachedWall.face().isWallOrCeiling());

        ShulkerMorphRules.AttachResult ceiling = ShulkerMorphRules.findAttachFace(
                0, 5, 0,
                (x, y, z) -> x == 0 && y == 5 && z == 0,
                (x, y, z) -> x == 0 && y == 6 && z == 0
        );
        ShulkerMorphRules.AttachResult.Attached attachedCeiling = assertInstanceOf(ShulkerMorphRules.AttachResult.Attached.class, ceiling);
        assertEquals(ShulkerMorphRules.BlockFace.UP, attachedCeiling.face());
        assertTrue(attachedCeiling.face().isWallOrCeiling());

        ShulkerMorphRules.AttachResult air = ShulkerMorphRules.findAttachFace(
                0, 5, 0,
                (x, y, z) -> true,
                (x, y, z) -> false
        );
        assertSame(ShulkerMorphRules.AttachResult.NoSupport.INSTANCE, air);
    }

    @Test
    void shulkerRandomTeleportFindsValidWallWithinSixteenAttempts() {
        AtomicInteger seq = new AtomicInteger(0);
        int[] rolls = {8, 8, 8, 10, 9, 8};
        ShulkerMorphRules.TeleportTarget target = ShulkerMorphRules.findRandomTeleport(
                0, 10, 0,
                bound -> rolls[Math.min(rolls.length - 1, seq.getAndIncrement())] % bound,
                (x, y, z) -> x == 2 && y == 11 && z == 0,
                (x, y, z) -> x == 2 && y == 11 && z == -1
        );
        ShulkerMorphRules.TeleportTarget.Found found = assertInstanceOf(ShulkerMorphRules.TeleportTarget.Found.class, target);
        assertEquals(2, found.x());
        assertEquals(11, found.y());
        assertEquals(0, found.z());
        assertEquals(ShulkerMorphRules.BlockFace.NORTH, found.attachFace());
    }

    @Test
    void shulkerCooldownsAndHurtReflexEnforceBounds() {
        assertTrue(ShulkerMorphRules.canFireBullet(-1L, 0L));
        assertFalse(ShulkerMorphRules.canFireBullet(100L, 139L));
        assertTrue(ShulkerMorphRules.canFireBullet(100L, 140L));
        assertTrue(ShulkerMorphRules.canFireBullet(100L, 50L));

        assertFalse(ShulkerMorphRules.canVoluntaryTeleport(100L, 119L));
        assertTrue(ShulkerMorphRules.canVoluntaryTeleport(100L, 120L));

        assertFalse(ShulkerMorphRules.shouldTeleportOnDamage(0.0f, false, 4.0f, 20.0f, 0.0f));
        assertFalse(ShulkerMorphRules.shouldTeleportOnDamage(4.0f, true, 4.0f, 20.0f, 0.0f));
        assertTrue(ShulkerMorphRules.shouldTeleportOnDamage(2.0f, false, 8.0f, 20.0f, 0.99f));
        assertTrue(ShulkerMorphRules.shouldTeleportOnDamage(2.0f, false, 18.0f, 20.0f, 0.10f));
        assertFalse(ShulkerMorphRules.shouldTeleportOnDamage(2.0f, false, 18.0f, 20.0f, 0.50f));
    }

    @Test
    void containmentLedgerRejectsBlockIndexCollisionAndPreservesOwner() {
        ContainmentLedger ledger = new ContainmentLedger();
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        BlockPosKey pos = new BlockPosKey("minecraft:overworld", 10, 64, 10);
        BoundForm form = new BoundForm.CopperStatue(CopperStatuePose.STANDING, 3, false);

        assertInstanceOf(ContainmentLedger.BindResult.Bound.class, ledger.tryBindToBlock(playerA, pos, form, 10L));
        ContainmentLedger.BindResult.Occupied occupied = assertInstanceOf(
                ContainmentLedger.BindResult.Occupied.class,
                ledger.tryBindToBlock(playerB, pos, form, 20L)
        );
        assertEquals(playerA, occupied.occupantPlayerId());
        assertEquals(playerA, ledger.playerAt(pos).orElseThrow());

        assertTrue(ledger.onBlockBroken(pos, ContainmentExitReason.BLOCK_BROKEN).isPresent());
        assertTrue(ledger.playerAt(pos).isEmpty());
    }

    @Test
    void deathDropLedgerBlocksSameSessionAndPrunesExpired() {
        DeathDropCooldownLedger ledger = new DeathDropCooldownLedger();
        UUID player = UUID.randomUUID();
        UUID session1 = UUID.randomUUID();
        UUID session2 = UUID.randomUUID();

        assertInstanceOf(
                DeathDropCooldownLedger.DropVerdict.Allowed.class,
                ledger.evaluateAndConsume(player, session1, "minecraft:wither", false, false, 100L)
        );
        assertInstanceOf(
                DeathDropCooldownLedger.DropVerdict.Blocked.class,
                ledger.evaluateAndConsume(player, session1, "minecraft:wither", false, false, 10000L)
        );
        ledger.pruneExpired(7000L);
        assertInstanceOf(
                DeathDropCooldownLedger.DropVerdict.Allowed.class,
                ledger.evaluateAndConsume(player, session2, "minecraft:wither", false, false, 7000L)
        );
    }

    @Test
    void playerTraitProfileCachesActiveSetsWithoutReallocating() {
        PlayerTraitProfile profile = new PlayerTraitProfile(
                AnatomySculpt.DEFAULT,
                Set.of(BuiltInTraits.AQUATIC_ADAPTATION, BuiltInTraits.PERM_SPEED),
                false,
                false
        );
        assertSame(profile.activeTraitsDuringMorph(true), profile.activeTraitsDuringMorph(true));
        assertSame(profile.protectedMilkEffects(false), profile.protectedMilkEffects(false));
        assertFalse(profile.protectedMilkEffects(false).isEmpty());
    }
}

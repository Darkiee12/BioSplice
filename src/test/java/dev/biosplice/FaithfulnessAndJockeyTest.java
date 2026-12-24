package dev.biosplice;

import dev.biosplice.domain.containment.BoundForm;
import dev.biosplice.domain.containment.CopperStatuePose;
import dev.biosplice.domain.faithfulness.AllayTetherState;
import dev.biosplice.domain.faithfulness.ArmorStandLockRules;
import dev.biosplice.domain.faithfulness.CopperStatueRules;
import dev.biosplice.domain.faithfulness.DeathDropCooldownLedger;
import dev.biosplice.domain.faithfulness.IronGolemRepairRules;
import dev.biosplice.domain.faithfulness.JockeyMountingRegistry;
import dev.biosplice.domain.faithfulness.NameTagEasterEgg;
import dev.biosplice.domain.faithfulness.SulfurCubePhysicsTable;
import dev.biosplice.domain.faithfulness.WardenBurrowState;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FaithfulnessAndJockeyTest {
    @Test
    void copperStatueCyclesPosesStripsWaxDeoxidizesAndRevives() {
        BoundForm.CopperStatue statue = new BoundForm.CopperStatue(CopperStatuePose.STANDING, 1, false);
        var posed = assertInstanceOf(CopperStatueRules.InteractionOutcome.Updated.class, CopperStatueRules.cyclePose(statue));
        assertEquals(CopperStatuePose.SITTING, posed.updated().pose());
        assertEquals(2, posed.updated().pose().comparatorSignal());

        var waxed = assertInstanceOf(CopperStatueRules.InteractionOutcome.Updated.class, CopperStatueRules.applyHoneycomb(posed.updated()));
        assertTrue(waxed.updated().waxed());

        var unwaxed = assertInstanceOf(CopperStatueRules.InteractionOutcome.Updated.class, CopperStatueRules.applyAxe(waxed.updated()));
        assertFalse(unwaxed.updated().waxed());
        assertEquals(1, unwaxed.updated().oxidationStage());

        var unoxidized = assertInstanceOf(CopperStatueRules.InteractionOutcome.Updated.class, CopperStatueRules.applyAxe(unwaxed.updated()));
        assertEquals(0, unoxidized.updated().oxidationStage());

        assertInstanceOf(CopperStatueRules.InteractionOutcome.RevivedToLivingGolem.class, CopperStatueRules.applyAxe(unoxidized.updated()));
    }

    @Test
    void ironGolemRepairs25HpAndUpdatesCrackStages() {
        var healed = assertInstanceOf(
                IronGolemRepairRules.RepairOutcome.Healed.class,
                IronGolemRepairRules.applyIronIngot(20.0f, 100.0f)
        );
        assertEquals(45.0f, healed.newHealth());
        assertEquals(IronGolemRepairRules.CrackStage.HIGH, healed.previousCrack());
        assertEquals(IronGolemRepairRules.CrackStage.MEDIUM, healed.newCrack());
        assertInstanceOf(IronGolemRepairRules.RepairOutcome.AlreadyFull.class, IronGolemRepairRules.applyIronIngot(100.0f, 100.0f));
    }

    @Test
    void armorStandBlocksSelfUnequipAndAllowsOthersAndDispensers() {
        UUID self = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        assertFalse(ArmorStandLockRules.canPlayerModify(true, self, self));
        assertTrue(ArmorStandLockRules.canPlayerModify(true, self, other));
        assertTrue(ArmorStandLockRules.canModifyEquipment(true, ArmorStandLockRules.EquipmentActorKind.DISPENSER));
        assertTrue(ArmorStandLockRules.canPlayerModify(false, self, self));
    }

    @Test
    void nameTagEasterEggsAndDeathDropsFollowVanillaInvariants() {
        assertEquals(NameTagEasterEgg.JEB_RAINBOW, NameTagEasterEgg.resolve("minecraft:sheep", "jeb_"));
        assertEquals(NameTagEasterEgg.TOAST_RABBIT, NameTagEasterEgg.resolve("minecraft:rabbit", "Toast"));
        assertEquals(NameTagEasterEgg.JOHNNY_VINDICATOR, NameTagEasterEgg.resolve("minecraft:vindicator", "Johnny"));
        assertEquals(NameTagEasterEgg.INVERTED_DINNERBONE, NameTagEasterEgg.resolve("minecraft:pig", "Dinnerbone"));
        assertEquals(NameTagEasterEgg.NONE, NameTagEasterEgg.resolve("minecraft:squid", "Dinnerbone"));

        DeathDropCooldownLedger ledger = new DeathDropCooldownLedger();
        UUID player = UUID.randomUUID();
        assertInstanceOf(DeathDropCooldownLedger.DropVerdict.Blocked.class,
                ledger.evaluateAndConsume(player, UUID.randomUUID(), "minecraft:cow", true, false, 100L));
        var witherDrop = assertInstanceOf(DeathDropCooldownLedger.DropVerdict.Allowed.class,
                ledger.evaluateAndConsume(player, UUID.randomUUID(), "minecraft:wither", false, false, 100L));
        assertTrue(witherDrop.guaranteedNetherStar());
        assertInstanceOf(DeathDropCooldownLedger.DropVerdict.Blocked.class,
                ledger.evaluateAndConsume(player, UUID.randomUUID(), "minecraft:wither", false, false, 500L));
    }

    @Test
    void jockeysSulfurCubeAllayAndWardenRulesMatch263Spec() {
        var spiderJockey = JockeyMountingRegistry.match("minecraft:spider", "minecraft:skeleton", false, 0).orElseThrow();
        assertInstanceOf(JockeyMountingRegistry.MountAccess.DirectRightClick.class, spiderJockey.access());

        var camelHusk = JockeyMountingRegistry.match("minecraft:camel_husk", "minecraft:parched", false, 1).orElseThrow();
        assertInstanceOf(JockeyMountingRegistry.MountAccess.HiddenSaddle.class, camelHusk.access());
        assertTrue(camelHusk.blockRearPassengerFriendlyFire());
        assertTrue(JockeyMountingRegistry.canRideUnderwaterWithoutDismount("minecraft:skeleton_horse"));

        assertEquals(SulfurCubePhysicsTable.Archetype.EXPLOSIVE, SulfurCubePhysicsTable.archetypeForBlock("minecraft:tnt"));
        assertEquals(SulfurCubePhysicsTable.Archetype.FAST_SLIDING, SulfurCubePhysicsTable.archetypeForBlock("minecraft:blue_ice"));
        assertTrue(SulfurCubePhysicsTable.isSelfImmobile("minecraft:tnt"));

        AllayTetherState tether = AllayTetherState.bind(UUID.randomUUID(), "minecraft:diamond", 100L).withNoteBlockRedirect(150L);
        assertTrue(tether.isRedirectedToNoteBlock(200L));
        assertFalse(tether.isExpired(200L, 12.0));
        assertTrue(tether.isExpired(3000L, 12.0));

        WardenBurrowState burrowed = WardenBurrowState.INITIAL.tickCalm(1200, false);
        assertTrue(burrowed.burrowed());
        WardenBurrowState s1 = burrowed.onSculkShriek(1000L);
        WardenBurrowState s2 = s1.onSculkShriek(1200L);
        WardenBurrowState s3 = s2.onSculkShriek(1400L);
        WardenBurrowState s4 = s3.onSculkShriek(1600L);
        assertTrue(s3.burrowed());
        assertFalse(s4.burrowed());
    }
}

package dev.biosplice;

import dev.biosplice.morph.ArmorStandRules;
import net.minecraft.world.entity.EquipmentSlot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ArmorStandRulesTest {
    private static ArmorStandRules.DamageContext base() {
        return new ArmorStandRules.DamageContext(
                false, false, false, false, false, false, false, false, false, false, false, false, -1L
        );
    }

    @Test
    void cactusDrownAndLavaInWaterAreImmune() {
        assertEquals(ArmorStandRules.DamageOutcome.CANCEL_IMMUNE, ArmorStandRules.classifyDamage(
                new ArmorStandRules.DamageContext(true, false, false, false, false, false, false, false, false, false, false, false, -1L)
        ));
        assertEquals(ArmorStandRules.DamageOutcome.CANCEL_IMMUNE, ArmorStandRules.classifyDamage(
                new ArmorStandRules.DamageContext(false, true, false, false, false, false, false, false, false, false, false, false, -1L)
        ));
        assertEquals(ArmorStandRules.DamageOutcome.CANCEL_IMMUNE, ArmorStandRules.classifyDamage(
                new ArmorStandRules.DamageContext(false, false, true, true, false, false, false, false, false, false, false, false, -1L)
        ));
    }

    @Test
    void explosionAndFireworkDestroyWithoutDroppingItem() {
        assertEquals(ArmorStandRules.DamageOutcome.DESTROY_NO_ITEM, ArmorStandRules.classifyDamage(
                new ArmorStandRules.DamageContext(false, false, false, false, true, false, false, false, false, false, false, false, -1L)
        ));
    }

    @Test
    void fireLavaFireAspectAndFlamingArrowTriggerFireBurn() {
        assertEquals(ArmorStandRules.DamageOutcome.FIRE_BURN, ArmorStandRules.classifyDamage(
                new ArmorStandRules.DamageContext(false, false, false, true, false, false, false, false, false, false, false, false, -1L)
        ));
        assertEquals(ArmorStandRules.DamageOutcome.FIRE_BURN, ArmorStandRules.classifyDamage(
                new ArmorStandRules.DamageContext(false, false, false, false, false, false, false, false, true, false, false, true, 0L)
        ));
        assertEquals(ArmorStandRules.DamageOutcome.FIRE_BURN, ArmorStandRules.classifyDamage(
                new ArmorStandRules.DamageContext(false, false, false, false, false, false, false, false, false, true, true, false, 0L)
        ));
    }

    @Test
    void axeCritAndCreativeBreakImmediatelyIntoItem() {
        assertEquals(ArmorStandRules.DamageOutcome.BREAK_TO_ITEM, ArmorStandRules.classifyDamage(
                new ArmorStandRules.DamageContext(false, false, false, false, false, false, true, false, false, false, false, true, -1L)
        ));
        assertEquals(ArmorStandRules.DamageOutcome.BREAK_TO_ITEM, ArmorStandRules.classifyDamage(
                new ArmorStandRules.DamageContext(false, false, false, false, false, false, false, true, false, false, false, true, -1L)
        ));
        assertEquals(ArmorStandRules.DamageOutcome.BREAK_TO_ITEM, ArmorStandRules.classifyDamage(
                new ArmorStandRules.DamageContext(false, false, false, false, false, true, false, false, false, false, false, true, -1L)
        ));
    }

    @Test
    void meleeSingleHitWobblesAndRapidDoubleHitBreaksToItem() {
        assertEquals(ArmorStandRules.DamageOutcome.WOBBLE_ONLY, ArmorStandRules.classifyDamage(
                new ArmorStandRules.DamageContext(false, false, false, false, false, false, false, false, false, false, false, true, -1L)
        ));
        assertEquals(ArmorStandRules.DamageOutcome.WOBBLE_ONLY, ArmorStandRules.classifyDamage(
                new ArmorStandRules.DamageContext(false, false, false, false, false, false, false, false, false, false, false, true, 20L)
        ));
        assertEquals(ArmorStandRules.DamageOutcome.BREAK_TO_ITEM, ArmorStandRules.classifyDamage(
                new ArmorStandRules.DamageContext(false, false, false, false, false, false, false, false, false, false, false, true, 4L)
        ));
    }

    @Test
    void arrowFirstHitWobblesSecondBreaksToItem() {
        assertEquals(ArmorStandRules.DamageOutcome.WOBBLE_ONLY, ArmorStandRules.classifyDamage(
                new ArmorStandRules.DamageContext(false, false, false, false, false, false, false, false, false, true, false, false, -1L)
        ));
        assertEquals(ArmorStandRules.DamageOutcome.BREAK_TO_ITEM, ArmorStandRules.classifyDamage(
                new ArmorStandRules.DamageContext(false, false, false, false, false, false, false, false, false, true, false, false, 15L)
        ));
    }

    @Test
    void clickHeightMapsToVanillaArmorSlots() {
        assertEquals(EquipmentSlot.HEAD, ArmorStandRules.slotForClickHeight(1.75));
        assertEquals(EquipmentSlot.CHEST, ArmorStandRules.slotForClickHeight(1.2));
        assertEquals(EquipmentSlot.LEGS, ArmorStandRules.slotForClickHeight(0.65));
        assertEquals(EquipmentSlot.FEET, ArmorStandRules.slotForClickHeight(0.2));
    }

    @Test
    void placementYawSnapsTo45DegreesAndFormatsDespawnCountdown() {
        assertEquals(180.0f, Math.abs(ArmorStandRules.snapPlacementYaw(0.0f)));
        assertEquals(45.0f, ArmorStandRules.snapPlacementYaw(225.0f));
        assertEquals("5:00", ArmorStandRules.formatDespawnRemaining(0));
        assertEquals("0:00", ArmorStandRules.formatDespawnRemaining(ArmorStandRules.DESPAWN_LIFETIME_TICKS));
        assertEquals(ArmorStandRules.DamageOutcome.PASSTHROUGH, ArmorStandRules.classifyDamage(base()));
    }
}

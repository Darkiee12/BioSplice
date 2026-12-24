package dev.biosplice;

import dev.biosplice.domain.trait.AnatomySculpt;
import dev.biosplice.domain.trait.BuiltInTraits;
import dev.biosplice.domain.trait.MilkFilterRules;
import dev.biosplice.domain.trait.PlayerTraitProfile;
import dev.biosplice.domain.trait.SpinePosture;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TraitTrainingTest {
    @Test
    void saddleableBackRequiresHorizontalSpineAndConsent() {
        PlayerTraitProfile upright = new PlayerTraitProfile(
                AnatomySculpt.DEFAULT,
                Set.of(BuiltInTraits.SADDLEABLE_BACK),
                true,
                false
        );
        assertInstanceOf(PlayerTraitProfile.ValidationResult.Invalid.class, upright.validate());
        assertFalse(upright.isSaddleMountable());

        AnatomySculpt horizontal = new AnatomySculpt(1.0f, 1.0f, 1.0f, 1.0f, 1.0f, SpinePosture.HORIZONTAL);
        PlayerTraitProfile valid = new PlayerTraitProfile(
                horizontal,
                Set.of(BuiltInTraits.HORIZONTAL_SPINE, BuiltInTraits.SADDLEABLE_BACK),
                true,
                false
        );
        assertInstanceOf(PlayerTraitProfile.ValidationResult.Valid.class, valid.validate());
        assertTrue(valid.isSaddleMountable());
    }

    @Test
    void enforcesSpeedCapClampingAndMorphPreservation() {
        AnatomySculpt clamped = new AnatomySculpt(9.0f, 0.1f, 2.0f, 0.2f, 5.0f, SpinePosture.UPRIGHT);
        assertEquals(1.45f, clamped.headScale());
        assertEquals(0.75f, clamped.torsoScale());

        PlayerTraitProfile stacked = new PlayerTraitProfile(
                AnatomySculpt.DEFAULT,
                Set.of(
                        BuiltInTraits.UPRIGHT_SPINE,
                        BuiltInTraits.PERM_NIGHT_VISION,
                        BuiltInTraits.NETHER_THERMAL_IMMUNITY,
                        BuiltInTraits.WITHER_IMMUNITY,
                        BuiltInTraits.HORSE_GALLOP,
                        BuiltInTraits.PERM_SPEED
                ),
                false,
                false
        );
        assertInstanceOf(PlayerTraitProfile.ValidationResult.Valid.class, stacked.validate());
        assertFalse(stacked.protectedMilkEffects(false).isEmpty());

        Set<Identifier> duringMorph = stacked.activeTraitsDuringMorph(true);
        assertTrue(duringMorph.contains(BuiltInTraits.WITHER_IMMUNITY));
        assertFalse(duringMorph.contains(BuiltInTraits.HORSE_GALLOP));
    }

    @Test
    void milkFilterPreservesProtectedEffectsAndDowngradesTemporaryBoosts() {
        Map<String, Integer> protectedEffects = Map.of("minecraft:speed", 0, "minecraft:water_breathing", 0);
        assertInstanceOf(MilkFilterRules.EffectAction.Remove.class,
                MilkFilterRules.resolveForMilk("minecraft:poison", 0, protectedEffects));
        assertInstanceOf(MilkFilterRules.EffectAction.Keep.class,
                MilkFilterRules.resolveForMilk("minecraft:water_breathing", 0, protectedEffects));
        var downgraded = assertInstanceOf(MilkFilterRules.EffectAction.DowngradeTo.class,
                MilkFilterRules.resolveForMilk("minecraft:speed", 2, protectedEffects));
        assertEquals(0, downgraded.amplifier());
    }
}

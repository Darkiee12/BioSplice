package dev.biosplice.domain.trait;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SignatureTraitsCoverageTest {
    private static final List<Identifier> NEW_SIGNATURE_TRAITS = List.of(
            BuiltInTraits.WEEPING_ANGEL_FREEZE,
            BuiltInTraits.ILLAGER_REPELLENT,
            BuiltInTraits.RESIN_ON_HIT,
            BuiltInTraits.GHAST_HOVER_GLIDE,
            BuiltInTraits.WEATHER_ALTITUDE_REGEN,
            BuiltInTraits.COPPER_OXIDATION_SHELL,
            BuiltInTraits.BREATH_OF_NAUTILUS_AURA,
            BuiltInTraits.UNDERWATER_DASH,
            BuiltInTraits.CAMEL_DASH,
            BuiltInTraits.HIGH_STEP_UP,
            BuiltInTraits.ICE_BALL_THROW,
            BuiltInTraits.POWDER_SNOW_VULNERABILITY,
            BuiltInTraits.GUARDIAN_LASER_BEAM,
            BuiltInTraits.EVOKER_FANG_WAVE,
            BuiltInTraits.WITCH_SPLASH_ALCHEMY,
            BuiltInTraits.WITCH_SELF_BREW,
            BuiltInTraits.RAVAGER_ROAR,
            BuiltInTraits.AXE_SHIELD_CLEAVE,
            BuiltInTraits.WOODEN_DOOR_BREACH,
            BuiltInTraits.CLOSED_SHELL_GUARD,
            BuiltInTraits.DAMAGE_TELEPORT_ESCAPE,
            BuiltInTraits.VEX_PHASE_DASH,
            BuiltInTraits.DARKNESS_PULSE_AURA,
            BuiltInTraits.SNIFF_STEALTH_TRACKING,
            BuiltInTraits.DRAGON_BREATH_CLOUD,
            BuiltInTraits.WING_KNOCKBACK_GUST,
            BuiltInTraits.STATUS_EFFECT_IMMUNITY,
            BuiltInTraits.WITHER_ARMOR_PHASE,
            BuiltInTraits.WITHER_SKULL_BARRAGE,
            BuiltInTraits.FIREBALL_BURST_VOLLEY,
            BuiltInTraits.GHAST_FIREBALL_BLAST,
            BuiltInTraits.CHARGED_OVERDRIVE,
            BuiltInTraits.SLIME_BOUNCE,
            BuiltInTraits.LAVA_SWIM_SPEED,
            BuiltInTraits.SILVERFISH_SWARM_CALL,
            BuiltInTraits.PHANTOM_SWOOP,
            BuiltInTraits.WARPED_FUNGUS_PHOBIA,
            BuiltInTraits.UPWARD_FLING_STRIKE,
            BuiltInTraits.ILLUSIONER_MIRROR_BLINK,
            BuiltInTraits.TRIDENT_RIPTIDE_SURGE,
            BuiltInTraits.BURNING_TOUCH,
            BuiltInTraits.PROJECTILE_DODGE_BLINK,
            BuiltInTraits.IRON_INGOT_REPAIR,
            BuiltInTraits.SOUL_FIRE_PHOBIA,
            BuiltInTraits.PIGLIN_BARTER_LUCK,
            BuiltInTraits.BEE_POLLINATION_AURA,
            BuiltInTraits.FROG_TONGUE_PULL,
            BuiltInTraits.PLAY_DEAD_REGEN,
            BuiltInTraits.ARMADILLO_SHELL_ROLL,
            BuiltInTraits.SCUTE_SHED,
            BuiltInTraits.PHANTOM_REPELLENT,
            BuiltInTraits.MOB_RADAR_MIMIC,
            BuiltInTraits.COOKIE_LETHALITY,
            BuiltInTraits.PUFFERFISH_INFLATE,
            BuiltInTraits.STEW_MILKING,
            BuiltInTraits.SHEARABLE_MUSHROOMS,
            BuiltInTraits.SNIFFER_SEED_FORAGE,
            BuiltInTraits.PANDA_SNEEZE,
            BuiltInTraits.DOLPHIN_TREASURE_SENSE
    );

    private static final List<String> NEW_MOB_PATHS = List.of(
            "ender_dragon",
            "camel_husk",
            "nautilus",
            "zombie_nautilus",
            "tadpole",
            "frostbite",
            "zoglin",
            "sulfur_cube",
            "silverfish",
            "wandering_trader"
    );

    @Test
    void allNewSignatureTraitsAreRegisteredWithMetadata() {
        Map<Identifier, TraitDefinition> all = BuiltInTraits.createAll();
        for (TraitDefinition def : all.values()) {
            assertFalse(def.displayName().getString().isBlank(), "Blank displayName: " + def.id());
            assertFalse(def.description().getString().isBlank(), "Blank description: " + def.id());
        }
        assertEquals(59, NEW_SIGNATURE_TRAITS.size());
        for (Identifier traitId : NEW_SIGNATURE_TRAITS) {
            assertTrue(all.containsKey(traitId), "Missing built-in trait: " + traitId);
        }
    }

    @Test
    void allNewMobProfilesExistAndResolveAllTraits() {
        Set<Identifier> registered = BuiltInTraits.createAll().keySet();
        Map<Identifier, MobTraitProfile> profiles = MobTraitMapping.createBuiltInProfiles();
        for (String mobPath : NEW_MOB_PATHS) {
            Identifier profileId = Identifier.fromNamespaceAndPath("biosplice", mobPath);
            assertTrue(profiles.containsKey(profileId), "Missing mob profile: " + profileId);
            List<Identifier> traits = MobTraitMapping.traitsForMob("minecraft:" + mobPath, false);
            assertFalse(traits.isEmpty(), "Empty traits for mob profile: " + mobPath);
            for (Identifier traitId : traits) {
                assertTrue(registered.contains(traitId),
                        "Mob " + mobPath + " references unknown trait " + traitId);
            }
        }
        for (MobTraitProfile profile : profiles.values()) {
            for (Identifier traitId : profile.adultTraits()) {
                assertTrue(registered.contains(traitId),
                        "Profile " + profile.id() + " references unknown adult trait " + traitId);
            }
            for (Identifier traitId : profile.babyTraits()) {
                assertTrue(registered.contains(traitId),
                        "Profile " + profile.id() + " references unknown baby trait " + traitId);
            }
        }
    }
}

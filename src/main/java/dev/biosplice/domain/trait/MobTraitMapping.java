package dev.biosplice.domain.trait;

import dev.biosplice.domain.containment.IncubationSpecies;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public final class MobTraitMapping {
    private MobTraitMapping() {}

    public static List<Identifier> traitsForMob(String mobId, boolean baby) {
        Identifier parsed = parseMobId(mobId);
        if (parsed == null) {
            return List.of();
        }
        return TraitRegistry.instance().traitsForMob(parsed, baby);
    }

    public static Optional<Identifier> primaryTraitForMob(String mobId) {
        List<Identifier> all = traitsForMob(mobId, false);
        for (Identifier id : all) {
            if (!id.equals(BuiltInTraits.HORIZONTAL_SPINE)
                    && !id.equals(BuiltInTraits.LATERAL_SPINE)
                    && !id.equals(BuiltInTraits.UPRIGHT_SPINE)) {
                return Optional.of(id);
            }
        }
        return all.isEmpty() ? Optional.empty() : Optional.of(all.getFirst());
    }

    public static SpinePosture spinePostureForMob(String mobId) {
        String normalized = normalize(mobId);
        return switch (normalized) {
            case "minecraft:cod",
                 "minecraft:salmon",
                 "minecraft:tropical_fish" -> SpinePosture.LATERAL;
            case "minecraft:armadillo",
                 "minecraft:axolotl",
                 "minecraft:bee",
                 "minecraft:camel",
                 "minecraft:camel_husk",
                 "minecraft:cat",
                 "minecraft:cave_spider",
                 "minecraft:cow",
                 "minecraft:dolphin",
                 "minecraft:donkey",
                 "minecraft:ender_dragon",
                 "minecraft:fox",
                 "minecraft:frog",
                 "minecraft:goat",
                 "minecraft:hoglin",
                 "minecraft:horse",
                 "minecraft:llama",
                 "minecraft:mooshroom",
                 "minecraft:mule",
                 "minecraft:nautilus",
                 "minecraft:ocelot",
                 "minecraft:panda",
                 "minecraft:phantom",
                 "minecraft:pig",
                 "minecraft:polar_bear",
                 "minecraft:pufferfish",
                 "minecraft:rabbit",
                 "minecraft:ravager",
                 "minecraft:sheep",
                 "minecraft:silverfish",
                 "minecraft:skeleton_horse",
                 "minecraft:sniffer",
                 "minecraft:spider",
                 "minecraft:strider",
                 "minecraft:tadpole",
                 "minecraft:trader_llama",
                 "minecraft:turtle",
                 "minecraft:wolf",
                 "minecraft:zoglin",
                 "minecraft:zombie_horse",
                 "minecraft:zombie_nautilus" -> SpinePosture.HORIZONTAL;
            default -> SpinePosture.UPRIGHT;
        };
    }

    public static Optional<IncubationSpecies> incubationSpeciesForMob(String mobId) {
        String normalized = normalize(mobId);
        return switch (normalized) {
            case "minecraft:turtle" -> Optional.of(IncubationSpecies.TURTLE_EGG);
            case "minecraft:sniffer" -> Optional.of(IncubationSpecies.SNIFFER_EGG);
            case "minecraft:ghast", "minecraft:happy_ghast" -> Optional.of(IncubationSpecies.DRIED_GHAST);
            case "minecraft:frog", "minecraft:tadpole" -> Optional.of(IncubationSpecies.FROGSPAWN);
            default -> Optional.empty();
        };
    }

    public static Map<Identifier, MobTraitProfile> createBuiltInProfiles() {
        Map<Identifier, MobTraitProfile> map = new LinkedHashMap<>();

        add(map, "creeper", 0x3FBF4F, List.of(BuiltInTraits.CREEPER_DETONATE, BuiltInTraits.CHARGED_OVERDRIVE, BuiltInTraits.CREEPER_VISION, BuiltInTraits.FELINE_PHOBIA, BuiltInTraits.HOSTILE_NEUTRALITY, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "spider", 0x4A3A3A, List.of(BuiltInTraits.WALL_CLIMB, BuiltInTraits.SPIDER_VISION, BuiltInTraits.COBWEB_IMMUNITY, BuiltInTraits.PERM_NIGHT_VISION, BuiltInTraits.ARMADILLO_PHOBIA, BuiltInTraits.HOSTILE_NEUTRALITY, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "cave_spider", 0x1E5159, List.of(BuiltInTraits.POISON_STRIKE, BuiltInTraits.SPIDER_VISION, BuiltInTraits.WALL_CLIMB, BuiltInTraits.COBWEB_IMMUNITY, BuiltInTraits.POISON_IMMUNITY, BuiltInTraits.ARMADILLO_PHOBIA, BuiltInTraits.HOSTILE_NEUTRALITY, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "enderman", 0x9B30FF, List.of(BuiltInTraits.SHORT_BLINK, BuiltInTraits.PROJECTILE_DODGE_BLINK, BuiltInTraits.ENDER_VISION, BuiltInTraits.WATER_SENSITIVITY, BuiltInTraits.PERM_NIGHT_VISION, BuiltInTraits.HOSTILE_NEUTRALITY, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "endermite", 0x5B21B6, List.of(BuiltInTraits.ENDERMAN_HOSTILITY, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "ender_dragon", 0x6B21A8, List.of(BuiltInTraits.DRAGON_BREATH_CLOUD, BuiltInTraits.WING_KNOCKBACK_GUST, BuiltInTraits.STATUS_EFFECT_IMMUNITY, BuiltInTraits.KNOCKBACK_RESISTANCE, BuiltInTraits.NO_FALL_DAMAGE, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "warden", 0x0E7490, List.of(BuiltInTraits.SONIC_BOOM, BuiltInTraits.DARKNESS_PULSE_AURA, BuiltInTraits.SNIFF_STEALTH_TRACKING, BuiltInTraits.VIBRATION_SENSE, BuiltInTraits.WARDEN_VISION, BuiltInTraits.KNOCKBACK_RESISTANCE, BuiltInTraits.PERM_BLINDNESS, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "donkey", 0x7A6855, List.of(BuiltInTraits.PACK_INVENTORY, BuiltInTraits.HORSE_JUMP, BuiltInTraits.SADDLEABLE_BACK, BuiltInTraits.LEASHABLE, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "mule", 0x5E4A3A, List.of(BuiltInTraits.PACK_INVENTORY, BuiltInTraits.HORSE_JUMP, BuiltInTraits.SADDLEABLE_BACK, BuiltInTraits.LEASHABLE, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "llama", 0xD2B48C, List.of(BuiltInTraits.LLAMA_SPIT, BuiltInTraits.PACK_INVENTORY, BuiltInTraits.LEASHABLE, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "trader_llama", 0xC49A6C, List.of(BuiltInTraits.LLAMA_SPIT, BuiltInTraits.PACK_INVENTORY, BuiltInTraits.LEASHABLE, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "horse", 0x9C6B3B, List.of(BuiltInTraits.HORSE_GALLOP, BuiltInTraits.HORSE_JUMP, BuiltInTraits.SADDLEABLE_BACK, BuiltInTraits.HERBIVORE_DIET, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "skeleton_horse", 0xCFCFCF, List.of(BuiltInTraits.HORSE_GALLOP, BuiltInTraits.UNDEAD_NEUTRALITY, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "zombie_horse", 0x4E7A45, List.of(BuiltInTraits.HORSE_GALLOP, BuiltInTraits.UNDEAD_HEALING_INVERSION, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "camel", 0xD9B36C, List.of(BuiltInTraits.CAMEL_DASH, BuiltInTraits.HIGH_STEP_UP, BuiltInTraits.HORSE_JUMP, BuiltInTraits.SADDLEABLE_BACK, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "camel_husk", 0xA8956A, List.of(BuiltInTraits.CAMEL_DASH, BuiltInTraits.HIGH_STEP_UP, BuiltInTraits.SADDLEABLE_BACK, BuiltInTraits.UNDEAD_HEALING_INVERSION, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "pig", 0xF19CB5, List.of(BuiltInTraits.SADDLEABLE_BACK, BuiltInTraits.LEASHABLE, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "ravager", 0x5C5B5A, List.of(BuiltInTraits.RAM_CHARGE, BuiltInTraits.RAVAGER_ROAR, BuiltInTraits.RAVAGER_TRAMPLE, BuiltInTraits.KNOCKBACK_RESISTANCE, BuiltInTraits.SADDLEABLE_BACK, BuiltInTraits.VILLAGER_FEAR, BuiltInTraits.HOSTILE_NEUTRALITY, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "axolotl", 0xF48FB1, List.of(BuiltInTraits.AQUATIC_ADAPTATION, BuiltInTraits.PLAY_DEAD_REGEN, BuiltInTraits.PASSIVE_REGEN, BuiltInTraits.LAND_DEHYDRATION, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "allay", 0x67E8F9, List.of(BuiltInTraits.PASSIVE_REGEN, BuiltInTraits.ITEM_MAGNET, BuiltInTraits.GLOW_AURA, BuiltInTraits.GHAST_HOVER_GLIDE, BuiltInTraits.LEASHABLE, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "armadillo", 0x9E7B66, List.of(BuiltInTraits.ARMADILLO_SHELL_ROLL, BuiltInTraits.SCUTE_SHED, BuiltInTraits.NATURAL_ARMOR, BuiltInTraits.SPIDER_REPELLENT, BuiltInTraits.ARMADILLO_SPOOK, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "turtle", 0x3D9970, List.of(BuiltInTraits.AQUATIC_ADAPTATION, BuiltInTraits.NATURAL_ARMOR, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "shulker", 0x9467A6, List.of(BuiltInTraits.LEVITATION_SHOT, BuiltInTraits.CLOSED_SHELL_GUARD, BuiltInTraits.DAMAGE_TELEPORT_ESCAPE, BuiltInTraits.NATURAL_ARMOR, BuiltInTraits.SHORT_BLINK, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "iron_golem", 0xC9C6BE, List.of(BuiltInTraits.IRON_INGOT_REPAIR, BuiltInTraits.UPWARD_FLING_STRIKE, BuiltInTraits.KNOCKBACK_RESISTANCE, BuiltInTraits.NO_FALL_DAMAGE, BuiltInTraits.PERM_SLOWNESS, BuiltInTraits.HEAVY_SINK, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "witch", 0x4B2E6B, List.of(BuiltInTraits.WITCH_SPLASH_ALCHEMY, BuiltInTraits.WITCH_SELF_BREW, BuiltInTraits.MAGIC_RESISTANCE, BuiltInTraits.POISON_IMMUNITY, BuiltInTraits.HOSTILE_NEUTRALITY, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "guardian", 0x4F8A8B, List.of(BuiltInTraits.GUARDIAN_LASER_BEAM, BuiltInTraits.AQUATIC_ADAPTATION, BuiltInTraits.THORNS_SPINES, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "elder_guardian", 0xA8B5B2, List.of(BuiltInTraits.GUARDIAN_LASER_BEAM, BuiltInTraits.MINING_FATIGUE_PULSE, BuiltInTraits.AQUATIC_ADAPTATION, BuiltInTraits.THORNS_SPINES, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "nautilus", 0xD6C7B2, List.of(BuiltInTraits.BREATH_OF_NAUTILUS_AURA, BuiltInTraits.UNDERWATER_DASH, BuiltInTraits.AQUATIC_ADAPTATION, BuiltInTraits.SADDLEABLE_BACK, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "zombie_nautilus", 0x6B8E7A, List.of(BuiltInTraits.BREATH_OF_NAUTILUS_AURA, BuiltInTraits.UNDERWATER_DASH, BuiltInTraits.AQUATIC_ADAPTATION, BuiltInTraits.UNDEAD_HEALING_INVERSION, BuiltInTraits.SADDLEABLE_BACK, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "pufferfish", 0xF5C542, List.of(BuiltInTraits.PUFFERFISH_INFLATE, BuiltInTraits.AQUATIC_ADAPTATION, BuiltInTraits.THORNS_SPINES, BuiltInTraits.POISON_STRIKE, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "dolphin", 0x7FA8C9, List.of(BuiltInTraits.DOLPHINS_GRACE_AURA, BuiltInTraits.DOLPHIN_TREASURE_SENSE, BuiltInTraits.AQUATIC_ADAPTATION, BuiltInTraits.LAND_DEHYDRATION, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "squid", 0x243B55, List.of(BuiltInTraits.AQUATIC_ADAPTATION, BuiltInTraits.INK_CLOUD, BuiltInTraits.LAND_DEHYDRATION, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "glow_squid", 0x2DD4BF, List.of(BuiltInTraits.AQUATIC_ADAPTATION, BuiltInTraits.GLOW_AURA, BuiltInTraits.INK_CLOUD, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "cod", 0xB89F7D, List.of(BuiltInTraits.AQUATIC_ADAPTATION, BuiltInTraits.LAND_DEHYDRATION, BuiltInTraits.LATERAL_SPINE));
        add(map, "salmon", 0xC85A4B, List.of(BuiltInTraits.AQUATIC_ADAPTATION, BuiltInTraits.LAND_DEHYDRATION, BuiltInTraits.LATERAL_SPINE));
        add(map, "tropical_fish", 0xFB923C, List.of(BuiltInTraits.AQUATIC_ADAPTATION, BuiltInTraits.LAND_DEHYDRATION, BuiltInTraits.LATERAL_SPINE));
        add(map, "tadpole", 0x5C4838, List.of(BuiltInTraits.AQUATIC_ADAPTATION, BuiltInTraits.LAND_DEHYDRATION, BuiltInTraits.BABY_SMALL, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "blaze", 0xF59E0B, List.of(BuiltInTraits.FIREBALL_BURST_VOLLEY, BuiltInTraits.NETHER_THERMAL_IMMUNITY, BuiltInTraits.FIREBALL_SPIT, BuiltInTraits.WATER_SENSITIVITY, BuiltInTraits.SNOWBALL_VULNERABILITY, BuiltInTraits.POWDER_SNOW_VULNERABILITY, BuiltInTraits.HOSTILE_NEUTRALITY, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "ghast", 0xE5E7EB, List.of(BuiltInTraits.GHAST_FIREBALL_BLAST, BuiltInTraits.GHAST_HOVER_GLIDE, BuiltInTraits.NETHER_THERMAL_IMMUNITY, BuiltInTraits.FIREBALL_SPIT, BuiltInTraits.SLOW_FALL, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "happy_ghast", 0xF3F4F6, List.of(BuiltInTraits.GHAST_HOVER_GLIDE, BuiltInTraits.WEATHER_ALTITUDE_REGEN, BuiltInTraits.NETHER_THERMAL_IMMUNITY, BuiltInTraits.SLOW_FALL, BuiltInTraits.SADDLEABLE_BACK, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "magma_cube", 0xD9480F, List.of(BuiltInTraits.SLIME_BOUNCE, BuiltInTraits.LAVA_SWIM_SPEED, BuiltInTraits.NETHER_THERMAL_IMMUNITY, BuiltInTraits.NO_FALL_DAMAGE, BuiltInTraits.POWDER_SNOW_VULNERABILITY, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "strider", 0xB94A48, List.of(BuiltInTraits.LAVA_WALKER, BuiltInTraits.NETHER_THERMAL_IMMUNITY, BuiltInTraits.WATER_SENSITIVITY, BuiltInTraits.POWDER_SNOW_VULNERABILITY, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "piglin", 0xE2A878, List.of(BuiltInTraits.GOLD_PACIFICATION, BuiltInTraits.PIGLIN_BARTER_LUCK, BuiltInTraits.SOUL_FIRE_PHOBIA, BuiltInTraits.NETHER_THERMAL_IMMUNITY, BuiltInTraits.ZOMBIFIED_PIGLIN_PHOBIA, BuiltInTraits.WITHER_RIVALRY, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "piglin_brute", 0x8C5A3C, List.of(BuiltInTraits.AXE_SHIELD_CLEAVE, BuiltInTraits.NETHER_THERMAL_IMMUNITY, BuiltInTraits.WITHER_RIVALRY, BuiltInTraits.KNOCKBACK_RESISTANCE, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "zombified_piglin", 0x7A9A5B, List.of(BuiltInTraits.PACK_AGGRO_PIGLIN, BuiltInTraits.NETHER_THERMAL_IMMUNITY, BuiltInTraits.UNDEAD_NEUTRALITY, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "wither", 0x2D2D34, List.of(BuiltInTraits.WITHER_SKULL_BARRAGE, BuiltInTraits.WITHER_ARMOR_PHASE, BuiltInTraits.WITHER_IMMUNITY, BuiltInTraits.WITHER_STRIKE, BuiltInTraits.UNDEAD_HEALING_INVERSION, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "wither_skeleton", 0x3B3B42, List.of(BuiltInTraits.WITHER_STRIKE, BuiltInTraits.WITHER_IMMUNITY, BuiltInTraits.NETHER_THERMAL_IMMUNITY, BuiltInTraits.WOLF_PHOBIA, BuiltInTraits.PIGLIN_RIVALRY, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "zombie", 0x4E8046, List.of(BuiltInTraits.WOODEN_DOOR_BREACH, BuiltInTraits.BURNING_TOUCH, BuiltInTraits.VILLAGER_INFECTION, BuiltInTraits.UNDEAD_HEALING_INVERSION, BuiltInTraits.SUNBURN, BuiltInTraits.IRON_GOLEM_HOSTILITY, BuiltInTraits.VILLAGER_FEAR, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "zombie_villager", 0x527948, List.of(BuiltInTraits.WOODEN_DOOR_BREACH, BuiltInTraits.VILLAGER_INFECTION, BuiltInTraits.UNDEAD_HEALING_INVERSION, BuiltInTraits.SUNBURN, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "husk", 0xA8956A, List.of(BuiltInTraits.HUNGER_STRIKE, BuiltInTraits.BURNING_TOUCH, BuiltInTraits.VILLAGER_INFECTION, BuiltInTraits.UNDEAD_HEALING_INVERSION, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "drowned", 0x3D9991, List.of(BuiltInTraits.TRIDENT_RIPTIDE_SURGE, BuiltInTraits.AQUATIC_ADAPTATION, BuiltInTraits.VILLAGER_INFECTION, BuiltInTraits.UNDEAD_HEALING_INVERSION, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "frostbite", 0x89CFF0, List.of(BuiltInTraits.ICE_BALL_THROW, BuiltInTraits.FROSTBITE_STRIKE, BuiltInTraits.FREEZE_IMMUNITY, BuiltInTraits.POWDER_SNOW_STEP, BuiltInTraits.UNDEAD_HEALING_INVERSION, BuiltInTraits.SUNBURN, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "skeleton", 0xD4D4D4, List.of(BuiltInTraits.UNDEAD_NEUTRALITY, BuiltInTraits.SUNBURN, BuiltInTraits.WOLF_PHOBIA, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "stray", 0x7CA3B8, List.of(BuiltInTraits.ICE_BALL_THROW, BuiltInTraits.FROSTBITE_STRIKE, BuiltInTraits.FREEZE_IMMUNITY, BuiltInTraits.SUNBURN, BuiltInTraits.WOLF_PHOBIA, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "bogged", 0x6B8E5E, List.of(BuiltInTraits.SHEARABLE_MUSHROOMS, BuiltInTraits.POISON_STRIKE, BuiltInTraits.UNDEAD_NEUTRALITY, BuiltInTraits.SUNBURN, BuiltInTraits.WOLF_PHOBIA, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "parched", 0xC2B280, List.of(BuiltInTraits.WEAKNESS_STRIKE, BuiltInTraits.UNDEAD_NEUTRALITY, BuiltInTraits.WOLF_PHOBIA, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "cat", 0xE6B17E, List.of(BuiltInTraits.PERM_SPEED, BuiltInTraits.NO_FALL_DAMAGE, BuiltInTraits.CREEPER_REPELLENT, BuiltInTraits.PHANTOM_REPELLENT, BuiltInTraits.CARNIVORE_DIET, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "ocelot", 0xF2C94C, List.of(BuiltInTraits.PERM_SPEED, BuiltInTraits.NO_FALL_DAMAGE, BuiltInTraits.CREEPER_REPELLENT, BuiltInTraits.PHANTOM_REPELLENT, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "fox", 0xE67E22, List.of(BuiltInTraits.PERM_SPEED, BuiltInTraits.NO_FALL_DAMAGE, BuiltInTraits.SWEET_BERRY_IMMUNITY, BuiltInTraits.POWDER_SNOW_STEP, BuiltInTraits.FOX_PREDATOR, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "rabbit", 0xC8A98B, List.of(BuiltInTraits.PERM_SPEED, BuiltInTraits.HORSE_JUMP, BuiltInTraits.POWDER_SNOW_STEP, BuiltInTraits.HERBIVORE_DIET, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "wolf", 0xBDBDBD, List.of(BuiltInTraits.PACK_AGGRO_WOLF, BuiltInTraits.WOLF_PREDATOR, BuiltInTraits.CARNIVORE_DIET, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "bee", 0xFACC15, List.of(BuiltInTraits.BEE_POLLINATION_AURA, BuiltInTraits.PACK_AGGRO_BEE, BuiltInTraits.STINGER_BACKLASH, BuiltInTraits.SLOW_FALL, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "chicken", 0xF8FAFC, List.of(BuiltInTraits.SLOW_FALL, BuiltInTraits.EGG_LAYING, BuiltInTraits.HERBIVORE_DIET, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "parrot", 0xEF4444, List.of(BuiltInTraits.MOB_RADAR_MIMIC, BuiltInTraits.COOKIE_LETHALITY, BuiltInTraits.SLOW_FALL, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "breeze", 0x93C5FD, List.of(BuiltInTraits.WIND_BURST_LEAP, BuiltInTraits.PROJECTILE_DEFLECTION, BuiltInTraits.NO_FALL_DAMAGE, BuiltInTraits.SLOW_FALL, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "snow_golem", 0xE0F2FE, List.of(BuiltInTraits.ICE_BALL_THROW, BuiltInTraits.SNOW_TRAIL, BuiltInTraits.FREEZE_IMMUNITY, BuiltInTraits.HEAT_MELT, BuiltInTraits.WATER_SENSITIVITY, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "copper_golem", 0xC86D4B, List.of(BuiltInTraits.COPPER_INVENTORY_SORT, BuiltInTraits.COPPER_OXIDATION_SHELL, BuiltInTraits.KNOCKBACK_RESISTANCE, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "polar_bear", 0xF1F5F9, List.of(BuiltInTraits.POLAR_BEAR_KINSHIP, BuiltInTraits.FREEZE_IMMUNITY, BuiltInTraits.KNOCKBACK_RESISTANCE, BuiltInTraits.LEASHABLE, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "goat", 0xE2E8F0, List.of(BuiltInTraits.RAM_CHARGE, BuiltInTraits.HORSE_JUMP, BuiltInTraits.POWDER_SNOW_STEP, BuiltInTraits.MILK_PRODUCTION, BuiltInTraits.LEASHABLE, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "hoglin", 0xB86B52, List.of(BuiltInTraits.UPWARD_FLING_STRIKE, BuiltInTraits.WARPED_FUNGUS_PHOBIA, BuiltInTraits.RAM_CHARGE, BuiltInTraits.KNOCKBACK_RESISTANCE, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "zoglin", 0x7A5C58, List.of(BuiltInTraits.UPWARD_FLING_STRIKE, BuiltInTraits.RAM_CHARGE, BuiltInTraits.UNDEAD_HEALING_INVERSION, BuiltInTraits.KNOCKBACK_RESISTANCE, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "sheep", 0xF5F5F4, List.of(BuiltInTraits.WOOL_GROWTH, BuiltInTraits.LEASHABLE, BuiltInTraits.HERBIVORE_DIET, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "cow", 0x6B4C35, List.of(BuiltInTraits.MILK_PRODUCTION, BuiltInTraits.LEASHABLE, BuiltInTraits.HERBIVORE_DIET, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "mooshroom", 0xB91C1C, List.of(BuiltInTraits.STEW_MILKING, BuiltInTraits.SHEARABLE_MUSHROOMS, BuiltInTraits.MILK_PRODUCTION, BuiltInTraits.LEASHABLE, BuiltInTraits.HERBIVORE_DIET, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "panda", 0xE5E7EB, List.of(BuiltInTraits.PANDA_SNEEZE, BuiltInTraits.LEASHABLE, BuiltInTraits.HERBIVORE_DIET, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "frog", 0xD97706, List.of(BuiltInTraits.FROG_TONGUE_PULL, BuiltInTraits.HORSE_JUMP, BuiltInTraits.AQUATIC_ADAPTATION, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "bat", 0x4B443E, List.of(BuiltInTraits.PERM_NIGHT_VISION, BuiltInTraits.GHAST_HOVER_GLIDE, BuiltInTraits.SLOW_FALL, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "phantom", 0x3B4C7A, List.of(BuiltInTraits.PHANTOM_SWOOP, BuiltInTraits.PERM_NIGHT_VISION, BuiltInTraits.SUNBURN, BuiltInTraits.SLOW_FALL, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "sniffer", 0xA83232, List.of(BuiltInTraits.SNIFFER_SEED_FORAGE, BuiltInTraits.PERM_SLOWNESS, BuiltInTraits.HERBIVORE_DIET, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "slime", 0x65C466, List.of(BuiltInTraits.SLIME_BOUNCE, BuiltInTraits.PERM_SLOWNESS, BuiltInTraits.NO_FALL_DAMAGE, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "sulfur_cube", 0xD4C94E, List.of(BuiltInTraits.SLIME_BOUNCE, BuiltInTraits.NO_FALL_DAMAGE, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "silverfish", 0x7A7F85, List.of(BuiltInTraits.SILVERFISH_SWARM_CALL, BuiltInTraits.BABY_SMALL, BuiltInTraits.HORIZONTAL_SPINE));
        add(map, "villager", 0x8B5A2B, List.of(BuiltInTraits.VILLAGER_DISCOUNT, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "wandering_trader", 0x2F5D8A, List.of(BuiltInTraits.VILLAGER_DISCOUNT, BuiltInTraits.WITCH_SELF_BREW, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "evoker", 0x6B7280, List.of(BuiltInTraits.EVOKER_FANG_WAVE, BuiltInTraits.EVOKER_WOLOLO, BuiltInTraits.EVOKER_VEX_SUMMON, BuiltInTraits.VILLAGER_FEAR, BuiltInTraits.HOSTILE_NEUTRALITY, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "vindicator", 0x52525B, List.of(BuiltInTraits.AXE_SHIELD_CLEAVE, BuiltInTraits.WOODEN_DOOR_BREACH, BuiltInTraits.VILLAGER_FEAR, BuiltInTraits.IRON_GOLEM_HOSTILITY, BuiltInTraits.HOSTILE_NEUTRALITY, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "pillager", 0x57534E, List.of(BuiltInTraits.VILLAGER_FEAR, BuiltInTraits.IRON_GOLEM_HOSTILITY, BuiltInTraits.HOSTILE_NEUTRALITY, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "illusioner", 0x3B82F6, List.of(BuiltInTraits.ILLUSIONER_MIRROR_BLINK, BuiltInTraits.VILLAGER_FEAR, BuiltInTraits.HOSTILE_NEUTRALITY, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "vex", 0x7DD3FC, List.of(BuiltInTraits.VEX_PHASE_DASH, BuiltInTraits.EVOKER_VEX_SUMMON, BuiltInTraits.SLOW_FALL, BuiltInTraits.UPRIGHT_SPINE));
        add(map, "creaking", 0x6B5B4A, List.of(BuiltInTraits.WEEPING_ANGEL_FREEZE, BuiltInTraits.ILLAGER_REPELLENT, BuiltInTraits.RESIN_ON_HIT, BuiltInTraits.DAYLIGHT_CRUMBLE, BuiltInTraits.NATURAL_ARMOR, BuiltInTraits.UPRIGHT_SPINE));

        add(map, "armor_stand", 0xB8945F, List.of(BuiltInTraits.IMMOBILE, BuiltInTraits.KNOCKBACK_RESISTANCE, BuiltInTraits.UPRIGHT_SPINE));
        return map;
    }

    private static void add(Map<Identifier, MobTraitProfile> map, String mobPath, int fluidRgb, List<Identifier> adultTraits) {
        Identifier entityId = Identifier.withDefaultNamespace(mobPath);
        Identifier profileId = Identifier.fromNamespaceAndPath("biosplice", mobPath);
        List<Identifier> babyTraits = new ArrayList<>(adultTraits);
        if (!babyTraits.contains(BuiltInTraits.BABY_SMALL)) {
            babyTraits.add(BuiltInTraits.BABY_SMALL);
        }
        map.put(profileId, new MobTraitProfile(
                profileId,
                List.of(entityId),
                List.of(),
                adultTraits,
                babyTraits,
                Optional.of(fluidRgb)
        ));
    }

    public static @org.jspecify.annotations.Nullable Identifier parseMobId(String raw) {
        String normalized = normalize(raw);
        if (normalized.isEmpty()) {
            return null;
        }
        return Identifier.tryParse(normalized);
    }

    private static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        return trimmed.contains(":") ? trimmed : "minecraft:" + trimmed;
    }
}

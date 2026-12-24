package dev.biosplice.dna;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.WeatheringCopperCollection;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

public record MobDnaProfile(
        Identifier mobId,
        String displayName,
        double target90,
        int accentColor,
        float targetScale,
        int baseStabilityTicks,
        List<String> traits
) {
    public static final List<String> HUMAN_TRAITS = List.of(
            "Bipedal Dexterity",
            "Tool Mastery",
            "Vocal Speech"
    );

    private static final Map<Identifier, MobDnaProfile> PROFILES = new LinkedHashMap<>();

    public static final MobDnaProfile PARROT = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("parrot"),
            "Parrot",
            32.0,
            0xFF22D3EE,
            0.52f,
            24000,
            List.of("Winged Flight", "Feather Insulation", "Vocal Mimicry")
    ));

    public static final MobDnaProfile CHICKEN = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("chicken"),
            "Chicken",
            64.0,
            0xFFF8FAFC,
            0.48f,
            24000,
            List.of("Slow-Fall Glide", "Compact Metabolism", "Feather Insulation")
    ));

    public static final MobDnaProfile SPIDER = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("spider"),
            "Spider",
            55.0,
            0xFFEF4444,
            0.65f,
            24000,
            List.of("Chitinous Wall-Climb", "Venomous Reflex", "Compound Vision")
    ));

    public static final MobDnaProfile ENDERMAN = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("enderman"),
            "Enderman",
            16.0,
            0xFFC084FC,
            1.52f,
            24000,
            List.of("Spatial Blink", "Tall Stride Reach", "Void Resonance")
    ));

    public static final MobDnaProfile DOLPHIN = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("dolphin"),
            "Dolphin",
            51.0,
            0xFF38BDF8,
            0.62f,
            24000,
            List.of("Aquatic Respiration", "Hydrodynamic Swimming", "Echolocation Pulse")
    ));

    public static final MobDnaProfile HORSE = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("horse"),
            "Horse",
            48.0,
            0xFFB45309,
            1.12f,
            24000,
            List.of("Equine Gallop", "High Vault Leap", "Hooved Stamina")
    ));

    public static final MobDnaProfile CAT = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("cat"),
            "Cat",
            40.0,
            0xFFF59E0B,
            0.46f,
            24000,
            List.of("Feline Agility", "Soft-Paw Landing", "Night Vision")
    ));

    public static final MobDnaProfile WOLF = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("wolf"),
            "Wolf",
            44.0,
            0xFFCBD5E1,
            0.56f,
            24000,
            List.of("Pack Bite", "Keen Scent Tracking", "Predator Sprint")
    ));

    public static final MobDnaProfile DONKEY = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("donkey"),
            "Donkey",
            48.0,
            0xFF92400E,
            0.98f,
            24000,
            List.of("Pack Endurance", "Sure-Footed Stride", "Stubborn Resilience")
    ));

    public static final MobDnaProfile BAT = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("bat"),
            "Bat",
            28.0,
            0xFF6B7280,
            0.42f,
            24000,
            List.of("Nocturnal Flight", "Sonic Echolocation", "Ceiling Perch")
    ));

    public static final MobDnaProfile ALLAY = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("allay"),
            "Allay",
            24.0,
            0xFF38BDF8,
            0.44f,
            24000,
            List.of("Ethereal Hover", "Harmonic Resonance", "Item Magnet")
    ));

    public static final MobDnaProfile SLIME = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("slime"),
            "Slime",
            48.0,
            0xFF4ADE80,
            0.60f,
            24000,
            List.of("Elastic Bounce", "Gelatinous Absorption", "Impact Cushion")
    ));

    public static final MobDnaProfile CAMEL = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("camel"),
            "Camel",
            52.0,
            0xFFD97706,
            1.28f,
            24000,
            List.of("Desert Dash", "High Step Stride", "Arid Endurance")
    ));

    public static final MobDnaProfile FROG = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("frog"),
            "Frog",
            36.0,
            0xFF84CC16,
            0.42f,
            24000,
            List.of("Amphibious Leap", "Elastic Tongue", "Swamp Stride")
    ));

    public static final List<String> COPPER_GOLEM_VARIANTS = List.of(
            "unaffected",
            "exposed",
            "weathered",
            "oxidized",
            "waxed_unaffected",
            "waxed_exposed",
            "waxed_weathered",
            "waxed_oxidized"
    );

    public static final MobDnaProfile COW = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("cow"),
            "Cow",
            48.0,
            0xFF78716C,
            0.94f,
            24000,
            List.of("Bovine Stamina", "Herbivore Digestion", "Milk Production")
    ));

    public static final MobDnaProfile SQUID = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("squid"),
            "Squid",
            40.0,
            0xFF1E3A5F,
            0.78f,
            24000,
            List.of("Ink Cloud", "Aquatic Propulsion", "Deep-Sea Vision")
    ));

    public static final MobDnaProfile SALMON = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("salmon"),
            "Salmon",
            48.0,
            0xFFDC2626,
            0.50f,
            24000,
            List.of("River Swim", "Upstream Surge", "Gill Respiration")
    ));

    public static final MobDnaProfile PUFFERFISH = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("pufferfish"),
            "Pufferfish",
            32.0,
            0xFFFACC15,
            0.46f,
            24000,
            List.of("Toxic Spines", "Defensive Puff", "Aquatic Respiration")
    ));

    public static final MobDnaProfile POLAR_BEAR = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("polar_bear"),
            "Polar Bear",
            36.0,
            0xFFF1F5F9,
            1.18f,
            24000,
            List.of("Arctic Insulation", "Crushing Swipe", "Frost Swim")
    ));

    public static final MobDnaProfile PANDA = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("panda"),
            "Panda",
            36.0,
            0xFFE2E8F0,
            1.04f,
            24000,
            List.of("Bamboo Vitality", "Tumble Roll", "Heavy Frame")
    ));

    public static final MobDnaProfile RABBIT = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("rabbit"),
            "Rabbit",
            40.0,
            0xFFD6B588,
            0.46f,
            24000,
            List.of("Spring-Loaded Hop", "Burrow Reflex", "Fleet Footed")
    ));

    public static final MobDnaProfile LLAMA = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("llama"),
            "Llama",
            44.0,
            0xFFE5D3B3,
            1.08f,
            24000,
            List.of("Spit Volley", "Caravan Stamina", "Highland Stride")
    ));

    public static final MobDnaProfile COPPER_GOLEM = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("copper_golem"),
            "Copper Golem",
            32.0,
            0xFFD97757,
            0.58f,
            24000,
            List.of("Copper Chassis", "Oxidation Cycle", "Conductive Antenna")
    ));

    public static final MobDnaProfile SNOW_GOLEM = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("snow_golem"),
            "Snow Golem",
            36.0,
            0xFFE0F2FE,
            1.00f,
            24000,
            List.of("Frost Trail", "Snowball Barrage", "Cryo Core")
    ));

    public static final MobDnaProfile BLAZE = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("blaze"),
            "Blaze",
            24.0,
            0xFFF97316,
            1.00f,
            24000,
            List.of("Thermal Hover", "Fireball Volley", "Flame Immunity")
    ));

    public static final MobDnaProfile GUARDIAN = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("guardian"),
            "Guardian",
            28.0,
            0xFF14B8A6,
            0.78f,
            24000,
            List.of("Laser Beam", "Spiked Carapace", "Oceanic Dash")
    ));

    public static final MobDnaProfile ELDER_GUARDIAN = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("elder_guardian"),
            "Elder Guardian",
            8.0,
            0xFFCBD5E1,
            1.45f,
            24000,
            List.of("Mining Fatigue Pulse", "Abyssal Armor", "Elder Beam")
    ));

    public static final MobDnaProfile VEX = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("vex"),
            "Vex",
            24.0,
            0xFF7DD3FC,
            0.48f,
            24000,
            List.of("Phase Flight", "Spectral Blade", "Ethereal Agility")
    ));

    public static final MobDnaProfile ENDERMITE = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("endermite"),
            "Endermite",
            24.0,
            0xFF9333EA,
            0.38f,
            24000,
            List.of("Void Burrow", "Tiny Hitbox", "Ender Sensitivity")
    ));

    public static final MobDnaProfile SILVERFISH = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("silverfish"),
            "Silverfish",
            24.0,
            0xFF94A3B8,
            0.38f,
            24000,
            List.of("Stone Burrow", "Swarm Reflex", "Tiny Frame")
    ));

    public static final MobDnaProfile ARMADILLO = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("armadillo"),
            "Armadillo",
            40.0,
            0xFFB48A78,
            0.54f,
            24000,
            List.of("Scute Shell", "Defensive Curl", "Savanna Stride")
    ));

    public static final MobDnaProfile AXOLOTL = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("axolotl"),
            "Axolotl",
            32.0,
            0xFFF472B6,
            0.48f,
            24000,
            List.of("Regenerative Feign", "Amphibious Swim", "Aquatic Hunter")
    ));

    public static final MobDnaProfile BEE = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("bee"),
            "Bee",
            36.0,
            0xFFFACC15,
            0.44f,
            24000,
            List.of("Rapid Wingbeat", "Pollen Tracking", "Venomous Stinger")
    ));

    public static final MobDnaProfile BOGGED = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("bogged"),
            "Bogged",
            36.0,
            0xFF65A30D,
            1.00f,
            24000,
            List.of("Venomous Volley", "Swamp Camouflage", "Undead Resilience")
    ));

    public static final MobDnaProfile BREEZE = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("breeze"),
            "Breeze",
            24.0,
            0xFF93C5FD,
            0.96f,
            24000,
            List.of("Wind Leap", "Projectile Deflection", "Gust Momentum")
    ));

    public static final MobDnaProfile CAMEL_HUSK = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("camel_husk"),
            "Camel Husk",
            44.0,
            0xFFB48A5A,
            1.28f,
            24000,
            List.of("Arid Undead Frame", "Two-Seat Carrier", "Sunlit Resilience")
    ));

    public static final MobDnaProfile CAVE_SPIDER = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("cave_spider"),
            "Cave Spider",
            40.0,
            0xFF155E75,
            0.52f,
            24000,
            List.of("Chitinous Wall-Climb", "Toxic Bite", "Compact Frame")
    ));

    public static final MobDnaProfile COD = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("cod"),
            "Cod",
            48.0,
            0xFFC29B61,
            0.44f,
            24000,
            List.of("Schooling Swim", "Gill Respiration", "Compact Frame")
    ));

    public static final MobDnaProfile CREAKING = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("creaking"),
            "Creaking",
            24.0,
            0xFF57534E,
            1.36f,
            24000,
            List.of("Bark Carapace", "Twilight Stalker", "Heartbound Tether")
    ));

    public static final MobDnaProfile CREEPER = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("creeper"),
            "Creeper",
            40.0,
            0xFF22C55E,
            0.92f,
            24000,
            List.of("Silent Stalking", "Volatile Core", "Quadruped Stride")
    ));

    public static final MobDnaProfile DROWNED = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("drowned"),
            "Drowned",
            40.0,
            0xFF2DD4BF,
            1.00f,
            24000,
            List.of("Abyssal Swim", "Trident Mastery", "Undead Resilience")
    ));

    public static final MobDnaProfile EVOKER = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("evoker"),
            "Evoker",
            16.0,
            0xFF7E22CE,
            1.00f,
            24000,
            List.of("Fang Conjuration", "Vex Summoning", "Chromatic Chant")
    ));

    public static final MobDnaProfile FOX = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("fox"),
            "Fox",
            36.0,
            0xFFEA580C,
            0.48f,
            24000,
            List.of("Silent Pounce", "Nocturnal Reflex", "Berry Forager")
    ));

    public static final MobDnaProfile GHAST = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("ghast"),
            "Ghast",
            20.0,
            0xFFF8FAFC,
            1.60f,
            24000,
            List.of("Thermal Levitation", "Fireball Volley", "Flame Immunity")
    ));

    public static final MobDnaProfile GLOW_SQUID = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("glow_squid"),
            "Glow Squid",
            32.0,
            0xFF22D3EE,
            0.78f,
            24000,
            List.of("Bioluminescent Ink", "Aquatic Propulsion", "Deep-Sea Vision")
    ));

    public static final MobDnaProfile GOAT = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("goat"),
            "Goat",
            40.0,
            0xFFF5F5F4,
            0.86f,
            24000,
            List.of("Alpine Leap", "Ramming Charge", "Cold Resilience")
    ));

    public static final MobDnaProfile HAPPY_GHAST = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("happy_ghast"),
            "Happy Ghast",
            24.0,
            0xFFF1F5F9,
            1.60f,
            24000,
            List.of("Buoyant Drift", "Sky Mount Frame", "Calm Thermal Core")
    ));

    public static final MobDnaProfile HOGLIN = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("hoglin"),
            "Hoglin",
            36.0,
            0xFF9A3412,
            1.24f,
            24000,
            List.of("Tusk Launch", "Thick Hide", "Nether Stamina")
    ));

    public static final MobDnaProfile HUSK = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("husk"),
            "Husk",
            44.0,
            0xFFC29B61,
            1.00f,
            24000,
            List.of("Desiccating Strike", "Sunproof Hide", "Undead Resilience")
    ));

    public static final MobDnaProfile IRON_GOLEM = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("iron_golem"),
            "Iron Golem",
            24.0,
            0xFFD6D3D1,
            1.44f,
            24000,
            List.of("Iron Chassis", "Seismic Uppercut", "Ingot Repair")
    ));

    public static final MobDnaProfile MAGMA_CUBE = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("magma_cube"),
            "Magma Cube",
            36.0,
            0xFFEA580C,
            0.64f,
            24000,
            List.of("Molten Bounce", "Flame Immunity", "Impact Cushion")
    ));

    public static final MobDnaProfile MOOSHROOM = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("mooshroom"),
            "Mooshroom",
            44.0,
            0xFFB91C1C,
            0.94f,
            24000,
            List.of("Fungal Symbiosis", "Stew Secretion", "Bovine Stamina")
    ));

    public static final MobDnaProfile MULE = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("mule"),
            "Mule",
            48.0,
            0xFF78350F,
            1.04f,
            24000,
            List.of("Hybrid Endurance", "Pack Hauler", "Sure-Footed Stride")
    ));

    public static final MobDnaProfile NAUTILUS = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("nautilus"),
            "Nautilus",
            28.0,
            0xFFFDBA74,
            0.72f,
            24000,
            List.of("Nautilus Breath", "Spiral Shell", "Jet Propulsion")
    ));

    public static final MobDnaProfile OCELOT = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("ocelot"),
            "Ocelot",
            36.0,
            0xFFFBBF24,
            0.48f,
            24000,
            List.of("Silent Stalking", "Feline Agility", "Soft-Paw Landing")
    ));

    public static final MobDnaProfile PARCHED = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("parched"),
            "Parched",
            36.0,
            0xFFD6B98C,
            1.00f,
            24000,
            List.of("Arid Volley", "Sunproof Frame", "Skeletal Reflex")
    ));

    public static final MobDnaProfile PHANTOM = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("phantom"),
            "Phantom",
            28.0,
            0xFF4338CA,
            0.68f,
            24000,
            List.of("Nocturnal Glide", "Dive Strike", "Insomnia Tracking")
    ));

    public static final MobDnaProfile PIG = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("pig"),
            "Pig",
            48.0,
            0xFFF9A8D4,
            0.68f,
            24000,
            List.of("Quadruped Gait", "Foraging Snout", "Trotting Balance")
    ));

    public static final MobDnaProfile PIGLIN = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("piglin"),
            "Piglin",
            36.0,
            0xFFF59E0B,
            1.00f,
            24000,
            List.of("Gilded Barter", "Crossbow Reflex", "Nether Agility")
    ));

    public static final MobDnaProfile PIGLIN_BRUTE = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("piglin_brute"),
            "Piglin Brute",
            24.0,
            0xFFB45309,
            1.04f,
            24000,
            List.of("Bastion Cleave", "Unwavering Focus", "Heavy Frame")
    ));

    public static final MobDnaProfile PILLAGER = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("pillager"),
            "Pillager",
            36.0,
            0xFF64748B,
            1.00f,
            24000,
            List.of("Crossbow Mastery", "Raid Discipline", "Bipedal Posture")
    ));

    public static final MobDnaProfile RAVAGER = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("ravager"),
            "Ravager",
            16.0,
            0xFF475569,
            1.48f,
            24000,
            List.of("Siege Charge", "Shockwave Roar", "Armored Bulk")
    ));

    public static final MobDnaProfile SHEEP = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("sheep"),
            "Sheep",
            48.0,
            0xFFE2E8F0,
            0.82f,
            24000,
            List.of("Thick Fleece", "Herd Instinct", "Chromatic Wool")
    ));

    public static final MobDnaProfile SHULKER = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("shulker"),
            "Shulker",
            20.0,
            0xFFA855F7,
            0.74f,
            24000,
            List.of("Chitinous Shell", "Anchored Defense", "Levitation Pulse")
    ));

    public static final MobDnaProfile SKELETON = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("skeleton"),
            "Skeleton",
            48.0,
            0xFFD4D4D8,
            1.00f,
            24000,
            List.of("Skeletal Marksman", "Lightweight Frame", "Nocturnal Drive")
    ));

    public static final MobDnaProfile SKELETON_HORSE = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("skeleton_horse"),
            "Skeleton Horse",
            32.0,
            0xFFE5E7EB,
            1.12f,
            24000,
            List.of("Abyssal Gallop", "Skeletal Buoyancy", "Tireless Stride")
    ));

    public static final MobDnaProfile SNIFFER = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("sniffer"),
            "Sniffer",
            28.0,
            0xFF0F766E,
            1.38f,
            24000,
            List.of("Ancient Scent", "Seed Excavation", "Heavy Carapace")
    ));

    public static final MobDnaProfile STRAY = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("stray"),
            "Stray",
            36.0,
            0xFF94A3B8,
            1.00f,
            24000,
            List.of("Frostbite Volley", "Tundra Resilience", "Skeletal Frame")
    ));

    public static final MobDnaProfile STRIDER = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("strider"),
            "Strider",
            36.0,
            0xFFDC2626,
            0.92f,
            24000,
            List.of("Lava Stride", "Flame Immunity", "Thermal Comfort")
    ));

    public static final MobDnaProfile SULFUR_CUBE = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("sulfur_cube"),
            "Sulfur Cube",
            32.0,
            0xFFEAB308,
            0.56f,
            24000,
            List.of("Sulfuric Bounce", "Block Absorption", "Impact Cushion")
    ));

    public static final MobDnaProfile TADPOLE = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("tadpole"),
            "Tadpole",
            36.0,
            0xFF713F12,
            0.36f,
            24000,
            List.of("Metamorphic Drift", "Gill Respiration", "Tiny Frame")
    ));

    public static final MobDnaProfile TRADER_LLAMA = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("trader_llama"),
            "Trader Llama",
            44.0,
            0xFF2563EB,
            1.08f,
            24000,
            List.of("Spit Volley", "Caravan Guard", "Highland Stride")
    ));

    public static final MobDnaProfile TROPICAL_FISH = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("tropical_fish"),
            "Tropical Fish",
            40.0,
            0xFFFB7185,
            0.42f,
            24000,
            List.of("Reef Dart", "Gill Respiration", "Vibrant Scales")
    ));

    public static final MobDnaProfile TURTLE = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("turtle"),
            "Turtle",
            36.0,
            0xFF16A34A,
            0.78f,
            24000,
            List.of("Scute Carapace", "Amphibious Swim", "Tidal Navigation")
    ));

    public static final MobDnaProfile VILLAGER = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("villager"),
            "Villager",
            44.0,
            0xFFA16207,
            1.00f,
            24000,
            List.of("Trade Instinct", "Bipedal Posture", "Vocal Murmur")
    ));

    public static final MobDnaProfile VINDICATOR = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("vindicator"),
            "Vindicator",
            28.0,
            0xFF334155,
            1.00f,
            24000,
            List.of("Cleaver Frenzy", "Relentless Sprint", "Iron Grip")
    ));

    public static final MobDnaProfile WANDERING_TRADER = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("wandering_trader"),
            "Wandering Trader",
            36.0,
            0xFF1D4ED8,
            1.00f,
            24000,
            List.of("Nomad Veil", "Trade Instinct", "Elixir Readiness")
    ));

    public static final MobDnaProfile WARDEN = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("warden"),
            "Warden",
            8.0,
            0xFF0E7490,
            1.56f,
            24000,
            List.of("Vibration Sensing", "Sonic Resonance", "Sculk Burrow")
    ));

    public static final MobDnaProfile WITCH = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("witch"),
            "Witch",
            28.0,
            0xFF6B21A8,
            1.00f,
            24000,
            List.of("Alchemical Immunity", "Brew Mastery", "Self-Triage")
    ));

    public static final MobDnaProfile WITHER = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("wither"),
            "Wither",
            8.0,
            0xFF18181B,
            1.65f,
            24000,
            List.of("Wither Immunity", "Nether Star Core", "Decay Aura")
    ));

    public static final MobDnaProfile WITHER_SKELETON = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("wither_skeleton"),
            "Wither Skeleton",
            24.0,
            0xFF27272A,
            1.20f,
            24000,
            List.of("Wither Strike", "Wither Immunity", "Flame Immunity")
    ));

    public static final MobDnaProfile ZOGLIN = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("zoglin"),
            "Zoglin",
            32.0,
            0xFF84A98C,
            1.24f,
            24000,
            List.of("Berserk Launch", "Undead Bulk", "Flame Immunity")
    ));

    public static final MobDnaProfile ZOMBIE = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("zombie"),
            "Zombie",
            48.0,
            0xFF3F6212,
            1.00f,
            24000,
            List.of("Undead Resilience", "Tireless Stamina", "Infectious Bite")
    ));

    public static final MobDnaProfile ZOMBIE_HORSE = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("zombie_horse"),
            "Zombie Horse",
            32.0,
            0xFF4D7C0F,
            1.12f,
            24000,
            List.of("Undead Gallop", "Nocturnal Endurance", "Heavy Hooves")
    ));

    public static final MobDnaProfile ZOMBIE_NAUTILUS = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("zombie_nautilus"),
            "Zombie Nautilus",
            24.0,
            0xFF5EEAD4,
            0.76f,
            24000,
            List.of("Nautilus Breath", "Undead Buoyancy", "Amphibious Shell")
    ));

    public static final MobDnaProfile ZOMBIE_VILLAGER = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("zombie_villager"),
            "Zombie Villager",
            40.0,
            0xFF4D7C0F,
            1.00f,
            24000,
            List.of("Undead Resilience", "Curable Strain", "Nocturnal Drive")
    ));

    public static final MobDnaProfile ZOMBIFIED_PIGLIN = register(new MobDnaProfile(
            Identifier.withDefaultNamespace("zombified_piglin"),
            "Zombified Piglin",
            40.0,
            0xFF65A30D,
            1.00f,
            24000,
            List.of("Pack Aggro", "Flame Immunity", "Undead Resilience")
    ));

    private sealed interface CopperVariantMatch permits CopperVariantMatch.None, CopperVariantMatch.Matched {
        enum None implements CopperVariantMatch { INSTANCE }
        record Matched(String variant) implements CopperVariantMatch {}
    }

    public static boolean isCopperWaxed(String variant) {
        return variant.startsWith("waxed_");
    }

    public static WeatheringCopper.WeatherState parseCopperWeatherState(String variant) {
        if (variant.isEmpty()) {
            return WeatheringCopper.WeatherState.UNAFFECTED;
        }
        String normalized = variant.startsWith("waxed_") ? variant.substring("waxed_".length()) : variant;
        return switch (normalized) {
            case "exposed" -> WeatheringCopper.WeatherState.EXPOSED;
            case "weathered" -> WeatheringCopper.WeatherState.WEATHERED;
            case "oxidized" -> WeatheringCopper.WeatherState.OXIDIZED;
            default -> WeatheringCopper.WeatherState.UNAFFECTED;
        };
    }

    public static String formatCopperVariant(WeatheringCopper.WeatherState state, boolean waxed) {
        String base = state.getSerializedName();
        return waxed ? "waxed_" + base : base;
    }

    private static CopperVariantMatch matchCopperVariant(WeatheringCopperCollection<Item> collection, Item item) {
        if (item == collection.weathering().unaffected()) return new CopperVariantMatch.Matched("unaffected");
        if (item == collection.weathering().exposed()) return new CopperVariantMatch.Matched("exposed");
        if (item == collection.weathering().weathered()) return new CopperVariantMatch.Matched("weathered");
        if (item == collection.weathering().oxidized()) return new CopperVariantMatch.Matched("oxidized");
        if (item == collection.waxed().unaffected()) return new CopperVariantMatch.Matched("waxed_unaffected");
        if (item == collection.waxed().exposed()) return new CopperVariantMatch.Matched("waxed_exposed");
        if (item == collection.waxed().weathered()) return new CopperVariantMatch.Matched("waxed_weathered");
        if (item == collection.waxed().oxidized()) return new CopperVariantMatch.Matched("waxed_oxidized");
        return CopperVariantMatch.None.INSTANCE;
    }

    private static MobDnaProfile register(MobDnaProfile profile) {
        PROFILES.put(profile.mobId(), profile);
        return profile;
    }

    public static Optional<MobDnaProfile> byId(Identifier id) {
        return Optional.ofNullable(PROFILES.get(id));
    }

    public static Optional<MobDnaProfile> byEntityType(EntityType<?> type) {
        return byId(EntityType.getKey(type));
    }

    public static Map<Identifier, MobDnaProfile> all() {
        return Map.copyOf(PROFILES);
    }

    public static List<String> traitsFor(String mobIdStr) {
        if (mobIdStr.isEmpty() || mobIdStr.equals(DnaVialComponent.HUMAN_DNA_ID.toString())) {
            return HUMAN_TRAITS;
        }
        if (!(Identifier.tryParse(mobIdStr) instanceof Identifier id)) {
            return List.of("Instinctual Gait", "Heightened Senses", "Adaptive Physiology");
        }
        Optional<MobDnaProfile> profile = byId(id);
        if (profile.isPresent()) {
            return profile.get().traits();
        }
        if ("cobblemon".equals(id.getNamespace())) {
            return List.of("Aura Resonance", "Elemental Instinct", "Battle Agility");
        }
        return switch (id.getPath()) {
            case "pig", "hoglin" -> List.of("Quadruped Gait", "Foraging Snout", "Trotting Balance");
            case "sheep", "goat", "llama" -> List.of("Quadruped Gait", "Thick Fleece", "Herd Instinct");
            case "rabbit" -> List.of("Springing Hindlegs", "Acute Hearing", "Rapid Reflexes");
            case "axolotl", "turtle" -> List.of("Amphibious Grace", "Aquatic Breathing", "Regenerative Tissue");
            case "bee" -> List.of("Rapid Wingbeat", "Pollen Tracking", "Compound Vision");
            case "panda", "polar_bear" -> List.of("Heavy Quadruped", "Crushing Forelimbs", "Thick Hide");
            case "ocelot" -> List.of("Silent Stalking", "Feline Agility", "Night Vision");
            case "villager", "wandering_trader", "pillager", "vindicator", "evoker", "witch" ->
                    List.of("Trade Instinct", "Bipedal Posture", "Vocal Murmur");
            case "zombie", "husk", "drowned", "skeleton", "stray", "wither_skeleton" ->
                    List.of("Undead Resilience", "Tireless Stamina", "Nocturnal Drive");
            case "creeper" -> List.of("Silent Stalking", "Volatile Core", "Quadruped Stride");
            case "iron_golem", "snow_golem", "copper_golem" -> List.of("Construct Frame", "Heavy Stride", "Impact Resistance");
            case "blaze", "ghast", "phantom", "vex" -> List.of("Thermal Levitation", "Aerial Drift", "Elemental Core");
            case "magma_cube" -> List.of("Molten Bounce", "Flame Immunity", "Impact Cushion");
            case "sulfur_cube" -> List.of("Sulfuric Bounce", "Volatile Core", "Impact Cushion");
            case "breeze" -> List.of("Wind Leap", "Aerial Drift", "Gust Momentum");
            case "creaking" -> List.of("Bark Carapace", "Twilight Stalker", "Sunlit Fragility");
            case "shulker" -> List.of("Chitinous Shell", "Anchored Defense", "Levitation Pulse");
            case "warden" -> List.of("Vibration Sensing", "Sonic Resonance", "Colossal Frame");
            default -> List.of("Instinctual Gait", "Heightened Senses", "Adaptive Physiology");
        };
    }

    public static String displayNameFor(String mobIdStr) {
        if (mobIdStr.isEmpty() || mobIdStr.equals(DnaVialComponent.HUMAN_DNA_ID.toString())) {
            return "Human";
        }
        if (!(Identifier.tryParse(mobIdStr) instanceof Identifier id)) {
            return "Unknown";
        }
        return byId(id).map(MobDnaProfile::displayName).orElse(id.getPath());
    }

    public record SampleMatch(MobDnaProfile profile, double unitsPerItem, String variant) {
        public SampleMatch(MobDnaProfile profile, double unitsPerItem) {
            this(profile, unitsPerItem, "");
        }
    }

    public static Optional<SampleMatch> matchRawMaterial(ItemStack stack) {
        if (stack.isEmpty()) {
            return Optional.empty();
        }
        Item item = stack.getItem();
        if (item == BioSpliceRegistries.PARROT_FEATHER) {
            return Optional.of(new SampleMatch(PARROT, 1.0));
        }
        if (item == BioSpliceRegistries.DOLPHIN_SCALE) {
            return Optional.of(new SampleMatch(DOLPHIN, 1.0));
        }
        if (item == Items.FEATHER || item == Items.EGG) {
            return Optional.of(new SampleMatch(CHICKEN, 1.0));
        }
        if (item == Items.SPIDER_EYE) {
            return Optional.of(new SampleMatch(SPIDER, 1.0));
        }
        if (item == Items.STRING) {
            return Optional.of(new SampleMatch(SPIDER, 0.35));
        }
        if (item == Items.ENDER_PEARL) {
            return Optional.of(new SampleMatch(ENDERMAN, 1.0));
        }
        if (item == Items.LEATHER || item == BioSpliceRegistries.HORSE_HAIR) {
            return Optional.of(new SampleMatch(HORSE, 1.0));
        }
        if (item == BioSpliceRegistries.DONKEY_HAIR) {
            return Optional.of(new SampleMatch(DONKEY, 1.0));
        }
        if (item == BioSpliceRegistries.CAMEL_TUFT) {
            return Optional.of(new SampleMatch(CAMEL, 1.0));
        }
        if (item == BioSpliceRegistries.CAT_WHISKER) {
            return Optional.of(new SampleMatch(CAT, 1.0));
        }
        if (item == BioSpliceRegistries.WOLF_FUR) {
            return Optional.of(new SampleMatch(WOLF, 1.0));
        }
        if (item == BioSpliceRegistries.BAT_WING) {
            return Optional.of(new SampleMatch(BAT, 1.0));
        }
        if (item == BioSpliceRegistries.ALLAY_DUST) {
            return Optional.of(new SampleMatch(ALLAY, 1.0));
        }
        if (item == BioSpliceRegistries.FROG_MUCUS) {
            return Optional.of(new SampleMatch(FROG, 1.0));
        }
        if (item == Items.OCHRE_FROGLIGHT) {
            return Optional.of(new SampleMatch(FROG, 4.0, "temperate"));
        }
        if (item == Items.VERDANT_FROGLIGHT) {
            return Optional.of(new SampleMatch(FROG, 4.0, "cold"));
        }
        if (item == Items.PEARLESCENT_FROGLIGHT) {
            return Optional.of(new SampleMatch(FROG, 4.0, "warm"));
        }
        if (item == Items.SLIME_BALL) {
            return Optional.of(new SampleMatch(SLIME, 1.0));
        }
        if (item == Items.SLIME_BLOCK) {
            return Optional.of(new SampleMatch(SLIME, 9.0));
        }
        if (item == Items.BEEF) {
            return Optional.of(new SampleMatch(COW, 1.0));
        }
        if (item == Items.MILK_BUCKET) {
            return Optional.of(new SampleMatch(COW, 4.0));
        }
        if (item == Items.INK_SAC) {
            return Optional.of(new SampleMatch(SQUID, 1.0));
        }
        if (item == Items.SALMON_BUCKET) {
            return Optional.of(new SampleMatch(SALMON, 4.0));
        }
        if (item == Items.SALMON) {
            return Optional.of(new SampleMatch(SALMON, 1.0));
        }
        if (item == Items.COOKED_SALMON) {
            return Optional.of(new SampleMatch(SALMON, 0.75));
        }
        if (item == Items.PUFFERFISH) {
            return Optional.of(new SampleMatch(PUFFERFISH, 1.0));
        }
        if (item == Items.PUFFERFISH_BUCKET) {
            return Optional.of(new SampleMatch(PUFFERFISH, 4.0));
        }
        if (item == BioSpliceRegistries.POLAR_BEAR_FUR) {
            return Optional.of(new SampleMatch(POLAR_BEAR, 1.0));
        }
        if (item == BioSpliceRegistries.PANDA_FUR) {
            return Optional.of(new SampleMatch(PANDA, 1.0));
        }
        if (item == Items.RABBIT_HIDE) {
            return Optional.of(new SampleMatch(RABBIT, 1.0));
        }
        if (item == BioSpliceRegistries.LLAMA_FUR) {
            return Optional.of(new SampleMatch(LLAMA, 1.0));
        }
        if (matchCopperVariant(Items.COPPER_GOLEM_STATUE, item) instanceof CopperVariantMatch.Matched(String statueVariant)) {
            return Optional.of(new SampleMatch(COPPER_GOLEM, 4.0, statueVariant));
        }
        if (matchCopperVariant(Items.COPPER_BLOCK, item) instanceof CopperVariantMatch.Matched(String blockVariant)) {
            return Optional.of(new SampleMatch(COPPER_GOLEM, 1.0, blockVariant));
        }
        if (item == Items.SNOW_BLOCK) {
            return Optional.of(new SampleMatch(SNOW_GOLEM, 1.0));
        }
        if (item == Items.BLAZE_ROD) {
            return Optional.of(new SampleMatch(BLAZE, 1.0));
        }
        if (item == BioSpliceRegistries.GUARDIAN_SPINE) {
            return Optional.of(new SampleMatch(GUARDIAN, 1.0));
        }
        if (item == BioSpliceRegistries.ELDER_GUARDIAN_EYE) {
            return Optional.of(new SampleMatch(ELDER_GUARDIAN, 1.0));
        }
        if (item == BioSpliceRegistries.VEX_ESSENCE) {
            return Optional.of(new SampleMatch(VEX, 1.0));
        }
        if (item == BioSpliceRegistries.ENDERMITE_SHELL) {
            return Optional.of(new SampleMatch(ENDERMITE, 1.0));
        }
        if (item == Items.POTION || item == Items.SPLASH_POTION || item == Items.LINGERING_POTION) {
            if (stack.get(DataComponents.POTION_CONTENTS) instanceof PotionContents contents && contents.is(Potions.INFESTED)) {
                return Optional.of(new SampleMatch(SILVERFISH, 4.0));
            }
        }
        if (item == Items.ARMADILLO_SCUTE) {
            return Optional.of(new SampleMatch(ARMADILLO, 1.0));
        }
        if (item == BioSpliceRegistries.AXOLOTL_GILL) {
            return Optional.of(new SampleMatch(AXOLOTL, 1.0));
        }
        if (item == Items.HONEYCOMB) {
            return Optional.of(new SampleMatch(BEE, 1.0));
        }
        if (item == Items.HONEY_BOTTLE) {
            return Optional.of(new SampleMatch(BEE, 2.0));
        }
        if (item == Items.BREEZE_ROD) {
            return Optional.of(new SampleMatch(BREEZE, 1.0));
        }
        if (item == Items.COD_BUCKET) {
            return Optional.of(new SampleMatch(COD, 4.0));
        }
        if (item == Items.COD) {
            return Optional.of(new SampleMatch(COD, 1.0));
        }
        if (item == Items.COOKED_COD) {
            return Optional.of(new SampleMatch(COD, 0.75));
        }
        if (item == Items.CREAKING_HEART) {
            return Optional.of(new SampleMatch(CREAKING, 4.0));
        }
        if (item == Items.RESIN_CLUMP) {
            return Optional.of(new SampleMatch(CREAKING, 1.0));
        }
        if (item == Items.GUNPOWDER) {
            return Optional.of(new SampleMatch(CREEPER, 1.0));
        }
        if (item == Items.TOTEM_OF_UNDYING) {
            return Optional.of(new SampleMatch(EVOKER, 4.0));
        }
        if (item == Items.GHAST_TEAR) {
            return Optional.of(new SampleMatch(GHAST, 1.0));
        }
        if (item == Items.GLOW_INK_SAC) {
            return Optional.of(new SampleMatch(GLOW_SQUID, 1.0));
        }
        if (item == Items.GOAT_HORN) {
            return Optional.of(new SampleMatch(GOAT, 4.0));
        }
        if (item == Items.DRIED_GHAST) {
            return Optional.of(new SampleMatch(HAPPY_GHAST, 4.0));
        }
        if (item == Items.MAGMA_CREAM) {
            return Optional.of(new SampleMatch(MAGMA_CUBE, 1.0));
        }
        if (item == Items.NAUTILUS_SHELL) {
            return Optional.of(new SampleMatch(NAUTILUS, 1.0));
        }
        if (item == Items.PHANTOM_MEMBRANE) {
            return Optional.of(new SampleMatch(PHANTOM, 1.0));
        }
        if (item == Items.PORKCHOP) {
            return Optional.of(new SampleMatch(PIG, 1.0));
        }
        if (item == Items.MUTTON) {
            return Optional.of(new SampleMatch(SHEEP, 1.0));
        }
        if (item == Items.SHULKER_SHELL) {
            return Optional.of(new SampleMatch(SHULKER, 1.0));
        }
        if (item == Items.BONE) {
            return Optional.of(new SampleMatch(SKELETON, 1.0));
        }
        if (item == Items.SNIFFER_EGG) {
            return Optional.of(new SampleMatch(SNIFFER, 4.0));
        }
        if (item == Items.SULFUR_CUBE_BUCKET) {
            return Optional.of(new SampleMatch(SULFUR_CUBE, 4.0));
        }
        if (item == Items.TADPOLE_BUCKET) {
            return Optional.of(new SampleMatch(TADPOLE, 4.0));
        }
        if (item == Items.TROPICAL_FISH_BUCKET) {
            return Optional.of(new SampleMatch(TROPICAL_FISH, 4.0));
        }
        if (item == Items.TROPICAL_FISH) {
            return Optional.of(new SampleMatch(TROPICAL_FISH, 1.0));
        }
        if (item == Items.TURTLE_EGG) {
            return Optional.of(new SampleMatch(TURTLE, 4.0));
        }
        if (item == Items.TURTLE_SCUTE) {
            return Optional.of(new SampleMatch(TURTLE, 1.0));
        }
        if (item == Items.ECHO_SHARD) {
            return Optional.of(new SampleMatch(WARDEN, 1.0));
        }
        if (item == Items.NETHER_STAR) {
            return Optional.of(new SampleMatch(WITHER, 4.0));
        }
        if (item == Items.WITHER_SKELETON_SKULL) {
            return Optional.of(new SampleMatch(WITHER_SKELETON, 4.0));
        }
        if (item == Items.ROTTEN_FLESH) {
            return Optional.of(new SampleMatch(ZOMBIE, 1.0));
        }
        return Optional.empty();
    }
}

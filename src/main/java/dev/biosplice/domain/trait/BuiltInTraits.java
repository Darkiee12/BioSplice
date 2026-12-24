package dev.biosplice.domain.trait;

import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class BuiltInTraits {
    public static final Identifier SET_SPINE_POSTURE = id("exclusive_set/spine_posture");
    public static final Identifier SET_EYE_VISION = id("exclusive_set/eye_vision");
    public static final Identifier SET_BODY_SCALE = id("exclusive_set/body_scale");
    public static final Identifier SET_THERMAL_AFFINITY = id("exclusive_set/thermal_affinity");
    public static final Identifier SET_LOCOMOTION_GAIT = id("exclusive_set/locomotion_gait");
    public static final Identifier SET_DIET = id("exclusive_set/diet");

    public static final Identifier SLOT_SPINE = id("spine_posture");
    public static final Identifier SLOT_VISION = id("eye_vision");
    public static final Identifier SLOT_SCALE = id("body_scale");

    public static final Identifier HORIZONTAL_SPINE = id("horizontal_spine");
    public static final Identifier LATERAL_SPINE = id("lateral_spine");
    public static final Identifier UPRIGHT_SPINE = id("upright_spine");
    public static final Identifier CREEPER_VISION = id("creeper_vision");
    public static final Identifier SPIDER_VISION = id("spider_vision");
    public static final Identifier ENDER_VISION = id("ender_vision");
    public static final Identifier WARDEN_VISION = id("warden_vision");
    public static final Identifier BABY_SMALL = id("baby_small");
    public static final Identifier PACK_INVENTORY = id("pack_inventory");

    public static final Identifier AQUATIC_ADAPTATION = id("aquatic_adaptation");
    public static final Identifier NETHER_THERMAL_IMMUNITY = id("nether_thermal_immunity");
    public static final Identifier WITHER_IMMUNITY = id("wither_immunity");
    public static final Identifier PASSIVE_REGEN = id("passive_regen");
    public static final Identifier NATURAL_ARMOR = id("natural_armor");
    public static final Identifier KNOCKBACK_RESISTANCE = id("knockback_resistance");
    public static final Identifier POISON_IMMUNITY = id("poison_immunity");
    public static final Identifier FREEZE_IMMUNITY = id("freeze_immunity");
    public static final Identifier MAGIC_RESISTANCE = id("magic_resistance");
    public static final Identifier THORNS_SPINES = id("thorns_spines");
    public static final Identifier UNDEAD_HEALING_INVERSION = id("undead_healing_inversion");
    public static final Identifier SUNBURN = id("sunburn");
    public static final Identifier WATER_SENSITIVITY = id("water_sensitivity");
    public static final Identifier HEAT_MELT = id("heat_melt");
    public static final Identifier LAND_DEHYDRATION = id("land_dehydration");
    public static final Identifier HEAVY_SINK = id("heavy_sink");
    public static final Identifier DAYLIGHT_CRUMBLE = id("daylight_crumble");
    public static final Identifier SNOWBALL_VULNERABILITY = id("snowball_vulnerability");

    public static final Identifier DOLPHINS_GRACE_AURA = id("dolphins_grace_aura");
    public static final Identifier PERM_SPEED = id("perm_speed");
    public static final Identifier PERM_SLOWNESS = id("perm_slowness");
    public static final Identifier IMMOBILE = id("immobile");
    public static final Identifier HORSE_GALLOP = id("horse_gallop");
    public static final Identifier HORSE_JUMP = id("horse_jump");
    public static final Identifier SADDLEABLE_BACK = id("saddleable_back");
    public static final Identifier LEASHABLE = id("leashable");
    public static final Identifier SLOW_FALL = id("slow_fall");
    public static final Identifier NO_FALL_DAMAGE = id("no_fall_damage");
    public static final Identifier WALL_CLIMB = id("wall_climb");
    public static final Identifier COBWEB_IMMUNITY = id("cobweb_immunity");
    public static final Identifier LAVA_WALKER = id("lava_walker");
    public static final Identifier POWDER_SNOW_STEP = id("powder_snow_step");
    public static final Identifier SWEET_BERRY_IMMUNITY = id("sweet_berry_immunity");
    public static final Identifier SNOW_TRAIL = id("snow_trail");
    public static final Identifier SHORT_BLINK = id("short_blink");
    public static final Identifier WIND_BURST_LEAP = id("wind_burst_leap");
    public static final Identifier PROJECTILE_DEFLECTION = id("projectile_deflection");

    public static final Identifier LLAMA_SPIT = id("llama_spit");
    public static final Identifier CREEPER_DETONATE = id("creeper_detonate");
    public static final Identifier WITHER_STRIKE = id("wither_strike");
    public static final Identifier EVOKER_VEX_SUMMON = id("evoker_vex_summon");
    public static final Identifier EVOKER_WOLOLO = id("evoker_wololo");
    public static final Identifier VILLAGER_INFECTION = id("villager_infection");
    public static final Identifier POISON_STRIKE = id("poison_strike");
    public static final Identifier FROSTBITE_STRIKE = id("frostbite_strike");
    public static final Identifier HUNGER_STRIKE = id("hunger_strike");
    public static final Identifier WEAKNESS_STRIKE = id("weakness_strike");
    public static final Identifier LEVITATION_SHOT = id("levitation_shot");
    public static final Identifier FIREBALL_SPIT = id("fireball_spit");
    public static final Identifier SONIC_BOOM = id("sonic_boom");
    public static final Identifier RAM_CHARGE = id("ram_charge");
    public static final Identifier INK_CLOUD = id("ink_cloud");
    public static final Identifier MINING_FATIGUE_PULSE = id("mining_fatigue_pulse");
    public static final Identifier STINGER_BACKLASH = id("stinger_backlash");

    public static final Identifier PERM_NIGHT_VISION = id("perm_night_vision");
    public static final Identifier PERM_BLINDNESS = id("perm_blindness");
    public static final Identifier PACK_AGGRO_WOLF = id("pack_aggro_wolf");
    public static final Identifier PACK_AGGRO_BEE = id("pack_aggro_bee");
    public static final Identifier PACK_AGGRO_PIGLIN = id("pack_aggro_piglin");
    public static final Identifier VIBRATION_SENSE = id("vibration_sense");
    public static final Identifier GLOW_AURA = id("glow_aura");
    public static final Identifier ITEM_MAGNET = id("item_magnet");
    public static final Identifier VILLAGER_DISCOUNT = id("villager_discount");
    public static final Identifier CREEPER_REPELLENT = id("creeper_repellent");
    public static final Identifier GOLD_PACIFICATION = id("gold_pacification");
    public static final Identifier UNDEAD_NEUTRALITY = id("undead_neutrality");
    public static final Identifier IRON_GOLEM_HOSTILITY = id("iron_golem_hostility");
    public static final Identifier VILLAGER_FEAR = id("villager_fear");
    public static final Identifier ARMADILLO_SPOOK = id("armadillo_spook");
    public static final Identifier SPIDER_REPELLENT = id("spider_repellent");
    public static final Identifier WOLF_PHOBIA = id("wolf_phobia");
    public static final Identifier FELINE_PHOBIA = id("feline_phobia");
    public static final Identifier ARMADILLO_PHOBIA = id("armadillo_phobia");
    public static final Identifier ZOMBIFIED_PIGLIN_PHOBIA = id("zombified_piglin_phobia");
    public static final Identifier FOX_PREDATOR = id("fox_predator");
    public static final Identifier WOLF_PREDATOR = id("wolf_predator");
    public static final Identifier PIGLIN_RIVALRY = id("piglin_rivalry");
    public static final Identifier WITHER_RIVALRY = id("wither_rivalry");
    public static final Identifier ENDERMAN_HOSTILITY = id("enderman_hostility");
    public static final Identifier HOSTILE_NEUTRALITY = id("hostile_neutrality");
    public static final Identifier WOOL_GROWTH = id("wool_growth");
    public static final Identifier MILK_PRODUCTION = id("milk_production");
    public static final Identifier EGG_LAYING = id("egg_laying");
    public static final Identifier RAVAGER_TRAMPLE = id("ravager_trample");
    public static final Identifier POLAR_BEAR_KINSHIP = id("polar_bear_kinship");
    public static final Identifier COPPER_INVENTORY_SORT = id("copper_inventory_sort");
    public static final Identifier HERBIVORE_DIET = id("herbivore_diet");
    public static final Identifier CARNIVORE_DIET = id("carnivore_diet");

    private BuiltInTraits() {}

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("biosplice", path);
    }

    private static Identifier mc(String path) {
        return Identifier.withDefaultNamespace(path);
    }

    public static Map<Identifier, TraitDefinition> createAll() {
        Map<Identifier, TraitDefinition> map = new LinkedHashMap<>();

        put(map, new TraitDefinition(
                UPRIGHT_SPINE, "Upright Spine",
                "Standard bipedal posture. Essential structural trait that can only be swapped with another spine posture.",
                TraitCategory.PHYSICAL, TraitPolarity.NEUTRAL,
                new TraitIcon.GlyphShape(TraitIcon.Shape.SPINE, 0xFF38BDF8),
                1.0f, Set.of(SET_SPINE_POSTURE), List.of(), Optional.of(SLOT_SPINE),
                List.of(new TraitBehavior.SpinePostureBehavior(SpinePosture.UPRIGHT)),
                true, false, true
        ));
        put(map, new TraitDefinition(
                HORIZONTAL_SPINE, "Horizontal Spine",
                "Realigns your spine horizontally like quadrupeds, lowering your stance and enabling saddle mounting.",
                TraitCategory.PHYSICAL, TraitPolarity.NEUTRAL,
                new TraitIcon.GlyphShape(TraitIcon.Shape.SPINE, 0xFFFB923C),
                1.35f, Set.of(SET_SPINE_POSTURE), List.of(), Optional.of(SLOT_SPINE),
                List.of(new TraitBehavior.SpinePostureBehavior(SpinePosture.HORIZONTAL)),
                true, false, true
        ));
        put(map, new TraitDefinition(
                LATERAL_SPINE, "Lateral Spine",
                "Fish-like axial posture: sleek horizontal swim in water, rolling sideways and flopping on dry land.",
                TraitCategory.PHYSICAL, TraitPolarity.NEUTRAL,
                new TraitIcon.GlyphShape(TraitIcon.Shape.SPINE, 0xFF22D3EE),
                1.35f, Set.of(SET_SPINE_POSTURE), List.of(), Optional.of(SLOT_SPINE),
                List.of(new TraitBehavior.SpinePostureBehavior(SpinePosture.LATERAL)),
                true, false, true
        ));
        put(map, new TraitDefinition(
                CREEPER_VISION, "Creeper Vision",
                "Shifts your sight into a sharp, high-contrast green creeper spectrum.",
                TraitCategory.PHYSICAL, TraitPolarity.NEUTRAL,
                new TraitIcon.GlyphShape(TraitIcon.Shape.EYE, 0xFF4ADE80),
                1.0f, Set.of(SET_EYE_VISION), List.of(), Optional.of(SLOT_VISION),
                List.of(new TraitBehavior.VisionPostEffectBehavior(mc("creeper"), 0x334ADE80)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                SPIDER_VISION, "Spider Vision",
                "Splits your view through a compound six-eye arachnid lens.",
                TraitCategory.PHYSICAL, TraitPolarity.NEUTRAL,
                new TraitIcon.GlyphShape(TraitIcon.Shape.EYE, 0xFFEF4444),
                1.0f, Set.of(SET_EYE_VISION), List.of(), Optional.of(SLOT_VISION),
                List.of(new TraitBehavior.VisionPostEffectBehavior(mc("spider"), 0x33EF4444)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                ENDER_VISION, "Ender Vision",
                "Inverts light into a surreal violet Enderman spectrum.",
                TraitCategory.PHYSICAL, TraitPolarity.NEUTRAL,
                new TraitIcon.GlyphShape(TraitIcon.Shape.EYE, 0xFFC084FC),
                1.15f, Set.of(SET_EYE_VISION), List.of(), Optional.of(SLOT_VISION),
                List.of(new TraitBehavior.VisionPostEffectBehavior(mc("invert"), 0x33C084FC)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                WARDEN_VISION, "Warden Vision",
                "Dims normal light into deep sculk shadows while sharpening nearby awareness.",
                TraitCategory.PHYSICAL, TraitPolarity.NEUTRAL,
                new TraitIcon.GlyphShape(TraitIcon.Shape.EYE, 0xFF22D3EE),
                1.4f, Set.of(SET_EYE_VISION), List.of(), Optional.of(SLOT_VISION),
                List.of(new TraitBehavior.VisionPostEffectBehavior(mc("blur"), 0x440E7490)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                BABY_SMALL, "Compact Frame",
                "Shrinks your body to juvenile size, letting you slip through tighter spaces.",
                TraitCategory.PHYSICAL, TraitPolarity.NEUTRAL,
                new TraitIcon.GlyphShape(TraitIcon.Shape.SCALE, 0xFFF472B6),
                1.25f, Set.of(SET_BODY_SCALE), List.of(), Optional.of(SLOT_SCALE),
                List.of(new TraitBehavior.BodyScaleBehavior(-0.45)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                PACK_INVENTORY, "Pack Saddle Storage",
                "Grants 15 extra pack-animal inventory slots (open via Trait Wheel [V] or /biosplice pack), safely ejected if removed.",
                TraitCategory.PHYSICAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("chest")),
                1.3f, Set.of(), List.of(), Optional.empty(),
                List.of(
                        new TraitBehavior.PassiveTickBehavior("pack_inventory"),
                        new TraitBehavior.ActiveAbilityBehavior("pack_inventory", 10)
                ),
                true, true, true
        ));

        put(map, new TraitDefinition(
                AQUATIC_ADAPTATION, "Water Breathing",
                "Breathe effortlessly underwater without ever running out of air.",
                TraitCategory.SURVIVAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("heart_of_the_sea")),
                1.0f, Set.of(), List.of(WATER_SENSITIVITY), Optional.empty(),
                List.of(new TraitBehavior.MobEffectBehavior(mc("water_breathing"), 0, true, true)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                NETHER_THERMAL_IMMUNITY, "Fire Immunity",
                "Shrug off flames and lava without taking burn damage.",
                TraitCategory.SURVIVAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("magma_cream")),
                1.4f, Set.of(SET_THERMAL_AFFINITY), List.of(HEAT_MELT), Optional.empty(),
                List.of(
                        new TraitBehavior.MobEffectBehavior(mc("fire_resistance"), 0, true, true),
                        new TraitBehavior.DamageModifierBehavior("fire_immune", 0.0f, 0.0f)
                ),
                true, true, true
        ));
        put(map, new TraitDefinition(
                WITHER_IMMUNITY, "Wither Immunity",
                "Stay completely immune to the Wither effect.",
                TraitCategory.SURVIVAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("nether_star")),
                1.8f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.DamageModifierBehavior("wither_immune", 0.0f, 0.0f)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                PASSIVE_REGEN, "Passive Regeneration",
                "Steady cellular recovery gently restores lost hearts over time.",
                TraitCategory.SURVIVAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("golden_apple")),
                1.5f, Set.of(), List.of(UNDEAD_HEALING_INVERSION), Optional.empty(),
                List.of(new TraitBehavior.PassiveTickBehavior("passive_regen")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                NATURAL_ARMOR, "Natural Armor",
                "Hardened scales and scutes add permanent natural armor protection.",
                TraitCategory.SURVIVAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("turtle_scute")),
                1.3f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.AttributeBehavior(mc("armor"), id("trait_natural_armor"), 6.0, "add_value")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                KNOCKBACK_RESISTANCE, "Unshakable Stance",
                "Heavy muscular anchoring resists incoming knockback.",
                TraitCategory.SURVIVAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("iron_block")),
                1.35f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.AttributeBehavior(mc("knockback_resistance"), id("trait_kb_resist"), 0.75, "add_value")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                POISON_IMMUNITY, "Poison Immunity",
                "Neutralizes venoms and immediately clears active Poison effects.",
                TraitCategory.SURVIVAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("spider_eye")),
                1.1f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.DamageModifierBehavior("poison_immune", 0.0f, 0.0f)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                FREEZE_IMMUNITY, "Freeze Immunity",
                "Dense cold-weather insulation prevents powder snow freezing.",
                TraitCategory.SURVIVAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("packed_ice")),
                1.0f, Set.of(SET_THERMAL_AFFINITY), List.of(), Optional.empty(),
                List.of(new TraitBehavior.DamageModifierBehavior("freeze_immune", 0.0f, 0.0f)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                MAGIC_RESISTANCE, "Arcane Resilience",
                "Reduces incoming magic and potion damage by 65%.",
                TraitCategory.SURVIVAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("amethyst_shard")),
                1.3f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.DamageModifierBehavior("magic_resist", 0.35f, 0.0f)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                THORNS_SPINES, "Defensive Spines",
                "Attackers who strike you in melee take prickly retaliatory damage.",
                TraitCategory.SURVIVAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("prismarine_shard")),
                1.2f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.DamageModifierBehavior("thorns", 1.0f, 2.0f)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                UNDEAD_HEALING_INVERSION, "Undead Metabolism",
                "Instant Healing harms you while Instant Harming restores your health.",
                TraitCategory.SURVIVAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("rotten_flesh")),
                0.8f, Set.of(), List.of(PASSIVE_REGEN), Optional.empty(),
                List.of(new TraitBehavior.DamageModifierBehavior("undead_healing_inversion", 1.0f, 0.0f)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                SUNBURN, "Solar Ignition",
                "Direct daytime sunlight ignites you unless you wear a helmet or stand in water.",
                TraitCategory.SURVIVAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("blaze_powder")),
                0.75f, Set.of(), List.of(NETHER_THERMAL_IMMUNITY), Optional.empty(),
                List.of(new TraitBehavior.DamageModifierBehavior("sunburn", 1.0f, 0.0f)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                WATER_SENSITIVITY, "Hydrophobia",
                "Rain and water sting your skin, dealing periodic water damage.",
                TraitCategory.SURVIVAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("water_bucket")),
                0.75f, Set.of(), List.of(AQUATIC_ADAPTATION), Optional.empty(),
                List.of(new TraitBehavior.DamageModifierBehavior("water_sensitivity", 1.0f, 1.0f)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                HEAT_MELT, "Thermal Fragility",
                "Hot biomes and the Nether slowly sap your strength with heat damage.",
                TraitCategory.SURVIVAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("snowball")),
                0.75f, Set.of(SET_THERMAL_AFFINITY), List.of(NETHER_THERMAL_IMMUNITY), Optional.empty(),
                List.of(new TraitBehavior.DamageModifierBehavior("heat_melt", 1.0f, 1.0f)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                LAND_DEHYDRATION, "Gill Dependence",
                "Staying out of water too long dehydrates you until you submerge again.",
                TraitCategory.SURVIVAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("cod")),
                0.8f, Set.of(), List.of(WATER_SENSITIVITY), Optional.empty(),
                List.of(new TraitBehavior.PassiveTickBehavior("land_dehydration")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                HEAVY_SINK, "Dense Buoyancy",
                "Your heavy frame sinks rapidly in water instead of floating easily.",
                TraitCategory.SURVIVAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("anvil")),
                0.8f, Set.of(), List.of(DOLPHINS_GRACE_AURA), Optional.empty(),
                List.of(new TraitBehavior.DamageModifierBehavior("heavy_sink", 1.0f, 0.0f)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                DAYLIGHT_CRUMBLE, "Creaking Vulnerability",
                "Harsh noon daylight weakens your posture with temporary weakness.",
                TraitCategory.SURVIVAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("dead_bush")),
                0.8f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.DamageModifierBehavior("daylight_crumble", 1.0f, 0.0f)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                SNOWBALL_VULNERABILITY, "Snowball Weakness",
                "Thrown snowballs deal extra searing damage on impact.",
                TraitCategory.SURVIVAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("snow_block")),
                0.7f, Set.of(), List.of(FREEZE_IMMUNITY), Optional.empty(),
                List.of(new TraitBehavior.DamageModifierBehavior("snowball_vulnerability", 1.0f, 3.0f)),
                true, true, true
        ));

        put(map, new TraitDefinition(
                DOLPHINS_GRACE_AURA, "Dolphin's Grace Aura",
                "Swimming swiftly grants Dolphin's Grace to you and nearby allies.",
                TraitCategory.MOBILITY, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("prismarine_crystals")),
                1.25f, Set.of(), List.of(HEAVY_SINK), Optional.empty(),
                List.of(new TraitBehavior.PassiveTickBehavior("dolphins_grace_aura")),
                true, true, false
        ));
        put(map, new TraitDefinition(
                PERM_SPEED, "Swiftness",
                "Move faster at all times with permanent milk-proof Swiftness.",
                TraitCategory.MOBILITY, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("sugar")),
                1.1f, Set.of(SET_LOCOMOTION_GAIT), List.of(PERM_SLOWNESS), Optional.empty(),
                List.of(new TraitBehavior.MobEffectBehavior(mc("speed"), 0, true, false)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                PERM_SLOWNESS, "Heavy Gait",
                "Lumbering, weighted steps permanently slow your movement speed.",
                TraitCategory.MOBILITY, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("soul_sand")),
                0.75f, Set.of(SET_LOCOMOTION_GAIT), List.of(PERM_SPEED, HORSE_GALLOP, IMMOBILE), Optional.empty(),
                List.of(new TraitBehavior.MobEffectBehavior(mc("slowness"), 0, true, false)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                IMMOBILE, "Immobile",
                "Rigid wooden joints lock all ground movement and jumping, freezing you in place like an armor stand.",
                TraitCategory.MOBILITY, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("armor_stand")),
                0.7f,
                Set.of(SET_LOCOMOTION_GAIT),
                List.of(
                        PERM_SPEED, PERM_SLOWNESS, HORSE_GALLOP, HORSE_JUMP,
                        WALL_CLIMB, DOLPHINS_GRACE_AURA, LAVA_WALKER, POWDER_SNOW_STEP,
                        COBWEB_IMMUNITY, SNOW_TRAIL, SHORT_BLINK, WIND_BURST_LEAP,
                        RAM_CHARGE, SLOW_FALL, NO_FALL_DAMAGE
                ),
                Optional.empty(),
                List.of(
                        new TraitBehavior.AttributeBehavior(mc("movement_speed"), id("trait_immobile_speed"), -1.0, "add_multiplied_total"),
                        new TraitBehavior.AttributeBehavior(mc("jump_strength"), id("trait_immobile_jump"), -1.0, "add_multiplied_total")
                ),
                true, true, false
        ));
        put(map, new TraitDefinition(
                HORSE_GALLOP, "Gallop Stride",
                "Sprint with an equine gallop boost and increased step height.",
                TraitCategory.MOBILITY, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("leather_horse_armor")),
                1.2f, Set.of(), List.of(PERM_SLOWNESS), Optional.empty(),
                List.of(
                        new TraitBehavior.AttributeBehavior(mc("movement_speed"), id("trait_horse_gallop"), 0.28, "add_multiplied_base"),
                        new TraitBehavior.AttributeBehavior(mc("step_height"), id("trait_horse_step"), 0.5, "add_value")
                ),
                true, true, false
        ));
        put(map, new TraitDefinition(
                HORSE_JUMP, "High Jump",
                "Powerful hind-leg tendons let you leap much higher than normal.",
                TraitCategory.MOBILITY, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("rabbit_foot")),
                1.15f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.AttributeBehavior(mc("jump_strength"), id("trait_horse_jump"), 0.35, "add_multiplied_base")),
                true, true, false
        ));
        put(map, new TraitDefinition(
                SADDLEABLE_BACK, "Saddleable Back",
                "Allow other players to ride on your back when your spine is horizontal.",
                TraitCategory.MOBILITY, TraitPolarity.NEUTRAL,
                new TraitIcon.ItemStackIcon(mc("saddle")),
                1.0f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.PassiveTickBehavior("saddleable_back")),
                true, true, false
        ));
        put(map, new TraitDefinition(
                LEASHABLE, "Leashable",
                "Let other players gently guide you around using a lead.",
                TraitCategory.MOBILITY, TraitPolarity.NEUTRAL,
                new TraitIcon.ItemStackIcon(mc("lead")),
                0.85f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.PassiveTickBehavior("leashable")),
                true, true, false
        ));
        put(map, new TraitDefinition(
                SLOW_FALL, "Feathered Descent",
                "Drift gently downward through the air without taking fall impact.",
                TraitCategory.MOBILITY, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("feather")),
                1.1f, Set.of(), List.of(HEAVY_SINK), Optional.empty(),
                List.of(new TraitBehavior.MobEffectBehavior(mc("slow_falling"), 0, true, false)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                NO_FALL_DAMAGE, "Feline Landing",
                "Absorb landings gracefully and negate all fall damage.",
                TraitCategory.MOBILITY, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("slime_ball")),
                1.2f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.DamageModifierBehavior("no_fall_damage", 0.0f, 0.0f)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                WALL_CLIMB, "Arachnid Climb",
                "Scale vertical walls simply by pressing forward against them.",
                TraitCategory.MOBILITY, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("string")),
                1.3f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.PassiveTickBehavior("wall_climb")),
                true, true, false
        ));
        put(map, new TraitDefinition(
                COBWEB_IMMUNITY, "Web Strider",
                "Move through cobwebs cleanly without getting tangled.",
                TraitCategory.MOBILITY, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("cobweb")),
                0.9f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.PassiveTickBehavior("cobweb_immunity")),
                true, true, false
        ));
        put(map, new TraitDefinition(
                LAVA_WALKER, "Strider Step",
                "Keep buoyant footing across open lava pools like a Nether strider.",
                TraitCategory.MOBILITY, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("warped_fungus_on_a_stick")),
                1.4f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.PassiveTickBehavior("lava_walker")),
                true, true, false
        ));
        put(map, new TraitDefinition(
                POWDER_SNOW_STEP, "Snowshoe Tread",
                "Walk lightly across powder snow without sinking in.",
                TraitCategory.MOBILITY, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("leather_boots")),
                0.85f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.PassiveTickBehavior("powder_snow_step")),
                true, true, false
        ));
        put(map, new TraitDefinition(
                SWEET_BERRY_IMMUNITY, "Thornproof Coat",
                "Brush through sweet berry bushes without slowing down or taking scratches.",
                TraitCategory.MOBILITY, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("sweet_berries")),
                0.8f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.PassiveTickBehavior("sweet_berry_immunity")),
                true, true, false
        ));
        put(map, new TraitDefinition(
                SNOW_TRAIL, "Frost Trail",
                "Leave a thin trail of fresh snow beneath your steps in cool biomes.",
                TraitCategory.MOBILITY, TraitPolarity.NEUTRAL,
                new TraitIcon.ItemStackIcon(mc("snow")),
                0.9f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.PassiveTickBehavior("snow_trail")),
                true, true, false
        ));
        put(map, new TraitDefinition(
                SHORT_BLINK, "Phase Blink",
                "Trigger your active ability to teleport a short distance where you look.",
                TraitCategory.MOBILITY, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("ender_pearl")),
                1.5f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.ActiveAbilityBehavior("short_blink", 80)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                WIND_BURST_LEAP, "Wind Burst Leap",
                "Unleash a swirling updraft to launch yourself high into the air.",
                TraitCategory.MOBILITY, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("wind_charge")),
                1.4f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.ActiveAbilityBehavior("wind_burst_leap", 60)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                PROJECTILE_DEFLECTION, "Gale Deflection",
                "Swirling breeze currents deflect incoming arrows and light projectiles.",
                TraitCategory.MOBILITY, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("breeze_rod")),
                1.6f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.PassiveTickBehavior("projectile_deflection")),
                true, true, false
        ));

        put(map, new TraitDefinition(
                LLAMA_SPIT, "Llama Spit",
                "Spit a quick glob at targets ahead to sting and knock them back.",
                TraitCategory.COMBAT, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("white_carpet")),
                0.9f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.ActiveAbilityBehavior("llama_spit", 30)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                CREEPER_DETONATE, "Volatile Core",
                "Release a controlled explosive blast centered on yourself.",
                TraitCategory.COMBAT, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("gunpowder")),
                1.6f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.ActiveAbilityBehavior("creeper_detonate", 160)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                WITHER_STRIKE, "Wither Strike",
                "Your melee hits and bow/crossbow arrows inflict Wither on whatever you strike.",
                TraitCategory.COMBAT, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("wither_rose")),
                1.5f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.OnHitBehavior("wither_strike", 100, 0, 100)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                EVOKER_VEX_SUMMON, "Vex Summon",
                "Call forth spectral vexes to fight alongside you.",
                TraitCategory.COMBAT, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("totem_of_undying")),
                1.8f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.ActiveAbilityBehavior("evoker_vex_summon", 240)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                EVOKER_WOLOLO, "Wololo",
                "Right-click a blue sheep to magically turn its wool red.",
                TraitCategory.COMBAT, TraitPolarity.NEUTRAL,
                new TraitIcon.ItemStackIcon(mc("red_wool")),
                0.75f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.ActiveAbilityBehavior("evoker_wololo", 20)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                VILLAGER_INFECTION, "Infectious Bite",
                "Your strikes can infect villagers just like a zombie bite.",
                TraitCategory.COMBAT, TraitPolarity.NEUTRAL,
                new TraitIcon.ItemStackIcon(mc("zombie_head")),
                1.1f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.OnHitBehavior("villager_infection", 100, 0, 80)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                POISON_STRIKE, "Venomous Strike",
                "Melee hits and bow/crossbow arrows inject venom that poisons your target.",
                TraitCategory.COMBAT, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("fermented_spider_eye")),
                1.2f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.OnHitBehavior("poison_strike", 100, 0, 80)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                FROSTBITE_STRIKE, "Frostbite Strike",
                "Chilling melee blows and bow/crossbow arrows slow and frostbite enemies on contact.",
                TraitCategory.COMBAT, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("blue_ice")),
                1.2f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.OnHitBehavior("frostbite_strike", 120, 1, 80)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                HUNGER_STRIKE, "Desiccating Strike",
                "Dry desert strikes drain stamina and inflict Hunger on targets.",
                TraitCategory.COMBAT, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("sand")),
                1.1f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.OnHitBehavior("hunger_strike", 140, 0, 80)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                WEAKNESS_STRIKE, "Parched Weakness",
                "Melee strikes and bow/crossbow arrows sap enemy strength, inflicting Weakness.",
                TraitCategory.COMBAT, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("dead_bush")),
                1.15f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.OnHitBehavior("weakness_strike", 160, 0, 80)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                LEVITATION_SHOT, "Levitation Bolt",
                "Fire a shulker-like homing impulse that lifts struck targets skyward.",
                TraitCategory.COMBAT, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("shulker_shell")),
                1.5f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.ActiveAbilityBehavior("levitation_shot", 100)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                FIREBALL_SPIT, "Ember Volley",
                "Launch a blazing fireball along your line of sight.",
                TraitCategory.COMBAT, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("fire_charge")),
                1.45f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.ActiveAbilityBehavior("fireball_spit", 80)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                SONIC_BOOM, "Sonic Boom",
                "Channel a piercing sculk shockwave that blasts enemies through walls.",
                TraitCategory.COMBAT, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("echo_shard")),
                2.2f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.ActiveAbilityBehavior("sonic_boom", 200)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                RAM_CHARGE, "Ram Charge",
                "Surge forward with horned momentum, sending foes flying backward.",
                TraitCategory.COMBAT, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("goat_horn")),
                1.25f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.ActiveAbilityBehavior("ram_charge", 80)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                INK_CLOUD, "Ink Cloud",
                "Release an opaque burst of ink that blinds nearby pursuers.",
                TraitCategory.COMBAT, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("ink_sac")),
                1.0f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.ActiveAbilityBehavior("ink_cloud", 100)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                MINING_FATIGUE_PULSE, "Abyssal Pulse",
                "Emit an elder guardian wave that afflicts nearby enemies with Mining Fatigue.",
                TraitCategory.COMBAT, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("sponge")),
                1.6f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.ActiveAbilityBehavior("mining_fatigue_pulse", 180)),
                true, true, false
        ));
        put(map, new TraitDefinition(
                STINGER_BACKLASH, "Barbed Stinger",
                "Your strikes poison foes, but recoil stings you back on heavy swings.",
                TraitCategory.COMBAT, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("honeycomb")),
                0.85f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.OnHitBehavior("stinger_backlash", 80, 0, 60)),
                true, true, false
        ));

        put(map, new TraitDefinition(
                PERM_NIGHT_VISION, "Night Vision",
                "See clearly in dark caves and under the night sky.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("golden_carrot")),
                0.9f, Set.of(), List.of(PERM_BLINDNESS), Optional.empty(),
                List.of(new TraitBehavior.MobEffectBehavior(mc("night_vision"), 0, true, true)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                PERM_BLINDNESS, "Dim Sight",
                "Clouded vision permanently limits how far you can see.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("obsidian")),
                0.75f, Set.of(), List.of(PERM_NIGHT_VISION), Optional.empty(),
                List.of(new TraitBehavior.MobEffectBehavior(mc("blindness"), 0, true, true)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                PACK_AGGRO_WOLF, "Wolf Pack",
                "Nearby untamed wolves rally to attack whoever hurts you.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("bone")),
                1.1f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("pack_aggro_wolf")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                PACK_AGGRO_BEE, "Bee Swarm",
                "Nearby bees swarm anyone who lands a blow on you.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("honey_bottle")),
                1.1f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("pack_aggro_bee")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                PACK_AGGRO_PIGLIN, "Piglin Kin",
                "Nearby zombified piglins defend you when you take a hit.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("gold_ingot")),
                1.15f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("pack_aggro_piglin")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                VIBRATION_SENSE, "Vibration Sense",
                "Detect moving nearby creatures through walls with brief glowing pulses.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("sculk_sensor")),
                1.4f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.PassiveTickBehavior("vibration_sense")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                GLOW_AURA, "Bioluminescent Aura",
                "Emit a soft, unmistakable glow visible even in the dark.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.NEUTRAL,
                new TraitIcon.ItemStackIcon(mc("glow_ink_sac")),
                0.85f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.MobEffectBehavior(mc("glowing"), 0, true, true)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                ITEM_MAGNET, "Allay Fetch",
                "Gently pull nearby dropped items straight toward you.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("amethyst_cluster")),
                1.2f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.PassiveTickBehavior("item_magnet")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                VILLAGER_DISCOUNT, "Trusted Charm",
                "Villagers warm up to you quickly, granting Hero of the Village discounts.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("emerald")),
                1.25f, Set.of(), List.of(VILLAGER_FEAR), Optional.empty(),
                List.of(new TraitBehavior.MobEffectBehavior(mc("hero_of_the_village"), 0, true, true)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                CREEPER_REPELLENT, "Creeper Repellent",
                "Creepers instinctively shy away and back off when you approach.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("tropical_fish")),
                1.2f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("creeper_repellent")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                GOLD_PACIFICATION, "Piglin Truce",
                "Piglins recognize your scent and stay calm even without golden armor.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("gold_nugget")),
                1.1f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("gold_pacification")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                UNDEAD_NEUTRALITY, "Undead Kinship",
                "Common undead mobs ignore you unless you provoke them first.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("skeleton_skull")),
                1.3f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("undead_neutrality")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                IRON_GOLEM_HOSTILITY, "Golem Distrust",
                "Village iron golems view you as a threat on sight.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("poppy")),
                0.75f, Set.of(), List.of(VILLAGER_DISCOUNT), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("iron_golem_hostility")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                VILLAGER_FEAR, "Unsettling Presence",
                "Nearby villagers panic and flee when you step too close.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("crossbow")),
                0.75f, Set.of(), List.of(VILLAGER_DISCOUNT), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("villager_fear")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                ARMADILLO_SPOOK, "Spook Aura",
                "Startles nearby armadillos into curling tightly into their shells.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("armadillo_scute")),
                0.7f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("armadillo_spook")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                SPIDER_REPELLENT, "Arachnid Deterrent",
                "Spiders and cave spiders instinctively shy away and back off when you approach.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("armadillo_scute")),
                1.2f, Set.of(), List.of(ARMADILLO_PHOBIA), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("spider_repellent")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                WOLF_PHOBIA, "Canine Dread",
                "Nearby wolves magnetically repel you, forcing you away on sight.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("bone")),
                0.75f, Set.of(), List.of(PACK_AGGRO_WOLF, WOLF_PREDATOR), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("wolf_phobia")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                FELINE_PHOBIA, "Feline Dread",
                "Nearby cats and ocelots magnetically repel you, forcing you away on sight.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("cod")),
                0.75f, Set.of(), List.of(CREEPER_REPELLENT), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("feline_phobia")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                ARMADILLO_PHOBIA, "Scute Dread",
                "Nearby armadillos magnetically repel you, forcing you away on sight.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("spider_eye")),
                0.75f, Set.of(), List.of(SPIDER_REPELLENT), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("armadillo_phobia")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                ZOMBIFIED_PIGLIN_PHOBIA, "Nether Rot Dread",
                "Nearby zombified piglins magnetically repel you, forcing you away on sight.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("rotten_flesh")),
                0.75f, Set.of(), List.of(PACK_AGGRO_PIGLIN, UNDEAD_NEUTRALITY), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("zombified_piglin_phobia")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                FOX_PREDATOR, "Vulpine Stalk",
                "Deal bonus melee damage and gain a speed burst when hunting chickens, rabbits, land baby turtles, and fish.",
                TraitCategory.COMBAT, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("sweet_berries")),
                1.15f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("fox_predator")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                WOLF_PREDATOR, "Lupine Hunt",
                "Deal bonus melee damage when hunting sheep, rabbits, foxes, baby turtles, and skeleton variants.",
                TraitCategory.COMBAT, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("mutton")),
                1.2f, Set.of(), List.of(WOLF_PHOBIA), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("wolf_predator")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                PIGLIN_RIVALRY, "Bastion Enmity",
                "Piglins and piglin brutes attack you on sight even in gold armor, while you deal bonus damage to them.",
                TraitCategory.COMBAT, TraitPolarity.NEUTRAL,
                new TraitIcon.ItemStackIcon(mc("wither_skeleton_skull")),
                1.1f, Set.of(), List.of(GOLD_PACIFICATION, WITHER_RIVALRY), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("piglin_rivalry")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                WITHER_RIVALRY, "Fortress Enmity",
                "Wither skeletons sprint to attack you on sight, while you deal bonus damage to them.",
                TraitCategory.COMBAT, TraitPolarity.NEUTRAL,
                new TraitIcon.ItemStackIcon(mc("golden_sword")),
                1.1f, Set.of(), List.of(PIGLIN_RIVALRY), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("wither_rivalry")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                ENDERMAN_HOSTILITY, "Ender Antagonism",
                "Nearby endermen sense your endermite scent and immediately aggro to attack you on sight.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("ender_pearl")),
                0.75f, Set.of(), List.of(HOSTILE_NEUTRALITY), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("enderman_hostility")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                HOSTILE_NEUTRALITY, "Monster Kinship",
                "Non-boss hostile monsters ignore you unless provoked, but village iron golems attack you and villagers flee.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.NEUTRAL,
                new TraitIcon.ItemStackIcon(mc("creeper_head")),
                1.4f, Set.of(), List.of(VILLAGER_DISCOUNT), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("hostile_neutrality")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                WOOL_GROWTH, "Wool Coat",
                "Grow shearable wool. Use Shears to trim wool and graze on grass (Trait Wheel [V] or sneak-click grass) to regrow.",
                TraitCategory.PHYSICAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("white_wool")),
                1.05f, Set.of(), List.of(), Optional.empty(),
                List.of(
                        new TraitBehavior.SocialReactionBehavior("wool_growth"),
                        new TraitBehavior.ActiveAbilityBehavior("wool_graze", 40)
                ),
                true, true, true
        ));
        put(map, new TraitDefinition(
                MILK_PRODUCTION, "Milk Production",
                "Produce fresh milk every 30s. Right-click with an empty Bucket (or let another player milk you) to fill a Milk Bucket.",
                TraitCategory.PHYSICAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("milk_bucket")),
                1.1f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("milk_production")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                EGG_LAYING, "Egg Laying",
                "Periodically lay a fresh egg at your feet while in survival.",
                TraitCategory.PHYSICAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("egg")),
                1.0f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.PassiveTickBehavior("egg_laying")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                RAVAGER_TRAMPLE, "Stampede Trample",
                "Sprinting or using Ram Charge plows straight through leaves, crops, and soft foliage.",
                TraitCategory.PHYSICAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("oak_leaves")),
                1.15f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.PassiveTickBehavior("ravager_trample")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                POLAR_BEAR_KINSHIP, "Ursine Kinship",
                "Adult polar bears remain neutral toward you even when you walk right up to their cubs, unless provoked.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("snowball")),
                0.95f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("polar_bear_kinship")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                COPPER_INVENTORY_SORT, "Copper Sorter",
                "Merges partial stacks and sorts your main inventory (leaving your hotbar untouched) plus Pack Saddle Storage via Trait Wheel [V].",
                TraitCategory.PHYSICAL, TraitPolarity.BUFF,
                new TraitIcon.ItemStackIcon(mc("copper_ingot")),
                1.05f, Set.of(), List.of(), Optional.empty(),
                List.of(new TraitBehavior.ActiveAbilityBehavior("copper_inventory_sort", 20)),
                true, true, true
        ));
        put(map, new TraitDefinition(
                HERBIVORE_DIET, "Herbivore Diet",
                "Plant foods nourish you well, while meat upsets your stomach.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("wheat")),
                0.8f, Set.of(SET_DIET), List.of(CARNIVORE_DIET), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("herbivore_diet")),
                true, true, true
        ));
        put(map, new TraitDefinition(
                CARNIVORE_DIET, "Carnivore Diet",
                "Meat sustains you strongly, while plant foods leave you queasy.",
                TraitCategory.SENSES_SOCIAL, TraitPolarity.NERF,
                new TraitIcon.ItemStackIcon(mc("beef")),
                0.8f, Set.of(SET_DIET), List.of(HERBIVORE_DIET), Optional.empty(),
                List.of(new TraitBehavior.SocialReactionBehavior("carnivore_diet")),
                true, true, true
        ));

        setCap(map, VILLAGER_DISCOUNT, 5);
        setCap(map, NATURAL_ARMOR, 4);
        setCap(map, PACK_INVENTORY, 3);
        setCap(map, KNOCKBACK_RESISTANCE, 3);
        setCap(map, HORSE_GALLOP, 3);
        setCap(map, HORSE_JUMP, 3);
        setCap(map, PASSIVE_REGEN, 3);
        setCap(map, DOLPHINS_GRACE_AURA, 3);
        setCap(map, MINING_FATIGUE_PULSE, 3);
        setCap(map, POISON_STRIKE, 3);
        setCap(map, WITHER_STRIKE, 3);
        setCap(map, FROSTBITE_STRIKE, 3);
        setCap(map, WEAKNESS_STRIKE, 3);
        setCap(map, THORNS_SPINES, 3);

        return map;
    }

    private static void setCap(Map<Identifier, TraitDefinition> map, Identifier id, int maxLevel) {
        TraitDefinition existing = map.get(id);
        if (existing != null) {
            map.put(id, existing.withLevelCap(LevelCap.ofMax(maxLevel)));
        }
    }

    private static void put(Map<Identifier, TraitDefinition> map, TraitDefinition def) {
        map.put(def.id(), def);
    }
}

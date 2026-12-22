package dev.biosplice.morph;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class MorphSpeciesTraits {
    public enum Habitat {
        TERRESTRIAL,
        AQUATIC,
        AMPHIBIOUS,
        COLD,
        NETHER,
        CAVE,
        AERIAL
    }

    public enum Talent {
        SHELL_CURL,
        NO_FALL_DAMAGE,
        AGILITY,
        WALL_CLIMB,
        COBWEB_IMMUNE,
        FIRE_IMMUNE,
        SLOW_FALL,
        FREEZE_IMMUNE,
        SNOW_TRAIL,
        HIGH_JUMP,
        WATER_BREATHING,
        SWIM_GRACE,
        CAVE_NIGHT_VISION,
        HEAVY_ARMOR,
        PASSIVE_REGEN
    }

    public enum Weakness {
        ARMADILLO_FEAR,
        WATER_SENSITIVE,
        SNOWBALL_VULNERABLE,
        HEAT_MELT,
        HEAT_FATIGUE,
        LAND_DEHYDRATION_SHORT,
        LAND_DEHYDRATION_LONG,
        SUNBURN,
        HEAVY_SINK,
        DAYLIGHT_CRUMBLE
    }

    public record SpeciesProfile(
            Habitat habitat,
            Set<String> repels,
            Set<String> ignoredBy,
            Set<String> huntedBy,
            Set<Talent> talents,
            Set<Weakness> weaknesses,
            PhobiaRule phobia
    ) {
        public SpeciesProfile(
                Habitat habitat,
                Set<String> repels,
                Set<String> ignoredBy,
                Set<String> huntedBy,
                Set<Talent> talents,
                Set<Weakness> weaknesses
        ) {
            this(habitat, repels, ignoredBy, huntedBy, talents, weaknesses, PhobiaRule.NONE);
        }

        public static final SpeciesProfile EMPTY = new SpeciesProfile(
                Habitat.TERRESTRIAL,
                Set.of(),
                Set.of(),
                Set.of(),
                Set.of(),
                Set.of(),
                PhobiaRule.NONE
        );

        public boolean hasTalent(Talent talent) {
            return talents.contains(talent);
        }

        public boolean hasWeakness(Weakness weakness) {
            return weaknesses.contains(weakness);
        }

        public boolean repelsSpecies(String mobPath) {
            return repels.contains(mobPath);
        }

        public boolean isIgnoredBy(String mobPath) {
            return ignoredBy.contains(mobPath);
        }

        public boolean isHuntedBy(String mobPath) {
            return huntedBy.contains(mobPath);
        }
    }

    private static final Set<String> UNDEAD_FACTION = Set.of(
            "zombie", "husk", "drowned", "skeleton", "stray", "bogged", "wither_skeleton", "phantom", "zombified_piglin"
    );

    private static final Map<String, SpeciesProfile> PROFILES = buildProfiles();

    private MorphSpeciesTraits() {}

    public static SpeciesProfile forSpecies(String mobPath) {
        if (mobPath.isEmpty()) {
            return SpeciesProfile.EMPTY;
        }
        return PROFILES.getOrDefault(mobPath, SpeciesProfile.EMPTY);
    }

    public static Map<String, SpeciesProfile> all() {
        return Collections.unmodifiableMap(PROFILES);
    }

    private static Map<String, SpeciesProfile> buildProfiles() {
        Map<String, SpeciesProfile> map = new HashMap<>();

        map.put("armadillo", new SpeciesProfile(
                Habitat.TERRESTRIAL,
                Set.of("spider", "cave_spider"),
                Set.of(),
                Set.of(),
                Set.of(Talent.SHELL_CURL),
                Set.of()
        ));

        SpeciesProfile feline = new SpeciesProfile(
                Habitat.TERRESTRIAL,
                Set.of("creeper", "phantom"),
                Set.of(),
                Set.of(),
                Set.of(Talent.NO_FALL_DAMAGE, Talent.AGILITY),
                Set.of()
        );
        map.put("cat", feline);
        map.put("ocelot", feline);

        map.put("wolf", new SpeciesProfile(
                Habitat.TERRESTRIAL,
                Set.of("skeleton", "stray", "bogged", "rabbit", "fox"),
                Set.of(),
                Set.of(),
                Set.of(Talent.AGILITY),
                Set.of()
        ));

        PhobiaRule felinePhobia = new PhobiaRule(Set.of("cat", "ocelot"), 6.0, 0.42);
        PhobiaRule phantomFelinePhobia = new PhobiaRule(Set.of("cat", "ocelot"), 8.0, 0.42);
        PhobiaRule armadilloPhobia = new PhobiaRule(Set.of("armadillo"), 6.0, 0.42);
        PhobiaRule wolfPhobia = new PhobiaRule(Set.of("wolf"), 6.0, 0.42);

        map.put("creeper", new SpeciesProfile(
                Habitat.TERRESTRIAL,
                Set.of(),
                Set.of("creeper"),
                Set.of(),
                Set.of(),
                Set.of(),
                felinePhobia
        ));

        SpeciesProfile arachnid = new SpeciesProfile(
                Habitat.CAVE,
                Set.of(),
                Set.of("spider", "cave_spider"),
                Set.of(),
                Set.of(Talent.WALL_CLIMB, Talent.COBWEB_IMMUNE),
                Set.of(Weakness.ARMADILLO_FEAR),
                armadilloPhobia
        );
        map.put("spider", arachnid);
        map.put("cave_spider", arachnid);

        map.put("enderman", new SpeciesProfile(
                Habitat.TERRESTRIAL,
                Set.of(),
                Set.of("enderman", "endermite"),
                Set.of(),
                Set.of(Talent.AGILITY),
                Set.of(Weakness.WATER_SENSITIVE)
        ));

        map.put("blaze", new SpeciesProfile(
                Habitat.NETHER,
                Set.of(),
                Set.of("blaze"),
                Set.of(),
                Set.of(Talent.FIRE_IMMUNE, Talent.SLOW_FALL),
                Set.of(Weakness.WATER_SENSITIVE, Weakness.SNOWBALL_VULNERABLE)
        ));

        map.put("snow_golem", new SpeciesProfile(
                Habitat.COLD,
                Set.of(),
                Set.of(),
                Set.of(),
                Set.of(Talent.FREEZE_IMMUNE, Talent.SNOW_TRAIL),
                Set.of(Weakness.HEAT_MELT)
        ));

        map.put("polar_bear", new SpeciesProfile(
                Habitat.COLD,
                Set.of(),
                Set.of("polar_bear"),
                Set.of(),
                Set.of(Talent.FREEZE_IMMUNE),
                Set.of(Weakness.HEAT_FATIGUE)
        ));

        map.put("frog", new SpeciesProfile(
                Habitat.AMPHIBIOUS,
                Set.of(),
                Set.of(),
                Set.of(),
                Set.of(Talent.HIGH_JUMP, Talent.NO_FALL_DAMAGE, Talent.WATER_BREATHING),
                Set.of()
        ));

        SpeciesProfile amphibious = new SpeciesProfile(
                Habitat.AMPHIBIOUS,
                Set.of(),
                Set.of(),
                Set.of(),
                Set.of(Talent.WATER_BREATHING, Talent.SWIM_GRACE),
                Set.of(Weakness.LAND_DEHYDRATION_LONG)
        );
        map.put("axolotl", amphibious);
        map.put("dolphin", amphibious);

        SpeciesProfile aquatic = new SpeciesProfile(
                Habitat.AQUATIC,
                Set.of(),
                Set.of(),
                Set.of(),
                Set.of(Talent.WATER_BREATHING, Talent.SWIM_GRACE),
                Set.of(Weakness.LAND_DEHYDRATION_SHORT)
        );
        map.put("squid", aquatic);
        map.put("glow_squid", aquatic);
        map.put("salmon", aquatic);
        map.put("cod", aquatic);
        map.put("pufferfish", aquatic);
        map.put("tropical_fish", aquatic);
        map.put("tadpole", aquatic);

        SpeciesProfile guardian = new SpeciesProfile(
                Habitat.AQUATIC,
                Set.of(),
                Set.of("guardian", "elder_guardian"),
                Set.of(),
                Set.of(Talent.WATER_BREATHING, Talent.SWIM_GRACE),
                Set.of(Weakness.LAND_DEHYDRATION_LONG)
        );
        map.put("guardian", guardian);
        map.put("elder_guardian", guardian);

        SpeciesProfile sunburnUndead = new SpeciesProfile(
                Habitat.CAVE,
                Set.of(),
                UNDEAD_FACTION,
                Set.of(),
                Set.of(),
                Set.of(Weakness.SUNBURN)
        );
        SpeciesProfile skeletalUndead = new SpeciesProfile(
                Habitat.CAVE,
                Set.of(),
                UNDEAD_FACTION,
                Set.of(),
                Set.of(),
                Set.of(Weakness.SUNBURN),
                wolfPhobia
        );
        map.put("zombie", sunburnUndead);
        map.put("skeleton", skeletalUndead);
        map.put("bogged", skeletalUndead);
        map.put("phantom", new SpeciesProfile(
                Habitat.AERIAL,
                Set.of(),
                UNDEAD_FACTION,
                Set.of(),
                Set.of(),
                Set.of(Weakness.SUNBURN),
                phantomFelinePhobia
        ));

        map.put("drowned", new SpeciesProfile(
                Habitat.AQUATIC,
                Set.of(),
                UNDEAD_FACTION,
                Set.of(),
                Set.of(Talent.WATER_BREATHING, Talent.SWIM_GRACE),
                Set.of(Weakness.SUNBURN)
        ));

        map.put("stray", new SpeciesProfile(
                Habitat.COLD,
                Set.of(),
                UNDEAD_FACTION,
                Set.of(),
                Set.of(Talent.FREEZE_IMMUNE),
                Set.of(Weakness.SUNBURN),
                wolfPhobia
        ));

        map.put("husk", new SpeciesProfile(
                Habitat.TERRESTRIAL,
                Set.of(),
                UNDEAD_FACTION,
                Set.of(),
                Set.of(),
                Set.of()
        ));

        map.put("wither_skeleton", new SpeciesProfile(
                Habitat.NETHER,
                Set.of(),
                UNDEAD_FACTION,
                Set.of(),
                Set.of(Talent.FIRE_IMMUNE),
                Set.of(),
                wolfPhobia
        ));

        map.put("chicken", new SpeciesProfile(
                Habitat.AERIAL,
                Set.of(),
                Set.of(),
                Set.of("fox", "ocelot"),
                Set.of(Talent.SLOW_FALL),
                Set.of()
        ));

        SpeciesProfile aerial = new SpeciesProfile(
                Habitat.AERIAL,
                Set.of(),
                Set.of(),
                Set.of(),
                Set.of(Talent.SLOW_FALL),
                Set.of()
        );
        map.put("parrot", aerial);
        map.put("allay", new SpeciesProfile(
                Habitat.AERIAL,
                Set.of(),
                Set.of(),
                Set.of(),
                Set.of(Talent.SLOW_FALL, Talent.PASSIVE_REGEN),
                Set.of()
        ));
        map.put("vex", aerial);

        map.put("bat", new SpeciesProfile(
                Habitat.CAVE,
                Set.of(),
                Set.of(),
                Set.of(),
                Set.of(Talent.SLOW_FALL, Talent.CAVE_NIGHT_VISION),
                Set.of()
        ));

        map.put("rabbit", new SpeciesProfile(
                Habitat.TERRESTRIAL,
                Set.of(),
                Set.of(),
                Set.of("wolf", "fox"),
                Set.of(Talent.HIGH_JUMP),
                Set.of()
        ));

        map.put("sheep", new SpeciesProfile(
                Habitat.TERRESTRIAL,
                Set.of(),
                Set.of(),
                Set.of("wolf"),
                Set.of(),
                Set.of()
        ));

        map.put("villager", new SpeciesProfile(
                Habitat.TERRESTRIAL,
                Set.of(),
                Set.of(),
                Set.of("zombie", "husk", "drowned", "pillager", "vindicator"),
                Set.of(),
                Set.of()
        ));

        map.put("iron_golem", new SpeciesProfile(
                Habitat.TERRESTRIAL,
                Set.of(),
                Set.of(),
                Set.of(),
                Set.of(Talent.HEAVY_ARMOR, Talent.NO_FALL_DAMAGE),
                Set.of(Weakness.HEAVY_SINK)
        ));

        map.put("slime", new SpeciesProfile(
                Habitat.TERRESTRIAL,
                Set.of(),
                Set.of("slime"),
                Set.of(),
                Set.of(Talent.HIGH_JUMP, Talent.NO_FALL_DAMAGE),
                Set.of()
        ));

        map.put("magma_cube", new SpeciesProfile(
                Habitat.NETHER,
                Set.of(),
                Set.of("magma_cube"),
                Set.of(),
                Set.of(Talent.FIRE_IMMUNE, Talent.HIGH_JUMP, Talent.NO_FALL_DAMAGE),
                Set.of()
        ));

        map.put("sulfur_cube", new SpeciesProfile(
                Habitat.CAVE,
                Set.of(),
                Set.of("sulfur_cube"),
                Set.of(),
                Set.of(Talent.HIGH_JUMP, Talent.NO_FALL_DAMAGE),
                Set.of()
        ));

        map.put("breeze", new SpeciesProfile(
                Habitat.AERIAL,
                Set.of(),
                Set.of("breeze"),
                Set.of(),
                Set.of(Talent.HIGH_JUMP, Talent.NO_FALL_DAMAGE, Talent.SLOW_FALL),
                Set.of()
        ));

        map.put("bee", new SpeciesProfile(
                Habitat.AERIAL,
                Set.of(),
                Set.of(),
                Set.of(),
                Set.of(Talent.SLOW_FALL),
                Set.of()
        ));

        map.put("creaking", new SpeciesProfile(
                Habitat.TERRESTRIAL,
                Set.of(),
                Set.of("creaking"),
                Set.of(),
                Set.of(Talent.HEAVY_ARMOR),
                Set.of(Weakness.DAYLIGHT_CRUMBLE)
        ));

        map.put("shulker", new SpeciesProfile(
                Habitat.TERRESTRIAL,
                Set.of(),
                Set.of("shulker"),
                Set.of(),
                Set.of(Talent.SHELL_CURL, Talent.HEAVY_ARMOR),
                Set.of()
        ));

        SpeciesProfile mount = new SpeciesProfile(
                Habitat.TERRESTRIAL,
                Set.of(),
                Set.of(),
                Set.of(),
                Set.of(Talent.AGILITY),
                Set.of()
        );
        map.put("horse", mount);
        map.put("donkey", mount);
        map.put("mule", mount);
        map.put("camel", mount);

        return map;
    }
}

package dev.biosplice.domain.faithfulness;

import java.util.Map;

public final class SulfurCubePhysicsTable {
    public enum Archetype {
        EXPLOSIVE(0.5f, -0.7f, -1.0f, true, 120, 0.0f),
        HOT(0.5f, -0.7f, -1.0f, true, 0, 1.0f),
        STICKY(0.0f, 1.0f, -2.0f, false, 0, 0.0f),
        BOUNCY(0.9f, -0.7f, -2.0f, true, 0, 0.0f),
        LIGHT(1.0f, -0.7f, -1.0f, true, 0, 0.0f),
        FAST_SLIDING(0.1f, -0.95f, 0.5f, false, 0, 0.0f),
        SLOW_SLIDING(0.1f, -0.95f, 0.8f, false, 0, 0.0f),
        HIGH_RESISTANCE(0.2f, 0.0f, 0.7f, false, 0, 0.0f),
        FAST_FLAT(0.5f, -0.8f, -1.0f, false, 0, 0.0f),
        SLOW_BOUNCY(0.6f, -0.7f, 0.4f, false, 0, 0.0f),
        SLOW_FLAT(0.4f, -0.6f, 0.5f, false, 0, 0.0f),
        REGULAR(0.5f, -0.7f, -1.0f, true, 0, 0.0f);

        private final float bounciness;
        private final float frictionModifier;
        private final float knockbackResistance;
        private final boolean buoyant;
        private final int primeFuseTicks;
        private final float contactDamage;

        Archetype(
                float bounciness,
                float frictionModifier,
                float knockbackResistance,
                boolean buoyant,
                int primeFuseTicks,
                float contactDamage
        ) {
            this.bounciness = bounciness;
            this.frictionModifier = frictionModifier;
            this.knockbackResistance = knockbackResistance;
            this.buoyant = buoyant;
            this.primeFuseTicks = primeFuseTicks;
            this.contactDamage = contactDamage;
        }

        public float bounciness() {
            return bounciness;
        }

        public float frictionModifier() {
            return frictionModifier;
        }

        public float knockbackResistance() {
            return knockbackResistance;
        }

        public boolean buoyant() {
            return buoyant;
        }

        public int primeFuseTicks() {
            return primeFuseTicks;
        }

        public float contactDamage() {
            return contactDamage;
        }
    }

    private static final Map<String, Archetype> BLOCK_MAP = Map.ofEntries(
            Map.entry("minecraft:tnt", Archetype.EXPLOSIVE),
            Map.entry("minecraft:magma_block", Archetype.HOT),
            Map.entry("minecraft:honeycomb_block", Archetype.STICKY),
            Map.entry("minecraft:oak_planks", Archetype.BOUNCY),
            Map.entry("minecraft:white_wool", Archetype.LIGHT),
            Map.entry("minecraft:blue_ice", Archetype.FAST_SLIDING),
            Map.entry("minecraft:packed_ice", Archetype.FAST_SLIDING),
            Map.entry("minecraft:snow_block", Archetype.FAST_SLIDING),
            Map.entry("minecraft:mycelium", Archetype.SLOW_SLIDING),
            Map.entry("minecraft:soul_sand", Archetype.HIGH_RESISTANCE),
            Map.entry("minecraft:soul_soil", Archetype.HIGH_RESISTANCE),
            Map.entry("minecraft:sponge", Archetype.FAST_FLAT),
            Map.entry("minecraft:moss_block", Archetype.FAST_FLAT),
            Map.entry("minecraft:stone", Archetype.SLOW_BOUNCY),
            Map.entry("minecraft:cobblestone", Archetype.SLOW_BOUNCY),
            Map.entry("minecraft:iron_block", Archetype.SLOW_FLAT),
            Map.entry("minecraft:gold_block", Archetype.SLOW_FLAT),
            Map.entry("minecraft:dirt", Archetype.REGULAR)
    );

    private SulfurCubePhysicsTable() {}

    public static Archetype archetypeForBlock(String blockId) {
        if (BLOCK_MAP.get(blockId) instanceof Archetype exact) {
            return exact;
        }
        if (blockId.endsWith("_wool")) {
            return Archetype.LIGHT;
        }
        if (blockId.endsWith("_planks") || blockId.endsWith("_log")) {
            return Archetype.BOUNCY;
        }
        if (blockId.endsWith("_ore") || blockId.endsWith("_block")) {
            return Archetype.SLOW_FLAT;
        }
        return Archetype.REGULAR;
    }

    public static boolean isSelfImmobile(String absorbedBlockId) {
        return !absorbedBlockId.isEmpty();
    }

    public static double reflectedVelocity(double incomingVelocity, Archetype archetype) {
        return -incomingVelocity * archetype.bounciness();
    }
}

package dev.biosplice.domain.containment;

import java.util.Optional;

public enum IncubationSpecies {
    TURTLE_EGG("minecraft:turtle", "minecraft:turtle_egg", 3, 24000, false, true, false),
    SNIFFER_EGG("minecraft:sniffer", "minecraft:sniffer_egg", 2, 24000, false, false, true),
    DRIED_GHAST("minecraft:happy_ghast", "minecraft:dried_ghast", 3, 24000, true, false, false),
    FROGSPAWN("minecraft:tadpole", "minecraft:frogspawn", 1, 7200, true, false, false);

    private final String hatchedMobId;
    private final String blockId;
    private final int maxCrackStage;
    private final int baseRequiredTicks;
    private final boolean requiresWater;
    private final boolean trampleable;
    private final boolean mossAccelerated;

    IncubationSpecies(
            String hatchedMobId,
            String blockId,
            int maxCrackStage,
            int baseRequiredTicks,
            boolean requiresWater,
            boolean trampleable,
            boolean mossAccelerated
    ) {
        this.hatchedMobId = hatchedMobId;
        this.blockId = blockId;
        this.maxCrackStage = maxCrackStage;
        this.baseRequiredTicks = baseRequiredTicks;
        this.requiresWater = requiresWater;
        this.trampleable = trampleable;
        this.mossAccelerated = mossAccelerated;
    }

    public String hatchedMobId() {
        return hatchedMobId;
    }

    public String blockId() {
        return blockId;
    }

    public int maxCrackStage() {
        return maxCrackStage;
    }

    public int baseRequiredTicks() {
        return baseRequiredTicks;
    }

    public boolean requiresWater() {
        return requiresWater;
    }

    public boolean trampleable() {
        return trampleable;
    }

    public boolean mossAccelerated() {
        return mossAccelerated;
    }

    public static Optional<IncubationSpecies> forMobId(String mobId) {
        return switch (mobId) {
            case "minecraft:turtle" -> Optional.of(TURTLE_EGG);
            case "minecraft:sniffer" -> Optional.of(SNIFFER_EGG);
            case "minecraft:ghast", "minecraft:happy_ghast" -> Optional.of(DRIED_GHAST);
            case "minecraft:frog", "minecraft:tadpole" -> Optional.of(FROGSPAWN);
            default -> Optional.empty();
        };
    }
}

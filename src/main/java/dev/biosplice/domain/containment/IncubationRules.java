package dev.biosplice.domain.containment;

public final class IncubationRules {
    public static final int TURTLE_NIGHT_START = 21600;
    public static final int TURTLE_NIGHT_END = 22550;

    private IncubationRules() {}

    public sealed interface TickOutcome permits TickOutcome.Incubating, TickOutcome.Hatched {
        record Incubating(BoundForm.IncubatingEgg updated) implements TickOutcome {}
        record Hatched(IncubationSpecies species, String hatchedMobId) implements TickOutcome {}
    }

    public static BoundForm.IncubatingEgg start(IncubationSpecies species, boolean waterlogged, boolean onMoss) {
        int required = species.baseRequiredTicks();
        if (species.mossAccelerated() && onMoss) required = Math.max(1, required / 2);
        return new BoundForm.IncubatingEgg(species, 0, required, waterlogged, onMoss);
    }

    public static TickOutcome tick(BoundForm.IncubatingEgg egg, int deltaTicks, long dayTimeMod24000, boolean waterlogged, boolean onMoss) {
        int safeDelta = Math.max(0, deltaTicks);
        IncubationSpecies species = egg.species();
        int required = species.baseRequiredTicks();
        if (species.mossAccelerated() && onMoss) required = Math.max(1, required / 2);
        int nextProgress = Math.min(required, egg.progressTicks());
        long normalizedDayTime = Math.floorMod(dayTimeMod24000, 24000L);
        switch (species) {
            case DRIED_GHAST -> nextProgress = (!species.requiresWater() || waterlogged)
                    ? (int) Math.min(required, (long) nextProgress + safeDelta)
                    : (int) Math.max(0L, (long) nextProgress - safeDelta);
            case FROGSPAWN -> {
                if (!species.requiresWater() || waterlogged) nextProgress = (int) Math.min(required, (long) nextProgress + safeDelta);
            }
            case TURTLE_EGG -> {
                boolean nightWindow = normalizedDayTime >= TURTLE_NIGHT_START && normalizedDayTime <= TURTLE_NIGHT_END;
                long gain = nightWindow ? (long) safeDelta * 4L : safeDelta;
                nextProgress = (int) Math.min(required, (long) nextProgress + gain);
            }
            case SNIFFER_EGG -> nextProgress = (int) Math.min(required, (long) nextProgress + safeDelta);
        }
        BoundForm.IncubatingEgg updated = new BoundForm.IncubatingEgg(species, nextProgress, required, waterlogged, onMoss);
        if (updated.isReadyToHatch()) return new TickOutcome.Hatched(species, species.hatchedMobId());
        return new TickOutcome.Incubating(updated);
    }

    public static boolean isTrampledBy(IncubationSpecies species, boolean entityIsTurtle) {
        return species.trampleable() && !entityIsTurtle;
    }
}

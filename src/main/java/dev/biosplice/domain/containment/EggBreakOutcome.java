package dev.biosplice.domain.containment;

public sealed interface EggBreakOutcome permits
        EggBreakOutcome.SilkPickedUp,
        EggBreakOutcome.LethalBreach,
        EggBreakOutcome.PistonCancelled {

    record SilkPickedUp(boolean useCapsuleFallback) implements EggBreakOutcome {}
    record LethalBreach(ContainmentExitReason reason) implements EggBreakOutcome {}
    enum PistonCancelled implements EggBreakOutcome { INSTANCE }

    enum BreakCause {
        PLAYER_SILK_TOUCH,
        PLAYER_NO_SILK,
        MOB_TRAMPLE,
        EXPLOSION,
        SUPPORT_REMOVED,
        PISTON_PUSH
    }

    static EggBreakOutcome evaluate(IncubationSpecies species, BreakCause cause) {
        return switch (cause) {
            case PLAYER_SILK_TOUCH -> new SilkPickedUp(species == IncubationSpecies.FROGSPAWN);
            case PISTON_PUSH -> PistonCancelled.INSTANCE;
            case MOB_TRAMPLE -> new LethalBreach(ContainmentExitReason.TRAMPLED);
            case PLAYER_NO_SILK, EXPLOSION, SUPPORT_REMOVED -> new LethalBreach(ContainmentExitReason.BLOCK_BROKEN);
        };
    }
}

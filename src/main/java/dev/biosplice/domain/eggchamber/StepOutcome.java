package dev.biosplice.domain.eggchamber;

import java.util.List;
import java.util.Objects;

public record StepOutcome(TransformationState nextState, List<ChamberEffect> effects) {
    public StepOutcome {
        Objects.requireNonNull(nextState, "nextState");
        Objects.requireNonNull(effects, "effects");
        effects = List.copyOf(effects);
    }
}

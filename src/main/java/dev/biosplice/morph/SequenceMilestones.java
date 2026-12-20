package dev.biosplice.morph;

import java.util.EnumSet;
import java.util.Objects;

public final class SequenceMilestones {
    public enum Milestone {
        SCALE_APPLIED,
        VOICE_PLAYED,
        SHAPE_SWAPPED,
        STABILIZE_ENTERED
    }

    private final EnumSet<Milestone> reached = EnumSet.noneOf(Milestone.class);

    public boolean triggerOnce(Milestone milestone) {
        Objects.requireNonNull(milestone, "milestone");
        if (milestone == Milestone.STABILIZE_ENTERED && !reached.contains(Milestone.SHAPE_SWAPPED)) {
            throw new IllegalStateException("Cannot enter STABILIZE_ENTERED before SHAPE_SWAPPED");
        }
        return reached.add(milestone);
    }

    public boolean hasReached(Milestone milestone) {
        Objects.requireNonNull(milestone, "milestone");
        return reached.contains(milestone);
    }
}

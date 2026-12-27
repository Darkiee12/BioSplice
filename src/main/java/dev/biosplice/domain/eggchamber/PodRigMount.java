package dev.biosplice.domain.eggchamber;

import java.util.Objects;

public sealed interface PodRigMount permits PodRigMount.Absent, PodRigMount.Present {
    enum Absent implements PodRigMount {
        INSTANCE
    }

    record Present(BlockCoord pos) implements PodRigMount {
        public Present {
            Objects.requireNonNull(pos, "pos");
        }
    }
}

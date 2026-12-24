package dev.biosplice.domain.containment;

import java.util.Objects;

public sealed interface ContainmentState permits
        ContainmentState.Active,
        ContainmentState.WorldBound,
        ContainmentState.Itemized {

    enum Active implements ContainmentState {
        INSTANCE
    }

    record WorldBound(ContainmentToken token, BlockPosKey pos, BoundForm form) implements ContainmentState {
        public WorldBound {
            Objects.requireNonNull(token, "token");
            Objects.requireNonNull(pos, "pos");
            Objects.requireNonNull(form, "form");
        }
    }

    record Itemized(ContainmentToken token, ItemizedCarrier carrier) implements ContainmentState {
        public Itemized {
            Objects.requireNonNull(token, "token");
            Objects.requireNonNull(carrier, "carrier");
        }
    }
}

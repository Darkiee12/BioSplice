package dev.biosplice.domain.containment;

import java.util.Objects;

public sealed interface BoundForm permits
        BoundForm.CopperStatue,
        BoundForm.IncubatingEgg,
        BoundForm.InfestedStone,
        BoundForm.BurrowedWarden,
        BoundForm.BeeNestShelter {

    DisconnectPolicy disconnectPolicy();

    record CopperStatue(CopperStatuePose pose, int oxidationStage, boolean waxed) implements BoundForm {
        public CopperStatue {
            Objects.requireNonNull(pose, "pose");
            if (oxidationStage < 0 || oxidationStage > 3) {
                throw new IllegalArgumentException("oxidationStage must be in 0..3");
            }
        }

        @Override
        public DisconnectPolicy disconnectPolicy() {
            return DisconnectPolicy.PERSIST_BOUND;
        }
    }

    record IncubatingEgg(
            IncubationSpecies species,
            int progressTicks,
            int requiredTicks,
            boolean waterlogged,
            boolean onMoss
    ) implements BoundForm {
        public IncubatingEgg {
            Objects.requireNonNull(species, "species");
            if (progressTicks < 0) {
                throw new IllegalArgumentException("progressTicks must be >= 0");
            }
            if (requiredTicks < 1) {
                throw new IllegalArgumentException("requiredTicks must be >= 1");
            }
        }

        public int crackStage() {
            int max = species.maxCrackStage();
            int computed = (int) (((long) progressTicks * max) / requiredTicks);
            return Math.min(max, Math.max(0, computed));
        }

        public int progressPercent() {
            return (int) Math.min(100L, Math.max(0L, ((long) progressTicks * 100L) / requiredTicks));
        }

        public boolean isReadyToHatch() {
            return progressTicks >= requiredTicks;
        }

        @Override
        public DisconnectPolicy disconnectPolicy() {
            return DisconnectPolicy.PERSIST_BOUND;
        }
    }

    record InfestedStone(String hostBlockId) implements BoundForm {
        public InfestedStone {
            Objects.requireNonNull(hostBlockId, "hostBlockId");
            if (hostBlockId.isBlank()) {
                throw new IllegalArgumentException("hostBlockId must not be blank");
            }
        }

        @Override
        public DisconnectPolicy disconnectPolicy() {
            return DisconnectPolicy.EJECT_SAFE;
        }
    }

    record BurrowedWarden(int shriekCount, long lastShriekTick, boolean emerging) implements BoundForm {
        public BurrowedWarden {
            if (shriekCount < 0 || shriekCount > 4) {
                throw new IllegalArgumentException("shriekCount must be in 0..4");
            }
        }

        @Override
        public DisconnectPolicy disconnectPolicy() {
            return DisconnectPolicy.EJECT_SAFE;
        }
    }

    record BeeNestShelter(int ticksInside) implements BoundForm {
        public BeeNestShelter {
            if (ticksInside < 0) {
                throw new IllegalArgumentException("ticksInside must be >= 0");
            }
        }

        @Override
        public DisconnectPolicy disconnectPolicy() {
            return DisconnectPolicy.PERSIST_BOUND;
        }
    }
}

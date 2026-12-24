package dev.biosplice.domain.containment;

import java.util.Objects;

public sealed interface ItemizedCarrier permits
        ItemizedCarrier.ArmorStandItem,
        ItemizedCarrier.BucketedMob,
        ItemizedCarrier.CopperStatueItem,
        ItemizedCarrier.IncubatingEggItem {

    record ArmorStandItem() implements ItemizedCarrier {}

    record BucketedMob(String bucketItemId, String absorbedBlockId) implements ItemizedCarrier {
        public BucketedMob {
            Objects.requireNonNull(bucketItemId, "bucketItemId");
            Objects.requireNonNull(absorbedBlockId, "absorbedBlockId");
        }
    }

    record CopperStatueItem(CopperStatuePose pose, int oxidationStage, boolean waxed) implements ItemizedCarrier {
        public CopperStatueItem {
            Objects.requireNonNull(pose, "pose");
            if (oxidationStage < 0 || oxidationStage > 3) {
                throw new IllegalArgumentException("oxidationStage must be in 0..3");
            }
        }
    }

    record IncubatingEggItem(
            IncubationSpecies species,
            int progressTicks,
            int requiredTicks,
            boolean capsuleFallback
    ) implements ItemizedCarrier {
        public IncubatingEggItem {
            Objects.requireNonNull(species, "species");
            if (progressTicks < 0) {
                throw new IllegalArgumentException("progressTicks must be >= 0");
            }
            if (requiredTicks < 1) {
                throw new IllegalArgumentException("requiredTicks must be >= 1");
            }
        }
    }
}

package dev.biosplice.domain.trait;

import net.minecraft.resources.Identifier;

import java.util.Objects;

public sealed interface PendingSpliceOperation permits
        PendingSpliceOperation.TrainTrait,
        PendingSpliceOperation.RemoveTrait,
        PendingSpliceOperation.PurgeAllTraits {

    PlayerTraitProfile.ValidationResult applyTo(PlayerTraitProfile current, TraitRegistryView registry);

    String summaryLabel(TraitRegistryView registry);

    record TrainTrait(Identifier traitId) implements PendingSpliceOperation {
        public TrainTrait {
            Objects.requireNonNull(traitId, "traitId");
        }

        @Override
        public PlayerTraitProfile.ValidationResult applyTo(PlayerTraitProfile current, TraitRegistryView registry) {
            if (current.hasTrait(traitId)) {
                return new PlayerTraitProfile.ValidationResult.Invalid("Trait already active: " + traitId);
            }
            if (registry.getTrait(traitId).isEmpty()) {
                return new PlayerTraitProfile.ValidationResult.Invalid("Unknown trait: " + traitId);
            }
            PlayerTraitProfile next = current.withTrainedTrait(traitId, registry);
            return next.validate();
        }

        @Override
        public String summaryLabel(TraitRegistryView registry) {
            return "Train " + registry.getTrait(traitId).map(TraitDefinition::displayNameText).orElse(traitId.toString());
        }
    }

    record RemoveTrait(Identifier traitId) implements PendingSpliceOperation {
        public RemoveTrait {
            Objects.requireNonNull(traitId, "traitId");
        }

        @Override
        public PlayerTraitProfile.ValidationResult applyTo(PlayerTraitProfile current, TraitRegistryView registry) {
            if (!current.hasTrait(traitId)) {
                return new PlayerTraitProfile.ValidationResult.Invalid("Trait not present: " + traitId);
            }
            if (!TraitConflictEngine.canRemove(traitId, registry)) {
                return new PlayerTraitProfile.ValidationResult.Invalid("Essential trait cannot be removed: " + traitId);
            }
            PlayerTraitProfile next = current.withRemovedTrait(traitId, registry);
            return next.validate();
        }

        @Override
        public String summaryLabel(TraitRegistryView registry) {
            return "Remove " + registry.getTrait(traitId).map(TraitDefinition::displayNameText).orElse(traitId.toString());
        }
    }

    enum PurgeAllTraits implements PendingSpliceOperation {
        INSTANCE;

        @Override
        public PlayerTraitProfile.ValidationResult applyTo(PlayerTraitProfile current, TraitRegistryView registry) {
            return PlayerTraitProfile.EMPTY.validate();
        }

        @Override
        public String summaryLabel(TraitRegistryView registry) {
            return "Purge Removable Traits";
        }
    }
}

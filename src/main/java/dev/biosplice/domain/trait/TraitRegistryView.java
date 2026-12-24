package dev.biosplice.domain.trait;

import net.minecraft.resources.Identifier;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TraitRegistryView {
    Optional<TraitDefinition> getTrait(Identifier id);

    Collection<TraitDefinition> allTraits();

    List<Identifier> traitsForMob(Identifier mobId, boolean baby);

    Optional<Integer> fluidColorForMob(Identifier mobId);
}

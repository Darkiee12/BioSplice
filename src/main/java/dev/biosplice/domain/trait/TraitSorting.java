package dev.biosplice.domain.trait;

import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

public final class TraitSorting {
    private TraitSorting() {}

    public static Comparator<TraitDefinition> lockedThenAlphabetical() {
        return Comparator.comparing((TraitDefinition def) -> def.removable())
                .thenComparing(TraitDefinition::displayNameText, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(TraitDefinition::id);
    }

    public static List<Identifier> sortOwnedTraits(Collection<Identifier> traitIds, TraitRegistryView registry) {
        List<Identifier> sorted = new ArrayList<>(traitIds);
        sorted.sort((a, b) -> {
            TraitDefinition defA = registry.getTrait(a).orElse(null);
            TraitDefinition defB = registry.getTrait(b).orElse(null);
            boolean remA = defA == null || defA.removable();
            boolean remB = defB == null || defB.removable();
            int lockCmp = Boolean.compare(remA, remB);
            if (lockCmp != 0) {
                return lockCmp;
            }
            String nameA = defA != null ? defA.displayNameText() : a.getPath();
            String nameB = defB != null ? defB.displayNameText() : b.getPath();
            int nameCmp = String.CASE_INSENSITIVE_ORDER.compare(nameA, nameB);
            return nameCmp != 0 ? nameCmp : a.compareTo(b);
        });
        return sorted;
    }

    public static String formatTraitLabel(TraitDefinition def, TraitLevel level) {
        if (!def.levelCap().isUpgradeable()) {
            return def.displayNameText();
        }
        return def.displayNameText() + " " + level.roman();
    }
}

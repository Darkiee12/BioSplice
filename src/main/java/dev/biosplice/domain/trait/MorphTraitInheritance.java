package dev.biosplice.domain.trait;

import net.minecraft.resources.Identifier;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class MorphTraitInheritance {
    public sealed interface MorphContext permits MorphContext.Unmorphed, MorphContext.Morphed {
        record Unmorphed() implements MorphContext {
            public static final Unmorphed INSTANCE = new Unmorphed();
        }

        record Morphed(String mobId, boolean isBaby) implements MorphContext {
            public Morphed {
                Objects.requireNonNull(mobId, "mobId");
            }

            public String mobPath() {
                int colon = mobId.indexOf(':');
                return colon >= 0 ? mobId.substring(colon + 1) : mobId;
            }
        }
    }

    private static final Set<Identifier> MORPH_ANATOMY_EXCLUDED = Set.of(
            BuiltInTraits.UPRIGHT_SPINE,
            BuiltInTraits.HORIZONTAL_SPINE,
            BuiltInTraits.LATERAL_SPINE
    );

    private MorphTraitInheritance() {}

    public static Set<Identifier> inheritedTraitsFor(String mobId, boolean isBaby) {
        Objects.requireNonNull(mobId, "mobId");
        if (mobId.isBlank()) {
            return Set.of();
        }
        List<Identifier> mapped = MobTraitMapping.traitsForMob(mobId, isBaby);
        if (mapped.isEmpty()) {
            return Set.of();
        }
        Set<Identifier> inherited = new LinkedHashSet<>(mapped.size());
        for (Identifier traitId : mapped) {
            if (!MORPH_ANATOMY_EXCLUDED.contains(traitId)) {
                inherited.add(traitId);
            }
        }
        return inherited.isEmpty() ? Set.of() : Set.copyOf(inherited);
    }

    public static Set<Identifier> resolveEffectiveTraits(PlayerTraitProfile profile, MorphContext morph) {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(morph, "morph");
        return switch (morph) {
            case MorphContext.Unmorphed _ -> profile.activeTraitsDuringMorph(false);
            case MorphContext.Morphed(String mobId, boolean isBaby) -> {
                Set<Identifier> preserved = profile.activeTraitsDuringMorph(true);
                Set<Identifier> inherited = inheritedTraitsFor(mobId, isBaby);
                if (inherited.isEmpty()) {
                    yield preserved;
                }
                if (preserved.isEmpty()) {
                    yield inherited;
                }
                Set<Identifier> merged = new LinkedHashSet<>(preserved.size() + inherited.size());
                merged.addAll(preserved);
                merged.addAll(inherited);
                yield Set.copyOf(merged);
            }
        };
    }
}

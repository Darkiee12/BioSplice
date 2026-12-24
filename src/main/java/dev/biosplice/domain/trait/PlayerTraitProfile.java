package dev.biosplice.domain.trait;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public final class PlayerTraitProfile {
    public static final float MAX_COMBINED_SPEED_BONUS = 0.55f;

    public static final PlayerTraitProfile EMPTY = new PlayerTraitProfile(
            AnatomySculpt.DEFAULT,
            Set.of(BuiltInTraits.UPRIGHT_SPINE),
            false,
            false
    );

    public static final Codec<PlayerTraitProfile> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            AnatomySculpt.CODEC.optionalFieldOf("sculpt", AnatomySculpt.DEFAULT).forGetter(PlayerTraitProfile::sculpt),
            Identifier.CODEC.listOf().optionalFieldOf("traits", List.of(BuiltInTraits.UPRIGHT_SPINE))
                    .forGetter(p -> new ArrayList<>(p.traits())),
            Codec.BOOL.optionalFieldOf("allow_saddle_riding", false).forGetter(PlayerTraitProfile::allowSaddleRiding),
            Codec.BOOL.optionalFieldOf("allow_leashing", false).forGetter(PlayerTraitProfile::allowLeashing)
    ).apply(instance, (sculpt, list, saddle, leash) -> new PlayerTraitProfile(
            sculpt,
            new LinkedHashSet<>(list),
            saddle,
            leash
    )));

    public static final StreamCodec<ByteBuf, PlayerTraitProfile> STREAM_CODEC = StreamCodec.composite(
            AnatomySculpt.STREAM_CODEC, PlayerTraitProfile::sculpt,
            Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), p -> new ArrayList<>(p.traits()),
            ByteBufCodecs.BOOL, PlayerTraitProfile::allowSaddleRiding,
            ByteBufCodecs.BOOL, PlayerTraitProfile::allowLeashing,
            (sculpt, list, saddle, leash) -> new PlayerTraitProfile(sculpt, new LinkedHashSet<>(list), saddle, leash)
    );

    public sealed interface ValidationResult permits ValidationResult.Valid, ValidationResult.Invalid {
        record Valid(PlayerTraitProfile profile) implements ValidationResult {}
        record Invalid(String reason) implements ValidationResult {}
    }

    private final AnatomySculpt sculpt;
    private final Set<Identifier> traits;
    private final Set<Identifier> activeWhenMorphed;
    private final Map<String, Integer> protectedMilkEffectsUnmorphed;
    private final Map<String, Integer> protectedMilkEffectsMorphed;
    private final boolean allowSaddleRiding;
    private final boolean allowLeashing;

    public PlayerTraitProfile(
            AnatomySculpt sculpt,
            Set<Identifier> rawTraits,
            boolean allowSaddleRiding,
            boolean allowLeashing
    ) {
        Objects.requireNonNull(sculpt, "sculpt");
        Objects.requireNonNull(rawTraits, "rawTraits");
        Set<Identifier> normalized = new LinkedHashSet<>(rawTraits);
        boolean hasHorizontal = normalized.contains(BuiltInTraits.HORIZONTAL_SPINE);
        boolean hasLateral = normalized.contains(BuiltInTraits.LATERAL_SPINE);
        boolean hasUpright = normalized.contains(BuiltInTraits.UPRIGHT_SPINE);
        int postureCount = (hasHorizontal ? 1 : 0) + (hasLateral ? 1 : 0) + (hasUpright ? 1 : 0);
        if (postureCount == 0) {
            if (sculpt.posture() == SpinePosture.LATERAL) {
                normalized.add(BuiltInTraits.LATERAL_SPINE);
                hasLateral = true;
            } else if (sculpt.posture() == SpinePosture.HORIZONTAL) {
                normalized.add(BuiltInTraits.HORIZONTAL_SPINE);
                hasHorizontal = true;
            } else {
                normalized.add(BuiltInTraits.UPRIGHT_SPINE);
            }
        } else if (postureCount > 1) {
            normalized.remove(BuiltInTraits.HORIZONTAL_SPINE);
            normalized.remove(BuiltInTraits.LATERAL_SPINE);
            normalized.remove(BuiltInTraits.UPRIGHT_SPINE);
            if (sculpt.posture() == SpinePosture.LATERAL) {
                normalized.add(BuiltInTraits.LATERAL_SPINE);
                hasLateral = true;
                hasHorizontal = false;
            } else if (sculpt.posture() == SpinePosture.HORIZONTAL) {
                normalized.add(BuiltInTraits.HORIZONTAL_SPINE);
                hasHorizontal = true;
                hasLateral = false;
            } else {
                normalized.add(BuiltInTraits.UPRIGHT_SPINE);
                hasHorizontal = false;
                hasLateral = false;
            }
        }
        SpinePosture resolvedPosture = hasLateral
                ? SpinePosture.LATERAL
                : (hasHorizontal ? SpinePosture.HORIZONTAL : SpinePosture.UPRIGHT);
        this.sculpt = sculpt.posture() == resolvedPosture
                ? sculpt
                : new AnatomySculpt(sculpt.headScale(), sculpt.torsoScale(), sculpt.armScale(), sculpt.legScale(), sculpt.spineScale(), resolvedPosture);
        this.traits = Collections.unmodifiableSet(normalized);

        Set<Identifier> morphedSet = new LinkedHashSet<>();
        TraitRegistryView registry = TraitRegistry.instance();
        for (Identifier tid : normalized) {
            Optional<TraitDefinition> def = registry.getTrait(tid);
            if (def.isPresent() && def.get().preserveWhenMorphed()) {
                morphedSet.add(tid);
            }
        }
        this.activeWhenMorphed = morphedSet.isEmpty() ? Set.of() : Collections.unmodifiableSet(morphedSet);
        this.protectedMilkEffectsUnmorphed = buildProtectedMilkMap(normalized, registry);
        this.protectedMilkEffectsMorphed = morphedSet.isEmpty() ? Map.of() : buildProtectedMilkMap(morphedSet, registry);
        this.allowSaddleRiding = allowSaddleRiding;
        this.allowLeashing = allowLeashing;
    }

    private static Map<String, Integer> buildProtectedMilkMap(Set<Identifier> active, TraitRegistryView registry) {
        Map<String, Integer> map = new HashMap<>();
        for (Identifier tid : active) {
            Optional<TraitDefinition> defOpt = registry.getTrait(tid);
            if (defOpt.isEmpty()) {
                continue;
            }
            for (TraitBehavior behavior : defOpt.get().behaviors()) {
                if (behavior instanceof TraitBehavior.MobEffectBehavior eff && eff.milkProof()) {
                    map.merge(eff.effectId().toString(), eff.amplifier(), Math::max);
                }
            }
        }
        return map.isEmpty() ? Map.of() : Map.copyOf(map);
    }

    public AnatomySculpt sculpt() {
        return sculpt;
    }

    public Set<Identifier> traits() {
        return traits;
    }

    public boolean allowSaddleRiding() {
        return allowSaddleRiding;
    }

    public boolean allowLeashing() {
        return allowLeashing;
    }

    public boolean hasTrait(Identifier traitId) {
        return traits.contains(traitId);
    }

    public boolean isHorizontalSpine() {
        return hasTrait(BuiltInTraits.HORIZONTAL_SPINE);
    }

    public boolean isSaddleMountable() {
        return hasTrait(BuiltInTraits.SADDLEABLE_BACK)
                && sculpt.posture() == SpinePosture.HORIZONTAL
                && allowSaddleRiding;
    }

    public boolean isLeashPermitted() {
        return hasTrait(BuiltInTraits.LEASHABLE) && allowLeashing;
    }

    public Set<Identifier> activeTraitsDuringMorph(boolean morphed) {
        return morphed ? activeWhenMorphed : traits;
    }

    public Map<String, Integer> protectedMilkEffects(boolean morphed) {
        return morphed ? protectedMilkEffectsMorphed : protectedMilkEffectsUnmorphed;
    }

    public Optional<TraitBehavior.VisionPostEffectBehavior> activeVisionBehavior(TraitRegistryView registry) {
        for (Identifier tid : traits) {
            Optional<TraitDefinition> defOpt = registry.getTrait(tid);
            if (defOpt.isEmpty()) {
                continue;
            }
            for (TraitBehavior behavior : defOpt.get().behaviors()) {
                if (behavior instanceof TraitBehavior.VisionPostEffectBehavior vision) {
                    return Optional.of(vision);
                }
            }
        }
        return Optional.empty();
    }

    public ValidationResult validate() {
        if (!hasTrait(BuiltInTraits.HORIZONTAL_SPINE)
                && !hasTrait(BuiltInTraits.LATERAL_SPINE)
                && !hasTrait(BuiltInTraits.UPRIGHT_SPINE)) {
            return new ValidationResult.Invalid("A spine posture trait is required.");
        }
        if (hasTrait(BuiltInTraits.SADDLEABLE_BACK) && !isHorizontalSpine()) {
            return new ValidationResult.Invalid("Saddleable back requires Horizontal Spine posture.");
        }
        return new ValidationResult.Valid(this);
    }

    public PlayerTraitProfile withTrainedTrait(Identifier candidateId, TraitRegistryView registry) {
        TraitConflictEngine.TrainingResolution resolution =
                TraitConflictEngine.resolveTrainingOutcome(candidateId, traits, registry);
        Set<Identifier> next = new LinkedHashSet<>(resolution.resultingTraits());
        SpinePosture nextPosture = next.contains(BuiltInTraits.LATERAL_SPINE)
                ? SpinePosture.LATERAL
                : (next.contains(BuiltInTraits.HORIZONTAL_SPINE)
                ? SpinePosture.HORIZONTAL
                : SpinePosture.UPRIGHT);
        AnatomySculpt nextSculpt = new AnatomySculpt(
                sculpt.headScale(), sculpt.torsoScale(), sculpt.armScale(),
                sculpt.legScale(), sculpt.spineScale(), nextPosture
        );
        return new PlayerTraitProfile(nextSculpt, next, allowSaddleRiding, allowLeashing);
    }

    public PlayerTraitProfile withRemovedTrait(Identifier traitId, TraitRegistryView registry) {
        if (!TraitConflictEngine.canRemove(traitId, registry)) {
            return this;
        }
        Set<Identifier> next = TraitConflictEngine.removeTraitWithoutGrantingConflicts(traitId, traits, registry);
        return new PlayerTraitProfile(sculpt, next, allowSaddleRiding, allowLeashing);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PlayerTraitProfile that)) return false;
        return allowSaddleRiding == that.allowSaddleRiding
                && allowLeashing == that.allowLeashing
                && sculpt.equals(that.sculpt)
                && traits.equals(that.traits);
    }

    @Override
    public int hashCode() {
        return Objects.hash(sculpt, traits, allowSaddleRiding, allowLeashing);
    }
}

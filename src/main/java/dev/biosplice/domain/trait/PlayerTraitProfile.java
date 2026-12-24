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
import java.util.LinkedHashMap;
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
            Map.of(BuiltInTraits.UPRIGHT_SPINE, TraitLevel.ONE),
            false,
            false
    );

    public static final Codec<PlayerTraitProfile> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            AnatomySculpt.CODEC.optionalFieldOf("sculpt", AnatomySculpt.DEFAULT).forGetter(PlayerTraitProfile::sculpt),
            Identifier.CODEC.listOf().optionalFieldOf("traits", List.of(BuiltInTraits.UPRIGHT_SPINE))
                    .forGetter(p -> new ArrayList<>(p.traits())),
            Codec.unboundedMap(Identifier.CODEC, TraitLevel.CODEC).optionalFieldOf("trait_levels", Map.of())
                    .forGetter(PlayerTraitProfile::traitLevels),
            Codec.BOOL.optionalFieldOf("allow_saddle_riding", false).forGetter(PlayerTraitProfile::allowSaddleRiding),
            Codec.BOOL.optionalFieldOf("allow_leashing", false).forGetter(PlayerTraitProfile::allowLeashing)
    ).apply(instance, (sculpt, list, levelsMap, saddle, leash) -> {
        Map<Identifier, TraitLevel> merged = new LinkedHashMap<>();
        for (Identifier tid : list) {
            merged.put(tid, levelsMap.getOrDefault(tid, TraitLevel.ONE));
        }
        for (Map.Entry<Identifier, TraitLevel> entry : levelsMap.entrySet()) {
            merged.putIfAbsent(entry.getKey(), entry.getValue());
        }
        return new PlayerTraitProfile(sculpt, merged, saddle, leash);
    }));

    public static final StreamCodec<ByteBuf, PlayerTraitProfile> STREAM_CODEC = StreamCodec.composite(
            AnatomySculpt.STREAM_CODEC, PlayerTraitProfile::sculpt,
            ByteBufCodecs.map(LinkedHashMap::new, Identifier.STREAM_CODEC, TraitLevel.STREAM_CODEC), p -> new LinkedHashMap<>(p.traitLevels()),
            ByteBufCodecs.BOOL, PlayerTraitProfile::allowSaddleRiding,
            ByteBufCodecs.BOOL, PlayerTraitProfile::allowLeashing,
            PlayerTraitProfile::new
    );

    public sealed interface ValidationResult permits ValidationResult.Valid, ValidationResult.Invalid {
        record Valid(PlayerTraitProfile profile) implements ValidationResult {}
        record Invalid(String reason) implements ValidationResult {}
    }

    private final AnatomySculpt sculpt;
    private final Map<Identifier, TraitLevel> traitLevels;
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
        this(sculpt, toLevelOneMap(rawTraits), allowSaddleRiding, allowLeashing);
    }

    public PlayerTraitProfile(
            AnatomySculpt sculpt,
            Map<Identifier, TraitLevel> rawTraitLevels,
            boolean allowSaddleRiding,
            boolean allowLeashing
    ) {
        Objects.requireNonNull(sculpt, "sculpt");
        Objects.requireNonNull(rawTraitLevels, "rawTraitLevels");
        TraitRegistryView registry = TraitRegistry.instance();

        Map<Identifier, TraitLevel> normalized = new LinkedHashMap<>();
        for (Map.Entry<Identifier, TraitLevel> entry : rawTraitLevels.entrySet()) {
            Identifier tid = Objects.requireNonNull(entry.getKey(), "traitId");
            TraitLevel rawLvl = Objects.requireNonNull(entry.getValue(), "traitLevel");
            TraitLevel clamped = registry.getTrait(tid)
                    .map(def -> def.levelCap().clamp(rawLvl))
                    .orElse(rawLvl);
            normalized.put(tid, clamped);
        }

        boolean hasHorizontal = normalized.containsKey(BuiltInTraits.HORIZONTAL_SPINE);
        boolean hasLateral = normalized.containsKey(BuiltInTraits.LATERAL_SPINE);
        boolean hasUpright = normalized.containsKey(BuiltInTraits.UPRIGHT_SPINE);
        int postureCount = (hasHorizontal ? 1 : 0) + (hasLateral ? 1 : 0) + (hasUpright ? 1 : 0);
        if (postureCount == 0) {
            if (sculpt.posture() == SpinePosture.LATERAL) {
                normalized.put(BuiltInTraits.LATERAL_SPINE, TraitLevel.ONE);
                hasLateral = true;
            } else if (sculpt.posture() == SpinePosture.HORIZONTAL) {
                normalized.put(BuiltInTraits.HORIZONTAL_SPINE, TraitLevel.ONE);
                hasHorizontal = true;
            } else {
                normalized.put(BuiltInTraits.UPRIGHT_SPINE, TraitLevel.ONE);
            }
        } else if (postureCount > 1) {
            normalized.remove(BuiltInTraits.HORIZONTAL_SPINE);
            normalized.remove(BuiltInTraits.LATERAL_SPINE);
            normalized.remove(BuiltInTraits.UPRIGHT_SPINE);
            if (sculpt.posture() == SpinePosture.LATERAL) {
                normalized.put(BuiltInTraits.LATERAL_SPINE, TraitLevel.ONE);
                hasLateral = true;
                hasHorizontal = false;
            } else if (sculpt.posture() == SpinePosture.HORIZONTAL) {
                normalized.put(BuiltInTraits.HORIZONTAL_SPINE, TraitLevel.ONE);
                hasHorizontal = true;
                hasLateral = false;
            } else {
                normalized.put(BuiltInTraits.UPRIGHT_SPINE, TraitLevel.ONE);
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
        this.traitLevels = Collections.unmodifiableMap(normalized);

        Set<Identifier> morphedSet = new LinkedHashSet<>();
        for (Identifier tid : normalized.keySet()) {
            Optional<TraitDefinition> def = registry.getTrait(tid);
            if (def.isPresent() && def.get().preserveWhenMorphed()) {
                morphedSet.add(tid);
            }
        }
        this.activeWhenMorphed = morphedSet.isEmpty() ? Set.of() : Collections.unmodifiableSet(morphedSet);
        this.protectedMilkEffectsUnmorphed = buildProtectedMilkMap(normalized, normalized.keySet(), registry);
        this.protectedMilkEffectsMorphed = morphedSet.isEmpty() ? Map.of() : buildProtectedMilkMap(normalized, morphedSet, registry);
        this.allowSaddleRiding = allowSaddleRiding;
        this.allowLeashing = allowLeashing;
    }

    private static Map<Identifier, TraitLevel> toLevelOneMap(Set<Identifier> rawTraits) {
        Objects.requireNonNull(rawTraits, "rawTraits");
        Map<Identifier, TraitLevel> out = new LinkedHashMap<>(rawTraits.size());
        for (Identifier tid : rawTraits) {
            out.put(tid, TraitLevel.ONE);
        }
        return out;
    }

    private static Map<String, Integer> buildProtectedMilkMap(
            Map<Identifier, TraitLevel> levels,
            Set<Identifier> active,
            TraitRegistryView registry
    ) {
        Map<String, Integer> map = new HashMap<>();
        for (Identifier tid : active) {
            Optional<TraitDefinition> defOpt = registry.getTrait(tid);
            if (defOpt.isEmpty()) {
                continue;
            }
            TraitDefinition def = defOpt.get();
            TraitLevel level = levels.getOrDefault(tid, TraitLevel.ONE);
            int bonusAmp = def.levelCap().isUpgradeable() ? level.amplifier() : 0;
            for (TraitBehavior behavior : def.behaviors()) {
                if (behavior instanceof TraitBehavior.MobEffectBehavior eff && eff.milkProof()) {
                    map.merge(eff.effectId().toString(), eff.amplifier() + bonusAmp, Math::max);
                }
            }
        }
        return map.isEmpty() ? Map.of() : Map.copyOf(map);
    }

    public AnatomySculpt sculpt() {
        return sculpt;
    }

    public Set<Identifier> traits() {
        return traitLevels.keySet();
    }

    public Map<Identifier, TraitLevel> traitLevels() {
        return traitLevels;
    }

    public Optional<TraitLevel> findLevel(Identifier traitId) {
        return Optional.ofNullable(traitLevels.get(traitId));
    }

    public TraitLevel levelOrOne(Identifier traitId) {
        return traitLevels.getOrDefault(traitId, TraitLevel.ONE);
    }

    public boolean allowSaddleRiding() {
        return allowSaddleRiding;
    }

    public boolean allowLeashing() {
        return allowLeashing;
    }

    public boolean hasTrait(Identifier traitId) {
        return traitLevels.containsKey(traitId);
    }

    public boolean canTrainOrUpgrade(Identifier candidateId, TraitRegistryView registry) {
        TraitLevel current = traitLevels.get(candidateId);
        if (current == null) {
            return true;
        }
        return registry.getTrait(candidateId)
                .map(def -> def.levelCap().canUpgradeFrom(current))
                .orElse(false);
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
        return morphed ? activeWhenMorphed : traitLevels.keySet();
    }

    public Map<String, Integer> protectedMilkEffects(boolean morphed) {
        return morphed ? protectedMilkEffectsMorphed : protectedMilkEffectsUnmorphed;
    }

    public Optional<TraitBehavior.VisionPostEffectBehavior> activeVisionBehavior(TraitRegistryView registry) {
        for (Identifier tid : traitLevels.keySet()) {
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
        TraitLevel existing = traitLevels.get(candidateId);
        if (existing != null) {
            Optional<TraitDefinition> defOpt = registry.getTrait(candidateId);
            if (defOpt.isEmpty()) {
                return this;
            }
            Optional<TraitLevel> upgraded = existing.incrementWithin(defOpt.get().levelCap());
            if (upgraded.isEmpty()) {
                return this;
            }
            Map<Identifier, TraitLevel> next = new LinkedHashMap<>(traitLevels);
            next.put(candidateId, upgraded.get());
            return new PlayerTraitProfile(sculpt, next, allowSaddleRiding, allowLeashing);
        }
        TraitConflictEngine.TrainingResolution resolution =
                TraitConflictEngine.resolveTrainingOutcome(candidateId, traits(), registry);
        Map<Identifier, TraitLevel> next = new LinkedHashMap<>();
        for (Identifier tid : resolution.resultingTraits()) {
            next.put(tid, traitLevels.getOrDefault(tid, TraitLevel.ONE));
        }
        SpinePosture nextPosture = next.containsKey(BuiltInTraits.LATERAL_SPINE)
                ? SpinePosture.LATERAL
                : (next.containsKey(BuiltInTraits.HORIZONTAL_SPINE)
                ? SpinePosture.HORIZONTAL
                : SpinePosture.UPRIGHT);
        AnatomySculpt nextSculpt = new AnatomySculpt(
                sculpt.headScale(), sculpt.torsoScale(), sculpt.armScale(),
                sculpt.legScale(), sculpt.spineScale(), nextPosture
        );
        return new PlayerTraitProfile(nextSculpt, next, allowSaddleRiding, allowLeashing);
    }

    public PlayerTraitProfile withTraitLevel(Identifier traitId, TraitLevel level, TraitRegistryView registry) {
        PlayerTraitProfile base = hasTrait(traitId) ? this : withTrainedTrait(traitId, registry);
        TraitLevel clamped = registry.getTrait(traitId)
                .map(def -> def.levelCap().clamp(level))
                .orElse(level);
        Map<Identifier, TraitLevel> next = new LinkedHashMap<>(base.traitLevels);
        next.put(traitId, clamped);
        return new PlayerTraitProfile(base.sculpt, next, base.allowSaddleRiding, base.allowLeashing);
    }

    public PlayerTraitProfile withRemovedTrait(Identifier traitId, TraitRegistryView registry) {
        if (!TraitConflictEngine.canRemove(traitId, registry)) {
            return this;
        }
        Set<Identifier> remaining = TraitConflictEngine.removeTraitWithoutGrantingConflicts(traitId, traits(), registry);
        Map<Identifier, TraitLevel> next = new LinkedHashMap<>();
        for (Identifier tid : remaining) {
            next.put(tid, traitLevels.getOrDefault(tid, TraitLevel.ONE));
        }
        return new PlayerTraitProfile(sculpt, next, allowSaddleRiding, allowLeashing);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PlayerTraitProfile that)) return false;
        return allowSaddleRiding == that.allowSaddleRiding
                && allowLeashing == that.allowLeashing
                && sculpt.equals(that.sculpt)
                && traitLevels.equals(that.traitLevels);
    }

    @Override
    public int hashCode() {
        return Objects.hash(sculpt, traitLevels, allowSaddleRiding, allowLeashing);
    }
}

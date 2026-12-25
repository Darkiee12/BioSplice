package dev.biosplice.domain.trait;

import dev.biosplice.morph.PhobiaRule;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public record TraitBehaviorIndex(
        Set<Identifier> activeTraits,
        Set<String> passiveKinds,
        Set<String> socialKinds,
        Set<String> damageKinds,
        Set<String> activeAbilityKinds,
        List<TraitBehavior.DamageModifierBehavior> damageModifiers,
        PhobiaRule phobiaRule,
        boolean wallClimb,
        boolean heavySink,
        boolean lavaWalker,
        boolean lavaSwimSpeed,
        boolean ghastHoverGlide,
        boolean slimeBounce,
        boolean projectileDeflection,
        boolean repelSpiders,
        boolean repelCreepers,
        boolean repelIllagers,
        boolean repelPhantoms,
        boolean needsNearbyMobsAlways,
        boolean needsNearbyMobsSurvival
) {
    public static final TraitBehaviorIndex EMPTY = new TraitBehaviorIndex(
            Set.of(),
            Set.of(),
            Set.of(),
            Set.of(),
            Set.of(),
            List.of(),
            PhobiaRule.NONE,
            false, false, false, false, false, false, false,
            false, false, false, false,
            false, false
    );

    public static TraitBehaviorIndex build(PlayerTraitProfile profile, boolean morphed, TraitRegistry registry) {
        return build(
                profile,
                morphed
                        ? new MorphTraitInheritance.MorphContext.Morphed("", false)
                        : MorphTraitInheritance.MorphContext.Unmorphed.INSTANCE,
                registry
        );
    }

    public static TraitBehaviorIndex build(
            PlayerTraitProfile profile,
            MorphTraitInheritance.MorphContext morph,
            TraitRegistry registry
    ) {
        Set<Identifier> active = Set.copyOf(MorphTraitInheritance.resolveEffectiveTraits(profile, morph));
        if (active.isEmpty()) {
            return EMPTY;
        }
        Set<String> passive = new HashSet<>();
        Set<String> social = new HashSet<>();
        Set<String> damage = new HashSet<>();
        Set<String> activeAbilities = new HashSet<>();
        List<TraitBehavior.DamageModifierBehavior> dmgMods = new ArrayList<>();

        for (Identifier traitId : active) {
            Optional<TraitDefinition> defOpt = registry.getTrait(traitId);
            if (defOpt.isEmpty()) {
                continue;
            }
            for (TraitBehavior behavior : defOpt.get().behaviors()) {
                if (behavior instanceof TraitBehavior.PassiveTickBehavior p) {
                    passive.add(p.kind());
                } else if (behavior instanceof TraitBehavior.SocialReactionBehavior s) {
                    social.add(s.kind());
                } else if (behavior instanceof TraitBehavior.DamageModifierBehavior d) {
                    damage.add(d.kind());
                    dmgMods.add(d);
                } else if (behavior instanceof TraitBehavior.ActiveAbilityBehavior a) {
                    activeAbilities.add(a.kind());
                }
            }
        }

        Set<String> frozenPassive = Set.copyOf(passive);
        Set<String> frozenSocial = Set.copyOf(social);
        Set<String> frozenDamage = Set.copyOf(damage);
        Set<String> frozenActive = Set.copyOf(activeAbilities);
        List<TraitBehavior.DamageModifierBehavior> frozenDmgMods = List.copyOf(dmgMods);
        PhobiaRule phobia = TraitEcologyRules.phobiaRuleFor(frozenSocial);

        boolean repelSpiders = frozenSocial.contains("spider_repellent");
        boolean repelCreepers = frozenSocial.contains("creeper_repellent");
        boolean repelIllagers = frozenSocial.contains("illager_repellent") || active.contains(BuiltInTraits.ILLAGER_REPELLENT);
        boolean repelPhantoms = frozenSocial.contains("phantom_repellent") || active.contains(BuiltInTraits.PHANTOM_REPELLENT);

        boolean needsAlways = frozenSocial.contains("hostile_neutrality") || frozenSocial.contains("polar_bear_kinship");
        boolean needsSurvival = needsAlways
                || frozenSocial.contains("piglin_rivalry")
                || frozenSocial.contains("wither_rivalry")
                || frozenSocial.contains("enderman_hostility");

        return new TraitBehaviorIndex(
                active,
                frozenPassive,
                frozenSocial,
                frozenDamage,
                frozenActive,
                frozenDmgMods,
                phobia,
                frozenPassive.contains("wall_climb"),
                frozenPassive.contains("heavy_sink") || frozenDamage.contains("heavy_sink"),
                frozenPassive.contains("lava_walker"),
                frozenPassive.contains("lava_swim_speed"),
                frozenPassive.contains("ghast_hover_glide"),
                frozenPassive.contains("slime_bounce"),
                frozenPassive.contains("projectile_deflection"),
                repelSpiders,
                repelCreepers,
                repelIllagers,
                repelPhantoms,
                needsAlways,
                needsSurvival
        );
    }

    public boolean hasAnyRepellent() {
        return repelSpiders || repelCreepers || repelIllagers || repelPhantoms;
    }

    public boolean needsNearbyMobs(boolean survival) {
        return survival ? needsNearbyMobsSurvival : needsNearbyMobsAlways;
    }
}

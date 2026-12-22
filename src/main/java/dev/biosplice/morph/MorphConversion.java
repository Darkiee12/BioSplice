package dev.biosplice.morph;

import net.minecraft.resources.Identifier;

import java.util.Objects;
import java.util.Set;

public final class MorphConversion {
    public static final int POWDER_SNOW_CONVERT_TICKS = 300;
    public static final int PIGLIN_ZOMBIFY_TICKS = 300;
    public static final int UNDERWATER_CONVERT_TICKS = 300;
    private static final Set<String> ZOMBIE_INFECTORS = Set.of(
            "zombie", "husk", "drowned", "zombie_villager", "zombified_piglin"
    );

    private MorphConversion() {}

    public enum ConversionCause {
        LIGHTNING,
        POWDER_SNOW,
        NON_PIGLIN_SAFE_DIMENSION,
        SUBMERGED_IN_WATER,
        ZOMBIE_INFECTION
    }

    public sealed interface ConversionOutcome
            permits ConversionOutcome.None,
                    ConversionOutcome.ChargeCreeper,
                    ConversionOutcome.DeoxidizeCopperGolem,
                    ConversionOutcome.MorphToSpecies {

        record None() implements ConversionOutcome {}

        record ChargeCreeper() implements ConversionOutcome {}

        record DeoxidizeCopperGolem() implements ConversionOutcome {}

        record MorphToSpecies(Identifier targetMobId, ConversionCause cause) implements ConversionOutcome {
            public MorphToSpecies {
                Objects.requireNonNull(targetMobId, "targetMobId");
                Objects.requireNonNull(cause, "cause");
            }
        }
    }

    public static ConversionOutcome resolveLightning(String mobPath) {
        if (mobPath.isEmpty()) {
            return new ConversionOutcome.None();
        }
        return switch (mobPath) {
            case "creeper" -> new ConversionOutcome.ChargeCreeper();
            case "copper_golem" -> new ConversionOutcome.DeoxidizeCopperGolem();
            case "villager" -> new ConversionOutcome.MorphToSpecies(
                    Identifier.withDefaultNamespace("witch"), ConversionCause.LIGHTNING
            );
            case "pig" -> new ConversionOutcome.MorphToSpecies(
                    Identifier.withDefaultNamespace("zombified_piglin"), ConversionCause.LIGHTNING
            );
            default -> new ConversionOutcome.None();
        };
    }

    public static ConversionOutcome resolvePowderSnowFreeze(String mobPath, int freezeConvertTicks) {
        if ("skeleton".equals(mobPath) && freezeConvertTicks >= POWDER_SNOW_CONVERT_TICKS) {
            return new ConversionOutcome.MorphToSpecies(
                    Identifier.withDefaultNamespace("stray"), ConversionCause.POWDER_SNOW
            );
        }
        return new ConversionOutcome.None();
    }

    public static ConversionOutcome resolveDimensionZombification(
            String mobPath,
            boolean piglinSafeDimension,
            int zombifyTicks
    ) {
        if (piglinSafeDimension || zombifyTicks < PIGLIN_ZOMBIFY_TICKS) {
            return new ConversionOutcome.None();
        }
        return switch (mobPath) {
            case "piglin", "piglin_brute" -> new ConversionOutcome.MorphToSpecies(
                    Identifier.withDefaultNamespace("zombified_piglin"), ConversionCause.NON_PIGLIN_SAFE_DIMENSION
            );
            case "hoglin" -> new ConversionOutcome.MorphToSpecies(
                    Identifier.withDefaultNamespace("zoglin"), ConversionCause.NON_PIGLIN_SAFE_DIMENSION
            );
            default -> new ConversionOutcome.None();
        };
    }

    public static ConversionOutcome resolveUnderwaterConversion(String mobPath, int submergedTicks) {
        if (submergedTicks < UNDERWATER_CONVERT_TICKS) {
            return new ConversionOutcome.None();
        }
        return switch (mobPath) {
            case "zombie" -> new ConversionOutcome.MorphToSpecies(
                    Identifier.withDefaultNamespace("drowned"), ConversionCause.SUBMERGED_IN_WATER
            );
            case "husk" -> new ConversionOutcome.MorphToSpecies(
                    Identifier.withDefaultNamespace("zombie"), ConversionCause.SUBMERGED_IN_WATER
            );
            default -> new ConversionOutcome.None();
        };
    }

    public static ConversionOutcome resolveZombieInfection(String victimMobPath, String killerMobPath) {
        if ("villager".equals(victimMobPath) && ZOMBIE_INFECTORS.contains(killerMobPath)) {
            return new ConversionOutcome.MorphToSpecies(
                    Identifier.withDefaultNamespace("zombie_villager"), ConversionCause.ZOMBIE_INFECTION
            );
        }
        return new ConversionOutcome.None();
    }
}

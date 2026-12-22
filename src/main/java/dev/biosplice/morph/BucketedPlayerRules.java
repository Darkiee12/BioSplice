package dev.biosplice.morph;

import java.util.Locale;

public final class BucketedPlayerRules {
    public static final int DESPAWN_LIFETIME_TICKS = ArmorStandRules.DESPAWN_LIFETIME_TICKS;
    public static final int DESPAWN_WINDOW_MARGIN_TICKS = 40;

    public enum RequiredContainer {
        WATER_BUCKET,
        EMPTY_BUCKET
    }

    public enum BucketSpecies {
        AXOLOTL("axolotl", "Axolotl", RequiredContainer.WATER_BUCKET, true),
        TADPOLE("tadpole", "Tadpole", RequiredContainer.WATER_BUCKET, true),
        COD("cod", "Cod", RequiredContainer.WATER_BUCKET, true),
        SALMON("salmon", "Salmon", RequiredContainer.WATER_BUCKET, true),
        PUFFERFISH("pufferfish", "Pufferfish", RequiredContainer.WATER_BUCKET, true),
        TROPICAL_FISH("tropical_fish", "Tropical Fish", RequiredContainer.WATER_BUCKET, true),
        SULFUR_CUBE("sulfur_cube", "Sulfur Cube", RequiredContainer.EMPTY_BUCKET, false);

        private final String mobPath;
        private final String displayName;
        private final RequiredContainer requiredContainer;
        private final boolean aquatic;

        BucketSpecies(String mobPath, String displayName, RequiredContainer requiredContainer, boolean aquatic) {
            this.mobPath = mobPath;
            this.displayName = displayName;
            this.requiredContainer = requiredContainer;
            this.aquatic = aquatic;
        }

        public String mobPath() {
            return mobPath;
        }

        public String displayName() {
            return displayName;
        }

        public RequiredContainer requiredContainer() {
            return requiredContainer;
        }

        public boolean isAquatic() {
            return aquatic;
        }
    }

    public sealed interface SpeciesLookup permits SpeciesLookup.Unsupported, SpeciesLookup.Supported {
        enum Unsupported implements SpeciesLookup { INSTANCE }
        record Supported(BucketSpecies species) implements SpeciesLookup {}
    }

    public sealed interface ScoopDecision permits ScoopDecision.Ignored, ScoopDecision.Scoop {
        enum Ignored implements ScoopDecision { INSTANCE }
        record Scoop(BucketSpecies species) implements ScoopDecision {}
    }

    public sealed interface ReleaseValidation permits
            ReleaseValidation.Allowed,
            ReleaseValidation.StaleCopy,
            ReleaseValidation.SubjectOffline,
            ReleaseValidation.BlockedSpace {
        enum Allowed implements ReleaseValidation { INSTANCE }
        enum StaleCopy implements ReleaseValidation { INSTANCE }
        enum SubjectOffline implements ReleaseValidation { INSTANCE }
        enum BlockedSpace implements ReleaseValidation { INSTANCE }
    }

    private BucketedPlayerRules() {}

    public static SpeciesLookup lookupSpecies(String mobPath) {
        if (mobPath.isBlank()) {
            return SpeciesLookup.Unsupported.INSTANCE;
        }
        String normalized = mobPath.toLowerCase(Locale.ROOT);
        for (BucketSpecies species : BucketSpecies.values()) {
            if (species.mobPath().equals(normalized)) {
                return new SpeciesLookup.Supported(species);
            }
        }
        return SpeciesLookup.Unsupported.INSTANCE;
    }

    public static String displayLabelFor(String mobPath) {
        return switch (lookupSpecies(mobPath)) {
            case SpeciesLookup.Supported(BucketSpecies species) -> species.displayName();
            case SpeciesLookup.Unsupported _ -> "Bucket";
        };
    }

    public static ScoopDecision evaluateScoop(
            String targetMobPath,
            boolean targetAlreadyBucketed,
            boolean holdingWaterBucket,
            boolean holdingEmptyBucket
    ) {
        if (targetAlreadyBucketed) {
            return ScoopDecision.Ignored.INSTANCE;
        }
        if (!(lookupSpecies(targetMobPath) instanceof SpeciesLookup.Supported(BucketSpecies species))) {
            return ScoopDecision.Ignored.INSTANCE;
        }
        boolean containerMatches = switch (species.requiredContainer()) {
            case WATER_BUCKET -> holdingWaterBucket;
            case EMPTY_BUCKET -> holdingEmptyBucket;
        };
        return containerMatches ? new ScoopDecision.Scoop(species) : ScoopDecision.Ignored.INSTANCE;
    }

    public static ReleaseValidation evaluateRelease(
            boolean subjectOnline,
            boolean subjectIsBucketableMorph,
            boolean hasActiveBucket,
            boolean instanceMatches,
            boolean spaceClear
    ) {
        if (!hasActiveBucket || !instanceMatches) {
            return ReleaseValidation.StaleCopy.INSTANCE;
        }
        if (!subjectOnline) {
            return ReleaseValidation.SubjectOffline.INSTANCE;
        }
        if (!subjectIsBucketableMorph) {
            return ReleaseValidation.StaleCopy.INSTANCE;
        }
        if (!spaceClear) {
            return ReleaseValidation.BlockedSpace.INSTANCE;
        }
        return ReleaseValidation.Allowed.INSTANCE;
    }

    public static boolean isDespawnDeath(int groundAgeTicks) {
        return groundAgeTicks >= DESPAWN_LIFETIME_TICKS - DESPAWN_WINDOW_MARGIN_TICKS;
    }
}

package dev.biosplice.morph;

public record SpeciesFeatureProfile(boolean hasBodyFeatures, boolean hasHeadFeatures) {
    public static final SpeciesFeatureProfile ALL = new SpeciesFeatureProfile(true, true);
    public static final SpeciesFeatureProfile NONE = new SpeciesFeatureProfile(false, false);

    public static SpeciesFeatureProfile forSpecies(String speciesIdOrPath) {
        if (speciesIdOrPath == null || speciesIdOrPath.isBlank()) {
            return NONE;
        }
        int colon = speciesIdOrPath.indexOf(':');
        String path = colon >= 0 ? speciesIdOrPath.substring(colon + 1) : speciesIdOrPath;
        return new SpeciesFeatureProfile(
                MorphProportionMath.hasBodyFeaturesForSpecies(path),
                MorphProportionMath.hasHeadFeaturesForSpecies(path)
        );
    }
}

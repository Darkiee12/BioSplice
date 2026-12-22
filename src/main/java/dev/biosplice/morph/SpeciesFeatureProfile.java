package dev.biosplice.morph;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.NullMarked;

@NullMarked
public record SpeciesFeatureProfile(
        boolean hasBodyFeatures,
        boolean hasHeadFeatures,
        boolean limbless,
        boolean fusedBody
) {
    public static final SpeciesFeatureProfile ALL = new SpeciesFeatureProfile(true, true, false, false);
    public static final SpeciesFeatureProfile NONE = new SpeciesFeatureProfile(false, false, false, false);

    public SpeciesFeatureProfile(boolean hasBodyFeatures, boolean hasHeadFeatures) {
        this(hasBodyFeatures, hasHeadFeatures, false, false);
    }

    public SpeciesFeatureProfile(boolean hasBodyFeatures, boolean hasHeadFeatures, boolean limbless) {
        this(hasBodyFeatures, hasHeadFeatures, limbless, false);
    }

    public List<TransformStage> stagePlan() {
        List<TransformStage> plan = new ArrayList<>(8);
        plan.add(TransformStage.LOCKING);
        plan.add(TransformStage.SCALE);
        plan.add(TransformStage.LIMBS);
        plan.add(TransformStage.TORSO);
        if (fusedBody) {
            plan.add(TransformStage.HEAD);
            if (hasBodyFeatures) {
                plan.add(TransformStage.BODY_FEATURES);
            }
        } else {
            if (hasBodyFeatures) {
                plan.add(TransformStage.BODY_FEATURES);
            }
            plan.add(TransformStage.HEAD);
        }
        if (hasHeadFeatures) {
            plan.add(TransformStage.HEAD_FEATURES);
        }
        plan.add(TransformStage.FINALIZE);
        return List.copyOf(plan);
    }

    public static SpeciesFeatureProfile forSpecies(String speciesIdOrPath) {
        if (speciesIdOrPath.isBlank()) {
            return NONE;
        }
        int colon = speciesIdOrPath.indexOf(':');
        String path = colon >= 0 ? speciesIdOrPath.substring(colon + 1) : speciesIdOrPath;
        return new SpeciesFeatureProfile(
                MorphProportionMath.hasBodyFeaturesForSpecies(path),
                MorphProportionMath.hasHeadFeaturesForSpecies(path),
                MorphProportionMath.isLimblessSpecies(path),
                MorphProportionMath.isFusedBodySpecies(path)
        );
    }
}

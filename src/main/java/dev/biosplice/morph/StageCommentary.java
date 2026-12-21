package dev.biosplice.morph;

import java.util.Objects;

import org.jspecify.annotations.NullMarked;

@NullMarked
public sealed interface StageCommentary permits StageCommentary.None, StageCommentary.Line {
    None NONE = new None();

    float SHRINK_THRESHOLD = 0.85f;
    float GROW_THRESHOLD = 1.15f;
    float SCALE_SHRINK_THRESHOLD = 0.90f;
    float SCALE_GROW_THRESHOLD = 1.10f;
    int MIN_SPLIT_STAGE_TICKS = 80;
    String CHAT_PREFIX = "[Pod]: ";

    record None() implements StageCommentary {}

    record Line(String key, String text) implements StageCommentary {
        public Line {
            if (key == null || key.isBlank()) {
                throw new IllegalArgumentException("key must not be blank");
            }
            if (text == null || text.isBlank()) {
                throw new IllegalArgumentException("text must not be blank");
            }
        }
    }

    sealed interface SubjectProportions permits
            SubjectProportions.HumanBaseline,
            SubjectProportions.Unmeasured,
            SubjectProportions.Measured {
        HumanBaseline HUMAN = new HumanBaseline();
        Unmeasured UNMEASURED = new Unmeasured();

        record HumanBaseline() implements SubjectProportions {}

        record Unmeasured() implements SubjectProportions {}

        record Measured(MorphProportionMath.TargetProportions props) implements SubjectProportions {
            public Measured {
                if (props == null || !props.valid()) {
                    throw new IllegalArgumentException("Measured SubjectProportions requires valid TargetProportions");
                }
            }
        }

        static SubjectProportions fromMeasured(MorphProportionMath.TargetProportions props) {
            return (props != null && props.valid()) ? new Measured(props) : UNMEASURED;
        }
    }

    record FeatureProfile(
            boolean hasWings,
            boolean hasTail,
            boolean hasHeadAppendages,
            boolean hasExtraLimbs
    ) {
        public static final FeatureProfile NONE = new FeatureProfile(false, false, false, false);

        public static FeatureProfile from(SubjectProportions proportions, boolean forceWings) {
            Objects.requireNonNull(proportions, "proportions must not be null");
            return switch (proportions) {
                case SubjectProportions.HumanBaseline _, SubjectProportions.Unmeasured _ ->
                        forceWings ? new FeatureProfile(true, false, false, false) : NONE;
                case SubjectProportions.Measured(var p) -> new FeatureProfile(
                        p.hasWingParts() || forceWings,
                        p.hasTailParts(),
                        p.hasHeadAppendages(),
                        p.hasExtraLimbs()
                );
            };
        }
    }

    enum BodyPartMetric {
        ARMS,
        LEGS,
        TORSO,
        HEAD;

        boolean presentIn(MorphProportionMath.TargetProportions p) {
            return switch (this) {
                case ARMS -> p.hasArmOrWingParts();
                case LEGS -> p.hasLegParts();
                case TORSO -> p.hasTorsoParts();
                case HEAD -> p.hasHeadParts();
            };
        }

        float magnitudeOf(MorphProportionMath.TargetProportions p) {
            return switch (this) {
                case ARMS -> geomMean(p.armX(), p.armY(), p.armZ());
                case LEGS -> geomMean(p.legX(), p.legY(), p.legZ());
                case TORSO -> geomMean(p.torsoX(), p.torsoY(), p.torsoZ());
                case HEAD -> geomMean(p.headX(), p.headY(), p.headZ());
            };
        }
    }

    record TransitionSnapshot(
            TransformStage stage,
            MorphPhase phase,
            float stageProgress,
            int estimatedStageTicks,
            String subjectName,
            float targetScaleRatio,
            MorphTopology targetTopology,
            SubjectProportions sourceProps,
            SubjectProportions targetProps,
            FeatureProfile sourceFeatures,
            FeatureProfile targetFeatures
    ) {
        public TransitionSnapshot {
            stage = stage != null ? stage : TransformStage.IDLE;
            phase = phase != null ? phase : MorphPhase.IDLE;
            stageProgress = Float.isFinite(stageProgress) ? Math.max(0.0f, Math.min(1.0f, stageProgress)) : 0.0f;
            estimatedStageTicks = Math.max(0, estimatedStageTicks);
            subjectName = (subjectName == null || subjectName.isBlank()) ? "Subject" : subjectName.trim();
            targetScaleRatio = Float.isFinite(targetScaleRatio) && targetScaleRatio > 0.0f ? targetScaleRatio : 1.0f;
            targetTopology = targetTopology != null ? targetTopology : MorphTopology.STANDARD_BIPED;
            Objects.requireNonNull(sourceProps, "sourceProps must not be null");
            Objects.requireNonNull(targetProps, "targetProps must not be null");
            Objects.requireNonNull(sourceFeatures, "sourceFeatures must not be null");
            Objects.requireNonNull(targetFeatures, "targetFeatures must not be null");
        }
    }

    static StageCommentary resolve(TransitionSnapshot s) {
        if (s == null || s.stage() == TransformStage.IDLE || s.phase() == MorphPhase.IDLE || s.phase() == MorphPhase.MORPHED || s.phase() == MorphPhase.FAILED) {
            return NONE;
        }
        String subject = s.subjectName();
        boolean allowSplit = s.estimatedStageTicks() >= MIN_SPLIT_STAGE_TICKS;
        boolean secondHalf = allowSplit && s.stageProgress() >= 0.50f;
        MorphTopology topology = s.targetTopology();

        return switch (s.stage()) {
            case IDLE -> NONE;
            case LOCKING -> secondHalf
                    ? line("LOCKING:PRESSURIZE", "Pressurizing chamber around " + subject)
                    : line("LOCKING:RESTRAINTS", "Locking restraints on " + subject);
            case SCALE -> {
                if (s.targetScaleRatio() < SCALE_SHRINK_THRESHOLD) {
                    yield line("SCALE:SHRINK", "Shrinking " + subject);
                }
                if (s.targetScaleRatio() > SCALE_GROW_THRESHOLD) {
                    yield line("SCALE:GROW", "Enlarging " + subject);
                }
                yield line("SCALE:CALIBRATE", "Calibrating frame of " + subject);
            }
            case LIMBS -> resolveLimbs(s, subject, topology, allowSplit, secondHalf);
            case TORSO -> resolveTorso(s, subject, topology);
            case BODY_FEATURES -> resolveBodyFeatures(s, subject, allowSplit, secondHalf);
            case HEAD -> resolveHead(s, subject, topology, secondHalf);
            case HEAD_FEATURES -> resolveHeadFeatures(s, subject);
            case FINALIZE -> s.phase() == MorphPhase.STABILIZING
                    ? line("FINALIZE:PURGE", "Purging chamber around " + subject)
                    : line("FINALIZE:STABILIZE", "Stabilizing neural link for " + subject);
        };
    }

    private static StageCommentary resolveLimbs(
            TransitionSnapshot s,
            String subject,
            MorphTopology topology,
            boolean allowSplit,
            boolean secondHalf
    ) {
        if (!allowSplit && topology.limbLayout() == MorphTopology.LimbLayout.LIMBLESS) {
            return line("LIMBS:DEFORM_ALL", "Deforming the limbs of " + subject);
        }
        if (!secondHalf) {
            return switch (topology.limbLayout()) {
                case LIMBLESS, LEGS_ONLY -> line("LIMBS:ABSORB_ARMS", "Absorbing the arms of " + subject);
                case QUADRUPED_LIMBS -> line("LIMBS:FORELIMBS", "Reshaping the forelimbs of " + subject);
                case BIPED_LIMBS, ARMS_ONLY -> {
                    float ratio = partScaleRatio(s.sourceProps(), s.targetProps(), BodyPartMetric.ARMS);
                    if (ratio < SHRINK_THRESHOLD) {
                        yield line("LIMBS:SHRINK_ARMS", "Shrinking the arms of " + subject);
                    }
                    if (ratio > GROW_THRESHOLD) {
                        yield line("LIMBS:EXTEND_ARMS", "Extending the arms of " + subject);
                    }
                    yield line("LIMBS:RESTRUCTURE_ARMS", "Restructuring the arms of " + subject);
                }
            };
        }
        return switch (topology.limbLayout()) {
            case LIMBLESS, ARMS_ONLY -> line("LIMBS:DEFORM_LEGS", "Deforming the legs of " + subject);
            case QUADRUPED_LIMBS -> line("LIMBS:HINDLIMBS", "Reshaping the hindlimbs of " + subject);
            case BIPED_LIMBS, LEGS_ONLY -> {
                float ratio = partScaleRatio(s.sourceProps(), s.targetProps(), BodyPartMetric.LEGS);
                if (ratio < SHRINK_THRESHOLD) {
                    yield line("LIMBS:SHRINK_LEGS", "Shrinking the legs of " + subject);
                }
                if (ratio > GROW_THRESHOLD) {
                    yield line("LIMBS:LENGTHEN_LEGS", "Lengthening the legs of " + subject);
                }
                yield line("LIMBS:RESTRUCTURE_LEGS", "Restructuring the legs of " + subject);
            }
        };
    }

    private static StageCommentary resolveTorso(TransitionSnapshot s, String subject, MorphTopology topology) {
        if (topology.isProceduralCube()) {
            return line("TORSO:CONDENSE", "Condensing the torso of " + subject);
        }
        if (topology.isHorizontal()) {
            return line("TORSO:SPINE", "Realigning the spine of " + subject);
        }
        float ratio = partScaleRatio(s.sourceProps(), s.targetProps(), BodyPartMetric.TORSO);
        if (ratio < SHRINK_THRESHOLD) {
            return line("TORSO:COMPRESS", "Compressing the torso of " + subject);
        }
        if (ratio > GROW_THRESHOLD) {
            return line("TORSO:EXPAND", "Expanding the torso of " + subject);
        }
        return line("TORSO:RESHAPE", "Reshaping the torso of " + subject);
    }

    private static StageCommentary resolveBodyFeatures(
            TransitionSnapshot s,
            String subject,
            boolean allowSplit,
            boolean secondHalf
    ) {
        FeatureProfile src = s.sourceFeatures();
        FeatureProfile dst = s.targetFeatures();
        boolean wingsChange = src.hasWings() != dst.hasWings() || dst.hasWings();
        boolean tailChange = src.hasTail() != dst.hasTail() || dst.hasTail();

        if (wingsChange && tailChange) {
            if (!secondHalf || !allowSplit) {
                return wingCue(src.hasWings(), dst.hasWings(), subject);
            }
            return tailCue(src.hasTail(), dst.hasTail(), subject);
        }
        if (wingsChange) {
            return wingCue(src.hasWings(), dst.hasWings(), subject);
        }
        if (tailChange) {
            return tailCue(src.hasTail(), dst.hasTail(), subject);
        }
        if (src.hasExtraLimbs() || dst.hasExtraLimbs()) {
            return extraLimbsCue(src.hasExtraLimbs(), dst.hasExtraLimbs(), subject);
        }
        return line("BODY_FEATURES:GENERIC", "Forming body features on " + subject);
    }

    private static StageCommentary extraLimbsCue(boolean src, boolean dst, String subject) {
        if (!src && dst) {
            return line("BODY_FEATURES:GROW_EXTRA_LIMBS", "Growing extra limbs on " + subject);
        }
        if (src && !dst) {
            return line("BODY_FEATURES:RETRACT_EXTRA_LIMBS", "Retracting extra limbs of " + subject);
        }
        return line("BODY_FEATURES:RESHAPE_EXTRA_LIMBS", "Reshaping extra limbs of " + subject);
    }

    private static StageCommentary wingCue(boolean src, boolean dst, String subject) {
        if (!src && dst) {
            return line("BODY_FEATURES:GROW_WINGS", "Growing wings on " + subject);
        }
        if (src && !dst) {
            return line("BODY_FEATURES:RETRACT_WINGS", "Retracting the wings of " + subject);
        }
        return line("BODY_FEATURES:RESHAPE_WINGS", "Reshaping the wings of " + subject);
    }

    private static StageCommentary tailCue(boolean src, boolean dst, String subject) {
        if (!src && dst) {
            return line("BODY_FEATURES:GROW_TAIL", "Growing tail on " + subject);
        }
        if (src && !dst) {
            return line("BODY_FEATURES:ABSORB_TAIL", "Absorbing the tail of " + subject);
        }
        return line("BODY_FEATURES:RESHAPE_TAIL", "Reshaping the tail of " + subject);
    }

    private static StageCommentary resolveHead(
            TransitionSnapshot s,
            String subject,
            MorphTopology topology,
            boolean secondHalf
    ) {
        if (topology.isFusedHead()) {
            return secondHalf
                    ? line("HEAD:FUSE_CRANIUM", "Fusing the cranium of " + subject)
                    : line("HEAD:DEFORM", "Deforming the head of " + subject);
        }
        float ratio = partScaleRatio(s.sourceProps(), s.targetProps(), BodyPartMetric.HEAD);
        if (ratio < SHRINK_THRESHOLD) {
            return line("HEAD:SHRINK", "Shrinking the head of " + subject);
        }
        if (ratio > GROW_THRESHOLD) {
            return line("HEAD:EXPAND", "Expanding the head of " + subject);
        }
        return line("HEAD:REMAP", "Remapping the head of " + subject);
    }

    private static StageCommentary resolveHeadFeatures(TransitionSnapshot s, String subject) {
        boolean src = s.sourceFeatures().hasHeadAppendages();
        boolean dst = s.targetFeatures().hasHeadAppendages();
        if (!src && dst) {
            return line("HEAD_FEATURES:GROW", "Growing head features on " + subject);
        }
        if (src && !dst) {
            return line("HEAD_FEATURES:RETRACT", "Retracting head features of " + subject);
        }
        return line("HEAD_FEATURES:SHAPE", "Shaping facial features of " + subject);
    }

    private static Line line(String key, String message) {
        return new Line(key, CHAT_PREFIX + message);
    }

    private static float partScaleRatio(
            SubjectProportions src,
            SubjectProportions dst,
            BodyPartMetric metric
    ) {
        return switch (dst) {
            case SubjectProportions.HumanBaseline _, SubjectProportions.Unmeasured _ -> 1.0f;
            case SubjectProportions.Measured(var d) -> {
                if (!metric.presentIn(d)) {
                    yield 1.0f;
                }
                float dstMag = metric.magnitudeOf(d);
                float srcMag = switch (src) {
                    case SubjectProportions.HumanBaseline _, SubjectProportions.Unmeasured _ -> 1.0f;
                    case SubjectProportions.Measured(var s) -> metric.presentIn(s) ? metric.magnitudeOf(s) : 1.0f;
                };
                yield safeRatio(dstMag, srcMag);
            }
        };
    }

    private static float geomMean(float x, float y, float z) {
        float sx = Float.isFinite(x) && x > 0.01f ? x : 1.0f;
        float sy = Float.isFinite(y) && y > 0.01f ? y : 1.0f;
        float sz = Float.isFinite(z) && z > 0.01f ? z : 1.0f;
        return (float) Math.cbrt((double) sx * sy * sz);
    }

    private static float safeRatio(float num, float den) {
        if (!Float.isFinite(num) || !Float.isFinite(den) || den <= 0.01f) {
            return 1.0f;
        }
        return num / den;
    }
}

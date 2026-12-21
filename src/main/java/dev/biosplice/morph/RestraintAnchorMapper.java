package dev.biosplice.morph;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import org.jspecify.annotations.NullMarked;

@NullMarked
public interface RestraintAnchorMapper {

    record AnchorPose(float x, float y, float z, float cuffHalf, RestraintRigKinematics.CuffOrientation orientation) {
        public AnchorPose {
            Objects.requireNonNull(orientation, "orientation must not be null");
        }

        public AnchorPose(float x, float y, float z, float cuffHalf, boolean verticalCuff) {
            this(x, y, z, cuffHalf, verticalCuff
                    ? RestraintRigKinematics.CuffOrientation.HORIZONTAL_X
                    : RestraintRigKinematics.CuffOrientation.VERTICAL_Y);
        }

        public boolean verticalCuff() {
            return orientation.axis() == RestraintRigKinematics.CuffAxis.HORIZONTAL_X;
        }

        public AnchorPose lerpTo(AnchorPose target, float t) {
            Objects.requireNonNull(target, "target must not be null");
            if (t <= 0.0f) {
                return this;
            }
            if (t >= 1.0f) {
                return target;
            }
            return new AnchorPose(
                    x + (target.x - x) * t,
                    y + (target.y - y) * t,
                    z + (target.z - z) * t,
                    cuffHalf + (target.cuffHalf - cuffHalf) * t,
                    orientation.lerpTo(target.orientation, t)
            );
        }

        public AnchorPose scaled(float modelBottomY, MorphProportionMath.ModelNormalization norm) {
            Objects.requireNonNull(norm, "norm must not be null");
            float normScale = norm.normScale();
            float ux = x * normScale;
            float uy = norm.mapY(y, modelBottomY);
            float uz = z * normScale;
            float cuff = Math.max(0.022f, Math.min(0.26f, cuffHalf * normScale));
            return new AnchorPose(ux, uy, uz, cuff, orientation);
        }
    }

    record AnchorSet(
            AnchorPose rightUpper,
            AnchorPose leftUpper,
            AnchorPose rightLower,
            AnchorPose leftLower
    ) {
        public AnchorSet {
            Objects.requireNonNull(rightUpper, "rightUpper must not be null");
            Objects.requireNonNull(leftUpper, "leftUpper must not be null");
            Objects.requireNonNull(rightLower, "rightLower must not be null");
            Objects.requireNonNull(leftLower, "leftLower must not be null");
        }
    }

    sealed interface AnchorSlot permits AnchorSlot.Absent, AnchorSlot.Anchored {
        Absent ABSENT = new Absent();

        record Absent() implements AnchorSlot {}

        record Anchored(AnchorPose pose) implements AnchorSlot {
            public Anchored {
                Objects.requireNonNull(pose, "pose must not be null");
            }
        }

        default boolean isAnchored() {
            return this instanceof Anchored;
        }

        default AnchorSlot scaled(float modelBottomY, MorphProportionMath.ModelNormalization norm) {
            return switch (this) {
                case Absent _ -> ABSENT;
                case Anchored(var pose) -> new Anchored(pose.scaled(modelBottomY, norm));
            };
        }

        default AnchorPose trackFrom(AnchorPose playerPose, boolean trackEnabled, float trackT) {
            return switch (this) {
                case Absent _ -> playerPose;
                case Anchored(var target) -> trackEnabled ? playerPose.lerpTo(target, trackT) : playerPose;
            };
        }
    }

    sealed interface TargetLimbLayout permits TargetLimbLayout.Unmeasured, TargetLimbLayout.Measured {
        Unmeasured EMPTY = new Unmeasured();

        record Unmeasured() implements TargetLimbLayout {}

        record Measured(
                AnchorSlot rightUpper,
                AnchorSlot leftUpper,
                AnchorSlot rightLower,
                AnchorSlot leftLower
        ) implements TargetLimbLayout {
            public Measured {
                Objects.requireNonNull(rightUpper, "rightUpper must not be null");
                Objects.requireNonNull(leftUpper, "leftUpper must not be null");
                Objects.requireNonNull(rightLower, "rightLower must not be null");
                Objects.requireNonNull(leftLower, "leftLower must not be null");
                if (!rightUpper.isAnchored() && !leftUpper.isAnchored() && !rightLower.isAnchored() && !leftLower.isAnchored()) {
                    throw new IllegalArgumentException("Measured TargetLimbLayout requires at least one anchored slot");
                }
            }
        }

        default boolean valid() {
            return this instanceof Measured;
        }

        default TargetLimbLayout scaledToUpright(float modelBottomY, float modelHeight, float babyMul) {
            return scaledToUpright(modelBottomY, MorphProportionMath.ModelNormalization.forStanding(modelHeight, babyMul));
        }

        default TargetLimbLayout scaledToUpright(float modelBottomY, MorphProportionMath.ModelNormalization norm) {
            Objects.requireNonNull(norm, "norm must not be null");
            return switch (this) {
                case Unmeasured _ -> EMPTY;
                case Measured(var ru, var lu, var rl, var ll) -> new Measured(
                        ru.scaled(modelBottomY, norm),
                        lu.scaled(modelBottomY, norm),
                        rl.scaled(modelBottomY, norm),
                        ll.scaled(modelBottomY, norm)
                );
            };
        }
    }

    sealed interface LimbBoundsSlot permits LimbBoundsSlot.Missing, LimbBoundsSlot.Found {
        Missing MISSING = new Missing();

        record Missing() implements LimbBoundsSlot {}

        record Found(MorphProportionMath.PartBounds bounds) implements LimbBoundsSlot {
            public Found {
                if (bounds == null || !bounds.isValid()) {
                    throw new IllegalArgumentException("Found LimbBoundsSlot requires valid PartBounds");
                }
            }
        }

        default boolean isFound() {
            return this instanceof Found;
        }

        default LimbBoundsSlot pickLargerVolume(MorphProportionMath.PartBounds candidate) {
            return switch (this) {
                case Missing _ -> new Found(candidate);
                case Found(var current) -> candidate.volume() > current.volume() ? new Found(candidate) : this;
            };
        }

        default LimbBoundsSlot pickMoreNegativeX(MorphProportionMath.PartBounds candidate) {
            return switch (this) {
                case Missing _ -> new Found(candidate);
                case Found(var current) -> candidate.centerX() < current.centerX() ? new Found(candidate) : this;
            };
        }

        default LimbBoundsSlot pickMorePositiveX(MorphProportionMath.PartBounds candidate) {
            return switch (this) {
                case Missing _ -> new Found(candidate);
                case Found(var current) -> candidate.centerX() > current.centerX() ? new Found(candidate) : this;
            };
        }

        default LimbBoundsSlot pickMoreFrontZ(MorphProportionMath.PartBounds candidate) {
            return switch (this) {
                case Missing _ -> new Found(candidate);
                case Found(var current) -> candidate.centerZ() < current.centerZ() ? new Found(candidate) : this;
            };
        }

        default LimbBoundsSlot pickMoreHindZ(MorphProportionMath.PartBounds candidate) {
            return switch (this) {
                case Missing _ -> new Found(candidate);
                case Found(var current) -> candidate.centerZ() > current.centerZ() ? new Found(candidate) : this;
            };
        }
    }

    record LimbPair(LimbBoundsSlot right, LimbBoundsSlot left) {
        public static final LimbPair EMPTY = new LimbPair(LimbBoundsSlot.MISSING, LimbBoundsSlot.MISSING);

        public LimbPair {
            Objects.requireNonNull(right, "right must not be null");
            Objects.requireNonNull(left, "left must not be null");
        }

        public boolean isEmpty() {
            return !right.isFound() && !left.isFound();
        }

        public boolean isComplete() {
            return right.isFound() && left.isFound();
        }
    }

    record QuadrupedPairs(LimbPair front, LimbPair hind) {
        public QuadrupedPairs {
            Objects.requireNonNull(front, "front must not be null");
            Objects.requireNonNull(hind, "hind must not be null");
        }
    }

    boolean supports(String mobPath, RigAnatomy anatomy);

    AnchorSet resolve(AnchorSet playerAnchors, TargetLimbLayout targetLayout, BodySwapPlan swapPlan);

    RestraintAnchorMapper TARGET_MODEL_TRACKING = new TargetModelTrackingMapper();

    List<RestraintAnchorMapper> CUSTOM_MAPPERS = new CopyOnWriteArrayList<>();

    static void register(RestraintAnchorMapper mapper) {
        Objects.requireNonNull(mapper, "mapper must not be null");
        if (!CUSTOM_MAPPERS.contains(mapper)) {
            CUSTOM_MAPPERS.add(mapper);
        }
    }

    static void unregister(RestraintAnchorMapper mapper) {
        Objects.requireNonNull(mapper, "mapper must not be null");
        CUSTOM_MAPPERS.remove(mapper);
    }

    static AnchorSet resolveFor(
            String mobPath,
            AnchorSet playerAnchors,
            TargetLimbLayout targetLayout,
            BodySwapPlan swapPlan
    ) {
        Objects.requireNonNull(playerAnchors, "playerAnchors must not be null");
        Objects.requireNonNull(targetLayout, "targetLayout must not be null");
        Objects.requireNonNull(swapPlan, "swapPlan must not be null");
        String normPath = mobPath == null ? "" : mobPath.toLowerCase(Locale.ROOT);
        for (RestraintAnchorMapper custom : CUSTOM_MAPPERS) {
            if (custom.supports(normPath, swapPlan.anatomy())) {
                return custom.resolve(playerAnchors, targetLayout, swapPlan);
            }
        }
        return TARGET_MODEL_TRACKING.resolve(playerAnchors, targetLayout, swapPlan);
    }

    static TargetLimbLayout measureFromParts(
            Map<String, MorphProportionMath.PartBounds> armParts,
            Map<String, MorphProportionMath.PartBounds> legParts
    ) {
        return measureFromParts(armParts, legParts, ArmPoseArchetype.classify(armParts));
    }

    static TargetLimbLayout measureFromParts(
            Map<String, MorphProportionMath.PartBounds> armParts,
            Map<String, MorphProportionMath.PartBounds> legParts,
            ArmPoseArchetype armPose
    ) {
        Map<String, MorphProportionMath.PartBounds> safeArms = armParts != null ? armParts : Map.of();
        Map<String, MorphProportionMath.PartBounds> safeLegs = legParts != null ? legParts : Map.of();
        ArmPoseArchetype resolvedPose = armPose != null ? armPose : ArmPoseArchetype.classify(safeArms);
        LimbPair upperPair = pickLeftRightPair(safeArms);
        LimbPair lowerPair;
        if (upperPair.isEmpty() && safeLegs.size() >= 4) {
            QuadrupedPairs split = splitFrontAndHindPairs(safeLegs);
            upperPair = split.front();
            lowerPair = split.hind();
        } else {
            lowerPair = pickLeftRightPair(safeLegs);
        }
        AnchorSlot rightUpper = toRawAnchorSlot(upperPair.right(), true, resolvedPose);
        AnchorSlot leftUpper = toRawAnchorSlot(upperPair.left(), true, resolvedPose);
        AnchorSlot rightLower = toRawAnchorSlot(lowerPair.right(), false, resolvedPose);
        AnchorSlot leftLower = toRawAnchorSlot(lowerPair.left(), false, resolvedPose);
        if (!rightUpper.isAnchored() && !leftUpper.isAnchored() && !rightLower.isAnchored() && !leftLower.isAnchored()) {
            return TargetLimbLayout.EMPTY;
        }
        return new TargetLimbLayout.Measured(rightUpper, leftUpper, rightLower, leftLower);
    }

    private static LimbPair pickLeftRightPair(Map<String, MorphProportionMath.PartBounds> parts) {
        if (parts.isEmpty()) {
            return LimbPair.EMPTY;
        }
        LimbBoundsSlot right = LimbBoundsSlot.MISSING;
        LimbBoundsSlot left = LimbBoundsSlot.MISSING;
        for (Map.Entry<String, MorphProportionMath.PartBounds> entry : parts.entrySet()) {
            MorphProportionMath.PartBounds b = entry.getValue();
            if (b == null || !b.isValid()) {
                continue;
            }
            String key = entry.getKey() == null ? "" : entry.getKey().toLowerCase(Locale.ROOT);
            boolean namedRight = key.contains("right");
            boolean namedLeft = key.contains("left");
            if (namedRight && !namedLeft) {
                right = right.pickLargerVolume(b);
            } else if (namedLeft && !namedRight) {
                left = left.pickLargerVolume(b);
            }
        }
        if (!right.isFound() || !left.isFound()) {
            for (MorphProportionMath.PartBounds b : parts.values()) {
                if (b == null || !b.isValid()) {
                    continue;
                }
                if (b.centerX() < 0.0f) {
                    right = right.pickMoreNegativeX(b);
                } else {
                    left = left.pickMorePositiveX(b);
                }
            }
        }
        if (right.isFound() != left.isFound()) {
            MorphProportionMath.PartBounds single = switch (right) {
                case LimbBoundsSlot.Found(var b) -> b;
                case LimbBoundsSlot.Missing _ -> ((LimbBoundsSlot.Found) left).bounds();
            };
            if (single.minX() < -0.04f && single.maxX() > 0.04f && Math.abs(single.centerX()) < single.sizeX() * 0.20f) {
                float slice = Math.max(0.03f, single.sizeX() * 0.30f);
                right = new LimbBoundsSlot.Found(new MorphProportionMath.PartBounds(
                        single.minX(), single.minY(), single.minZ(),
                        Math.min(-0.01f, single.minX() + slice), single.maxY(), single.maxZ()
                ));
                left = new LimbBoundsSlot.Found(new MorphProportionMath.PartBounds(
                        Math.max(0.01f, single.maxX() - slice), single.minY(), single.minZ(),
                        single.maxX(), single.maxY(), single.maxZ()
                ));
            }
        }
        return new LimbPair(right, left);
    }

    private static QuadrupedPairs splitFrontAndHindPairs(Map<String, MorphProportionMath.PartBounds> legParts) {
        Map<String, MorphProportionMath.PartBounds> front = new HashMap<>();
        Map<String, MorphProportionMath.PartBounds> hind = new HashMap<>();
        for (Map.Entry<String, MorphProportionMath.PartBounds> entry : legParts.entrySet()) {
            MorphProportionMath.PartBounds b = entry.getValue();
            if (b == null || !b.isValid()) {
                continue;
            }
            String key = entry.getKey() == null ? "" : entry.getKey().toLowerCase(Locale.ROOT);
            if (ExtraLimbGrowthPlan.isExplicitMiddleLeg(key)) {
                continue;
            }
            if (key.contains("front") || key.contains("fore")) {
                front.put(entry.getKey(), b);
            } else if (key.contains("hind") || key.contains("back") || key.contains("rear")) {
                hind.put(entry.getKey(), b);
            }
        }
        LimbPair frontPair = pickLeftRightPair(front);
        LimbPair hindPair = pickLeftRightPair(hind);
        if (!frontPair.isComplete() || !hindPair.isComplete()) {
            LimbBoundsSlot rFront = frontPair.right();
            LimbBoundsSlot lFront = frontPair.left();
            LimbBoundsSlot rHind = hindPair.right();
            LimbBoundsSlot lHind = hindPair.left();
            for (Map.Entry<String, MorphProportionMath.PartBounds> entry : legParts.entrySet()) {
                MorphProportionMath.PartBounds b = entry.getValue();
                if (b == null || !b.isValid()) {
                    continue;
                }
                String key = entry.getKey() == null ? "" : entry.getKey().toLowerCase(Locale.ROOT);
                if (ExtraLimbGrowthPlan.isExplicitMiddleLeg(key)) {
                    continue;
                }
                boolean isRight = key.contains("right") || (!key.contains("left") && b.centerX() < 0.0f);
                if (isRight) {
                    rFront = rFront.pickMoreFrontZ(b);
                    rHind = rHind.pickMoreHindZ(b);
                } else {
                    lFront = lFront.pickMoreFrontZ(b);
                    lHind = lHind.pickMoreHindZ(b);
                }
            }
            frontPair = new LimbPair(rFront, lFront);
            hindPair = new LimbPair(rHind, lHind);
        }
        return new QuadrupedPairs(frontPair, hindPair);
    }

    private static AnchorSlot toRawAnchorSlot(LimbBoundsSlot slot, boolean upperSlot, ArmPoseArchetype armPose) {
        return switch (slot) {
            case LimbBoundsSlot.Missing _ -> AnchorSlot.ABSENT;
            case LimbBoundsSlot.Found(var b) -> new AnchorSlot.Anchored(toRawAnchor(b, upperSlot, armPose));
        };
    }

    private static AnchorPose toRawAnchor(MorphProportionMath.PartBounds b, boolean upperSlot, ArmPoseArchetype armPose) {
        if (b.sizeX() > Math.max(b.sizeY(), b.sizeZ()) * 1.35f) {
            float cross = Math.max(b.sizeY(), b.sizeZ());
            float lateralHalf = Math.max(0.022f, cross * 0.54f + 0.008f);
            float inset = Math.min(b.sizeX() * 0.28f, Math.max(cross * 0.65f, 0.05f));
            float cx = b.centerX() < 0.0f ? (b.minX() + inset) : (b.maxX() - inset);
            return new AnchorPose(
                    cx,
                    b.centerY(),
                    b.centerZ(),
                    lateralHalf,
                    RestraintRigKinematics.CuffOrientation.HORIZONTAL_X
            );
        }
        float minXZ = Math.min(b.sizeX(), b.sizeZ());
        float maxXZ = Math.max(b.sizeX(), b.sizeZ());
        float limbThick = minXZ > 0.03f
                ? Math.min(maxXZ, minXZ * 1.25f)
                : Math.min(maxXZ, Math.max(b.sizeY() * 0.75f, 0.06f));
        float halfSpan = Math.max(0.022f, limbThick * 0.54f + 0.008f);
        if (!upperSlot) {
            return new AnchorPose(
                    b.centerX(),
                    b.minY() + b.sizeY() * 0.95f,
                    b.centerZ(),
                    halfSpan,
                    RestraintRigKinematics.CuffOrientation.VERTICAL_Y
            );
        }
        return switch (armPose) {
            case ArmPoseArchetype.OutstretchedForward _ -> new AnchorPose(
                    b.centerX(),
                    b.centerY(),
                    b.minZ() + Math.min(b.sizeZ() * 0.22f, limbThick * 0.55f),
                    halfSpan,
                    RestraintRigKinematics.CuffOrientation.HORIZONTAL_Z
            );
            case ArmPoseArchetype.CrossedChest _ -> {
                ArmPoseArchetype.ArmEulerPose crossed = ArmPoseArchetype.CROSSED_CHEST.targetArmPose();
                boolean isRight = b.centerX() < 0.0f;
                RestraintRigKinematics.CuffOrientation orient = isRight
                        ? RestraintRigKinematics.CuffOrientation.fromModelPart(crossed.rightXRot(), crossed.rightYRot(), crossed.rightZRot())
                        : RestraintRigKinematics.CuffOrientation.fromModelPart(crossed.leftXRot(), crossed.leftYRot(), crossed.leftZRot());
                yield new AnchorPose(
                        b.centerX(),
                        b.minY() + b.sizeY() * 0.72f,
                        b.minZ() + b.sizeZ() * 0.30f,
                        halfSpan,
                        orient
                );
            }
            case ArmPoseArchetype.SplayedOutward(float splay) -> {
                float inset = Math.min(b.sizeX() * 0.35f, limbThick * 0.45f);
                boolean isRight = b.centerX() < 0.0f;
                float cx = isRight ? (b.minX() + inset) : (b.maxX() - inset);
                float cy = b.minY() + b.sizeY() * 0.80f;
                RestraintRigKinematics.CuffOrientation orient = RestraintRigKinematics.CuffOrientation.fromModelPart(
                        -0.15f, 0.0f, isRight ? splay : -splay
                );
                yield new AnchorPose(cx, cy, b.centerZ(), halfSpan, orient);
            }
            case ArmPoseArchetype.HangingVertical _ -> {
                boolean angledOutwardArm = b.sizeX() > limbThick * 1.35f && b.sizeY() > 0.04f;
                if (angledOutwardArm) {
                    float inset = Math.min(b.sizeX() * 0.35f, limbThick * 0.45f);
                    float cx = b.centerX() < 0.0f ? (b.minX() + inset) : (b.maxX() - inset);
                    float cy = b.minY() + b.sizeY() * 0.80f;
                    boolean groundAnchored = b.maxY() >= 1.20f;
                    boolean verticalCuff = !groundAnchored && b.sizeX() > b.sizeY() * 1.15f;
                    yield new AnchorPose(cx, cy, b.centerZ(), halfSpan, verticalCuff);
                }
                yield new AnchorPose(
                        b.centerX(),
                        b.minY() + b.sizeY() * 0.90f,
                        b.centerZ(),
                        halfSpan,
                        RestraintRigKinematics.CuffOrientation.VERTICAL_Y
                );
            }
        };
    }

    final class TargetModelTrackingMapper implements RestraintAnchorMapper {
        @Override
        public boolean supports(String mobPath, RigAnatomy anatomy) {
            return true;
        }

        @Override
        public AnchorSet resolve(AnchorSet playerAnchors, TargetLimbLayout targetLayout, BodySwapPlan swapPlan) {
            return switch (targetLayout) {
                case TargetLimbLayout.Unmeasured _ -> playerAnchors;
                case TargetLimbLayout.Measured(var ruSlot, var luSlot, var rlSlot, var llSlot) -> {
                    float rawP = swapPlan.effectiveLimbSwap().value();
                    float trackT = MorphProportionMath.limbAnchorTrackProgress(rawP);
                    if (trackT <= 0.001f) {
                        yield playerAnchors;
                    }
                    boolean trackUpper = !swapPlan.anatomy().isArmless()
                            && !(swapPlan.arms() instanceof BodySwapPlan.LimbState.Absorbing)
                            && !(swapPlan.arms() instanceof BodySwapPlan.LimbState.Absorbed);
                    boolean trackLower = !swapPlan.anatomy().isLegless()
                            && !(swapPlan.legs() instanceof BodySwapPlan.LimbState.Absorbing)
                            && !(swapPlan.legs() instanceof BodySwapPlan.LimbState.Absorbed);
                    yield new AnchorSet(
                            ruSlot.trackFrom(playerAnchors.rightUpper(), trackUpper, trackT),
                            luSlot.trackFrom(playerAnchors.leftUpper(), trackUpper, trackT),
                            rlSlot.trackFrom(playerAnchors.rightLower(), trackLower, trackT),
                            llSlot.trackFrom(playerAnchors.leftLower(), trackLower, trackT)
                    );
                }
            };
        }
    }
}

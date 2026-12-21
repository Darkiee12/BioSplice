package dev.biosplice.morph;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

public interface RestraintAnchorMapper {

    record AnchorPose(float x, float y, float z, float cuffHalf, boolean verticalCuff) {
        public AnchorPose lerpTo(AnchorPose target, float t) {
            if (target == null || t <= 0.0f) {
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
                    t < 0.5f ? verticalCuff : target.verticalCuff
            );
        }
    }

    record AnchorSet(
            AnchorPose rightUpper,
            AnchorPose leftUpper,
            AnchorPose rightLower,
            AnchorPose leftLower
    ) {}

    record TargetLimbLayout(
            boolean valid,
            AnchorPose rightUpper,
            AnchorPose leftUpper,
            AnchorPose rightLower,
            AnchorPose leftLower
    ) {
        public static final TargetLimbLayout EMPTY = new TargetLimbLayout(false, null, null, null, null);

        public TargetLimbLayout scaledToUpright(float modelBottomY, float modelHeight, float babyMul) {
            return scaledToUpright(modelBottomY, MorphProportionMath.ModelNormalization.forStanding(modelHeight, babyMul));
        }

        public TargetLimbLayout scaledToUpright(float modelBottomY, MorphProportionMath.ModelNormalization norm) {
            if (!valid || norm == null) {
                return EMPTY;
            }
            return new TargetLimbLayout(
                    true,
                    scalePose(rightUpper, modelBottomY, norm),
                    scalePose(leftUpper, modelBottomY, norm),
                    scalePose(rightLower, modelBottomY, norm),
                    scalePose(leftLower, modelBottomY, norm)
            );
        }

        private static AnchorPose scalePose(AnchorPose raw, float modelBottomY, MorphProportionMath.ModelNormalization norm) {
            if (raw == null) {
                return null;
            }
            float normScale = norm.normScale();
            float ux = raw.x() * normScale;
            float uy = norm.mapY(raw.y(), modelBottomY);
            float uz = raw.z() * normScale;
            float cuff = Math.max(0.022f, Math.min(0.26f, raw.cuffHalf() * normScale));
            return new AnchorPose(ux, uy, uz, cuff, raw.verticalCuff());
        }
    }

    boolean supports(String mobPath, RigAnatomy anatomy);

    AnchorSet resolve(AnchorSet playerAnchors, TargetLimbLayout targetLayout, BodySwapPlan swapPlan);

    RestraintAnchorMapper TARGET_MODEL_TRACKING = new TargetModelTrackingMapper();

    List<RestraintAnchorMapper> CUSTOM_MAPPERS = new CopyOnWriteArrayList<>();

    static void register(RestraintAnchorMapper mapper) {
        if (mapper != null && !CUSTOM_MAPPERS.contains(mapper)) {
            CUSTOM_MAPPERS.add(mapper);
        }
    }

    static void unregister(RestraintAnchorMapper mapper) {
        if (mapper != null) {
            CUSTOM_MAPPERS.remove(mapper);
        }
    }

    static AnchorSet resolveFor(
            String mobPath,
            AnchorSet playerAnchors,
            TargetLimbLayout targetLayout,
            BodySwapPlan swapPlan
    ) {
        if (playerAnchors == null || swapPlan == null) {
            return playerAnchors;
        }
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
        MorphProportionMath.PartBounds[] upperPair = pickLeftRightPair(armParts);
        MorphProportionMath.PartBounds[] lowerPair = pickLeftRightPair(legParts);
        AnchorPose rightUpper = toRawAnchor(upperPair[0], true);
        AnchorPose leftUpper = toRawAnchor(upperPair[1], true);
        AnchorPose rightLower = toRawAnchor(lowerPair[0], false);
        AnchorPose leftLower = toRawAnchor(lowerPair[1], false);
        boolean any = rightUpper != null || leftUpper != null || rightLower != null || leftLower != null;
        if (!any) {
            return TargetLimbLayout.EMPTY;
        }
        return new TargetLimbLayout(true, rightUpper, leftUpper, rightLower, leftLower);
    }

    private static MorphProportionMath.PartBounds[] pickLeftRightPair(Map<String, MorphProportionMath.PartBounds> parts) {
        MorphProportionMath.PartBounds right = null;
        MorphProportionMath.PartBounds left = null;
        if (parts == null || parts.isEmpty()) {
            return new MorphProportionMath.PartBounds[]{null, null};
        }
        for (Map.Entry<String, MorphProportionMath.PartBounds> entry : parts.entrySet()) {
            MorphProportionMath.PartBounds b = entry.getValue();
            if (b == null || !b.isValid()) {
                continue;
            }
            String key = entry.getKey() == null ? "" : entry.getKey().toLowerCase(Locale.ROOT);
            boolean namedRight = key.contains("right");
            boolean namedLeft = key.contains("left");
            if (namedRight && !namedLeft) {
                right = right == null || b.volume() > right.volume() ? b : right;
            } else if (namedLeft && !namedRight) {
                left = left == null || b.volume() > left.volume() ? b : left;
            }
        }
        if (right == null || left == null) {
            for (MorphProportionMath.PartBounds b : parts.values()) {
                if (b == null || !b.isValid()) {
                    continue;
                }
                float cx = b.centerX();
                if (cx < 0.0f) {
                    if (right == null || cx < right.centerX()) {
                        right = b;
                    }
                } else {
                    if (left == null || cx > left.centerX()) {
                        left = b;
                    }
                }
            }
        }
        if ((right == null) != (left == null)) {
            MorphProportionMath.PartBounds single = right != null ? right : left;
            if (single.minX() < -0.04f && single.maxX() > 0.04f && Math.abs(single.centerX()) < single.sizeX() * 0.20f) {
                float slice = Math.max(0.03f, single.sizeX() * 0.30f);
                right = new MorphProportionMath.PartBounds(
                        single.minX(), single.minY(), single.minZ(),
                        Math.min(-0.01f, single.minX() + slice), single.maxY(), single.maxZ()
                );
                left = new MorphProportionMath.PartBounds(
                        Math.max(0.01f, single.maxX() - slice), single.minY(), single.minZ(),
                        single.maxX(), single.maxY(), single.maxZ()
                );
            }
        }
        return new MorphProportionMath.PartBounds[]{right, left};
    }

    private static AnchorPose toRawAnchor(MorphProportionMath.PartBounds b, boolean upperSlot) {
        if (b == null || !b.isValid()) {
            return null;
        }
        float minXZ = Math.min(b.sizeX(), b.sizeZ());
        float maxXZ = Math.max(b.sizeX(), b.sizeZ());
        float limbThick = minXZ > 0.03f
                ? Math.min(maxXZ, minXZ * 1.25f)
                : Math.min(maxXZ, Math.max(b.sizeY() * 0.75f, 0.06f));
        float halfSpan = Math.max(0.022f, limbThick * 0.54f + 0.008f);
        boolean angledOutwardArm = upperSlot && b.sizeX() > limbThick * 1.35f && b.sizeY() > 0.04f;
        float cx;
        float cy;
        if (angledOutwardArm) {
            float inset = Math.min(b.sizeX() * 0.35f, limbThick * 0.45f);
            cx = b.centerX() < 0.0f ? (b.minX() + inset) : (b.maxX() - inset);
            cy = b.minY() + b.sizeY() * 0.80f;
        } else {
            cx = b.centerX();
            cy = b.minY() + b.sizeY() * 0.95f;
        }
        float cz = b.centerZ();
        boolean horizontalLimb = b.sizeX() > b.sizeY() * 1.15f;
        boolean groundAnchored = b.maxY() >= 1.20f;
        boolean verticalCuff = upperSlot && !groundAnchored && horizontalLimb;
        return new AnchorPose(cx, cy, cz, halfSpan, verticalCuff);
    }

    final class TargetModelTrackingMapper implements RestraintAnchorMapper {
        @Override
        public boolean supports(String mobPath, RigAnatomy anatomy) {
            return true;
        }

        @Override
        public AnchorSet resolve(AnchorSet playerAnchors, TargetLimbLayout targetLayout, BodySwapPlan swapPlan) {
            if (targetLayout == null || !targetLayout.valid()) {
                return playerAnchors;
            }
            float rawP = swapPlan.effectiveLimbSwap().value();
            float trackT = MorphProportionMath.limbAnchorTrackProgress(rawP);
            if (trackT <= 0.001f) {
                return playerAnchors;
            }
            boolean trackUpper = !swapPlan.anatomy().isArmless()
                    && !(swapPlan.arms() instanceof BodySwapPlan.LimbState.Absorbing)
                    && !(swapPlan.arms() instanceof BodySwapPlan.LimbState.Absorbed);
            boolean trackLower = !swapPlan.anatomy().isLegless()
                    && !(swapPlan.legs() instanceof BodySwapPlan.LimbState.Absorbing)
                    && !(swapPlan.legs() instanceof BodySwapPlan.LimbState.Absorbed);

            AnchorPose ru = trackUpper && targetLayout.rightUpper() != null
                    ? playerAnchors.rightUpper().lerpTo(targetLayout.rightUpper(), trackT)
                    : playerAnchors.rightUpper();
            AnchorPose lu = trackUpper && targetLayout.leftUpper() != null
                    ? playerAnchors.leftUpper().lerpTo(targetLayout.leftUpper(), trackT)
                    : playerAnchors.leftUpper();
            AnchorPose rl = trackLower && targetLayout.rightLower() != null
                    ? playerAnchors.rightLower().lerpTo(targetLayout.rightLower(), trackT)
                    : playerAnchors.rightLower();
            AnchorPose ll = trackLower && targetLayout.leftLower() != null
                    ? playerAnchors.leftLower().lerpTo(targetLayout.leftLower(), trackT)
                    : playerAnchors.leftLower();
            return new AnchorSet(ru, lu, rl, ll);
        }
    }
}

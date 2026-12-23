package dev.biosplice.morph;

import java.util.Locale;

public final class MorphProportionMath {
    public static final float PLAYER_HEIGHT = 2.0f;
    public static final float PLAYER_RENDERED_SCALE = 0.9375f;
    public static final float PLAYER_HITBOX_HEIGHT = 1.80f;
    public static final float PLAYER_HEAD_W = 0.50f;
    public static final float PLAYER_HEAD_H = 0.50f;
    public static final float PLAYER_HEAD_D = 0.50f;
    public static final float PLAYER_TORSO_W = 0.50f;
    public static final float PLAYER_TORSO_H = 0.75f;
    public static final float PLAYER_TORSO_D = 0.25f;
    public static final float PLAYER_UPPER_BODY_HEIGHT = PLAYER_HEAD_H + PLAYER_TORSO_H;
    public static final float PLAYER_FLOOR_Y = 1.50f;
    public static final float PLAYER_WAIST_Y = 0.75f;
    public static final float PLAYER_LIMB_W = 0.25f;
    public static final float PLAYER_LIMB_H = 0.75f;
    public static final float PLAYER_LIMB_D = 0.25f;

    public record ModelNormalization(float referenceHeight, float anchorBottomY, float normScale) {
        public ModelNormalization {
            if (!Float.isFinite(referenceHeight) || referenceHeight <= 0.0f) {
                throw new IllegalArgumentException("referenceHeight must be finite and positive: " + referenceHeight);
            }
            if (!Float.isFinite(anchorBottomY)) {
                throw new IllegalArgumentException("anchorBottomY must be finite: " + anchorBottomY);
            }
            if (!Float.isFinite(normScale) || normScale <= 0.0f) {
                throw new IllegalArgumentException("normScale must be finite and positive: " + normScale);
            }
        }

        public float mapY(float modelY, float modelBottomY) {
            return anchorBottomY + (modelY - modelBottomY) * normScale;
        }

        public static ModelNormalization forStanding(float modelHeight, float babyMul) {
            return resolveNormalization(false, false, true, modelHeight, babyMul);
        }
    }

    public static boolean isUpperBodyOnlyModel(boolean hasTorsoParts, boolean hasArmOrWingParts, boolean hasLegParts) {
        return hasTorsoParts && hasArmOrWingParts && !hasLegParts;
    }

    public static ModelNormalization resolveNormalization(
            boolean hasTorsoParts,
            boolean hasArmOrWingParts,
            boolean hasLegParts,
            float modelHeight,
            float babyMul
    ) {
        float safeBaby = Float.isFinite(babyMul) ? Math.max(0.25f, Math.min(1.0f, babyMul)) : 1.0f;
        float safeHeight = Math.max(0.15f, Float.isFinite(modelHeight) ? modelHeight : PLAYER_HEIGHT);
        boolean upperOnly = isUpperBodyOnlyModel(hasTorsoParts, hasArmOrWingParts, hasLegParts);
        float refH = upperOnly ? PLAYER_UPPER_BODY_HEIGHT : PLAYER_HEIGHT;
        float adultBottomY = upperOnly ? PLAYER_WAIST_Y : PLAYER_FLOOR_Y;
        float anchorBottomY = PLAYER_FLOOR_Y - (PLAYER_FLOOR_Y - adultBottomY) * safeBaby;
        float normScale = Math.max(0.10f, Math.min(4.2f, refH / safeHeight)) * safeBaby;
        return new ModelNormalization(refH, anchorBottomY, normScale);
    }

    public static ModelNormalization resolveNormalization(TargetProportions props, float babyMul) {
        if (!props.valid()) {
            return ModelNormalization.forStanding(PLAYER_HEIGHT, babyMul);
        }
        return resolveNormalization(
                props.hasTorsoParts(),
                props.hasArmOrWingParts(),
                props.hasLegParts(),
                props.modelHeight(),
                babyMul
        );
    }

    public static final float SWAP_START = 0.84f;
    public static final float SWAP_END = 0.98f;
    public static final float HIDE_PLAYER_PART_THRESHOLD = 0.35f;

    public enum PartRegion {
        HEAD,
        HEAD_APPENDAGE,
        TORSO,
        ARMS_WINGS,
        WINGS,
        LEGS,
        TAIL,
        OTHER
    }

    public enum ClipAxis {
        X,
        Y,
        Z
    }

    public enum ClipDirection {
        POS_X(ClipAxis.X, false),
        NEG_X(ClipAxis.X, true),
        POS_Y(ClipAxis.Y, false),
        NEG_Y(ClipAxis.Y, true),
        POS_Z(ClipAxis.Z, false),
        NEG_Z(ClipAxis.Z, true);

        private final ClipAxis axis;
        private final boolean fromMax;

        ClipDirection(ClipAxis axis, boolean fromMax) {
            this.axis = axis;
            this.fromMax = fromMax;
        }

        public ClipAxis axis() {
            return axis;
        }

        public boolean fromMax() {
            return fromMax;
        }

        public static ClipDirection fromPositiveAxis(ClipAxis axis) {
            return switch (axis) {
                case X -> POS_X;
                case Y -> POS_Y;
                case Z -> POS_Z;
            };
        }
    }

    public record PartBounds(
            float minX,
            float minY,
            float minZ,
            float maxX,
            float maxY,
            float maxZ
    ) {
        public static final PartBounds EMPTY = new PartBounds(
                Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY,
                Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY
        );

        public boolean isValid() {
            return Float.isFinite(minX) && Float.isFinite(maxX) && maxX >= minX
                    && Float.isFinite(minY) && Float.isFinite(maxY) && maxY >= minY
                    && Float.isFinite(minZ) && Float.isFinite(maxZ) && maxZ >= minZ;
        }

        public float sizeX() {
            return isValid() ? Math.max(0.01f, maxX - minX) : 0.0f;
        }

        public float sizeY() {
            return isValid() ? Math.max(0.01f, maxY - minY) : 0.0f;
        }

        public float sizeZ() {
            return isValid() ? Math.max(0.01f, maxZ - minZ) : 0.0f;
        }

        public float centerX() {
            return isValid() ? (minX + maxX) * 0.5f : 0.0f;
        }

        public float centerY() {
            return isValid() ? (minY + maxY) * 0.5f : 0.0f;
        }

        public float centerZ() {
            return isValid() ? (minZ + maxZ) * 0.5f : 0.0f;
        }

        public float volume() {
            return isValid() ? sizeX() * sizeY() * sizeZ() : 0.0f;
        }

        public PartBounds includePoint(float x, float y, float z) {
            return new PartBounds(
                    Math.min(minX, x),
                    Math.min(minY, y),
                    Math.min(minZ, z),
                    Math.max(maxX, x),
                    Math.max(maxY, y),
                    Math.max(maxZ, z)
            );
        }

        public PartBounds union(PartBounds other) {
            if (!other.isValid()) {
                return this;
            }
            if (!this.isValid()) {
                return other;
            }
            return new PartBounds(
                    Math.min(minX, other.minX),
                    Math.min(minY, other.minY),
                    Math.min(minZ, other.minZ),
                    Math.max(maxX, other.maxX),
                    Math.max(maxY, other.maxY),
                    Math.max(maxZ, other.maxZ)
            );
        }
    }

    public record TargetProportions(
            boolean valid,
            float headX, float headY, float headZ,
            float torsoX, float torsoY, float torsoZ,
            float armX, float armY, float armZ,
            float legX, float legY, float legZ,
            float modelBottomY,
            float modelHeight,
            float headCenterX,
            float headCenterY,
            float headCenterZ,
            boolean hasHeadParts,
            boolean hasTorsoParts,
            boolean hasArmOrWingParts,
            boolean hasLegParts,
            boolean hasTailParts,
            boolean hasHeadAppendages,
            boolean hasWingParts,
            boolean quadrupedModel,
            float torsoCenterX,
            float torsoCenterY,
            float torsoCenterZ,
            boolean horizontalTorso,
            boolean hasCoreTorso,
            float visualHitboxRatio,
            ArmPoseArchetype armPoseArchetype,
            int legPartCount
    ) {
        public TargetProportions {
            if (legPartCount < 0) {
                throw new IllegalArgumentException("legPartCount must be >= 0");
            }
        }

        public TargetProportions(
                boolean valid,
                float headX, float headY, float headZ,
                float torsoX, float torsoY, float torsoZ,
                float armX, float armY, float armZ,
                float legX, float legY, float legZ,
                float modelBottomY,
                float modelHeight,
                float headCenterX,
                float headCenterY,
                float headCenterZ,
                boolean hasHeadParts,
                boolean hasTorsoParts,
                boolean hasArmOrWingParts,
                boolean hasLegParts,
                boolean hasTailParts,
                boolean hasHeadAppendages,
                boolean hasWingParts,
                boolean quadrupedModel,
                float torsoCenterX,
                float torsoCenterY,
                float torsoCenterZ,
                boolean horizontalTorso,
                boolean hasCoreTorso,
                float visualHitboxRatio,
                ArmPoseArchetype armPoseArchetype
        ) {
            this(
                    valid,
                    headX, headY, headZ,
                    torsoX, torsoY, torsoZ,
                    armX, armY, armZ,
                    legX, legY, legZ,
                    modelBottomY,
                    modelHeight,
                    headCenterX, headCenterY, headCenterZ,
                    hasHeadParts, hasTorsoParts, hasArmOrWingParts, hasLegParts,
                    hasTailParts, hasHeadAppendages, hasWingParts, quadrupedModel,
                    torsoCenterX, torsoCenterY, torsoCenterZ, horizontalTorso,
                    hasCoreTorso, visualHitboxRatio, armPoseArchetype, 0
            );
        }

        public TargetProportions(
                boolean valid,
                float headX, float headY, float headZ,
                float torsoX, float torsoY, float torsoZ,
                float armX, float armY, float armZ,
                float legX, float legY, float legZ,
                float modelBottomY,
                float modelHeight,
                float headCenterX,
                float headCenterY,
                float headCenterZ,
                boolean hasHeadParts,
                boolean hasTorsoParts,
                boolean hasArmOrWingParts,
                boolean hasLegParts,
                boolean hasTailParts,
                boolean hasHeadAppendages,
                boolean hasWingParts,
                boolean quadrupedModel,
                float torsoCenterX,
                float torsoCenterY,
                float torsoCenterZ,
                boolean horizontalTorso,
                boolean hasCoreTorso,
                float visualHitboxRatio
        ) {
            this(
                    valid,
                    headX, headY, headZ,
                    torsoX, torsoY, torsoZ,
                    armX, armY, armZ,
                    legX, legY, legZ,
                    modelBottomY,
                    modelHeight,
                    headCenterX, headCenterY, headCenterZ,
                    hasHeadParts, hasTorsoParts, hasArmOrWingParts, hasLegParts,
                    hasTailParts, hasHeadAppendages, hasWingParts, quadrupedModel,
                    torsoCenterX, torsoCenterY, torsoCenterZ, horizontalTorso,
                    hasCoreTorso, visualHitboxRatio, ArmPoseArchetype.HANGING_VERTICAL
            );
        }

        public TargetProportions(
                boolean valid,
                float headX, float headY, float headZ,
                float torsoX, float torsoY, float torsoZ,
                float armX, float armY, float armZ,
                float legX, float legY, float legZ,
                float modelBottomY,
                float modelHeight,
                float headCenterX,
                float headCenterY,
                float headCenterZ,
                boolean hasHeadParts,
                boolean hasTorsoParts,
                boolean hasArmOrWingParts,
                boolean hasLegParts,
                boolean hasTailParts,
                boolean hasHeadAppendages,
                boolean hasWingParts,
                boolean quadrupedModel,
                float torsoCenterX,
                float torsoCenterY,
                float torsoCenterZ,
                boolean horizontalTorso,
                boolean hasCoreTorso
        ) {
            this(
                    valid,
                    headX, headY, headZ,
                    torsoX, torsoY, torsoZ,
                    armX, armY, armZ,
                    legX, legY, legZ,
                    modelBottomY,
                    modelHeight,
                    headCenterX, headCenterY, headCenterZ,
                    hasHeadParts, hasTorsoParts, hasArmOrWingParts, hasLegParts,
                    hasTailParts, hasHeadAppendages, hasWingParts, quadrupedModel,
                    torsoCenterX, torsoCenterY, torsoCenterZ, horizontalTorso,
                    hasCoreTorso, 1.0f
            );
        }

        public TargetProportions(
                boolean valid,
                float headX, float headY, float headZ,
                float torsoX, float torsoY, float torsoZ,
                float armX, float armY, float armZ,
                float legX, float legY, float legZ,
                float modelBottomY,
                float modelHeight,
                float headCenterX,
                float headCenterY,
                float headCenterZ,
                boolean hasHeadParts,
                boolean hasTorsoParts,
                boolean hasArmOrWingParts,
                boolean hasLegParts,
                boolean hasTailParts,
                boolean hasHeadAppendages,
                boolean hasWingParts,
                boolean quadrupedModel,
                float torsoCenterX,
                float torsoCenterY,
                float torsoCenterZ,
                boolean horizontalTorso
        ) {
            this(
                    valid,
                    headX, headY, headZ,
                    torsoX, torsoY, torsoZ,
                    armX, armY, armZ,
                    legX, legY, legZ,
                    modelBottomY,
                    modelHeight,
                    headCenterX, headCenterY, headCenterZ,
                    hasHeadParts, hasTorsoParts, hasArmOrWingParts, hasLegParts,
                    hasTailParts, hasHeadAppendages, hasWingParts, quadrupedModel,
                    torsoCenterX, torsoCenterY, torsoCenterZ, horizontalTorso,
                    hasTorsoParts
            );
        }

        public TargetProportions(
                boolean valid,
                float headX, float headY, float headZ,
                float torsoX, float torsoY, float torsoZ,
                float armX, float armY, float armZ,
                float legX, float legY, float legZ,
                float modelBottomY,
                float modelHeight,
                float headCenterX,
                float headCenterY,
                float headCenterZ,
                boolean hasHeadParts,
                boolean hasTorsoParts,
                boolean hasArmOrWingParts,
                boolean hasLegParts,
                boolean hasTailParts,
                boolean hasHeadAppendages,
                boolean hasWingParts,
                boolean quadrupedModel
        ) {
            this(
                    valid,
                    headX, headY, headZ,
                    torsoX, torsoY, torsoZ,
                    armX, armY, armZ,
                    legX, legY, legZ,
                    modelBottomY,
                    modelHeight,
                    headCenterX, headCenterY, headCenterZ,
                    hasHeadParts, hasTorsoParts, hasArmOrWingParts, hasLegParts,
                    hasTailParts, hasHeadAppendages, hasWingParts, quadrupedModel,
                    0.0f, 0.375f, 0.0f, false,
                    hasTorsoParts
            );
        }

        public TargetProportions(
                boolean valid,
                float headX, float headY, float headZ,
                float torsoX, float torsoY, float torsoZ,
                float armX, float armY, float armZ,
                float legX, float legY, float legZ,
                float modelBottomY,
                float modelHeight,
                float headCenterX,
                float headCenterY,
                float headCenterZ,
                boolean hasHeadParts,
                boolean hasTorsoParts,
                boolean hasArmOrWingParts,
                boolean hasLegParts,
                boolean hasTailParts,
                boolean hasHeadAppendages,
                boolean quadrupedModel
        ) {
            this(
                    valid,
                    headX, headY, headZ,
                    torsoX, torsoY, torsoZ,
                    armX, armY, armZ,
                    legX, legY, legZ,
                    modelBottomY,
                    modelHeight,
                    headCenterX, headCenterY, headCenterZ,
                    hasHeadParts, hasTorsoParts, hasArmOrWingParts, hasLegParts,
                    hasTailParts, hasHeadAppendages, false, quadrupedModel,
                    0.0f, 0.375f, 0.0f, false,
                    hasTorsoParts
            );
        }

        public static final TargetProportions IDENTITY = new TargetProportions(
                false,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.0f, 1.0f, 1.0f,
                1.50f, 2.0f,
                0.0f, 0.0f, 0.0f,
                false, false, false, false, false, false, false, false,
                0.0f, 0.375f, 0.0f, false, false, 1.0f, ArmPoseArchetype.HANGING_VERTICAL, 0
        );

        public TargetProportions withVisualHitboxRatio(float ratio) {
            float safe = Float.isFinite(ratio) ? Math.max(0.35f, Math.min(2.25f, ratio)) : 1.0f;
            return new TargetProportions(
                    valid,
                    headX, headY, headZ,
                    torsoX, torsoY, torsoZ,
                    armX, armY, armZ,
                    legX, legY, legZ,
                    modelBottomY, modelHeight,
                    headCenterX, headCenterY, headCenterZ,
                    hasHeadParts, hasTorsoParts, hasArmOrWingParts, hasLegParts,
                    hasTailParts, hasHeadAppendages, hasWingParts, quadrupedModel,
                    torsoCenterX, torsoCenterY, torsoCenterZ, horizontalTorso,
                    hasCoreTorso, safe, armPoseArchetype, legPartCount
            );
        }

        public TargetProportions withArmPoseArchetype(ArmPoseArchetype pose) {
            return new TargetProportions(
                    valid,
                    headX, headY, headZ,
                    torsoX, torsoY, torsoZ,
                    armX, armY, armZ,
                    legX, legY, legZ,
                    modelBottomY, modelHeight,
                    headCenterX, headCenterY, headCenterZ,
                    hasHeadParts, hasTorsoParts, hasArmOrWingParts, hasLegParts,
                    hasTailParts, hasHeadAppendages, hasWingParts, quadrupedModel,
                    torsoCenterX, torsoCenterY, torsoCenterZ, horizontalTorso,
                    hasCoreTorso, visualHitboxRatio, pose, legPartCount
            );
        }

        public boolean isOrbitingOnlyTorso() {
            return hasTorsoParts && !hasCoreTorso;
        }

        public boolean hasExtraLimbs() {
            return valid && legPartCount > ExtraLimbGrowthPlan.BASE_QUADRUPED_LEG_COUNT;
        }

        public boolean hasBodyFeatures() {
            return valid && (hasWingParts || hasTailParts || hasExtraLimbs());
        }

        public boolean hasSwappableLimbs() {
            return valid && (hasArmOrWingParts || hasLegParts);
        }

        public boolean hasSwappableTorso() {
            return valid && hasTorsoParts;
        }

        public boolean hasSwappableHead() {
            return valid && hasHeadParts;
        }

        public boolean isArmless(boolean quadrupedTarget) {
            return valid && !hasArmOrWingParts && !(quadrupedTarget && hasLegParts);
        }

        public boolean isLegless() {
            return valid && !hasLegParts;
        }

        public boolean isLimbless() {
            return valid && !hasArmOrWingParts && !hasLegParts;
        }
    }

    private MorphProportionMath() {}

    public static PartRegion classifyPartPath(String rawPath) {
        if (rawPath.isBlank()) {
            return PartRegion.OTHER;
        }
        String p = rawPath.toLowerCase(Locale.ROOT);
        String[] segments = p.split("/");
        for (int i = segments.length - 1; i >= 0; i--) {
            String seg = segments[i].trim();
            if (seg.isEmpty() || "root".equals(seg) || "bone".equals(seg) || "main".equals(seg) || seg.startsWith("locator")) {
                continue;
            }
            if (containsAny(seg, "wing", "flipper") || containsWordToken(seg, "fin", "fins")) {
                return PartRegion.WINGS;
            }
            if (containsAny(seg, "arm", "front_leg", "foreleg", "forearm", "hand", "finger", "elbow")) {
                return PartRegion.ARMS_WINGS;
            }
            if (containsAny(seg, "leg", "foot", "feet", "hoof", "paw", "hind", "thigh", "calf")) {
                return PartRegion.LEGS;
            }
            if (containsAny(seg, "tail", "stinger", "tentacle", "hump")
                    || isNumberedPartAtLeast(seg, "segment", 3)
                    || "layer2".equals(seg)) {
                return PartRegion.TAIL;
            }
            if (containsAny(seg, "beak", "bill", "snout", "muzzle", "nose", "horn", "antler", "crest", "feather", "comb", "wattle", "gill", "antenna", "mandible", "tusk", "trunk", "bristle")
                    || containsEarToken(seg)
                    || isNumberedPart(seg, "spike")) {
                return PartRegion.HEAD_APPENDAGE;
            }
            if (containsAny(seg, "mane")) {
                boolean onTorso = (containsAny(p, "body", "torso", "back")) && !containsAny(p, "head", "neck");
                if (onTorso) {
                    return PartRegion.TAIL;
                }
                return PartRegion.HEAD;
            }
            if (containsAny(seg, "head", "jaw", "mouth", "neck", "mane", "hat", "eye", "tongue", "face", "skull", "cranium")) {
                return PartRegion.HEAD;
            }
            if (containsAny(seg, "body", "torso", "chest", "abdomen", "shell", "back", "belly", "saddle", "udder", "jacket", "coat", "wool", "pelvis", "waist", "mantle", "thorax", "carapace")
                    || isNumberedPart(seg, "part")
                    || isNumberedPart(seg, "segment")
                    || isNumberedPart(seg, "layer")
                    || "lid".equals(seg)
                    || "base".equals(seg)
                    || "cube".equals(seg)) {
                return PartRegion.TORSO;
            }
        }
        return PartRegion.OTHER;
    }

    public static boolean isCranialAppendageCandidate(String rawPath) {
        if (rawPath.isBlank()) {
            return false;
        }
        String[] segments = rawPath.toLowerCase(Locale.ROOT).split("/");
        for (int i = segments.length - 1; i >= 0; i--) {
            String seg = segments[i].trim();
            if (seg.isEmpty() || "root".equals(seg) || "bone".equals(seg) || "main".equals(seg) || seg.startsWith("locator")) {
                continue;
            }
            return containsAny(seg, "nose", "snout", "muzzle", "beak", "bill", "face");
        }
        return false;
    }

    public static boolean shouldPromoteAppendageToHead(
            String partPath,
            float appendageMaxCubeVolume,
            float maxExistingHeadCubeVolume
    ) {
        if (!isCranialAppendageCandidate(partPath)) {
            return false;
        }
        if (!Float.isFinite(appendageMaxCubeVolume) || appendageMaxCubeVolume <= 0.0f) {
            return false;
        }
        if (!Float.isFinite(maxExistingHeadCubeVolume) || maxExistingHeadCubeVolume <= 0.0f) {
            return true;
        }
        return appendageMaxCubeVolume > maxExistingHeadCubeVolume * 2.0f;
    }

    private static boolean isNumberedPartAtLeast(String seg, String prefix, int minIndex) {
        if (!isNumberedPart(seg, prefix)) {
            return false;
        }
        try {
            return Integer.parseInt(seg.substring(prefix.length())) >= minIndex;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    public static boolean isOrbitingRodSegment(String seg) {
        return isNumberedPart(seg, "part") || "rods".equals(seg) || seg.startsWith("rod_") || isNumberedPart(seg, "rod");
    }

    public static boolean isOrbitingRodPath(String partPath) {
        if (partPath.isBlank()) {
            return false;
        }
        String[] segments = partPath.toLowerCase(Locale.ROOT).split("/");
        for (String rawSeg : segments) {
            String seg = rawSeg.trim();
            if (!seg.isEmpty() && isOrbitingRodSegment(seg)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isCoreAnatomyPart(String partPath, PartRegion region) {
        if (region == PartRegion.WINGS || region == PartRegion.TAIL || region == PartRegion.HEAD_APPENDAGE) {
            return false;
        }
        return !isOrbitingRodPath(partPath);
    }

    public static boolean isNeckPartPath(String rawPath) {
        if (rawPath.isBlank()) {
            return false;
        }
        String p = rawPath.toLowerCase(Locale.ROOT);
        String[] segments = p.split("/");
        for (int i = segments.length - 1; i >= 0; i--) {
            String seg = segments[i].trim();
            if (seg.isEmpty() || "root".equals(seg) || "bone".equals(seg) || "main".equals(seg)) {
                continue;
            }
            if ("head_parts".equals(seg)) {
                return true;
            }
            if (containsAny(seg, "head", "jaw", "mouth", "hat", "eye", "tongue")) {
                return false;
            }
            return containsAny(seg, "neck", "mane");
        }
        return false;
    }

    private static boolean containsEarToken(String seg) {
        return containsWordToken(seg, "ear", "ears");
    }

    private static boolean containsWordToken(String seg, String... expectedTokens) {
        String[] parts = seg.split("[^a-z]+");
        for (String token : parts) {
            for (String expected : expectedTokens) {
                if (expected.equals(token)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isNumberedPart(String seg, String prefix) {
        if (!seg.startsWith(prefix) || seg.length() <= prefix.length()) {
            return false;
        }
        for (int i = prefix.length(); i < seg.length(); i++) {
            char c = seg.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    public static boolean isClothingOverlayPart(String partPath) {
        if (!(partPath instanceof String) || partPath.isEmpty()) {
            return false;
        }
        String lower = partPath.toLowerCase(java.util.Locale.ROOT);
        int slash = lower.lastIndexOf('/');
        String leaf = slash >= 0 ? lower.substring(slash + 1) : lower;
        return containsAny(leaf, "pants", "sleeve", "jacket", "overlay", "outer")
                || leaf.equals("hat")
                || leaf.endsWith("_hat");
    }

    private static boolean containsAny(String s, String... tokens) {
        for (String tok : tokens) {
            if (s.contains(tok)) {
                return true;
            }
        }
        return false;
    }

    public static TargetProportions computeProportions(
            PartBounds whole,
            PartBounds head,
            PartBounds torso,
            PartBounds singleArmOrWing,
            PartBounds singleLeg
    ) {
        return computeProportions(whole, head, torso, singleArmOrWing, singleLeg, PartBounds.EMPTY, PartBounds.EMPTY);
    }

    public static TargetProportions computeProportions(
            PartBounds whole,
            PartBounds head,
            PartBounds torso,
            PartBounds singleArmOrWing,
            PartBounds singleLeg,
            PartBounds tail
    ) {
        return computeProportions(whole, head, torso, singleArmOrWing, singleLeg, tail, PartBounds.EMPTY);
    }

    public static TargetProportions computeProportions(
            PartBounds whole,
            PartBounds head,
            PartBounds torso,
            PartBounds singleArmOrWing,
            PartBounds singleLeg,
            PartBounds tail,
            PartBounds headAppendages
    ) {
        return computeProportions(whole, head, torso, singleArmOrWing, singleLeg, tail, headAppendages, 0);
    }

    public static TargetProportions computeProportions(
            PartBounds whole,
            PartBounds head,
            PartBounds torso,
            PartBounds singleArmOrWing,
            PartBounds singleLeg,
            PartBounds tail,
            PartBounds headAppendages,
            int legPartCount
    ) {
        return computeProportions(whole, head, torso, singleArmOrWing, singleLeg, tail, headAppendages, PartBounds.EMPTY, legPartCount);
    }

    public static TargetProportions computeProportions(
            PartBounds whole,
            PartBounds head,
            PartBounds torso,
            PartBounds singleArmOrWing,
            PartBounds singleLeg,
            PartBounds tail,
            PartBounds headAppendages,
            PartBounds wings,
            int legPartCount
    ) {
        return computeProportions(whole, head, torso, singleArmOrWing, singleLeg, tail, headAppendages, wings, legPartCount, whole, torso);
    }

    public static TargetProportions computeProportions(
            PartBounds whole,
            PartBounds head,
            PartBounds torso,
            PartBounds singleArmOrWing,
            PartBounds singleLeg,
            PartBounds tail,
            PartBounds headAppendages,
            PartBounds wings,
            int legPartCount,
            PartBounds coreWhole,
            PartBounds coreTorso
    ) {
        if (!whole.isValid() || whole.sizeY() < 0.05f) {
            return TargetProportions.IDENTITY;
        }
        PartBounds effectiveWhole = (coreWhole.isValid() && coreWhole.sizeY() >= 0.05f)
                ? coreWhole
                : whole;
        boolean hasCoreTorso = coreTorso.isValid();
        PartBounds effectiveTorso = hasCoreTorso ? coreTorso : torso;
        boolean hasTorso = torso.isValid();
        boolean orbitingOnlyTorso = hasTorso && !hasCoreTorso;
        boolean hasEffectiveTorso = effectiveTorso.isValid();
        boolean hasArm = singleArmOrWing.isValid();
        boolean hasLeg = singleLeg.isValid();
        boolean horizontalTorso = hasCoreTorso
                ? (coreTorso.sizeZ() > coreTorso.sizeY() * 1.20f)
                : (!orbitingOnlyTorso && effectiveWhole.sizeZ() > effectiveWhole.sizeY() * 1.25f);
        boolean quadrupedModel = legPartCount >= 4 || (hasLeg && horizontalTorso);
        boolean hasHangingAppendages = whole.maxY() > effectiveWhole.maxY() + effectiveWhole.sizeY() * 0.25f;
        float resolvedBottomY = hasHangingAppendages ? whole.maxY() : effectiveWhole.maxY();
        float mobH = hasHangingAppendages
                ? Math.max(effectiveWhole.sizeY(), whole.sizeY() * 0.85f)
                : effectiveWhole.sizeY();
        float refHeight = isUpperBodyOnlyModel(hasTorso, hasArm, hasLeg) ? PLAYER_UPPER_BODY_HEIGHT : PLAYER_HEIGHT;
        float norm = Math.max(0.10f, Math.min(4.2f, refHeight / Math.max(0.15f, mobH)));

        float tx = 1.0f;
        float ty = 1.0f;
        float tz = 1.0f;
        if (hasEffectiveTorso && !orbitingOnlyTorso) {
            TorsoEnvelopePlan.EnvelopeScaleTarget envelope = TorsoEnvelopePlan.EnvelopeScaleTarget.matchMobTorso(
                    effectiveTorso,
                    norm,
                    quadrupedModel || horizontalTorso
            );
            tx = envelope.xScale();
            ty = envelope.yScale();
            tz = envelope.zScale();
        }

        float hx = 1.0f;
        float hy = 1.0f;
        float hz = 1.0f;
        boolean hasHead = head.isValid();
        if (hasHead) {
            float rawHx = (head.sizeX() * norm) / PLAYER_HEAD_W;
            float rawHy = (head.sizeY() * norm) / PLAYER_HEAD_H;
            float rawHz = (head.sizeZ() * norm) / PLAYER_HEAD_D;
            if (hasEffectiveTorso && !orbitingOnlyTorso && effectiveTorso.sizeX() > 0.02f) {
                float headToTorsoW = head.sizeX() / effectiveTorso.sizeX();
                rawHx = Math.min(rawHx, headToTorsoW * tx);
            }
            hx = clampScale(rawHx, 0.22f, 4.20f);
            hy = clampScale(rawHy, 0.22f, 4.20f);
            hz = clampScale(rawHz, 0.22f, 4.20f);
        }

        float ax = 1.0f;
        float ay = 1.0f;
        float az = 1.0f;
        if (hasArm) {
            float armCrossX = singleArmOrWing.sizeZ() > 0.03f
                    ? Math.min(singleArmOrWing.sizeX(), singleArmOrWing.sizeZ())
                    : singleArmOrWing.sizeX();
            ax = clampScale((armCrossX * norm) / PLAYER_LIMB_W, 0.22f, 1.60f);
            ay = clampScale((singleArmOrWing.sizeY() * norm) / PLAYER_LIMB_H, 0.28f, 1.75f);
            az = clampScale((singleArmOrWing.sizeZ() * norm) / PLAYER_LIMB_D, 0.25f, 1.75f);
        }

        float lx = 1.0f;
        float ly = 1.0f;
        float lz = 1.0f;
        if (hasLeg) {
            lx = clampScale((singleLeg.sizeX() * norm) / PLAYER_LIMB_W, 0.25f, 1.60f);
            ly = clampScale((singleLeg.sizeY() * norm) / PLAYER_LIMB_H, 0.25f, 1.75f);
            lz = clampScale((singleLeg.sizeZ() * norm) / PLAYER_LIMB_D, 0.25f, 1.60f);
        }

        boolean hasTail = tail.isValid();
        boolean hasHeadApp = headAppendages.isValid();
        boolean hasWings = wings.isValid();
        float hcx = hasHead ? (head.minX() + head.maxX()) * 0.5f : 0.0f;
        float hcy = hasHead ? (head.minY() + head.maxY()) * 0.5f : effectiveWhole.minY();
        float hcz = hasHead ? (head.minZ() + head.maxZ()) * 0.5f : 0.0f;
        float tcx = hasEffectiveTorso ? effectiveTorso.centerX() : 0.0f;
        float tcy = hasEffectiveTorso ? effectiveTorso.centerY() : effectiveWhole.centerY();
        float tcz = hasEffectiveTorso ? effectiveTorso.centerZ() : 0.0f;
        return new TargetProportions(
                true,
                hx, hy, hz,
                tx, ty, tz,
                ax, ay, az,
                lx, ly, lz,
                resolvedBottomY,
                mobH,
                hcx, hcy, hcz,
                hasHead,
                hasTorso,
                hasArm,
                hasLeg,
                hasTail,
                hasHeadApp,
                hasWings,
                quadrupedModel,
                tcx, tcy, tcz,
                horizontalTorso,
                hasCoreTorso,
                1.0f,
                ArmPoseArchetype.HANGING_VERTICAL,
                Math.max(0, legPartCount)
        );
    }

    public static float smoothRange(float value, float start, float end) {
        if (end <= start) {
            return value >= end ? 1.0f : 0.0f;
        }
        float t = Math.max(0.0f, Math.min(1.0f, (value - start) / (end - start)));
        return t * t * (3.0f - 2.0f * t);
    }

    public static float lerpScale(float targetScale, float progress) {
        float t = smoothRange(progress, 0.0f, 1.0f);
        return 1.0f + (targetScale - 1.0f) * t;
    }

    public static float swapFactor(float stageProgress) {
        return smoothRange(stageProgress, SWAP_START, SWAP_END);
    }

    public static float swapVisualAlpha(float swapFactor) {
        if (swapFactor <= 0.0f) {
            return 0.0f;
        }
        return Math.min(1.0f, swapFactor / HIDE_PLAYER_PART_THRESHOLD);
    }

    public static final float HEAD_OUTWARD_GROWTH_THRESHOLD = 1.12f;
    public static final float HEAD_INWARD_SHRINK_THRESHOLD = 0.65f;
    public static final float HEAD_PAINT_COMPLETE_FOR_GROWTH = 0.52f;

    public enum HeadResizeMode {
        NONE,
        GROW_OUTWARD,
        SHRINK_INWARD;

        public boolean delaysResizeUntilPainted() {
            return this != NONE;
        }
    }

    public static HeadResizeMode classifyHeadResizeMode(TargetProportions props) {
        if (!props.valid() || !props.hasHeadParts()) {
            return HeadResizeMode.NONE;
        }
        if (Math.max(props.headX(), Math.max(props.headY(), props.headZ())) > HEAD_OUTWARD_GROWTH_THRESHOLD) {
            return HeadResizeMode.GROW_OUTWARD;
        }
        if (Math.min(props.headX(), Math.min(props.headY(), props.headZ())) < HEAD_INWARD_SHRINK_THRESHOLD) {
            return HeadResizeMode.SHRINK_INWARD;
        }
        return HeadResizeMode.NONE;
    }

    public static boolean needsHeadOutwardGrowth(TargetProportions props) {
        return classifyHeadResizeMode(props) == HeadResizeMode.GROW_OUTWARD;
    }

    public static float headSkinSpreadProgress(float headProgress, boolean delaysResizeUntilPainted) {
        if (!delaysResizeUntilPainted) {
            return Math.max(0.0f, Math.min(1.0f, headProgress));
        }
        return smoothRange(headProgress, 0.0f, HEAD_PAINT_COMPLETE_FOR_GROWTH);
    }

    public static float headOutwardLayerProgress(float headProgress, boolean needsOutwardGrowth) {
        if (!needsOutwardGrowth) {
            return 0.0f;
        }
        return smoothRange(headProgress, HEAD_PAINT_COMPLETE_FOR_GROWTH, SWAP_START);
    }

    public static float headInwardShrinkProgress(float headProgress, boolean needsInwardShrink) {
        if (!needsInwardShrink) {
            return 0.0f;
        }
        return smoothRange(headProgress, HEAD_PAINT_COMPLETE_FOR_GROWTH, SWAP_START);
    }

    public static float headScaleProgress(float torsoProgress, float headProgress, boolean hasSwappableTorso) {
        if (!hasSwappableTorso) {
            return headProgress;
        }
        return Math.max(headProgress, smoothRange(torsoProgress, 0.30f, 1.0f) * 0.85f);
    }

    public static float headScaleProgress(
            float torsoProgress,
            float headProgress,
            boolean hasSwappableTorso,
            boolean needsOutwardGrowth
    ) {
        return headScaleProgress(
                torsoProgress,
                headProgress,
                hasSwappableTorso,
                needsOutwardGrowth ? HeadResizeMode.GROW_OUTWARD : HeadResizeMode.NONE
        );
    }

    public static float headScaleProgress(
            float torsoProgress,
            float headProgress,
            boolean hasSwappableTorso,
            HeadResizeMode resizeMode
    ) {
        return switch (resizeMode) {
            case NONE -> smoothRange(headProgress, HEAD_PAINT_COMPLETE_FOR_GROWTH, SWAP_START);
            case GROW_OUTWARD -> headOutwardLayerProgress(headProgress, true);
            case SHRINK_INWARD -> headInwardShrinkProgress(headProgress, true);
        };
    }

    public static float torsoAlignProgress(float torsoProgress, boolean hasSwappableTorso) {
        return hasSwappableTorso ? smoothRange(torsoProgress, TORSO_PAINT_COMPLETE, 0.85f) : 0.0f;
    }

    public static float headAlignProgress(
            boolean hasSpineTilt,
            float spineProgress,
            float torsoProgress,
            float headProgress,
            boolean hasSwappableTorso
    ) {
        if (hasSpineTilt) {
            return smoothRange(spineProgress, 0.0f, 0.85f);
        }
        float drive = hasSwappableTorso ? Math.max(headProgress, torsoProgress) : headProgress;
        return smoothRange(drive, 0.0f, 0.85f);
    }

    public static float headSocketAlignProgress(
            float torsoProgress,
            float headProgress,
            boolean hasSwappableTorso
    ) {
        if (!hasSwappableTorso) {
            return smoothRange(headProgress, 0.0f, 0.85f);
        }
        float postTorsoSwap = smoothRange(torsoProgress, 0.80f, 1.0f);
        return smoothRange(Math.max(headProgress, postTorsoSwap), 0.0f, 0.85f);
    }

    public static boolean shouldHidePlayerRegion(float stageProgress, boolean regionSwappable) {
        return regionSwappable && swapFactor(stageProgress) >= HIDE_PLAYER_PART_THRESHOLD;
    }

    public static float effectiveLimbSwapProgress(float limbsProgress, float torsoProgress, boolean quadrupedTarget) {
        if (quadrupedTarget) {
            return limbsProgress >= 0.85f ? smoothRange(torsoProgress, 0.48f, 0.90f) : 0.0f;
        }
        return Math.min(limbsProgress, torsoProgress);
    }

    public static final float LIMB_PAINT_COMPLETE = 0.40f;
    public static final float TORSO_PAINT_COMPLETE = TorsoEnvelopePlan.PAINT_COMPLETE;

    public static float limbSkinSpreadProgress(float limbsProgress) {
        return smoothRange(limbsProgress, 0.0f, LIMB_PAINT_COMPLETE);
    }

    public static float torsoSkinSpreadProgress(float torsoProgress) {
        return smoothRange(torsoProgress, 0.0f, TORSO_PAINT_COMPLETE);
    }

    public static float limbGeometryProgress(float limbsProgress, float torsoProgress, boolean hasSwappableTorso) {
        return smoothRange(limbsProgress, LIMB_PAINT_COMPLETE, 0.95f);
    }

    public static float armPoseTransitionProgress(float limbsProgress, float torsoProgress) {
        if (!Float.isFinite(limbsProgress) || limbsProgress < 0.85f) {
            return 0.0f;
        }
        return smoothRange(torsoProgress, TORSO_PAINT_COMPLETE, 0.76f);
    }

    public static float limbAnchorTrackProgress(float effectiveLimbSwap) {
        return smoothRange(effectiveLimbSwap, 0.72f, 0.96f);
    }

    public static final float SPINE_TILT_COMPLETE = 0.76f;
    public static final float HORIZONTAL_TORSO_BLEND_START = 0.76f;
    public static final float VERTICAL_TORSO_BLEND_START = 0.56f;

    public static float spineTiltProgress(float limbsProgress, float torsoProgress) {
        return smoothRange(torsoProgress, TORSO_PAINT_COMPLETE, SPINE_TILT_COMPLETE);
    }

    public static float torsoGeometryProgress(float torsoProgress, boolean horizontalTorso) {
        return smoothRange(torsoProgress, TORSO_PAINT_COMPLETE, horizontalTorso ? 0.74f : 0.84f);
    }

    public static float preSwapTorsoBlend(float torsoProgress, boolean horizontalTorso) {
        float start = horizontalTorso ? HORIZONTAL_TORSO_BLEND_START : VERTICAL_TORSO_BLEND_START;
        return smoothRange(torsoProgress, start, 0.96f);
    }

    public static float preSwapTorsoScale(float torsoProgress, boolean horizontalTorso) {
        if (horizontalTorso) {
            return 0.94f + 0.06f * smoothRange(torsoProgress, HORIZONTAL_TORSO_BLEND_START, 0.98f);
        }
        return 0.84f + 0.16f * smoothRange(torsoProgress, VERTICAL_TORSO_BLEND_START, 0.96f);
    }

    public static float babyScaleProgress(float scaleProgress, boolean pastScaleStage) {
        if (pastScaleStage) {
            return 1.0f;
        }
        return smoothRange(scaleProgress, 0.0f, 1.0f);
    }

    public static float computeVisualHitboxRatio(float renderedVisualHeight, float hitboxHeight, float referenceHeight) {
        if (!Float.isFinite(renderedVisualHeight) || !Float.isFinite(hitboxHeight) || !Float.isFinite(referenceHeight)
                || renderedVisualHeight <= 0.05f || hitboxHeight <= 0.05f || referenceHeight <= 0.05f) {
            return 1.0f;
        }
        float hitboxRenderedRef = hitboxHeight * ((referenceHeight * PLAYER_RENDERED_SCALE) / PLAYER_HITBOX_HEIGHT);
        float raw = renderedVisualHeight / hitboxRenderedRef;
        if (Math.abs(raw - 1.0f) < 0.08f) {
            return 1.0f;
        }
        return Math.max(0.35f, Math.min(2.25f, raw));
    }

    public static float lerpVisualFitScale(float visualHitboxRatio, float scaleStageProgress) {
        if (!Float.isFinite(visualHitboxRatio)) {
            return 1.0f;
        }
        float clampedRatio = Math.max(0.35f, Math.min(2.25f, visualHitboxRatio));
        float t = smoothRange(scaleStageProgress, 0.0f, 1.0f);
        return 1.0f + (clampedRatio - 1.0f) * t;
    }

    public static float limbAbsorbVisibleFrac(float limbsProgress) {
        return 1.0f - smoothRange(limbsProgress, 0.48f, 0.94f);
    }

    public static float limbAbsorbCuffRetract(float limbsProgress) {
        return 1.0f - smoothRange(limbsProgress, 0.86f, 0.98f);
    }

    public static final float FUSED_HEAD_DISSOLVE_START = 0.24f;
    public static final float FUSED_HEAD_DISSOLVE_END = 0.58f;
    public static final float FUSED_HEAD_SKIN_COMPLETE = 0.48f;
    public static final float FUSED_HEAD_HELMET_RETRACT_WINDOW = 0.25f;

    public static float fusedHeadSkinSpreadProgress(float headProgress) {
        if (!Float.isFinite(headProgress)) {
            return 0.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, headProgress / FUSED_HEAD_SKIN_COMPLETE));
    }

    public static float fusedHeadDissolveVisibleFrac(float headProgress) {
        return 1.0f - smoothRange(headProgress, FUSED_HEAD_DISSOLVE_START, FUSED_HEAD_DISSOLVE_END);
    }

    public static float fusedHeadHelmetRetract(float headVisibleFraction) {
        return smoothRange(headVisibleFraction, 0.0f, FUSED_HEAD_HELMET_RETRACT_WINDOW);
    }

    public static final float ORBITING_TORSO_DISSOLVE_START = 0.24f;
    public static final float ORBITING_TORSO_DISSOLVE_END = 0.62f;
    public static final float ORBITING_TORSO_SKIN_COMPLETE = 0.44f;
    public static final float ORBITING_ROD_EMERGE_START = 0.42f;
    public static final float ORBITING_ROD_EMERGE_END = 0.96f;

    public static float orbitingTorsoSkinSpreadProgress(float torsoProgress) {
        if (!Float.isFinite(torsoProgress)) {
            return 0.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, torsoProgress / ORBITING_TORSO_SKIN_COMPLETE));
    }

    public static float orbitingTorsoDissolveVisibleFrac(float torsoProgress) {
        return 1.0f - smoothRange(torsoProgress, ORBITING_TORSO_DISSOLVE_START, ORBITING_TORSO_DISSOLVE_END);
    }

    public static float orbitingTorsoCuffRetract(float torsoProgress) {
        return smoothRange(torsoProgress, 0.50f, 0.72f);
    }

    public static float orbitingRodGrowth(float torsoProgress, float ringNormalizedHeight) {
        float h = Float.isFinite(ringNormalizedHeight) ? Math.max(0.0f, Math.min(1.0f, ringNormalizedHeight)) : 0.0f;
        float start = ORBITING_ROD_EMERGE_START + h * 0.16f;
        float end = Math.min(ORBITING_ROD_EMERGE_END, start + 0.36f);
        return smoothRange(torsoProgress, start, end);
    }

    public static float orbitingRodRadialScale(float rodGrowth) {
        return 0.24f + 0.76f * smoothRange(rodGrowth, 0.0f, 1.0f);
    }

    public static float limbBudVisibleFrac(float limbsProgress) {
        return smoothRange(limbsProgress, 0.06f, 0.92f);
    }

    public static float slideLimbAnchorY(float socketY, float distalY, float visibleFrac) {
        float f = Math.max(0.0f, Math.min(1.0f, visibleFrac));
        return socketY + (distalY - socketY) * f;
    }

    public static float featureStageGrowthVisibleFrac(float stageProgress) {
        return smoothRange(stageProgress, 0.08f, 0.94f);
    }

    public static ClipDirection pickWingClipDirection(
            String partPath,
            float spanX,
            float spanY,
            float spanZ,
            float centerX
    ) {
        String low = partPath.toLowerCase(Locale.ROOT);
        float ax = Math.abs(spanX);
        float ay = Math.abs(spanY);
        float az = Math.abs(spanZ);
        if (low.contains("dorsal") || low.contains("top_fin")) {
            return ay > 1e-3f ? ClipDirection.NEG_Y : ClipDirection.POS_Z;
        }
        if (az > ax * 1.25f && az >= ay * 0.65f) {
            return ClipDirection.POS_Z;
        }
        if (ax > 1e-3f) {
            if (Math.abs(centerX) > ax * 0.25f) {
                return centerX < 0.0f ? ClipDirection.NEG_X : ClipDirection.POS_X;
            }
            if (low.contains("left")) {
                return ClipDirection.POS_X;
            }
            if (low.contains("right")) {
                return ClipDirection.NEG_X;
            }
            return ClipDirection.POS_X;
        }
        return az >= ay ? ClipDirection.POS_Z : ClipDirection.POS_Y;
    }

    public static String wingChainRootPath(String partPath) {
        if (partPath.isBlank()) {
            return "";
        }
        String[] segments = partPath.split("/");
        StringBuilder sb = new StringBuilder();
        for (String seg : segments) {
            if (!sb.isEmpty()) {
                sb.append('/');
            }
            sb.append(seg);
            if (classifyPartPath(seg) == PartRegion.WINGS) {
                return sb.toString();
            }
        }
        return partPath;
    }

    public static float wingSegmentGrowth(float totalGrowth, float offsetBefore, float segmentSpan, float totalSpan) {
        if (totalGrowth <= 0.0f) {
            return 0.0f;
        }
        if (totalGrowth >= 1.0f) {
            return 1.0f;
        }
        if (totalSpan <= 1e-4f || segmentSpan <= 1e-4f) {
            return totalGrowth;
        }
        float start = offsetBefore / totalSpan;
        float end = (offsetBefore + segmentSpan) / totalSpan;
        if (end <= start + 1e-5f) {
            return totalGrowth;
        }
        return Math.max(0.0f, Math.min(1.0f, (totalGrowth - start) / (end - start)));
    }

    public static boolean couplesWithTorsoScale(PartRegion region) {
        return switch (region) {
            case TORSO, OTHER, WINGS, TAIL -> true;
            case HEAD, HEAD_APPENDAGE, ARMS_WINGS, LEGS -> false;
        };
    }

    public static float scaleCoordinateAroundPivot(float coord, float pivot, float scale) {
        return pivot + (coord - pivot) * scale;
    }

    public static boolean isLimblessSpecies(String mobPath) {
        if (mobPath.isBlank()) {
            return false;
        }
        String p = mobPath.toLowerCase(Locale.ROOT);
        return switch (p) {
            case "endermite", "silverfish", "slime", "magma_cube", "sulfur_cube", "shulker",
                 "ghast", "blaze", "breeze", "cod", "salmon", "tropical_fish",
                 "pufferfish", "tadpole", "phantom", "squid", "glow_squid",
                 "guardian", "elder_guardian" -> true;
            default -> false;
        };
    }

    public static boolean isFusedBodySpecies(String mobPath) {
        if (mobPath.isBlank()) {
            return false;
        }
        String p = mobPath.toLowerCase(Locale.ROOT);
        return switch (p) {
            case "squid", "glow_squid", "ghast", "slime", "magma_cube", "sulfur_cube",
                 "shulker", "bee", "endermite", "silverfish", "pufferfish", "tadpole",
                 "strider" -> true;
            default -> false;
        };
    }

    public static boolean hasBodyFeaturesForSpecies(String mobPath) {
        if (mobPath.isBlank()) {
            return false;
        }
        String p = mobPath.toLowerCase(Locale.ROOT);
        return switch (p) {
            case "human", "player", "zombie", "husk", "drowned", "zombie_villager",
                 "skeleton", "stray", "bogged", "wither_skeleton", "parched",
                 "villager", "wandering_trader", "pillager", "vindicator", "evoker", "illusioner", "witch",
                 "piglin", "piglin_brute", "zombified_piglin",
                 "creeper", "enderman", "slime", "magma_cube", "sulfur_cube", "shulker", "iron_golem", "snow_golem",
                 "copper_golem", "pig", "cow", "mooshroom", "sheep", "warden",
                 "breeze", "blaze", "creaking", "strider" -> false;
            default -> true;
        };
    }

    public static boolean hasHeadFeaturesForSpecies(String mobPath) {
        if (mobPath.isBlank()) {
            return false;
        }
        String p = mobPath.toLowerCase(Locale.ROOT);
        return switch (p) {
            case "human", "player", "zombie", "husk", "drowned",
                 "skeleton", "stray", "bogged", "wither_skeleton", "parched",
                 "creeper", "enderman", "slime", "magma_cube", "sulfur_cube", "shulker", "snow_golem",
                 "allay", "vex", "spider", "cave_spider", "silverfish", "endermite",
                 "cod", "salmon", "tropical_fish", "pufferfish", "squid", "glow_squid",
                 "blaze", "ghast", "phantom", "breeze", "creaking", "tadpole", "frog" -> false;
            default -> true;
        };
    }

    public static float tailGrowthVisibleFrac(float torsoProgress) {
        return smoothRange(torsoProgress, 0.30f, 0.92f);
    }

    public static float tailAbsorbVisibleFrac(float torsoProgress) {
        return 1.0f - smoothRange(torsoProgress, 0.12f, 0.88f);
    }

    public record ChainSegmentWindow(float startFrac, float endFrac) {
        public static final ChainSegmentWindow FULL = new ChainSegmentWindow(0.0f, 1.0f);
        private static final float MIN_WINDOW_WIDTH = 0.08f;

        public ChainSegmentWindow {
            if (!Float.isFinite(startFrac) || !Float.isFinite(endFrac)) {
                throw new IllegalArgumentException("ChainSegmentWindow bounds must be finite: " + startFrac + ".." + endFrac);
            }
            if (startFrac < 0.0f || endFrac > 1.0f || startFrac > endFrac) {
                throw new IllegalArgumentException("ChainSegmentWindow bounds must satisfy 0 <= start <= end <= 1: " + startFrac + ".." + endFrac);
            }
        }

        public static ChainSegmentWindow fromArcBounds(float segStart, float segEnd, float chainMin, float chainMax) {
            if (!Float.isFinite(segStart) || !Float.isFinite(segEnd)
                    || !Float.isFinite(chainMin) || !Float.isFinite(chainMax)) {
                return FULL;
            }
            float total = chainMax - chainMin;
            if (total <= 1e-4f) {
                return FULL;
            }
            float rawStart = Math.min(segStart, segEnd);
            float rawEnd = Math.max(segStart, segEnd);
            float s = Math.max(0.0f, Math.min(1.0f, (rawStart - chainMin) / total));
            float e = Math.max(s, Math.min(1.0f, (rawEnd - chainMin) / total));
            if (e - s < MIN_WINDOW_WIDTH) {
                e = Math.min(1.0f, s + MIN_WINDOW_WIDTH);
                if (e - s < MIN_WINDOW_WIDTH) {
                    s = Math.max(0.0f, e - MIN_WINDOW_WIDTH);
                }
            }
            return new ChainSegmentWindow(s, e);
        }

        public float segmentGrowth(float totalGrowth) {
            if (!Float.isFinite(totalGrowth) || totalGrowth <= 0.0f) {
                return 0.0f;
            }
            if (totalGrowth >= 1.0f) {
                return 1.0f;
            }
            float width = endFrac - startFrac;
            if (width <= 1e-4f) {
                return totalGrowth >= startFrac ? 1.0f : 0.0f;
            }
            return Math.max(0.0f, Math.min(1.0f, (totalGrowth - startFrac) / width));
        }
    }

    public static String tailChainRootPath(String partPath) {
        if (partPath.isBlank()) {
            return "";
        }
        int start = 0;
        int len = partPath.length();
        while (start < len) {
            int slash = partPath.indexOf('/', start);
            int end = slash < 0 ? len : slash;
            if (end > start) {
                String seg = partPath.substring(start, end);
                if (classifyPartPath(seg) == PartRegion.TAIL) {
                    return partPath.substring(0, end);
                }
            }
            if (slash < 0) {
                break;
            }
            start = slash + 1;
        }
        return partPath;
    }

    public static String headAppendageChainRootPath(String partPath) {
        if (partPath.isBlank()) {
            return "";
        }
        int start = 0;
        int len = partPath.length();
        while (start < len) {
            int slash = partPath.indexOf('/', start);
            int end = slash < 0 ? len : slash;
            if (end > start) {
                String seg = partPath.substring(start, end);
                if (classifyPartPath(seg) == PartRegion.HEAD_APPENDAGE) {
                    return partPath.substring(0, end);
                }
            }
            if (slash < 0) {
                break;
            }
            start = slash + 1;
        }
        return partPath;
    }

    public static boolean isNeckCollarPath(String partPath) {
        if (partPath.isBlank()) {
            return false;
        }
        String[] segments = partPath.toLowerCase(Locale.ROOT).split("/");
        int minIndex = segments.length > 1 ? 1 : 0;
        for (int i = segments.length - 1; i >= minIndex; i--) {
            String seg = segments[i].trim();
            if (seg.isEmpty() || "root".equals(seg) || "bone".equals(seg) || "main".equals(seg)) {
                continue;
            }
            if (containsAny(seg, "mane", "ruff", "collar", "fluff", "frill", "neck_fur")) {
                return true;
            }
            if ("neck".equals(seg)
                    || containsAny(seg, "head", "skull", "cranium", "face", "eye", "jaw", "mouth", "tongue",
                    "torso", "chest", "body", "waist", "hips", "pelvis")) {
                return false;
            }
        }
        return false;
    }

    public static float neckCollarScale(float growth) {
        return 0.02f + 0.98f * smoothRange(growth, 0.0f, 1.0f);
    }

    public sealed interface OutwardDirection permits OutwardDirection.Indeterminate, OutwardDirection.Resolved {
        enum Indeterminate implements OutwardDirection {
            INSTANCE
        }

        record Resolved(ClipDirection direction) implements OutwardDirection {
        }
    }

    public static OutwardDirection pickLocalOutwardDirection(
            float localOutX,
            float localOutY,
            float localOutZ,
            float spanX,
            float spanY,
            float spanZ
    ) {
        if (!Float.isFinite(localOutX) || !Float.isFinite(localOutY) || !Float.isFinite(localOutZ)) {
            return OutwardDirection.Indeterminate.INSTANCE;
        }
        float scoreX = Math.abs(localOutX) * (0.35f + Math.max(0.0f, spanX));
        float scoreY = Math.abs(localOutY) * (0.35f + Math.max(0.0f, spanY));
        float scoreZ = Math.abs(localOutZ) * (0.35f + Math.max(0.0f, spanZ));
        float best = Math.max(scoreX, Math.max(scoreY, scoreZ));
        if (best <= 1e-5f) {
            return OutwardDirection.Indeterminate.INSTANCE;
        }
        if (scoreX >= scoreY && scoreX >= scoreZ) {
            return new OutwardDirection.Resolved(localOutX >= 0.0f ? ClipDirection.POS_X : ClipDirection.NEG_X);
        }
        if (scoreY >= scoreZ) {
            return new OutwardDirection.Resolved(localOutY >= 0.0f ? ClipDirection.POS_Y : ClipDirection.NEG_Y);
        }
        return new OutwardDirection.Resolved(localOutZ >= 0.0f ? ClipDirection.POS_Z : ClipDirection.NEG_Z);
    }

    public static boolean isDorsalTorsoFeaturePath(String partPath) {
        String low = partPath.toLowerCase(Locale.ROOT);
        return containsAny(low, "mane", "hump", "crest", "ridge", "sail", "dorsal", "spine");
    }

    public static OutwardDirection pickTorsoFeatureOutwardDirection(
            String partPath,
            float localOutX,
            float localOutY,
            float localOutZ,
            float spanX,
            float spanY,
            float spanZ
    ) {
        if (isDorsalTorsoFeaturePath(partPath)
                && Float.isFinite(localOutY)
                && Math.abs(localOutY) > 1e-4f
                && spanY > 1e-3f) {
            return new OutwardDirection.Resolved(localOutY < 0.0f ? ClipDirection.NEG_Y : ClipDirection.POS_Y);
        }
        return pickLocalOutwardDirection(localOutX, localOutY, localOutZ, spanX, spanY, spanZ);
    }

    public static ClipDirection pickTailClipDirection(
            float minX,
            float minY,
            float minZ,
            float maxX,
            float maxY,
            float maxZ
    ) {
        float spanX = Math.max(0.0f, maxX - minX);
        float spanY = Math.max(0.0f, maxY - minY);
        float spanZ = Math.max(0.0f, maxZ - minZ);
        float cx = (minX + maxX) * 0.5f;
        float cy = (minY + maxY) * 0.5f;
        float cz = (minZ + maxZ) * 0.5f;
        ClipDirection bestDir = ClipDirection.POS_Z;
        boolean hasBestDir = false;
        float bestScore = 0.0f;
        if (spanX > 1e-3f && Math.abs(cx) > 0.25f) {
            float scoreX = Math.min(Math.abs(cx), spanX * 0.5f);
            if (scoreX > bestScore) {
                bestScore = scoreX;
                bestDir = cx >= 0.0f ? ClipDirection.POS_X : ClipDirection.NEG_X;
                hasBestDir = true;
            }
        }
        if (spanY > 1e-3f && Math.abs(cy) > 0.25f) {
            float scoreY = Math.min(Math.abs(cy), spanY * 0.5f);
            if (scoreY > bestScore) {
                bestScore = scoreY;
                bestDir = cy >= 0.0f ? ClipDirection.POS_Y : ClipDirection.NEG_Y;
                hasBestDir = true;
            }
        }
        if (spanZ > 1e-3f && Math.abs(cz) > 0.25f) {
            float scoreZ = Math.min(Math.abs(cz), spanZ * 0.5f);
            if (scoreZ >= bestScore) {
                bestScore = scoreZ;
                bestDir = cz >= 0.0f ? ClipDirection.POS_Z : ClipDirection.NEG_Z;
                hasBestDir = true;
            }
        }
        if (hasBestDir && bestScore > 0.25f) {
            return bestDir;
        }
        if (spanZ >= spanY && spanZ >= spanX && spanZ > 1e-3f) {
            return ClipDirection.POS_Z;
        }
        if (spanY >= spanX && spanY > 1e-3f) {
            return ClipDirection.POS_Y;
        }
        return ClipDirection.POS_X;
    }

    public static ClipAxis pickTailClipAxis(float spanY, float spanZ) {
        return Math.abs(spanZ) > Math.abs(spanY) ? ClipAxis.Z : ClipAxis.Y;
    }

    public static float headAppendageGrowthVisibleFrac(float headProgress) {
        return smoothRange(headProgress, 0.25f, 0.92f);
    }

    public static float headAppendageAbsorbVisibleFrac(float headProgress) {
        return 1.0f - smoothRange(headProgress, 0.12f, 0.88f);
    }

    public static ClipDirection pickHeadAppendageDirection(
            String partPath,
            float spanX,
            float spanY,
            float spanZ,
            float centerX
    ) {
        String low = partPath.toLowerCase(Locale.ROOT);
        if (containsAny(low, "snout", "muzzle", "nose", "beak", "bill", "trunk", "tusk", "mandible")) {
            return ClipDirection.NEG_Z;
        }
        if (low.contains("gill") || low.contains("bristle")) {
            if (low.contains("top") && low.contains("gill")) {
                return ClipDirection.NEG_Y;
            }
            if (low.contains("left")) {
                return ClipDirection.POS_X;
            }
            if (low.contains("right")) {
                return ClipDirection.NEG_X;
            }
            return centerX < 0.0f ? ClipDirection.NEG_X : ClipDirection.POS_X;
        }
        if (containsAny(low, "horn", "antler", "crest", "feather", "comb", "antenna")) {
            return ClipDirection.NEG_Y;
        }
        if (containsEarToken(low)) {
            if (Math.abs(spanX) > Math.abs(spanY) * 1.15f) {
                if (low.contains("left")) {
                    return ClipDirection.POS_X;
                }
                if (low.contains("right")) {
                    return ClipDirection.NEG_X;
                }
                return centerX < 0.0f ? ClipDirection.NEG_X : ClipDirection.POS_X;
            }
            return ClipDirection.NEG_Y;
        }
        if (Math.abs(spanZ) > Math.abs(spanY) && Math.abs(spanZ) > Math.abs(spanX)) {
            return ClipDirection.NEG_Z;
        }
        if (Math.abs(spanX) > Math.abs(spanY) * 1.15f) {
            return centerX < 0.0f ? ClipDirection.NEG_X : ClipDirection.POS_X;
        }
        return ClipDirection.NEG_Y;
    }

    public sealed interface BakedAppendageMatch permits BakedAppendageMatch.None, BakedAppendageMatch.Matched {
        enum None implements BakedAppendageMatch {
            INSTANCE
        }

        record Matched(ClipDirection direction) implements BakedAppendageMatch {}
    }

    public record LimbAttachmentOffsets(
            float armSpreadX,
            float legSpreadX,
            float hipStretchY
    ) {
        public static final LimbAttachmentOffsets ZERO = new LimbAttachmentOffsets(0.0f, 0.0f, 0.0f);
    }

    public static LimbAttachmentOffsets computeLimbAttachmentOffsets(float bodyXScale, float bodyYScale) {
        if (!Float.isFinite(bodyXScale) || !Float.isFinite(bodyYScale)) {
            return LimbAttachmentOffsets.ZERO;
        }
        float xDelta = Math.max(-0.55f, Math.min(1.80f, bodyXScale - 1.0f));
        float yDelta = Math.max(-0.70f, Math.min(3.00f, bodyYScale - 1.0f));
        return new LimbAttachmentOffsets(4.0f * xDelta, 1.8f * xDelta, 12.0f * yDelta);
    }

    public static float headEnvelopeShrink(float headSwap) {
        if (!Float.isFinite(headSwap) || headSwap <= 0.0f) {
            return 1.0f;
        }
        float clamped = Math.min(1.0f, headSwap);
        return 1.0f - 0.14f * clamped;
    }

    public static BakedAppendageMatch detectBakedHeadAppendageDirection(
            float cubeMinX, float cubeMinY, float cubeMinZ,
            float cubeMaxX, float cubeMaxY, float cubeMaxZ,
            float skullMinX, float skullMinY, float skullMinZ,
            float skullMaxX, float skullMaxY, float skullMaxZ
    ) {
        float skullW = Math.max(1e-3f, skullMaxX - skullMinX);
        float skullH = Math.max(1e-3f, skullMaxY - skullMinY);
        float skullD = Math.max(1e-3f, skullMaxZ - skullMinZ);
        float skullVol = skullW * skullH * skullD;
        float cubeW = Math.max(0.0f, cubeMaxX - cubeMinX);
        float cubeH = Math.max(0.0f, cubeMaxY - cubeMinY);
        float cubeD = Math.max(0.0f, cubeMaxZ - cubeMinZ);
        float cubeVol = cubeW * cubeH * cubeD;
        if (cubeVol <= 1e-4f || cubeVol >= skullVol * 0.75f) {
            return BakedAppendageMatch.None.INSTANCE;
        }
        float cubeMidY = (cubeMinY + cubeMaxY) * 0.5f;
        float skullMidY = (skullMinY + skullMaxY) * 0.5f;
        float downProtrusion = cubeMaxY - skullMaxY;
        if (downProtrusion > skullH * 0.35f && cubeMidY > skullMidY) {
            return new BakedAppendageMatch.Matched(ClipDirection.POS_Y);
        }
        if (cubeVol >= skullVol * 0.55f) {
            return BakedAppendageMatch.None.INSTANCE;
        }
        float upProtrusion = skullMinY - cubeMinY;
        float fwdProtrusion = skullMinZ - cubeMinZ;
        float leftProtrusion = skullMinX - cubeMinX;
        float rightProtrusion = cubeMaxX - skullMaxX;
        if (upProtrusion > skullH * 0.12f && cubeMidY < skullMidY) {
            return new BakedAppendageMatch.Matched(ClipDirection.NEG_Y);
        }
        float cubeMidZ = (cubeMinZ + cubeMaxZ) * 0.5f;
        float skullMidZ = (skullMinZ + skullMaxZ) * 0.5f;
        if (fwdProtrusion > skullD * 0.12f && cubeMidZ < skullMidZ) {
            return new BakedAppendageMatch.Matched(ClipDirection.NEG_Z);
        }
        if (leftProtrusion > skullW * 0.18f && leftProtrusion >= rightProtrusion) {
            return new BakedAppendageMatch.Matched(ClipDirection.NEG_X);
        }
        if (rightProtrusion > skullW * 0.18f) {
            return new BakedAppendageMatch.Matched(ClipDirection.POS_X);
        }
        return BakedAppendageMatch.None.INSTANCE;
    }

    private static float clampScale(float v, float min, float max) {
        if (!Float.isFinite(v)) {
            return 1.0f;
        }
        return Math.max(min, Math.min(max, v));
    }
}

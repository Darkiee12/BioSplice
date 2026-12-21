package dev.biosplice.morph;

import dev.biosplice.type.RenderOpacity;
import dev.biosplice.type.UnitInterval;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ExtraLimbGrowthPlan {
    public static final int BASE_QUADRUPED_LEG_COUNT = 4;
    public static final float COMPLETE_THRESHOLD = 0.995f;
    private static final float STAGGERED_PAIR_SPAN = 0.72f;
    private static final Pattern TRAILING_LEG_INDEX = Pattern.compile("(?:leg|limb|foot|feet|claw|tentacle)[_-]?(\\d+)$");

    private ExtraLimbGrowthPlan() {}

    public record PairWindow(float start, float end) {
        public PairWindow {
            if (!Float.isFinite(start) || !Float.isFinite(end) || start < 0.0f || end > 1.0f || start > end) {
                throw new IllegalArgumentException("Invalid pair window: [" + start + ", " + end + "]");
            }
        }

        public float localProgress(float globalGrowth) {
            if (!Float.isFinite(globalGrowth)) {
                return 0.0f;
            }
            if (end <= start) {
                return globalGrowth >= end ? 1.0f : 0.0f;
            }
            return Math.max(0.0f, Math.min(1.0f, (globalGrowth - start) / (end - start)));
        }
    }

    public sealed interface LimbSlotRole permits LimbSlotRole.PrimaryLimb, LimbSlotRole.SupernumeraryLimb {
        PrimaryLimb PRIMARY = new PrimaryLimb();

        record PrimaryLimb() implements LimbSlotRole {}

        record SupernumeraryLimb(int pairIndex, int totalExtraPairs) implements LimbSlotRole {
            public SupernumeraryLimb {
                if (totalExtraPairs < 1) {
                    throw new IllegalArgumentException("totalExtraPairs must be >= 1");
                }
                if (pairIndex < 0 || pairIndex >= totalExtraPairs) {
                    throw new IllegalArgumentException("pairIndex out of range: " + pairIndex + "/" + totalExtraPairs);
                }
            }

            public PairWindow window() {
                if (totalExtraPairs <= 1) {
                    return new PairWindow(0.0f, 1.0f);
                }
                float span = STAGGERED_PAIR_SPAN;
                float step = (1.0f - span) / (totalExtraPairs - 1);
                float start = Math.max(0.0f, Math.min(1.0f - span, pairIndex * step));
                float end = Math.min(1.0f, start + span);
                return new PairWindow(start, end);
            }
        }
    }

    public sealed interface GrowthStage permits GrowthStage.Hidden, GrowthStage.GrowingBfs, GrowthStage.Complete {
        Hidden HIDDEN = new Hidden();
        Complete COMPLETE = new Complete();

        record Hidden() implements GrowthStage {}

        record GrowingBfs(UnitInterval progress) implements GrowthStage {
            public GrowingBfs {
                if (progress == null) {
                    throw new IllegalArgumentException("progress must not be null");
                }
            }
        }

        record Complete() implements GrowthStage {}

        static GrowthStage evaluate(UnitInterval bodyFeatureGrowth, boolean hasExtraLimbs) {
            if (!hasExtraLimbs) {
                return COMPLETE;
            }
            float p = bodyFeatureGrowth != null ? bodyFeatureGrowth.value() : 0.0f;
            if (p <= RenderOpacity.HIDDEN_THRESHOLD) {
                return HIDDEN;
            }
            if (p >= COMPLETE_THRESHOLD) {
                return COMPLETE;
            }
            return new GrowingBfs(bodyFeatureGrowth);
        }
    }

    public sealed interface PrimaryLimbReveal permits PrimaryLimbReveal.NormalSwap, PrimaryLimbReveal.OutwardClip {
        NormalSwap NORMAL_SWAP = new NormalSwap();

        record NormalSwap() implements PrimaryLimbReveal {}

        record OutwardClip(UnitInterval clipProgress, MorphProportionMath.ClipDirection direction) implements PrimaryLimbReveal {
            public OutwardClip {
                if (clipProgress == null) {
                    throw new IllegalArgumentException("clipProgress must not be null");
                }
                if (direction == null) {
                    throw new IllegalArgumentException("direction must not be null");
                }
            }
        }
    }

    public static boolean isExplicitMiddleLeg(String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            return false;
        }
        String leaf = leafSegment(rawPath);
        return leaf.contains("middle") || leaf.contains("_mid_") || leaf.startsWith("mid_") || leaf.endsWith("_mid");
    }

    public static LimbSlotRole classifyLegPart(String rawPath, int totalLegCount) {
        if (rawPath == null || rawPath.isBlank()) {
            return LimbSlotRole.PRIMARY;
        }
        String leaf = leafSegment(rawPath);
        if (leaf.contains("middle_front") || leaf.contains("mid_front") || leaf.contains("front_middle")) {
            return new LimbSlotRole.SupernumeraryLimb(0, 2);
        }
        if (leaf.contains("middle_hind") || leaf.contains("mid_hind") || leaf.contains("middle_back") || leaf.contains("mid_back") || leaf.contains("hind_middle") || leaf.contains("back_middle")) {
            return new LimbSlotRole.SupernumeraryLimb(1, 2);
        }
        if (isExplicitMiddleLeg(leaf)) {
            return new LimbSlotRole.SupernumeraryLimb(0, 1);
        }
        if (totalLegCount <= BASE_QUADRUPED_LEG_COUNT) {
            return LimbSlotRole.PRIMARY;
        }
        Matcher m = TRAILING_LEG_INDEX.matcher(leaf);
        if (m.find()) {
            int idx = Integer.parseInt(m.group(1));
            boolean sided = leaf.contains("left") || leaf.contains("right") || leaf.startsWith("l_") || leaf.startsWith("r_");
            int extraPairs = Math.max(1, (totalLegCount - BASE_QUADRUPED_LEG_COUNT + 1) / 2);
            if (sided && idx >= 3) {
                int pairIdx = Math.min(extraPairs - 1, idx - 3);
                return new LimbSlotRole.SupernumeraryLimb(pairIdx, extraPairs);
            }
            if (!sided && idx >= 5) {
                int pairIdx = Math.min(extraPairs - 1, (idx - 5) / 2);
                return new LimbSlotRole.SupernumeraryLimb(pairIdx, extraPairs);
            }
        }
        return LimbSlotRole.PRIMARY;
    }

    public static MorphProportionMath.ClipDirection pickOutwardLegDirection(
            String rawPath,
            float minX, float minY, float minZ,
            float maxX, float maxY, float maxZ
    ) {
        float sx = Math.abs(maxX - minX);
        float sy = Math.abs(maxY - minY);
        float sz = Math.abs(maxZ - minZ);
        if (sx >= sy && sx >= sz) {
            float absMinX = Math.abs(minX);
            float absMaxX = Math.abs(maxX);
            if (absMinX > absMaxX + 0.05f) {
                return MorphProportionMath.ClipDirection.NEG_X;
            }
            if (absMaxX > absMinX + 0.05f) {
                return MorphProportionMath.ClipDirection.POS_X;
            }
            String lower = rawPath != null ? rawPath.toLowerCase(Locale.ROOT) : "";
            if (lower.contains("right")) {
                return MorphProportionMath.ClipDirection.NEG_X;
            }
            if (lower.contains("left")) {
                return MorphProportionMath.ClipDirection.POS_X;
            }
            return MorphProportionMath.ClipDirection.POS_X;
        }
        return MorphProportionMath.pickTailClipDirection(minX, minY, minZ, maxX, maxY, maxZ);
    }

    public static PrimaryLimbReveal evaluatePrimaryLimbReveal(
            String rawPath,
            int totalLegCount,
            float limbsSwap,
            float minX, float minY, float minZ,
            float maxX, float maxY, float maxZ
    ) {
        if (totalLegCount <= BASE_QUADRUPED_LEG_COUNT) {
            return PrimaryLimbReveal.NORMAL_SWAP;
        }
        if (limbsSwap <= RenderOpacity.HIDDEN_THRESHOLD || limbsSwap >= COMPLETE_THRESHOLD) {
            return PrimaryLimbReveal.NORMAL_SWAP;
        }
        float sx = Math.abs(maxX - minX);
        float sy = Math.abs(maxY - minY);
        float sz = Math.abs(maxZ - minZ);
        if (sx > sy * 1.15f || sz > sy * 1.15f) {
            MorphProportionMath.ClipDirection dir = pickOutwardLegDirection(rawPath, minX, minY, minZ, maxX, maxY, maxZ);
            return new PrimaryLimbReveal.OutwardClip(UnitInterval.ofClamped(limbsSwap), dir);
        }
        return PrimaryLimbReveal.NORMAL_SWAP;
    }

    private static String leafSegment(String rawPath) {
        String p = rawPath.toLowerCase(Locale.ROOT);
        int slash = p.lastIndexOf('/');
        return slash >= 0 ? p.substring(slash + 1).trim() : p.trim();
    }
}

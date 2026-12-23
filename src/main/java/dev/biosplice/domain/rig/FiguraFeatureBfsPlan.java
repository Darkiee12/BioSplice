package dev.biosplice.domain.rig;

import dev.biosplice.morph.BfsPixelDiscovery;
import org.jspecify.annotations.NullMarked;

import java.util.ArrayList;
import java.util.List;

@NullMarked
public final class FiguraFeatureBfsPlan {
    private static final int ALPHA_OPAQUE_THRESHOLD = 16;

    private FiguraFeatureBfsPlan() {}

    public record FeatureUvRect(
            int minX,
            int minY,
            int maxXExclusive,
            int maxYExclusive,
            BfsPixelDiscovery.SeedEdge seedEdge,
            float windowStart,
            float windowEnd
    ) {
        public BfsPixelDiscovery.PixelRegion toPixelRegion() {
            return new BfsPixelDiscovery.PixelRegion(
                    minX,
                    minY,
                    maxXExclusive,
                    maxYExclusive,
                    seedEdge,
                    windowStart,
                    windowEnd
            );
        }
    }

    public sealed interface MaskState permits MaskState.Empty, MaskState.Active {
        enum Empty implements MaskState { INSTANCE }

        record Active(
                int width,
                int height,
                int[] sourceArgb,
                boolean[] exclusiveBodyMask,
                BfsPixelDiscovery.DiscoveryMap bodyDiscovery,
                boolean[] exclusiveHeadMask,
                BfsPixelDiscovery.DiscoveryMap headDiscovery
        ) implements MaskState {
            public int resolvePixelArgb(
                    int x,
                    int y,
                    float bodyFeatureProgress,
                    float headFeatureProgress,
                    boolean fullyRevealed
            ) {
                if (x < 0 || y < 0 || x >= width || y >= height) {
                    return 0;
                }
                int idx = y * width + x;
                int original = sourceArgb[idx];
                if (fullyRevealed) {
                    return original;
                }
                if (exclusiveBodyMask[idx]) {
                    return bodyDiscovery.isVisible(x, y, bodyFeatureProgress) ? original : 0x00000000;
                }
                if (exclusiveHeadMask[idx]) {
                    return headDiscovery.isVisible(x, y, headFeatureProgress) ? original : 0x00000000;
                }
                return original;
            }
        }
    }

    public static MaskState build(
            int width,
            int height,
            int[] sourceArgb,
            boolean[] coreUsedMask,
            List<FeatureUvRect> bodyRects,
            List<FeatureUvRect> headRects
    ) {
        int total = width * height;
        if (width <= 0
                || height <= 0
                || sourceArgb.length < total
                || coreUsedMask.length < total
                || (bodyRects.isEmpty() && headRects.isEmpty())) {
            return MaskState.Empty.INSTANCE;
        }
        boolean[] exclusiveBody = new boolean[total];
        boolean[] exclusiveHead = new boolean[total];
        int bodyPixelCount = markExclusiveMask(
                width, height, sourceArgb, coreUsedMask,
                PixelClaimMask.Unrestricted.INSTANCE, bodyRects, exclusiveBody
        );
        int headPixelCount = markExclusiveMask(
                width, height, sourceArgb, coreUsedMask,
                new PixelClaimMask.Excluding(exclusiveBody), headRects, exclusiveHead
        );
        if (bodyPixelCount == 0 && headPixelCount == 0) {
            return MaskState.Empty.INSTANCE;
        }
        List<BfsPixelDiscovery.PixelRegion> bodyRegions = new ArrayList<>(bodyRects.size());
        for (FeatureUvRect rect : bodyRects) {
            bodyRegions.add(rect.toPixelRegion());
        }
        List<BfsPixelDiscovery.PixelRegion> headRegions = new ArrayList<>(headRects.size());
        for (FeatureUvRect rect : headRects) {
            headRegions.add(rect.toPixelRegion());
        }
        BfsPixelDiscovery.DiscoveryMap bodyMap = bodyPixelCount > 0
                ? BfsPixelDiscovery.compute(width, height, exclusiveBody, bodyRegions)
                : BfsPixelDiscovery.compute(width, height, exclusiveBody, List.of());
        BfsPixelDiscovery.DiscoveryMap headMap = headPixelCount > 0
                ? BfsPixelDiscovery.compute(width, height, exclusiveHead, headRegions)
                : BfsPixelDiscovery.compute(width, height, exclusiveHead, List.of());
        return new MaskState.Active(
                width,
                height,
                sourceArgb.clone(),
                exclusiveBody,
                bodyMap,
                exclusiveHead,
                headMap
        );
    }

    private sealed interface PixelClaimMask permits
            PixelClaimMask.Unrestricted,
            PixelClaimMask.Excluding {
        enum Unrestricted implements PixelClaimMask { INSTANCE }

        record Excluding(boolean[] claimed) implements PixelClaimMask {}

        default boolean isClaimed(int idx) {
            return switch (this) {
                case Unrestricted _ -> false;
                case Excluding(boolean[] claimed) -> claimed[idx];
            };
        }
    }

    private static int markExclusiveMask(
            int width,
            int height,
            int[] sourceArgb,
            boolean[] coreUsedMask,
            PixelClaimMask claimMask,
            List<FeatureUvRect> rects,
            boolean[] outMask
    ) {
        int count = 0;
        for (FeatureUvRect rect : rects) {
            int x0 = Math.max(0, Math.min(width, rect.minX()));
            int y0 = Math.max(0, Math.min(height, rect.minY()));
            int x1 = Math.max(x0, Math.min(width, rect.maxXExclusive()));
            int y1 = Math.max(y0, Math.min(height, rect.maxYExclusive()));
            for (int y = y0; y < y1; y++) {
                int row = y * width;
                for (int x = x0; x < x1; x++) {
                    int idx = row + x;
                    if (outMask[idx] || coreUsedMask[idx] || claimMask.isClaimed(idx)) {
                        continue;
                    }
                    if (((sourceArgb[idx] >>> 24) & 0xFF) >= ALPHA_OPAQUE_THRESHOLD) {
                        outMask[idx] = true;
                        count++;
                    }
                }
            }
        }
        return count;
    }
}

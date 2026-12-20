package dev.biosplice.morph;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class TargetPaletteExtractor {
    public static final int FALLBACK_COLOR = 0xFF38BDF8;
    public static final double DOMINANCE_THRESHOLD = 0.25;
    private static final int MERGE_DISTANCE_SQ = 42 * 42;

    private TargetPaletteExtractor() {}

    public static int[] extractPalette(int[] argbPixels) {
        if (argbPixels == null || argbPixels.length == 0) {
            return new int[]{FALLBACK_COLOR};
        }
        Map<Integer, Bucket> buckets = new HashMap<>();
        int opaqueCount = 0;
        for (int argb : argbPixels) {
            int alpha = (argb >>> 24) & 0xFF;
            if (alpha < 128) {
                continue;
            }
            opaqueCount++;
            int r = (argb >>> 16) & 0xFF;
            int g = (argb >>> 8) & 0xFF;
            int b = argb & 0xFF;
            int key = ((r >>> 4) << 8) | ((g >>> 4) << 4) | (b >>> 4);
            Bucket bucket = buckets.computeIfAbsent(key, k -> new Bucket());
            bucket.count++;
            bucket.sumR += r;
            bucket.sumG += g;
            bucket.sumB += b;
        }
        if (opaqueCount == 0) {
            return new int[]{FALLBACK_COLOR};
        }

        List<Bucket> sorted = new ArrayList<>(buckets.values());
        sorted.sort(Comparator.comparingInt((Bucket b) -> b.count).reversed());

        List<Bucket> merged = new ArrayList<>();
        for (Bucket candidate : sorted) {
            int cr = candidate.avgR();
            int cg = candidate.avgG();
            int cb = candidate.avgB();
            Bucket host = null;
            for (Bucket existing : merged) {
                int dr = existing.avgR() - cr;
                int dg = existing.avgG() - cg;
                int db = existing.avgB() - cb;
                if (dr * dr + dg * dg + db * db <= MERGE_DISTANCE_SQ) {
                    host = existing;
                    break;
                }
            }
            if (host != null) {
                host.count += candidate.count;
                host.sumR += candidate.sumR;
                host.sumG += candidate.sumG;
                host.sumB += candidate.sumB;
            } else {
                merged.add(candidate.copy());
            }
        }
        merged.sort(Comparator.comparingInt((Bucket b) -> b.count).reversed());

        List<Integer> dominant = new ArrayList<>();
        for (Bucket b : merged) {
            double share = (double) b.count / (double) opaqueCount;
            if (share > DOMINANCE_THRESHOLD) {
                dominant.add(b.toArgb());
            }
        }
        if (dominant.isEmpty()) {
            int limit = Math.min(3, merged.size());
            for (int i = 0; i < limit; i++) {
                dominant.add(merged.get(i).toArgb());
            }
        }
        int[] out = new int[dominant.size()];
        for (int i = 0; i < dominant.size(); i++) {
            out[i] = dominant.get(i);
        }
        return out;
    }

    public static void markUvQuad(
            boolean[] mask,
            int width,
            int height,
            float minU,
            float minV,
            float maxU,
            float maxV
    ) {
        if (mask == null || width <= 0 || height <= 0 || mask.length < width * height) {
            return;
        }
        float u0 = Math.max(0.0f, Math.min(1.0f, Math.min(minU, maxU)));
        float u1 = Math.max(0.0f, Math.min(1.0f, Math.max(minU, maxU)));
        float v0 = Math.max(0.0f, Math.min(1.0f, Math.min(minV, maxV)));
        float v1 = Math.max(0.0f, Math.min(1.0f, Math.max(minV, maxV)));
        int x0 = Math.max(0, Math.min(width - 1, (int) Math.floor(u0 * width)));
        int x1 = Math.max(x0 + 1, Math.min(width, (int) Math.ceil(u1 * width)));
        int y0 = Math.max(0, Math.min(height - 1, (int) Math.floor(v0 * height)));
        int y1 = Math.max(y0 + 1, Math.min(height, (int) Math.ceil(v1 * height)));
        for (int y = y0; y < y1; y++) {
            int row = y * width;
            for (int x = x0; x < x1; x++) {
                mask[row + x] = true;
            }
        }
    }

    public static int[] maskPixelsByUv(int[] argbPixels, boolean[] usedUvMask) {
        if (argbPixels == null || usedUvMask == null || usedUvMask.length != argbPixels.length) {
            return argbPixels;
        }
        boolean anyMarked = false;
        for (boolean marked : usedUvMask) {
            if (marked) {
                anyMarked = true;
                break;
            }
        }
        if (!anyMarked) {
            return argbPixels;
        }
        int[] out = new int[argbPixels.length];
        for (int i = 0; i < argbPixels.length; i++) {
            out[i] = usedUvMask[i] ? argbPixels[i] : 0x00000000;
        }
        return out;
    }

    public static int colorAt(int[] palette, int pulseIndex) {
        if (palette == null || palette.length == 0) {
            return FALLBACK_COLOR;
        }
        return palette[Math.floorMod(pulseIndex, palette.length)];
    }

    private static final class Bucket {
        int count;
        long sumR;
        long sumG;
        long sumB;

        int avgR() {
            return count <= 0 ? 0 : (int) (sumR / count);
        }

        int avgG() {
            return count <= 0 ? 0 : (int) (sumG / count);
        }

        int avgB() {
            return count <= 0 ? 0 : (int) (sumB / count);
        }

        int toArgb() {
            return 0xFF000000 | (avgR() << 16) | (avgG() << 8) | avgB();
        }

        Bucket copy() {
            Bucket b = new Bucket();
            b.count = this.count;
            b.sumR = this.sumR;
            b.sumG = this.sumG;
            b.sumB = this.sumB;
            return b;
        }
    }
}

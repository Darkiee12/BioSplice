package dev.biosplice.morph;

import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;

public final class BfsPixelDiscovery {
    private static final int ORTHOGONAL_COST = 10;
    private static final int DIAGONAL_COST = 14;
    private static final int[] DX = {-1, 1, 0, 0, -1, -1, 1, 1};
    private static final int[] DY = {0, 0, -1, 1, -1, 1, -1, 1};
    private static final int[] STEP_COST = {
            ORTHOGONAL_COST, ORTHOGONAL_COST, ORTHOGONAL_COST, ORTHOGONAL_COST,
            DIAGONAL_COST, DIAGONAL_COST, DIAGONAL_COST, DIAGONAL_COST
    };

    public enum SeedEdge {
        MIN_X,
        MAX_X,
        MIN_Y,
        MAX_Y
    }

    public record PixelRegion(
            int minX,
            int minY,
            int maxXExclusive,
            int maxYExclusive,
            SeedEdge seedEdge,
            float windowStart,
            float windowEnd
    ) {
        public PixelRegion {
            windowStart = clamp01(windowStart);
            windowEnd = Math.max(windowStart, clamp01(windowEnd));
        }

        public boolean isEmpty() {
            return maxXExclusive <= minX || maxYExclusive <= minY;
        }
    }

    public record DiscoveryMap(int width, int height, float[] thresholds) {
        public boolean isVisible(int x, int y, float progress) {
            if (x < 0 || y < 0 || x >= width || y >= height) {
                return false;
            }
            float t = thresholds[y * width + x];
            if (t < 0.0f) {
                return false;
            }
            if (progress <= 0.005f) {
                return false;
            }
            if (progress >= 0.995f) {
                return true;
            }
            return t <= progress;
        }

        public float thresholdAt(int x, int y) {
            if (x < 0 || y < 0 || x >= width || y >= height) {
                return -1.0f;
            }
            return thresholds[y * width + x];
        }
    }

    private BfsPixelDiscovery() {}

    public static DiscoveryMap compute(int width, int height, boolean[] opaqueMask, List<PixelRegion> regions) {
        int total = Math.max(0, width) * Math.max(0, height);
        float[] thresholds = new float[total];
        Arrays.fill(thresholds, -1.0f);
        if (width <= 0 || height <= 0 || opaqueMask == null || opaqueMask.length < total || regions == null || regions.isEmpty()) {
            return new DiscoveryMap(Math.max(0, width), Math.max(0, height), thresholds);
        }
        for (PixelRegion raw : regions) {
            if (raw == null) {
                continue;
            }
            PixelRegion clamped = clampRegion(raw, width, height);
            if (clamped.isEmpty()) {
                continue;
            }
            computeRegionInto(width, opaqueMask, clamped, thresholds);
        }
        return new DiscoveryMap(width, height, thresholds);
    }

    private static PixelRegion clampRegion(PixelRegion region, int width, int height) {
        int x0 = Math.max(0, Math.min(width, region.minX()));
        int y0 = Math.max(0, Math.min(height, region.minY()));
        int x1 = Math.max(x0, Math.min(width, region.maxXExclusive()));
        int y1 = Math.max(y0, Math.min(height, region.maxYExclusive()));
        return new PixelRegion(x0, y0, x1, y1, region.seedEdge(), region.windowStart(), region.windowEnd());
    }

    private static void computeRegionInto(int texWidth, boolean[] opaqueMask, PixelRegion region, float[] outThresholds) {
        int rw = region.maxXExclusive() - region.minX();
        int rh = region.maxYExclusive() - region.minY();
        int count = rw * rh;
        int[] dist = new int[count];
        Arrays.fill(dist, Integer.MAX_VALUE);

        int minEdgeDist = Integer.MAX_VALUE;
        int opaqueCount = 0;
        for (int ly = 0; ly < rh; ly++) {
            int gy = region.minY() + ly;
            int row = gy * texWidth;
            for (int lx = 0; lx < rw; lx++) {
                int gx = region.minX() + lx;
                if (!opaqueMask[row + gx]) {
                    continue;
                }
                opaqueCount++;
                int edgeDist = edgeDistance(lx, ly, rw, rh, region.seedEdge());
                if (edgeDist < minEdgeDist) {
                    minEdgeDist = edgeDist;
                }
            }
        }
        if (opaqueCount == 0) {
            return;
        }

        PriorityQueue<Long> queue = new PriorityQueue<>();
        for (int ly = 0; ly < rh; ly++) {
            int gy = region.minY() + ly;
            int row = gy * texWidth;
            for (int lx = 0; lx < rw; lx++) {
                int gx = region.minX() + lx;
                if (!opaqueMask[row + gx]) {
                    continue;
                }
                if (edgeDistance(lx, ly, rw, rh, region.seedEdge()) == minEdgeDist) {
                    int localIdx = ly * rw + lx;
                    dist[localIdx] = 0;
                    queue.add(packNode(0, localIdx));
                }
            }
        }

        drainBfs(texWidth, opaqueMask, region, rw, rh, dist, queue);

        while (true) {
            int bridgeLocalIdx = -1;
            int bridgeCost = Integer.MAX_VALUE;
            int bestGapSq = Integer.MAX_VALUE;
            for (int ly = 0; ly < rh; ly++) {
                int gy = region.minY() + ly;
                int row = gy * texWidth;
                for (int lx = 0; lx < rw; lx++) {
                    int localIdx = ly * rw + lx;
                    if (!opaqueMask[row + region.minX() + lx] || dist[localIdx] != Integer.MAX_VALUE) {
                        continue;
                    }
                    int nearestVisitedCost = Integer.MAX_VALUE;
                    int nearestGapSq = Integer.MAX_VALUE;
                    for (int vy = 0; vy < rh; vy++) {
                        int vRow = vy * rw;
                        for (int vx = 0; vx < rw; vx++) {
                            int vDist = dist[vRow + vx];
                            if (vDist == Integer.MAX_VALUE) {
                                continue;
                            }
                            int ddx = lx - vx;
                            int ddy = ly - vy;
                            int gapSq = ddx * ddx + ddy * ddy;
                            if (gapSq < nearestGapSq || (gapSq == nearestGapSq && vDist < nearestVisitedCost)) {
                                nearestGapSq = gapSq;
                                nearestVisitedCost = vDist;
                            }
                        }
                    }
                    if (nearestVisitedCost != Integer.MAX_VALUE) {
                        int candidateCost = nearestVisitedCost + Math.max(ORTHOGONAL_COST, Math.round((float) Math.sqrt(nearestGapSq) * ORTHOGONAL_COST));
                        if (nearestGapSq < bestGapSq || (nearestGapSq == bestGapSq && candidateCost < bridgeCost)) {
                            bestGapSq = nearestGapSq;
                            bridgeCost = candidateCost;
                            bridgeLocalIdx = localIdx;
                        }
                    }
                }
            }
            if (bridgeLocalIdx < 0) {
                break;
            }
            dist[bridgeLocalIdx] = bridgeCost;
            queue.add(packNode(bridgeCost, bridgeLocalIdx));
            drainBfs(texWidth, opaqueMask, region, rw, rh, dist, queue);
        }

        int maxCost = 0;
        for (int i = 0; i < count; i++) {
            if (dist[i] != Integer.MAX_VALUE && dist[i] > maxCost) {
                maxCost = dist[i];
            }
        }

        float winSpan = region.windowEnd() - region.windowStart();
        for (int ly = 0; ly < rh; ly++) {
            int gy = region.minY() + ly;
            int gRow = gy * texWidth;
            int lRow = ly * rw;
            for (int lx = 0; lx < rw; lx++) {
                int d = dist[lRow + lx];
                if (d == Integer.MAX_VALUE) {
                    continue;
                }
                float localNorm = maxCost > 0 ? (d / (float) maxCost) : 0.0f;
                float threshold = clamp01(region.windowStart() + localNorm * winSpan);
                int gIdx = gRow + region.minX() + lx;
                if (outThresholds[gIdx] < 0.0f || threshold < outThresholds[gIdx]) {
                    outThresholds[gIdx] = threshold;
                }
            }
        }
    }

    private static void drainBfs(
            int texWidth,
            boolean[] opaqueMask,
            PixelRegion region,
            int rw,
            int rh,
            int[] dist,
            PriorityQueue<Long> queue
    ) {
        while (!queue.isEmpty()) {
            long packed = queue.poll();
            int curDist = (int) (packed >>> 32);
            int curIdx = (int) packed;
            if (curDist > dist[curIdx]) {
                continue;
            }
            int cx = curIdx % rw;
            int cy = curIdx / rw;
            for (int i = 0; i < DX.length; i++) {
                int nx = cx + DX[i];
                int ny = cy + DY[i];
                if (nx < 0 || ny < 0 || nx >= rw || ny >= rh) {
                    continue;
                }
                int gx = region.minX() + nx;
                int gy = region.minY() + ny;
                if (!opaqueMask[gy * texWidth + gx]) {
                    continue;
                }
                int nextIdx = ny * rw + nx;
                int nextDist = curDist + STEP_COST[i];
                if (nextDist < dist[nextIdx]) {
                    dist[nextIdx] = nextDist;
                    queue.add(packNode(nextDist, nextIdx));
                }
            }
        }
    }

    private static long packNode(int dist, int localIdx) {
        return (((long) dist) << 32) | (localIdx & 0xFFFFFFFFL);
    }

    private static int edgeDistance(int lx, int ly, int rw, int rh, SeedEdge edge) {
        return switch (edge) {
            case MIN_X -> lx;
            case MAX_X -> (rw - 1) - lx;
            case MIN_Y -> ly;
            case MAX_Y -> (rh - 1) - ly;
        };
    }

    private static float clamp01(float value) {
        return Math.max(0.0f, Math.min(1.0f, value));
    }
}

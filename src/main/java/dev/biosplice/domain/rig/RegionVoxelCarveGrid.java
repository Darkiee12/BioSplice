package dev.biosplice.domain.rig;

import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.morph.MorphProportionMath;
import org.jspecify.annotations.NullMarked;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@NullMarked
public final class RegionVoxelCarveGrid {
    public static final int DEFAULT_GRID_RES = 4;
    private static final float SURFACE_COVER_END = 0.18f;
    private static final float CELL_SHRINK_SPAN = 0.36f;
    private static final float MIN_VISIBLE_EXTENT = 0.002f;

    private RegionVoxelCarveGrid() {}

    public record SamplePoint(float x, float y, float z, int argb) {}

    public sealed interface CellRenderState permits
            CellRenderState.Vanished,
            CellRenderState.Visible {
        enum Vanished implements CellRenderState { INSTANCE }

        record Visible(
                float minX,
                float minY,
                float minZ,
                float maxX,
                float maxY,
                float maxZ,
                int argb
        ) implements CellRenderState {}
    }

    public record CarveCell(
            float centerX,
            float centerY,
            float centerZ,
            float halfX,
            float halfY,
            float halfZ,
            float inwardTargetX,
            float inwardTargetY,
            float inwardTargetZ,
            float shellDepth,
            boolean surfaceCover,
            int argb
    ) {
        public CellRenderState evaluate(float carveProgress) {
            float p = Float.isFinite(carveProgress) ? Math.max(0.0f, Math.min(1.0f, carveProgress)) : 1.0f;
            float local;
            if (surfaceCover) {
                local = MorphProportionMath.smoothRange(p, 0.0f, SURFACE_COVER_END);
            } else {
                float start = shellDepth * (1.0f - CELL_SHRINK_SPAN);
                float end = Math.min(1.0f, start + CELL_SHRINK_SPAN);
                local = MorphProportionMath.smoothRange(p, start, end);
            }
            if (local >= 0.99f) {
                return CellRenderState.Vanished.INSTANCE;
            }
            float scale = 1.0f - local;
            float hx = halfX * scale;
            float hy = halfY * scale;
            float hz = halfZ * scale;
            if (hx < MIN_VISIBLE_EXTENT || hy < MIN_VISIBLE_EXTENT || hz < MIN_VISIBLE_EXTENT) {
                return CellRenderState.Vanished.INSTANCE;
            }
            float pull = surfaceCover ? local * 0.25f : local * 0.82f;
            float cx = centerX + (inwardTargetX - centerX) * pull;
            float cy = centerY + (inwardTargetY - centerY) * pull;
            float cz = centerZ + (inwardTargetZ - centerZ) * pull;
            int baseAlpha = (argb >>> 24) & 0xFF;
            int alpha = Math.max(24, Math.min(255, Math.round(baseAlpha * (1.0f - local * 0.65f))));
            int tinted = (alpha << 24) | (argb & 0x00FFFFFF);
            return new CellRenderState.Visible(cx - hx, cy - hy, cz - hz, cx + hx, cy + hy, cz + hz, tinted);
        }
    }

    public record SlabBounds(
            float minX,
            float minY,
            float minZ,
            float maxX,
            float maxY,
            float maxZ,
            int argb
    ) {
        public SlabBounds {
            if (!Float.isFinite(minX) || !Float.isFinite(minY) || !Float.isFinite(minZ)
                    || !Float.isFinite(maxX) || !Float.isFinite(maxY) || !Float.isFinite(maxZ)
                    || maxX < minX || maxY < minY || maxZ < minZ) {
                throw new IllegalArgumentException("SlabBounds must be finite with min <= max");
            }
        }
    }

    public sealed interface SlabGeometry permits SlabGeometry.SingleBox, SlabGeometry.SteppedSlabs {
        record SingleBox(SlabBounds box) implements SlabGeometry {}

        record SteppedSlabs(List<SlabBounds> slabs) implements SlabGeometry {
            public SteppedSlabs {
                if (slabs.size() < 2) {
                    throw new IllegalArgumentException("SteppedSlabs requires at least 2 slabs");
                }
                slabs = List.copyOf(slabs);
            }
        }
    }

    public sealed interface RegionCarveVolume permits
            RegionCarveVolume.Unavailable,
            RegionCarveVolume.VoxelGrid {
        enum Unavailable implements RegionCarveVolume { INSTANCE }

        record VoxelGrid(
                float minX,
                float minY,
                float minZ,
                float maxX,
                float maxY,
                float maxZ,
                int resX,
                int resY,
                int resZ,
                int dominantArgb,
                List<CarveCell> cells,
                SlabGeometry slabGeometry
        ) implements RegionCarveVolume {
            public VoxelGrid {
                if (resX <= 0 || resY <= 0 || resZ <= 0) {
                    throw new IllegalArgumentException("VoxelGrid resolution must be positive");
                }
                cells = List.copyOf(cells);
            }
        }
    }

    public record AvatarCarveVolumes(
            RegionCarveVolume leftLeg,
            RegionCarveVolume rightLeg,
            RegionCarveVolume leftArm,
            RegionCarveVolume rightArm,
            RegionCarveVolume torso,
            RegionCarveVolume head
    ) {
        public static final AvatarCarveVolumes EMPTY = new AvatarCarveVolumes(
                RegionCarveVolume.Unavailable.INSTANCE,
                RegionCarveVolume.Unavailable.INSTANCE,
                RegionCarveVolume.Unavailable.INSTANCE,
                RegionCarveVolume.Unavailable.INSTANCE,
                RegionCarveVolume.Unavailable.INSTANCE,
                RegionCarveVolume.Unavailable.INSTANCE
        );

        public RegionCarveVolume forRegion(BodyRegion region) {
            return switch (region) {
                case LEFT_LEG -> leftLeg;
                case RIGHT_LEG -> rightLeg;
                case LEFT_ARM -> leftArm;
                case RIGHT_ARM -> rightArm;
                case TORSO, CAPE, ELYTRA -> torso;
                case HEAD -> head;
            };
        }
    }

    private static final float MIN_PLANAR_AXIS_EXTENT = 0.04f;
    private static final float UPPER_CUFF_BAND_START = 0.72f;
    private static final float UPPER_CUFF_BAND_END = 0.92f;
    private static final float LOWER_CUFF_BAND_START = 0.64f;
    private static final float LOWER_CUFF_BAND_END = 0.79f;
    private static final int MIN_CUFF_BAND_SAMPLES = 4;

    public static MorphProportionMath.PartBounds measureCuffCrossSectionBounds(
            MorphProportionMath.PartBounds fullBounds,
            List<SamplePoint> samples,
            boolean isUpper,
            int alphaOpaqueThreshold
    ) {
        if (!fullBounds.isValid() || samples.size() < MIN_CUFF_BAND_SAMPLES) {
            return fullBounds;
        }
        float sizeY = fullBounds.sizeY();
        if (sizeY < 0.08f) {
            return fullBounds;
        }
        float bandStart = fullBounds.minY() + sizeY * (isUpper ? UPPER_CUFF_BAND_START : LOWER_CUFF_BAND_START);
        float bandEnd = fullBounds.minY() + sizeY * (isUpper ? UPPER_CUFF_BAND_END : LOWER_CUFF_BAND_END);
        float minX = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float minZ = Float.POSITIVE_INFINITY;
        float maxZ = Float.NEGATIVE_INFINITY;
        int count = 0;
        for (SamplePoint sp : samples) {
            if (((sp.argb() >>> 24) & 0xFF) < alphaOpaqueThreshold) {
                continue;
            }
            if (sp.y() >= bandStart && sp.y() <= bandEnd) {
                minX = Math.min(minX, sp.x());
                maxX = Math.max(maxX, sp.x());
                minZ = Math.min(minZ, sp.z());
                maxZ = Math.max(maxZ, sp.z());
                count++;
            }
        }
        if (count < MIN_CUFF_BAND_SAMPLES || !Float.isFinite(minX) || (maxX - minX) < 0.02f || (maxZ - minZ) < 0.02f) {
            return fullBounds;
        }
        return new MorphProportionMath.PartBounds(
                minX,
                fullBounds.minY(),
                minZ,
                maxX,
                fullBounds.maxY(),
                maxZ
        );
    }

    public static RegionCarveVolume build(
            MorphProportionMath.PartBounds bounds,
            List<SamplePoint> samples,
            int fallbackArgb,
            int gridRes
    ) {
        if (!bounds.isValid() || gridRes < 2) {
            return RegionCarveVolume.Unavailable.INSTANCE;
        }
        float rawSizeX = bounds.maxX() - bounds.minX();
        float rawSizeY = bounds.maxY() - bounds.minY();
        float rawSizeZ = bounds.maxZ() - bounds.minZ();
        if (Math.max(rawSizeX, Math.max(rawSizeY, rawSizeZ)) < 0.01f) {
            return RegionCarveVolume.Unavailable.INSTANCE;
        }
        float minX = bounds.minX();
        float maxX = bounds.maxX();
        float minY = bounds.minY();
        float maxY = bounds.maxY();
        float minZ = bounds.minZ();
        float maxZ = bounds.maxZ();
        if (rawSizeX < MIN_PLANAR_AXIS_EXTENT) {
            float mid = (minX + maxX) * 0.5f;
            minX = mid - MIN_PLANAR_AXIS_EXTENT * 0.5f;
            maxX = mid + MIN_PLANAR_AXIS_EXTENT * 0.5f;
        }
        if (rawSizeY < MIN_PLANAR_AXIS_EXTENT) {
            float mid = (minY + maxY) * 0.5f;
            minY = mid - MIN_PLANAR_AXIS_EXTENT * 0.5f;
            maxY = mid + MIN_PLANAR_AXIS_EXTENT * 0.5f;
        }
        if (rawSizeZ < MIN_PLANAR_AXIS_EXTENT) {
            float mid = (minZ + maxZ) * 0.5f;
            minZ = mid - MIN_PLANAR_AXIS_EXTENT * 0.5f;
            maxZ = mid + MIN_PLANAR_AXIS_EXTENT * 0.5f;
        }
        float sizeX = maxX - minX;
        float sizeY = maxY - minY;
        float sizeZ = maxZ - minZ;
        int res = Math.min(6, gridRes);
        int total = res * res * res;
        boolean[] occupied = new boolean[total];
        long[] sumR = new long[total];
        long[] sumG = new long[total];
        long[] sumB = new long[total];
        int[] count = new int[total];
        int opaqueFallback = (fallbackArgb & 0x00FFFFFF) | 0xFF000000;

        for (SamplePoint s : samples) {
            int ix = clampCell((s.x() - minX) / sizeX, res);
            int iy = clampCell((s.y() - minY) / sizeY, res);
            int iz = clampCell((s.z() - minZ) / sizeZ, res);
            int idx = cellIndex(ix, iy, iz, res);
            occupied[idx] = true;
            int a = (s.argb() >>> 24) & 0xFF;
            if (a >= 96) {
                sumR[idx] += (s.argb() >>> 16) & 0xFF;
                sumG[idx] += (s.argb() >>> 8) & 0xFF;
                sumB[idx] += s.argb() & 0xFF;
                count[idx]++;
            }
        }

        int[] cellColor = new int[total];
        Arrays.fill(cellColor, opaqueFallback);
        int[] nearestOccupied = new int[total];
        Arrays.fill(nearestOccupied, -1);
        ArrayDeque<Integer> colorQueue = new ArrayDeque<>();
        int occupiedCount = 0;

        for (int idx = 0; idx < total; idx++) {
            if (occupied[idx]) {
                occupiedCount++;
                nearestOccupied[idx] = idx;
                if (count[idx] > 0) {
                    int r = (int) (sumR[idx] / count[idx]);
                    int g = (int) (sumG[idx] / count[idx]);
                    int b = (int) (sumB[idx] / count[idx]);
                    cellColor[idx] = 0xFF000000 | (r << 16) | (g << 8) | b;
                }
                colorQueue.add(idx);
            }
        }

        int[] dx = {1, -1, 0, 0, 0, 0};
        int[] dy = {0, 0, 1, -1, 0, 0};
        int[] dz = {0, 0, 0, 0, 1, -1};

        while (!colorQueue.isEmpty()) {
            int cur = colorQueue.poll();
            int cz = cur / (res * res);
            int rem = cur % (res * res);
            int cy = rem / res;
            int cx = rem % res;
            for (int d = 0; d < 6; d++) {
                int nx = cx + dx[d];
                int ny = cy + dy[d];
                int nz = cz + dz[d];
                if (nx < 0 || nx >= res || ny < 0 || ny >= res || nz < 0 || nz >= res) {
                    continue;
                }
                int nIdx = cellIndex(nx, ny, nz, res);
                if (nearestOccupied[nIdx] < 0) {
                    nearestOccupied[nIdx] = nearestOccupied[cur];
                    cellColor[nIdx] = cellColor[cur];
                    colorQueue.add(nIdx);
                }
            }
        }

        float stepX = sizeX / res;
        float stepY = sizeY / res;
        float stepZ = sizeZ / res;
        float halfX = stepX * 0.51f;
        float halfY = stepY * 0.51f;
        float halfZ = stepZ * 0.51f;
        int maxWallDist = Math.max(1, (res - 1) / 2);
        List<CarveCell> cells = new ArrayList<>(total);

        for (int iz = 0; iz < res; iz++) {
            for (int iy = 0; iy < res; iy++) {
                for (int ix = 0; ix < res; ix++) {
                    int idx = cellIndex(ix, iy, iz, res);
                    boolean onOuterWall = ix == 0 || ix == res - 1
                            || iy == 0 || iy == res - 1
                            || iz == 0 || iz == res - 1;
                    boolean isOccupied = occupied[idx] && occupiedCount > 0;
                    if (isOccupied && !onOuterWall) {
                        continue;
                    }
                    float cx = minX + (ix + 0.5f) * stepX;
                    float cy = minY + (iy + 0.5f) * stepY;
                    float cz = minZ + (iz + 0.5f) * stepZ;

                    float targetX = (minX + maxX) * 0.5f;
                    float targetY = (minY + maxY) * 0.5f;
                    float targetZ = (minZ + maxZ) * 0.5f;
                    int nearIdx = nearestOccupied[idx];
                    if (nearIdx >= 0) {
                        int nz = nearIdx / (res * res);
                        int nRem = nearIdx % (res * res);
                        int ny = nRem / res;
                        int nx = nRem % res;
                        targetX = minX + (nx + 0.5f) * stepX;
                        targetY = minY + (ny + 0.5f) * stepY;
                        targetZ = minZ + (nz + 0.5f) * stepZ;
                    }

                    int distFromWall = Math.min(
                            Math.min(ix, res - 1 - ix),
                            Math.min(Math.min(iy, res - 1 - iy), Math.min(iz, res - 1 - iz))
                    );
                    float shellDepth = Math.max(0.0f, Math.min(1.0f, distFromWall / (float) maxWallDist));
                    cells.add(new CarveCell(
                            cx, cy, cz,
                            halfX, halfY, halfZ,
                            targetX, targetY, targetZ,
                            shellDepth,
                            isOccupied,
                            cellColor[idx]
                    ));
                }
            }
        }

        if (cells.isEmpty()) {
            return RegionCarveVolume.Unavailable.INSTANCE;
        }
        int dominantArgb = computeDominantArgb(samples, opaqueFallback);
        List<SlabBounds> slabs = buildHorizontalSlabs(minX, minY, minZ, maxX, maxY, maxZ, samples, dominantArgb, res);
        SlabGeometry slabGeometry = slabs.size() >= 2
                ? new SlabGeometry.SteppedSlabs(slabs)
                : new SlabGeometry.SingleBox(new SlabBounds(minX, minY, minZ, maxX, maxY, maxZ, dominantArgb));
        return new RegionCarveVolume.VoxelGrid(
                minX, minY, minZ,
                maxX, maxY, maxZ,
                res, res, res,
                dominantArgb,
                cells,
                slabGeometry
        );
    }

    private static int computeDominantArgb(List<SamplePoint> samples, int fallbackArgb) {
        long rSum = 0L;
        long gSum = 0L;
        long bSum = 0L;
        int count = 0;
        for (SamplePoint s : samples) {
            if (((s.argb() >>> 24) & 0xFF) < 96) {
                continue;
            }
            rSum += (s.argb() >>> 16) & 0xFF;
            gSum += (s.argb() >>> 8) & 0xFF;
            bSum += s.argb() & 0xFF;
            count++;
        }
        if (count == 0) {
            return fallbackArgb | 0xFF000000;
        }
        int r = (int) Math.min(255L, rSum / count);
        int g = (int) Math.min(255L, gSum / count);
        int b = (int) Math.min(255L, bSum / count);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static List<SlabBounds> buildHorizontalSlabs(
            float minX,
            float minY,
            float minZ,
            float maxX,
            float maxY,
            float maxZ,
            List<SamplePoint> samples,
            int fallbackArgb,
            int slabCount
    ) {
        int count = Math.max(2, Math.min(6, slabCount));
        float sizeY = maxY - minY;
        float slabH = sizeY / count;
        float[] sMinX = new float[count];
        float[] sMaxX = new float[count];
        float[] sMinZ = new float[count];
        float[] sMaxZ = new float[count];
        long[] sumR = new long[count];
        long[] sumG = new long[count];
        long[] sumB = new long[count];
        int[] colorCnt = new int[count];
        boolean[] hasSamples = new boolean[count];
        Arrays.fill(sMinX, Float.POSITIVE_INFINITY);
        Arrays.fill(sMaxX, Float.NEGATIVE_INFINITY);
        Arrays.fill(sMinZ, Float.POSITIVE_INFINITY);
        Arrays.fill(sMaxZ, Float.NEGATIVE_INFINITY);

        for (SamplePoint s : samples) {
            int k = clampCell((s.y() - minY) / sizeY, count);
            hasSamples[k] = true;
            if (s.x() < sMinX[k]) sMinX[k] = s.x();
            if (s.x() > sMaxX[k]) sMaxX[k] = s.x();
            if (s.z() < sMinZ[k]) sMinZ[k] = s.z();
            if (s.z() > sMaxZ[k]) sMaxZ[k] = s.z();
            int a = (s.argb() >>> 24) & 0xFF;
            if (a >= 96) {
                sumR[k] += (s.argb() >>> 16) & 0xFF;
                sumG[k] += (s.argb() >>> 8) & 0xFF;
                sumB[k] += s.argb() & 0xFF;
                colorCnt[k]++;
            }
        }

        List<SlabBounds> out = new ArrayList<>(count);
        for (int k = 0; k < count; k++) {
            float y0 = minY + k * slabH;
            float y1 = k == count - 1 ? maxY : minY + (k + 1) * slabH;
            int src = k;
            if (!hasSamples[src]) {
                int best = -1;
                int bestDist = Integer.MAX_VALUE;
                for (int j = 0; j < count; j++) {
                    if (hasSamples[j] && Math.abs(j - k) < bestDist) {
                        best = j;
                        bestDist = Math.abs(j - k);
                    }
                }
                src = best;
            }
            float x0 = src >= 0 ? sMinX[src] : minX;
            float x1 = src >= 0 ? sMaxX[src] : maxX;
            float z0 = src >= 0 ? sMinZ[src] : minZ;
            float z1 = src >= 0 ? sMaxZ[src] : maxZ;
            if (x1 - x0 < MIN_PLANAR_AXIS_EXTENT) {
                float mid = (x0 + x1) * 0.5f;
                x0 = mid - MIN_PLANAR_AXIS_EXTENT * 0.5f;
                x1 = mid + MIN_PLANAR_AXIS_EXTENT * 0.5f;
            }
            if (z1 - z0 < MIN_PLANAR_AXIS_EXTENT) {
                float mid = (z0 + z1) * 0.5f;
                z0 = mid - MIN_PLANAR_AXIS_EXTENT * 0.5f;
                z1 = mid + MIN_PLANAR_AXIS_EXTENT * 0.5f;
            }
            x0 = Math.max(minX, x0);
            x1 = Math.min(maxX, x1);
            z0 = Math.max(minZ, z0);
            z1 = Math.min(maxZ, z1);
            int argb = fallbackArgb;
            if (src >= 0 && colorCnt[src] > 0) {
                int r = (int) (sumR[src] / colorCnt[src]);
                int g = (int) (sumG[src] / colorCnt[src]);
                int b = (int) (sumB[src] / colorCnt[src]);
                argb = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
            out.add(new SlabBounds(x0, y0, z0, x1, y1, z1, argb));
        }
        return out;
    }

    private static int clampCell(float norm, int res) {
        if (!Float.isFinite(norm)) {
            return 0;
        }
        int idx = (int) Math.floor(norm * res);
        return Math.max(0, Math.min(res - 1, idx));
    }

    private static int cellIndex(int x, int y, int z, int res) {
        return (z * res + y) * res + x;
    }
}

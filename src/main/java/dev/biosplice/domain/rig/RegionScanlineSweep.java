package dev.biosplice.domain.rig;

import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.type.UnitInterval;
import org.jspecify.annotations.NullMarked;

import java.util.List;

@NullMarked
public final class RegionScanlineSweep {
    public static final float MIN_REMAINING_EXTENT = 0.002f;
    public static final float SCAN_BAND_HALF_THICKNESS = 0.010f;
    private static final int DEFAULT_PROXY_ARGB = 0xF0EAB308;

    private RegionScanlineSweep() {}

    public enum SpineOrientation {
        VERTICAL_STANDING,
        HORIZONTAL_FORWARD;

        public static SpineOrientation inferFromVolumes(RegionVoxelCarveGrid.AvatarCarveVolumes volumes) {
            if (volumes.head() instanceof RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid head
                    && volumes.torso() instanceof RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid torso) {
                float headCy = (head.minY() + head.maxY()) * 0.5f;
                float torsoCy = (torso.minY() + torso.maxY()) * 0.5f;
                float headCz = (head.minZ() + head.maxZ()) * 0.5f;
                float torsoCz = (torso.minZ() + torso.maxZ()) * 0.5f;
                float verticalGap = torsoCy - headCy;
                float forwardGap = torsoCz - headCz;
                if (forwardGap > Math.max(0.18f, verticalGap * 1.15f)) {
                    return HORIZONTAL_FORWARD;
                }
            }
            return VERTICAL_STANDING;
        }
    }

    public enum CarveDirection {
        TOP_TO_BOTTOM,
        BOTTOM_TO_TOP,
        FRONT_TO_BACK,
        ALL_FOUR_INWARD;

        public static CarveDirection resolveFor(BodyRegion region, SpineOrientation spine) {
            return switch (region) {
                case HEAD -> spine == SpineOrientation.HORIZONTAL_FORWARD
                        ? FRONT_TO_BACK
                        : TOP_TO_BOTTOM;
                case LEFT_LEG, RIGHT_LEG, LEFT_ARM, RIGHT_ARM -> BOTTOM_TO_TOP;
                case TORSO, CAPE, ELYTRA -> BOTTOM_TO_TOP;
            };
        }
    }

    public record BoxBounds(
            float minX,
            float minY,
            float minZ,
            float maxX,
            float maxY,
            float maxZ
    ) {
        public boolean isVisible() {
            return (maxX - minX) > MIN_REMAINING_EXTENT
                    && (maxY - minY) > MIN_REMAINING_EXTENT
                    && (maxZ - minZ) > MIN_REMAINING_EXTENT;
        }
    }

    public record ColoredBox(BoxBounds bounds, int argb) {}

    public sealed interface SweepState permits SweepState.Inactive, SweepState.Scanning {
        enum Inactive implements SweepState { INSTANCE }

        record Scanning(
                CarveDirection direction,
                BoxBounds fullBounds,
                List<ColoredBox> remainingBoxes,
                List<BoxBounds> scanBands,
                float sweepCoord,
                int proxyArgb,
                UnitInterval progress
        ) implements SweepState {
            public Scanning {
                remainingBoxes = List.copyOf(remainingBoxes);
                scanBands = List.copyOf(scanBands);
            }

            public boolean hasRemainingBox() {
                return !remainingBoxes.isEmpty();
            }
        }
    }

    public static void collectResizeBoxes(
            BodyRegion region,
            BoxBounds vanillaStart,
            UnitInterval resizeProgress,
            RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid grid,
            List<ColoredBox> out
    ) {
        float t = resizeProgress.value();
        if ((region == BodyRegion.TORSO || region == BodyRegion.HEAD)
                && grid.slabGeometry() instanceof RegionVoxelCarveGrid.SlabGeometry.SteppedSlabs(List<RegionVoxelCarveGrid.SlabBounds> slabs)) {
            int slabCount = slabs.size();
            float startH = (vanillaStart.maxY() - vanillaStart.minY()) / slabCount;
            for (int k = 0; k < slabCount; k++) {
                RegionVoxelCarveGrid.SlabBounds slab = slabs.get(k);
                float sy0 = vanillaStart.minY() + k * startH;
                float sy1 = k == slabCount - 1 ? vanillaStart.maxY() : vanillaStart.minY() + (k + 1) * startH;
                BoxBounds box = new BoxBounds(
                        lerp(vanillaStart.minX(), slab.minX(), t),
                        lerp(sy0, slab.minY(), t),
                        lerp(vanillaStart.minZ(), slab.minZ(), t),
                        lerp(vanillaStart.maxX(), slab.maxX(), t),
                        lerp(sy1, slab.maxY(), t),
                        lerp(vanillaStart.maxZ(), slab.maxZ(), t)
                );
                if (box.isVisible()) {
                    out.add(new ColoredBox(box, slab.argb() | 0xFF000000));
                }
            }
            return;
        }
        BoxBounds box = new BoxBounds(
                lerp(vanillaStart.minX(), grid.minX(), t),
                lerp(vanillaStart.minY(), grid.minY(), t),
                lerp(vanillaStart.minZ(), grid.minZ(), t),
                lerp(vanillaStart.maxX(), grid.maxX(), t),
                lerp(vanillaStart.maxY(), grid.maxY(), t),
                lerp(vanillaStart.maxZ(), grid.maxZ(), t)
        );
        if (box.isVisible()) {
            out.add(new ColoredBox(box, grid.dominantArgb() | 0xFF000000));
        }
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    public record VertexSample(float x, float y, float z, float u, float v) {}

    public sealed interface ClipResult permits ClipResult.Culled, ClipResult.SingleQuad, ClipResult.SplitPentagon {
        enum Culled implements ClipResult { INSTANCE }

        record SingleQuad(VertexSample v0, VertexSample v1, VertexSample v2, VertexSample v3) implements ClipResult {}

        record SplitPentagon(
                VertexSample v0,
                VertexSample v1,
                VertexSample v2,
                VertexSample v3,
                VertexSample v4
        ) implements ClipResult {}
    }

    public static SweepState evaluate(
            BodyRegion region,
            SpineOrientation spine,
            RegionVoxelCarveGrid.RegionCarveVolume volume,
            UnitInterval carveProgress,
            float bandPad
    ) {
        if (!(volume instanceof RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid grid)) {
            return SweepState.Inactive.INSTANCE;
        }
        float p = carveProgress.value();
        if (p >= 0.999f) {
            return SweepState.Inactive.INSTANCE;
        }
        float sizeX = grid.maxX() - grid.minX();
        float sizeY = grid.maxY() - grid.minY();
        float sizeZ = grid.maxZ() - grid.minZ();
        if (!Float.isFinite(sizeX) || !Float.isFinite(sizeY) || !Float.isFinite(sizeZ)
                || sizeX <= MIN_REMAINING_EXTENT
                || sizeY <= MIN_REMAINING_EXTENT
                || sizeZ <= MIN_REMAINING_EXTENT) {
            return SweepState.Inactive.INSTANCE;
        }
        CarveDirection dir = CarveDirection.resolveFor(region, spine);
        BoxBounds full = new BoxBounds(grid.minX(), grid.minY(), grid.minZ(), grid.maxX(), grid.maxY(), grid.maxZ());
        int proxyArgb = resolveDominantArgb(grid);
        return switch (dir) {
            case TOP_TO_BOTTOM -> {
                float sweepY = grid.minY() + sizeY * p;
                yield switch (grid.slabGeometry()) {
                    case RegionVoxelCarveGrid.SlabGeometry.SteppedSlabs(List<RegionVoxelCarveGrid.SlabBounds> slabs) -> {
                        java.util.ArrayList<ColoredBox> remSlabs = new java.util.ArrayList<>(slabs.size());
                        float bandMinX = grid.minX();
                        float bandMaxX = grid.maxX();
                        float bandMinZ = grid.minZ();
                        float bandMaxZ = grid.maxZ();
                        for (RegionVoxelCarveGrid.SlabBounds slab : slabs) {
                            if (sweepY >= slab.minY() && sweepY <= slab.maxY()) {
                                bandMinX = slab.minX();
                                bandMaxX = slab.maxX();
                                bandMinZ = slab.minZ();
                                bandMaxZ = slab.maxZ();
                            }
                            float clippedMinY = Math.max(slab.minY(), sweepY);
                            if (slab.maxY() > clippedMinY + MIN_REMAINING_EXTENT) {
                                BoxBounds rem = new BoxBounds(slab.minX(), clippedMinY, slab.minZ(), slab.maxX(), slab.maxY(), slab.maxZ());
                                if (rem.isVisible()) {
                                    remSlabs.add(new ColoredBox(rem, slab.argb() | 0xFF000000));
                                }
                            }
                        }
                        BoxBounds band = new BoxBounds(
                                bandMinX - bandPad,
                                Math.max(grid.minY(), sweepY - SCAN_BAND_HALF_THICKNESS),
                                bandMinZ - bandPad,
                                bandMaxX + bandPad,
                                Math.min(grid.maxY(), sweepY + SCAN_BAND_HALF_THICKNESS),
                                bandMaxZ + bandPad
                        );
                        yield new SweepState.Scanning(dir, full, List.copyOf(remSlabs), List.of(band), sweepY, proxyArgb, carveProgress);
                    }
                    case RegionVoxelCarveGrid.SlabGeometry.SingleBox _ -> {
                        BoxBounds rem = new BoxBounds(grid.minX(), sweepY, grid.minZ(), grid.maxX(), grid.maxY(), grid.maxZ());
                        List<ColoredBox> remList = rem.isVisible() ? List.of(new ColoredBox(rem, proxyArgb)) : List.of();
                        BoxBounds band = new BoxBounds(
                                grid.minX() - bandPad,
                                Math.max(grid.minY(), sweepY - SCAN_BAND_HALF_THICKNESS),
                                grid.minZ() - bandPad,
                                grid.maxX() + bandPad,
                                Math.min(grid.maxY(), sweepY + SCAN_BAND_HALF_THICKNESS),
                                grid.maxZ() + bandPad
                        );
                        yield new SweepState.Scanning(dir, full, remList, List.of(band), sweepY, proxyArgb, carveProgress);
                    }
                };
            }
            case BOTTOM_TO_TOP -> {
                float sweepY = grid.maxY() - sizeY * p;
                yield switch (grid.slabGeometry()) {
                    case RegionVoxelCarveGrid.SlabGeometry.SteppedSlabs(List<RegionVoxelCarveGrid.SlabBounds> slabs) -> {
                        java.util.ArrayList<ColoredBox> remSlabs = new java.util.ArrayList<>(slabs.size());
                        float bandMinX = grid.minX();
                        float bandMaxX = grid.maxX();
                        float bandMinZ = grid.minZ();
                        float bandMaxZ = grid.maxZ();
                        for (RegionVoxelCarveGrid.SlabBounds slab : slabs) {
                            if (sweepY >= slab.minY() && sweepY <= slab.maxY()) {
                                bandMinX = slab.minX();
                                bandMaxX = slab.maxX();
                                bandMinZ = slab.minZ();
                                bandMaxZ = slab.maxZ();
                            }
                            float clippedMaxY = Math.min(slab.maxY(), sweepY);
                            if (clippedMaxY > slab.minY() + MIN_REMAINING_EXTENT) {
                                BoxBounds rem = new BoxBounds(slab.minX(), slab.minY(), slab.minZ(), slab.maxX(), clippedMaxY, slab.maxZ());
                                if (rem.isVisible()) {
                                    remSlabs.add(new ColoredBox(rem, slab.argb() | 0xFF000000));
                                }
                            }
                        }
                        BoxBounds band = new BoxBounds(
                                bandMinX - bandPad,
                                Math.max(grid.minY(), sweepY - SCAN_BAND_HALF_THICKNESS),
                                bandMinZ - bandPad,
                                bandMaxX + bandPad,
                                Math.min(grid.maxY(), sweepY + SCAN_BAND_HALF_THICKNESS),
                                bandMaxZ + bandPad
                        );
                        yield new SweepState.Scanning(dir, full, List.copyOf(remSlabs), List.of(band), sweepY, proxyArgb, carveProgress);
                    }
                    case RegionVoxelCarveGrid.SlabGeometry.SingleBox _ -> {
                        BoxBounds rem = new BoxBounds(grid.minX(), grid.minY(), grid.minZ(), grid.maxX(), sweepY, grid.maxZ());
                        List<ColoredBox> remList = rem.isVisible() ? List.of(new ColoredBox(rem, proxyArgb)) : List.of();
                        BoxBounds band = new BoxBounds(
                                grid.minX() - bandPad,
                                Math.max(grid.minY(), sweepY - SCAN_BAND_HALF_THICKNESS),
                                grid.minZ() - bandPad,
                                grid.maxX() + bandPad,
                                Math.min(grid.maxY(), sweepY + SCAN_BAND_HALF_THICKNESS),
                                grid.maxZ() + bandPad
                        );
                        yield new SweepState.Scanning(dir, full, remList, List.of(band), sweepY, proxyArgb, carveProgress);
                    }
                };
            }
            case FRONT_TO_BACK -> {
                float sweepZ = grid.minZ() + sizeZ * p;
                BoxBounds rem = new BoxBounds(grid.minX(), grid.minY(), sweepZ, grid.maxX(), grid.maxY(), grid.maxZ());
                List<ColoredBox> remList = rem.isVisible() ? List.of(new ColoredBox(rem, proxyArgb)) : List.of();
                BoxBounds band = new BoxBounds(
                        grid.minX() - bandPad,
                        grid.minY() - bandPad,
                        Math.max(grid.minZ(), sweepZ - SCAN_BAND_HALF_THICKNESS),
                        grid.maxX() + bandPad,
                        grid.maxY() + bandPad,
                        Math.min(grid.maxZ(), sweepZ + SCAN_BAND_HALF_THICKNESS)
                );
                yield new SweepState.Scanning(dir, full, remList, List.of(band), sweepZ, proxyArgb, carveProgress);
            }
            case ALL_FOUR_INWARD -> {
                float t = SCAN_BAND_HALF_THICKNESS * 0.6f;
                yield switch (grid.slabGeometry()) {
                    case RegionVoxelCarveGrid.SlabGeometry.SteppedSlabs(List<RegionVoxelCarveGrid.SlabBounds> slabs) -> {
                        int slabCount = slabs.size();
                        java.util.ArrayList<ColoredBox> remSlabs = new java.util.ArrayList<>(slabCount);
                        java.util.ArrayList<BoxBounds> bands = new java.util.ArrayList<>(slabCount * 2);
                        float staggerSpan = 0.24f;
                        float activeSpan = 1.0f - staggerSpan;
                        for (int k = 0; k < slabCount; k++) {
                            RegionVoxelCarveGrid.SlabBounds slab = slabs.get(k);
                            float normFromBottom = (slabCount - 1 - k) / (float) Math.max(1, slabCount - 1);
                            float start = normFromBottom * staggerSpan;
                            float localP = Math.max(0.0f, Math.min(1.0f, (p - start) / activeSpan));
                            float sDx = (slab.maxX() - slab.minX()) * 0.5f * localP;
                            float sDz = (slab.maxZ() - slab.minZ()) * 0.5f * localP;
                            float sDy = (slab.maxY() - slab.minY()) * 0.35f * localP * localP;
                            BoxBounds slabRem = new BoxBounds(
                                    slab.minX() + sDx,
                                    slab.minY() + sDy,
                                    slab.minZ() + sDz,
                                    slab.maxX() - sDx,
                                    slab.maxY() - sDy,
                                    slab.maxZ() - sDz
                            );
                            if (slabRem.isVisible()) {
                                remSlabs.add(new ColoredBox(slabRem, slab.argb()));
                                float bz0 = slabRem.minZ() - bandPad;
                                float bz1 = slabRem.maxZ() + bandPad;
                                bands.add(new BoxBounds(slabRem.minX() - bandPad, slabRem.minY() - t, bz0, slabRem.maxX() + bandPad, slabRem.minY() + t, bz1));
                                bands.add(new BoxBounds(slabRem.minX() - bandPad, slabRem.maxY() - t, bz0, slabRem.maxX() + bandPad, slabRem.maxY() + t, bz1));
                            }
                        }
                        yield new SweepState.Scanning(
                                dir,
                                full,
                                java.util.Collections.unmodifiableList(remSlabs),
                                java.util.Collections.unmodifiableList(bands),
                                p,
                                proxyArgb,
                                carveProgress
                        );
                    }
                    case RegionVoxelCarveGrid.SlabGeometry.SingleBox _ -> {
                        float dx = sizeX * 0.5f * p;
                        float dy = sizeY * 0.5f * p;
                        float dz = sizeZ * 0.5f * p;
                        float rx0 = grid.minX() + dx;
                        float rx1 = grid.maxX() - dx;
                        float ry0 = grid.minY() + dy;
                        float ry1 = grid.maxY() - dy;
                        float rz0 = grid.minZ() + dz;
                        float rz1 = grid.maxZ() - dz;
                        BoxBounds rem = new BoxBounds(rx0, ry0, rz0, rx1, ry1, rz1);
                        float bz0 = rz0 - bandPad;
                        float bz1 = rz1 + bandPad;
                        List<ColoredBox> remList = rem.isVisible() ? List.of(new ColoredBox(rem, proxyArgb)) : List.of();
                        List<BoxBounds> bands = rem.isVisible()
                                ? List.of(
                                        new BoxBounds(rx0 - bandPad, ry0 - t, bz0, rx1 + bandPad, ry0 + t, bz1),
                                        new BoxBounds(rx0 - bandPad, ry1 - t, bz0, rx1 + bandPad, ry1 + t, bz1),
                                        new BoxBounds(rx0 - t, ry0, bz0, rx0 + t, ry1, bz0 + t * 2.0f),
                                        new BoxBounds(rx1 - t, ry0, bz0, rx1 + t, ry1, bz0 + t * 2.0f),
                                        new BoxBounds(rx0 - t, ry0, bz1 - t * 2.0f, rx0 + t, ry1, bz1),
                                        new BoxBounds(rx1 - t, ry0, bz1 - t * 2.0f, rx1 + t, ry1, bz1)
                                )
                                : List.of();
                        yield new SweepState.Scanning(dir, full, remList, bands, p, proxyArgb, carveProgress);
                    }
                };
            }
        };
    }

    public static int resolveDominantArgb(RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid grid) {
        int argb = grid.dominantArgb();
        return ((argb >>> 24) & 0xFF) < 24 ? DEFAULT_PROXY_ARGB : (0xF2000000 | (argb & 0x00FFFFFF));
    }

    public static ClipResult clipQuadAbovePlane(
            VertexSample v0,
            VertexSample v1,
            VertexSample v2,
            VertexSample v3,
            float planeY
    ) {
        VertexSample[] input = {v0, v1, v2, v3};
        VertexSample[] out = new VertexSample[5];
        int count = 0;

        for (int i = 0; i < 4; i++) {
            VertexSample curr = input[i];
            VertexSample prev = input[(i + 3) & 3];
            boolean currIn = curr.y() <= planeY;
            boolean prevIn = prev.y() <= planeY;

            if (currIn != prevIn) {
                float dy = curr.y() - prev.y();
                float t = Math.abs(dy) > 1e-6f ? (planeY - prev.y()) / dy : 0.0f;
                float ct = Math.max(0.0f, Math.min(1.0f, t));
                out[count++] = new VertexSample(
                        prev.x() + (curr.x() - prev.x()) * ct,
                        planeY,
                        prev.z() + (curr.z() - prev.z()) * ct,
                        prev.u() + (curr.u() - prev.u()) * ct,
                        prev.v() + (curr.v() - prev.v()) * ct
                );
            }
            if (currIn) {
                out[count++] = curr;
            }
        }

        return switch (count) {
            case 0, 1, 2 -> ClipResult.Culled.INSTANCE;
            case 3 -> new ClipResult.SingleQuad(out[0], out[1], out[2], out[2]);
            case 4 -> new ClipResult.SingleQuad(out[0], out[1], out[2], out[3]);
            default -> new ClipResult.SplitPentagon(out[0], out[1], out[2], out[3], out[4]);
        };
    }
}

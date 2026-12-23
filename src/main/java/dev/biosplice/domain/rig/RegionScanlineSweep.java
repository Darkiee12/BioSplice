package dev.biosplice.domain.rig;

import dev.biosplice.type.UnitInterval;

public final class RegionScanlineSweep {
    public static final float MIN_REMAINING_HEIGHT = 0.002f;
    public static final float SCAN_BAND_HALF_THICKNESS = 0.012f;

    private RegionScanlineSweep() {}

    public sealed interface SweepState permits SweepState.Inactive, SweepState.Scanning {
        enum Inactive implements SweepState { INSTANCE }

        record Scanning(
                float minX,
                float minY,
                float minZ,
                float maxX,
                float maxY,
                float maxZ,
                float sweepY,
                UnitInterval progress
        ) implements SweepState {
            public boolean hasRemainingBox() {
                return (maxY - sweepY) > MIN_REMAINING_HEIGHT;
            }

            public float scanBandMinY() {
                return Math.max(minY, sweepY - SCAN_BAND_HALF_THICKNESS);
            }

            public float scanBandMaxY() {
                return Math.min(maxY, sweepY + SCAN_BAND_HALF_THICKNESS);
            }
        }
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
            RegionVoxelCarveGrid.RegionCarveVolume volume,
            UnitInterval carveProgress
    ) {
        if (!(volume instanceof RegionVoxelCarveGrid.RegionCarveVolume.VoxelGrid grid)) {
            return SweepState.Inactive.INSTANCE;
        }
        float p = carveProgress.value();
        if (p >= 0.999f) {
            return SweepState.Inactive.INSTANCE;
        }
        float height = grid.maxY() - grid.minY();
        if (!Float.isFinite(height) || height <= MIN_REMAINING_HEIGHT) {
            return SweepState.Inactive.INSTANCE;
        }
        float sweepY = grid.minY() + height * p;
        return new SweepState.Scanning(
                grid.minX(),
                grid.minY(),
                grid.minZ(),
                grid.maxX(),
                grid.maxY(),
                grid.maxZ(),
                sweepY,
                carveProgress
        );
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

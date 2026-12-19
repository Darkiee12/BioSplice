package dev.biosplice.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

public final class LabCameraMath {
    public static final double LENS_FORWARD_OFFSET = 0.56;
    public static final int DEFAULT_DISCOVERY_RADIUS = 16;
    public static final int MAX_MONITOR_CAMERAS = 8;

    public record CameraEntry(BlockPos pos, Direction facing, int index) {
        public String label() {
            return "Cam " + index;
        }
    }

    private LabCameraMath() {}

    public static Vec3 lensPosition(BlockPos pos, Direction facing) {
        Direction dir = facing == null ? Direction.NORTH : facing;
        double cx = pos.getX() + 0.5 + dir.getStepX() * LENS_FORWARD_OFFSET;
        double cy = pos.getY() + 0.5 + dir.getStepY() * LENS_FORWARD_OFFSET;
        double cz = pos.getZ() + 0.5 + dir.getStepZ() * LENS_FORWARD_OFFSET;
        return new Vec3(cx, cy, cz);
    }

    public static float yawForFacing(Direction facing) {
        if (facing == null) {
            return 0.0f;
        }
        return switch (facing) {
            case SOUTH -> 0.0f;
            case WEST -> 90.0f;
            case NORTH -> 180.0f;
            case EAST -> -90.0f;
            case UP, DOWN -> 0.0f;
        };
    }

    public static float pitchForFacing(Direction facing) {
        if (facing == null) {
            return 0.0f;
        }
        return switch (facing) {
            case UP -> -89.0f;
            case DOWN -> 89.0f;
            default -> 0.0f;
        };
    }

    public static List<CameraEntry> discoverCameras(
            BlockPos origin,
            int radius,
            int maxCount,
            Function<BlockPos, Direction> cameraFacingLookup
    ) {
        if (origin == null || radius < 0 || maxCount <= 0 || cameraFacingLookup == null) {
            return List.of();
        }
        List<RawCamera> found = new ArrayList<>();
        int r = Math.min(32, radius);
        for (int dy = -r; dy <= r; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx * dx + dy * dy + dz * dz > r * r) {
                        continue;
                    }
                    BlockPos candidate = origin.offset(dx, dy, dz);
                    Direction facing = cameraFacingLookup.apply(candidate);
                    if (facing != null) {
                        found.add(new RawCamera(candidate, facing, candidate.distSqr(origin)));
                    }
                }
            }
        }
        found.sort(Comparator
                .comparingDouble(RawCamera::distSqr)
                .thenComparingInt(c -> c.pos.getX())
                .thenComparingInt(c -> c.pos.getY())
                .thenComparingInt(c -> c.pos.getZ()));
        int limit = Math.min(maxCount, found.size());
        List<CameraEntry> result = new ArrayList<>(limit);
        for (int i = 0; i < limit; i++) {
            RawCamera raw = found.get(i);
            result.add(new CameraEntry(raw.pos, raw.facing, i + 1));
        }
        return List.copyOf(result);
    }

    private record RawCamera(BlockPos pos, Direction facing, double distSqr) {}
}

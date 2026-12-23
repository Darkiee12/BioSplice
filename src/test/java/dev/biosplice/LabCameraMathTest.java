package dev.biosplice;

import dev.biosplice.block.LabCameraMath;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LabCameraMathTest {
    @Test
    void lensPositionOffsetsOutsideFrontFaceForAllDirections() {
        BlockPos pos = new BlockPos(10, 64, -5);
        for (Direction dir : Direction.values()) {
            Vec3 lens = LabCameraMath.lensPosition(pos, dir);
            double expectedX = 10.5 + dir.getStepX() * LabCameraMath.LENS_FORWARD_OFFSET;
            double expectedY = 64.5 + dir.getStepY() * LabCameraMath.LENS_FORWARD_OFFSET;
            double expectedZ = -4.5 + dir.getStepZ() * LabCameraMath.LENS_FORWARD_OFFSET;
            assertEquals(expectedX, lens.x, 1e-6);
            assertEquals(expectedY, lens.y, 1e-6);
            assertEquals(expectedZ, lens.z, 1e-6);
        }
    }

    @Test
    void yawAndPitchMatchAllSixFacings() {
        assertEquals(0.0f, LabCameraMath.yawForFacing(Direction.SOUTH), 1e-4f);
        assertEquals(90.0f, LabCameraMath.yawForFacing(Direction.WEST), 1e-4f);
        assertEquals(180.0f, LabCameraMath.yawForFacing(Direction.NORTH), 1e-4f);
        assertEquals(-90.0f, LabCameraMath.yawForFacing(Direction.EAST), 1e-4f);
        assertEquals(-89.0f, LabCameraMath.pitchForFacing(Direction.UP), 1e-4f);
        assertEquals(89.0f, LabCameraMath.pitchForFacing(Direction.DOWN), 1e-4f);
        assertEquals(0.0f, LabCameraMath.pitchForFacing(Direction.NORTH), 1e-4f);
    }

    @Test
    void discoverCamerasSortsByDistanceFiltersRadiusAndCapsCount() {
        BlockPos origin = new BlockPos(0, 64, 0);
        Map<BlockPos, Direction> world = new HashMap<>();
        world.put(new BlockPos(2, 64, 0), Direction.WEST);
        world.put(new BlockPos(5, 64, 0), Direction.NORTH);
        world.put(new BlockPos(-2, 64, 0), Direction.EAST);
        world.put(new BlockPos(0, 67, 0), Direction.DOWN);
        world.put(new BlockPos(20, 64, 0), Direction.SOUTH);

        List<LabCameraMath.CameraEntry> cams = LabCameraMath.discoverCameras(origin, 10, 3, world::get);
        assertEquals(3, cams.size());
        assertEquals(new BlockPos(-2, 64, 0), cams.get(0).pos());
        assertEquals(1, cams.get(0).index());
        assertEquals("Cam 1", cams.get(0).label());
        assertEquals(new BlockPos(2, 64, 0), cams.get(1).pos());
        assertEquals(2, cams.get(1).index());
        assertEquals(new BlockPos(0, 67, 0), cams.get(2).pos());
        assertEquals(3, cams.get(2).index());
        assertTrue(cams.stream().noneMatch(c -> c.pos().equals(new BlockPos(20, 64, 0))));
    }

    @Test
    void discoverConnectedCamerasIgnoresDisconnectedNearbyCameras() {
        BlockPos origin = new BlockPos(0, 64, 0);
        java.util.Set<BlockPos> assembly = java.util.Set.of(
                new BlockPos(1, 64, 0),
                new BlockPos(2, 64, 0)
        );
        Map<BlockPos, Direction> cameras = new HashMap<>();
        cameras.put(new BlockPos(3, 64, 0), Direction.NORTH);
        cameras.put(new BlockPos(0, 64, 2), Direction.SOUTH);

        List<LabCameraMath.CameraEntry> found = LabCameraMath.discoverConnectedCameras(
                origin,
                16,
                8,
                256,
                assembly::contains,
                pos -> cameras.containsKey(pos)
                        ? new LabCameraMath.CameraFacing.Mounted(cameras.get(pos))
                        : LabCameraMath.CameraFacing.Absent.INSTANCE
        );
        assertEquals(1, found.size());
        assertEquals(new BlockPos(3, 64, 0), found.get(0).pos());
        assertEquals(1, found.get(0).index());
    }

    @Test
    void monitorLinkModeAllowsCamerasOnlyForAssemblyModes() {
        assertTrue(dev.biosplice.block.LabMonitorBlockEntity.LinkMode.POD.supportsAssemblyCameras());
        assertTrue(dev.biosplice.block.LabMonitorBlockEntity.LinkMode.ARM.supportsAssemblyCameras());
        assertTrue(dev.biosplice.block.LabMonitorBlockEntity.LinkMode.HELMET.supportsAssemblyCameras());
        assertTrue(dev.biosplice.block.LabMonitorBlockEntity.LinkMode.BIOLINK.supportsAssemblyCameras());
        assertTrue(!dev.biosplice.block.LabMonitorBlockEntity.LinkMode.ANALYZER.supportsAssemblyCameras());
        assertTrue(!dev.biosplice.block.LabMonitorBlockEntity.LinkMode.NONE.supportsAssemblyCameras());
    }
}

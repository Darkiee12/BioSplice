package dev.biosplice.client;

import org.jspecify.annotations.Nullable;
import com.mojang.blaze3d.platform.InputConstants;
import dev.biosplice.block.LabCameraBlock;
import dev.biosplice.block.LabCameraMath;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class ClientCctvController {
    public static final float MIN_ZOOM = 1.0f;
    public static final float MAX_ZOOM = 4.0f;
    public static final float MIN_SUBJECT_ZOOM = 1.15f;
    public static final float MAX_SUBJECT_ZOOM = 4.5f;

    private static boolean active;
    private static float zoom = 1.0f;
    private static float subjectZoom = 2.5f;
    private static @Nullable BlockPos monitorPos;
    private static List<LabCameraMath.CameraEntry> cameras = List.of();
    private static int activeIndex;
    private static @Nullable ArmorStand dummyCamera;
    private static @Nullable ResourceKey<Level> entryDimension;
    private static float entryHealth;
    private static @Nullable CameraType previousCameraType;
    private static Direction currentFacing = Direction.NORTH;
    private static Vec3 currentLensPos = Vec3.ZERO;
    private static boolean prevLeftDown;
    private static boolean prevRightDown;

    private ClientCctvController() {}

    public static boolean isActive() {
        return active && dummyCamera != null;
    }

    public static @Nullable BlockPos monitorPos() {
        return monitorPos;
    }

    public static LabCameraMath.@Nullable CameraEntry activeCamera() {
        if (!active || cameras.isEmpty() || activeIndex < 0 || activeIndex >= cameras.size()) {
            return null;
        }
        return cameras.get(activeIndex);
    }

    public static int cameraCount() {
        return cameras.size();
    }

    public static int activeCameraNumber() {
        LabCameraMath.CameraEntry cam = activeCamera();
        return cam != null ? cam.index() : 0;
    }

    public static Direction currentFacing() {
        return currentFacing;
    }

    public static Vec3 currentLensPos() {
        return currentLensPos;
    }

    public static float currentYaw() {
        return LabCameraMath.yawForFacing(currentFacing);
    }

    public static float currentPitch() {
        return LabCameraMath.pitchForFacing(currentFacing);
    }

    public static float currentZoom() {
        return zoom;
    }

    public static void adjustZoom(float delta) {
        zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom + delta));
    }

    public static float subjectZoom() {
        return subjectZoom;
    }

    public static void adjustSubjectZoom(float delta) {
        subjectZoom = Math.max(MIN_SUBJECT_ZOOM, Math.min(MAX_SUBJECT_ZOOM, subjectZoom + delta));
    }

    public static void resetSubjectZoom() {
        subjectZoom = 2.5f;
    }

    public static boolean enterFeed(BlockPos sourceMonitorPos, List<LabCameraMath.CameraEntry> availableCameras, int startIndex) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || availableCameras == null || availableCameras.isEmpty()) {
            return false;
        }
        if (!mc.player.isAlive() || mc.player.hurtTime > 0) {
            return false;
        }
        int clampedIndex = Math.max(0, Math.min(availableCameras.size() - 1, startIndex));
        LabCameraMath.CameraEntry entry = availableCameras.get(clampedIndex);
        if (!mc.level.hasChunkAt(entry.pos()) || !mc.level.getBlockState(entry.pos()).is(BioSpliceRegistries.LAB_CAMERA_BLOCK)) {
            return false;
        }
        if (!active) {
            previousCameraType = mc.options.getCameraType();
        }
        monitorPos = sourceMonitorPos;
        cameras = List.copyOf(availableCameras);
        activeIndex = clampedIndex;
        entryDimension = mc.level.dimension();
        entryHealth = mc.player.getHealth();
        prevLeftDown = InputConstants.isKeyDown(InputConstants.KEY_LEFT);
        prevRightDown = InputConstants.isKeyDown(InputConstants.KEY_RIGHT);
        zoom = 1.0f;
        active = true;

        suppressPlayerInputs(mc);
        positionDummyForCurrentCamera(mc);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.setCameraEntity(dummyCamera);
        clearActiveScreen(mc);
        return true;
    }

    public static void exitFeed(Minecraft mc) {
        if (!active && dummyCamera == null) {
            return;
        }
        active = false;
        if (mc != null) {
            if (mc.player != null) {
                mc.setCameraEntity(mc.player);
            }
            if (previousCameraType != null) {
                mc.options.setCameraType(previousCameraType);
            }
        }
        dummyCamera = null;
        monitorPos = null;
        cameras = List.of();
        activeIndex = 0;
        entryDimension = null;
        previousCameraType = null;
        prevLeftDown = false;
        prevRightDown = false;
        zoom = 1.0f;
    }

    public static void clientTick(Minecraft mc) {
        if (!active) {
            return;
        }
        if (mc == null || mc.player == null || mc.level == null) {
            exitFeed(mc);
            return;
        }
        if (!mc.player.isAlive() || mc.player.hurtTime > 0 || mc.player.getHealth() < entryHealth - 0.01f) {
            exitFeed(mc);
            return;
        }
        if (entryDimension != null && !mc.level.dimension().equals(entryDimension)) {
            exitFeed(mc);
            return;
        }
        if (monitorPos != null && mc.player.distanceToSqr(Vec3.atCenterOf(monitorPos)) > 64.0 * 64.0) {
            exitFeed(mc);
            return;
        }
        LabCameraMath.CameraEntry cam = activeCamera();
        if (cam == null || !mc.level.hasChunkAt(cam.pos())) {
            exitFeed(mc);
            return;
        }
        BlockState state = mc.level.getBlockState(cam.pos());
        if (!state.is(BioSpliceRegistries.LAB_CAMERA_BLOCK)) {
            exitFeed(mc);
            return;
        }

        boolean leftDown = InputConstants.isKeyDown(InputConstants.KEY_LEFT);
        boolean rightDown = InputConstants.isKeyDown(InputConstants.KEY_RIGHT);
        if (cameras.size() > 1) {
            if (leftDown && !prevLeftDown) {
                cycleCamera(mc, -1);
            } else if (rightDown && !prevRightDown) {
                cycleCamera(mc, 1);
            }
        }
        prevLeftDown = leftDown;
        prevRightDown = rightDown;

        if (InputConstants.isKeyDown(InputConstants.KEY_EQUALS) || InputConstants.isKeyDown(InputConstants.KEY_ADD)) {
            adjustZoom(0.08f);
        } else if (InputConstants.isKeyDown(InputConstants.KEY_MINUS) || InputConstants.isKeyDown(333)) {
            adjustZoom(-0.08f);
        }

        if (!active) {
            return;
        }
        suppressPlayerInputs(mc);
        positionDummyForCurrentCamera(mc);
        if (mc.getCameraEntity() != dummyCamera) {
            mc.setCameraEntity(dummyCamera);
        }
    }

    private static void suppressPlayerInputs(Minecraft mc) {
        if (mc == null || mc.options == null) {
            return;
        }
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(false);
        mc.options.keySprint.setDown(false);
        mc.options.keyAttack.setDown(false);
        mc.options.keyUse.setDown(false);
    }

    private static void cycleCamera(Minecraft mc, int delta) {
        int count = cameras.size();
        for (int attempt = 1; attempt <= count; attempt++) {
            int nextIdx = Math.floorMod(activeIndex + delta * attempt, count);
            LabCameraMath.CameraEntry candidate = cameras.get(nextIdx);
            if (mc.level != null
                    && mc.level.hasChunkAt(candidate.pos())
                    && mc.level.getBlockState(candidate.pos()).is(BioSpliceRegistries.LAB_CAMERA_BLOCK)) {
                activeIndex = nextIdx;
                zoom = 1.0f;
                positionDummyForCurrentCamera(mc);
                return;
            }
        }
        exitFeed(mc);
    }

    private static void positionDummyForCurrentCamera(Minecraft mc) {
        LabCameraMath.CameraEntry cam = activeCamera();
        if (cam == null || mc.level == null) {
            return;
        }
        BlockState state = mc.level.getBlockState(cam.pos());
        Direction facing = state.hasProperty(LabCameraBlock.FACING)
                ? state.getValue(LabCameraBlock.FACING)
                : cam.facing();
        currentFacing = facing;
        currentLensPos = LabCameraMath.lensPosition(cam.pos(), facing);
        float yaw = LabCameraMath.yawForFacing(facing);
        float pitch = LabCameraMath.pitchForFacing(facing);

        if (dummyCamera == null || dummyCamera.level() != mc.level) {
            dummyCamera = new ArmorStand(mc.level, currentLensPos.x, currentLensPos.y, currentLensPos.z);
            dummyCamera.setInvisible(true);
            dummyCamera.setNoGravity(true);
            dummyCamera.setSilent(true);
            dummyCamera.noPhysics = true;
        }
        dummyCamera.setPosRaw(currentLensPos.x, currentLensPos.y, currentLensPos.z);
        dummyCamera.xo = currentLensPos.x;
        dummyCamera.yo = currentLensPos.y;
        dummyCamera.zo = currentLensPos.z;
        dummyCamera.setYRot(yaw);
        dummyCamera.yRotO = yaw;
        dummyCamera.setYHeadRot(yaw);
        dummyCamera.yHeadRotO = yaw;
        dummyCamera.setXRot(pitch);
        dummyCamera.xRotO = pitch;
    }

    @SuppressWarnings("NullAway")
    private static void clearActiveScreen(Minecraft mc) {
        mc.setScreenAndShow(null);
    }
}

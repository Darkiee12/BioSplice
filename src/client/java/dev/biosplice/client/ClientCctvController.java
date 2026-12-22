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
    private static final int CCTV_DUMMY_CAMERA_ENTITY_ID = -40001;
    public static final float MIN_ZOOM = 1.0f;
    public static final float MAX_ZOOM = 4.0f;
    public static final float MIN_SUBJECT_ZOOM = 1.15f;
    public static final float MAX_SUBJECT_ZOOM = 4.5f;

    private sealed interface FeedState permits FeedState.Inactive, FeedState.Active {
        enum Inactive implements FeedState { INSTANCE }

        final class Active implements FeedState {
            final BlockPos monitorPos;
            final List<LabCameraMath.CameraEntry> cameras;
            final ResourceKey<Level> entryDimension;
            final float entryHealth;
            final CameraType previousCameraType;
            int activeIndex;
            ArmorStand dummyCamera;
            boolean prevLeftDown;
            boolean prevRightDown;

            Active(
                    BlockPos monitorPos,
                    List<LabCameraMath.CameraEntry> cameras,
                    int activeIndex,
                    ResourceKey<Level> entryDimension,
                    float entryHealth,
                    CameraType previousCameraType,
                    ArmorStand dummyCamera,
                    boolean prevLeftDown,
                    boolean prevRightDown
            ) {
                this.monitorPos = monitorPos;
                this.cameras = cameras;
                this.activeIndex = activeIndex;
                this.entryDimension = entryDimension;
                this.entryHealth = entryHealth;
                this.previousCameraType = previousCameraType;
                this.dummyCamera = dummyCamera;
                this.prevLeftDown = prevLeftDown;
                this.prevRightDown = prevRightDown;
            }

            LabCameraMath.CameraEntry currentCamera() {
                return cameras.get(activeIndex);
            }
        }
    }

    private static FeedState feedState = FeedState.Inactive.INSTANCE;
    private static float zoom = 1.0f;
    private static float subjectZoom = 2.5f;
    private static Direction currentFacing = Direction.NORTH;
    private static Vec3 currentLensPos = Vec3.ZERO;

    private ClientCctvController() {}

    public static boolean isActive() {
        return feedState instanceof FeedState.Active;
    }

    public static @Nullable BlockPos monitorPos() {
        return switch (feedState) {
            case FeedState.Inactive _ -> null;
            case FeedState.Active active -> active.monitorPos;
        };
    }

    public static LabCameraMath.@Nullable CameraEntry activeCamera() {
        return switch (feedState) {
            case FeedState.Inactive _ -> null;
            case FeedState.Active active -> active.currentCamera();
        };
    }

    public static int cameraCount() {
        return switch (feedState) {
            case FeedState.Inactive _ -> 0;
            case FeedState.Active active -> active.cameras.size();
        };
    }

    public static int activeCameraNumber() {
        return switch (feedState) {
            case FeedState.Inactive _ -> 0;
            case FeedState.Active active -> active.currentCamera().index();
        };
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
        if (mc.player == null || mc.level == null || availableCameras.isEmpty()) {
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
        CameraType priorCameraType = switch (feedState) {
            case FeedState.Inactive _ -> mc.options.getCameraType();
            case FeedState.Active existing -> existing.previousCameraType;
        };
        ArmorStand existingDummy = feedState instanceof FeedState.Active existing && existing.dummyCamera.level() == mc.level
                ? existing.dummyCamera
                : createDummyCamera(mc.level, LabCameraMath.lensPosition(entry.pos(), entry.facing()));
        FeedState.Active next = new FeedState.Active(
                sourceMonitorPos,
                List.copyOf(availableCameras),
                clampedIndex,
                mc.level.dimension(),
                mc.player.getHealth(),
                priorCameraType,
                existingDummy,
                InputConstants.isKeyDown(InputConstants.KEY_LEFT),
                InputConstants.isKeyDown(InputConstants.KEY_RIGHT)
        );
        zoom = 1.0f;
        feedState = next;

        suppressPlayerInputs(mc);
        positionDummyForCurrentCamera(mc, next);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.setCameraEntity(next.dummyCamera);
        clearActiveScreen(mc);
        return true;
    }

    public static void exitFeed(Minecraft mc) {
        if (!(feedState instanceof FeedState.Active active)) {
            return;
        }
        feedState = FeedState.Inactive.INSTANCE;
        if (mc.player != null) {
            mc.setCameraEntity(mc.player);
        }
        mc.options.setCameraType(active.previousCameraType);
        zoom = 1.0f;
    }

    public static void clientTick(Minecraft mc) {
        if (!(feedState instanceof FeedState.Active active)) {
            return;
        }
        if (mc.player == null || mc.level == null) {
            exitFeed(mc);
            return;
        }
        if (!mc.player.isAlive() || mc.player.hurtTime > 0 || mc.player.getHealth() < active.entryHealth - 0.01f) {
            exitFeed(mc);
            return;
        }
        if (!mc.level.dimension().equals(active.entryDimension)) {
            exitFeed(mc);
            return;
        }
        if (mc.player.distanceToSqr(Vec3.atCenterOf(active.monitorPos)) > 64.0 * 64.0) {
            exitFeed(mc);
            return;
        }
        LabCameraMath.CameraEntry cam = active.currentCamera();
        if (!mc.level.hasChunkAt(cam.pos())) {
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
        if (active.cameras.size() > 1) {
            if (leftDown && !active.prevLeftDown) {
                cycleCamera(mc, active, -1);
            } else if (rightDown && !active.prevRightDown) {
                cycleCamera(mc, active, 1);
            }
        }
        active.prevLeftDown = leftDown;
        active.prevRightDown = rightDown;

        if (InputConstants.isKeyDown(InputConstants.KEY_EQUALS) || InputConstants.isKeyDown(InputConstants.KEY_ADD)) {
            adjustZoom(0.08f);
        } else if (InputConstants.isKeyDown(InputConstants.KEY_MINUS) || InputConstants.isKeyDown(333)) {
            adjustZoom(-0.08f);
        }

        if (!(feedState instanceof FeedState.Active current)) {
            return;
        }
        suppressPlayerInputs(mc);
        positionDummyForCurrentCamera(mc, current);
        if (mc.getCameraEntity() != current.dummyCamera) {
            mc.setCameraEntity(current.dummyCamera);
        }
    }

    private static void suppressPlayerInputs(Minecraft mc) {
        if (mc.options == null) {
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

    private static void cycleCamera(Minecraft mc, FeedState.Active active, int delta) {
        int count = active.cameras.size();
        for (int attempt = 1; attempt <= count; attempt++) {
            int nextIdx = Math.floorMod(active.activeIndex + delta * attempt, count);
            LabCameraMath.CameraEntry candidate = active.cameras.get(nextIdx);
            if (mc.level != null
                    && mc.level.hasChunkAt(candidate.pos())
                    && mc.level.getBlockState(candidate.pos()).is(BioSpliceRegistries.LAB_CAMERA_BLOCK)) {
                active.activeIndex = nextIdx;
                zoom = 1.0f;
                positionDummyForCurrentCamera(mc, active);
                return;
            }
        }
        exitFeed(mc);
    }

    private static ArmorStand createDummyCamera(Level level, Vec3 lensPos) {
        ArmorStand stand = new ArmorStand(level, lensPos.x, lensPos.y, lensPos.z);
        stand.setId(CCTV_DUMMY_CAMERA_ENTITY_ID);
        stand.setInvisible(true);
        stand.setNoGravity(true);
        stand.setSilent(true);
        stand.noPhysics = true;
        return stand;
    }

    private static void positionDummyForCurrentCamera(Minecraft mc, FeedState.Active active) {
        if (mc.level == null) {
            return;
        }
        LabCameraMath.CameraEntry cam = active.currentCamera();
        BlockState state = mc.level.getBlockState(cam.pos());
        Direction facing = state.hasProperty(LabCameraBlock.FACING)
                ? state.getValue(LabCameraBlock.FACING)
                : cam.facing();
        currentFacing = facing;
        currentLensPos = LabCameraMath.lensPosition(cam.pos(), facing);
        float yaw = LabCameraMath.yawForFacing(facing);
        float pitch = LabCameraMath.pitchForFacing(facing);

        if (active.dummyCamera.level() != mc.level) {
            active.dummyCamera = createDummyCamera(mc.level, currentLensPos);
        }
        ArmorStand dummy = active.dummyCamera;
        dummy.setPosRaw(currentLensPos.x, currentLensPos.y, currentLensPos.z);
        dummy.xo = currentLensPos.x;
        dummy.yo = currentLensPos.y;
        dummy.zo = currentLensPos.z;
        dummy.setYRot(yaw);
        dummy.yRotO = yaw;
        dummy.setYHeadRot(yaw);
        dummy.yHeadRotO = yaw;
        dummy.setXRot(pitch);
        dummy.xRotO = pitch;
    }

    @SuppressWarnings("NullAway")
    private static void clearActiveScreen(Minecraft mc) {
        mc.setScreenAndShow(null);
    }
}

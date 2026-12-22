package dev.biosplice.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.biosplice.block.LabCameraBlock;
import dev.biosplice.block.LabCameraMath;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

import java.util.List;

@NullMarked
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

    public sealed interface MonitorLookup {
        enum Absent implements MonitorLookup { INSTANCE }
        record Present(BlockPos pos) implements MonitorLookup {}
    }

    public sealed interface CameraLookup {
        enum Absent implements CameraLookup { INSTANCE }
        record Present(LabCameraMath.CameraEntry entry) implements CameraLookup {}
    }

    public static MonitorLookup monitorPos() {
        return switch (feedState) {
            case FeedState.Inactive _ -> MonitorLookup.Absent.INSTANCE;
            case FeedState.Active active -> new MonitorLookup.Present(active.monitorPos);
        };
    }

    public static CameraLookup activeCamera() {
        return switch (feedState) {
            case FeedState.Inactive _ -> CameraLookup.Absent.INSTANCE;
            case FeedState.Active active -> new CameraLookup.Present(active.currentCamera());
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
        if (!(mc.player instanceof LocalPlayer player) || !(mc.level instanceof ClientLevel level) || availableCameras.isEmpty()) {
            return false;
        }
        if (!player.isAlive() || player.hurtTime > 0) {
            return false;
        }
        int clampedIndex = Math.max(0, Math.min(availableCameras.size() - 1, startIndex));
        LabCameraMath.CameraEntry entry = availableCameras.get(clampedIndex);
        if (!level.hasChunkAt(entry.pos()) || !level.getBlockState(entry.pos()).is(BioSpliceRegistries.LAB_CAMERA_BLOCK)) {
            return false;
        }
        CameraType priorCameraType = switch (feedState) {
            case FeedState.Inactive _ -> mc.options.getCameraType();
            case FeedState.Active existing -> existing.previousCameraType;
        };
        ArmorStand existingDummy = feedState instanceof FeedState.Active existing && existing.dummyCamera.level() == level
                ? existing.dummyCamera
                : createDummyCamera(level, LabCameraMath.lensPosition(entry.pos(), entry.facing()));
        FeedState.Active next = new FeedState.Active(
                sourceMonitorPos,
                List.copyOf(availableCameras),
                clampedIndex,
                level.dimension(),
                player.getHealth(),
                priorCameraType,
                existingDummy,
                InputConstants.isKeyDown(InputConstants.KEY_LEFT),
                InputConstants.isKeyDown(InputConstants.KEY_RIGHT)
        );
        zoom = 1.0f;
        feedState = next;

        suppressPlayerInputs(mc);
        positionDummyForCurrentCamera(level, next);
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
        if (mc.player instanceof LocalPlayer player) {
            mc.setCameraEntity(player);
        }
        mc.options.setCameraType(active.previousCameraType);
        zoom = 1.0f;
    }

    public static void clientTick(Minecraft mc) {
        if (!(feedState instanceof FeedState.Active active)) {
            return;
        }
        if (!(mc.player instanceof LocalPlayer player) || !(mc.level instanceof ClientLevel level)) {
            exitFeed(mc);
            return;
        }
        if (!player.isAlive() || player.hurtTime > 0 || player.getHealth() < active.entryHealth - 0.01f) {
            exitFeed(mc);
            return;
        }
        if (!level.dimension().equals(active.entryDimension)) {
            exitFeed(mc);
            return;
        }
        if (player.distanceToSqr(Vec3.atCenterOf(active.monitorPos)) > 64.0 * 64.0) {
            exitFeed(mc);
            return;
        }
        LabCameraMath.CameraEntry cam = active.currentCamera();
        if (!level.hasChunkAt(cam.pos())) {
            exitFeed(mc);
            return;
        }
        BlockState state = level.getBlockState(cam.pos());
        if (!state.is(BioSpliceRegistries.LAB_CAMERA_BLOCK)) {
            exitFeed(mc);
            return;
        }

        boolean leftDown = InputConstants.isKeyDown(InputConstants.KEY_LEFT);
        boolean rightDown = InputConstants.isKeyDown(InputConstants.KEY_RIGHT);
        if (active.cameras.size() > 1) {
            if (leftDown && !active.prevLeftDown) {
                cycleCamera(mc, level, active, -1);
            } else if (rightDown && !active.prevRightDown) {
                cycleCamera(mc, level, active, 1);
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
        positionDummyForCurrentCamera(level, current);
        if (mc.getCameraEntity() != current.dummyCamera) {
            mc.setCameraEntity(current.dummyCamera);
        }
    }

    private static void suppressPlayerInputs(Minecraft mc) {
        if (!(mc.options instanceof Options opts)) {
            return;
        }
        opts.keyUp.setDown(false);
        opts.keyDown.setDown(false);
        opts.keyLeft.setDown(false);
        opts.keyRight.setDown(false);
        opts.keyJump.setDown(false);
        opts.keyShift.setDown(false);
        opts.keySprint.setDown(false);
        opts.keyAttack.setDown(false);
        opts.keyUse.setDown(false);
    }

    private static void cycleCamera(Minecraft mc, ClientLevel level, FeedState.Active active, int delta) {
        int count = active.cameras.size();
        for (int attempt = 1; attempt <= count; attempt++) {
            int nextIdx = Math.floorMod(active.activeIndex + delta * attempt, count);
            LabCameraMath.CameraEntry candidate = active.cameras.get(nextIdx);
            if (level.hasChunkAt(candidate.pos())
                    && level.getBlockState(candidate.pos()).is(BioSpliceRegistries.LAB_CAMERA_BLOCK)) {
                active.activeIndex = nextIdx;
                zoom = 1.0f;
                positionDummyForCurrentCamera(level, active);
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

    private static void positionDummyForCurrentCamera(ClientLevel level, FeedState.Active active) {
        LabCameraMath.CameraEntry cam = active.currentCamera();
        BlockState state = level.getBlockState(cam.pos());
        Direction facing = state.hasProperty(LabCameraBlock.FACING)
                ? state.getValue(LabCameraBlock.FACING)
                : cam.facing();
        currentFacing = facing;
        currentLensPos = LabCameraMath.lensPosition(cam.pos(), facing);
        float yaw = LabCameraMath.yawForFacing(facing);
        float pitch = LabCameraMath.pitchForFacing(facing);

        if (active.dummyCamera.level() != level) {
            active.dummyCamera = createDummyCamera(level, currentLensPos);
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

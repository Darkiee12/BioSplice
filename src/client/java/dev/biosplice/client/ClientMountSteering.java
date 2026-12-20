package dev.biosplice.client;

import dev.biosplice.network.MountSteerApplyPayload;
import dev.biosplice.network.MountSteerInputPayload;
import dev.biosplice.type.SignedUnit;
import dev.biosplice.type.YawDegrees;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class ClientMountSteering {
    private static boolean active;
    private static SignedUnit forward = SignedUnit.ZERO;
    private static SignedUnit strafe = SignedUnit.ZERO;
    private static YawDegrees yaw = YawDegrees.ZERO;
    private static boolean jumping;
    private static long lastReceivedTick;

    private ClientMountSteering() {}

    public static void onApply(MountSteerApplyPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        long tick = mc.level != null ? mc.level.getGameTime() : 0L;
        if (!payload.active()) {
            active = false;
            return;
        }
        active = true;
        forward = payload.forward();
        strafe = payload.strafe();
        yaw = payload.yaw();
        jumping = payload.jumping();
        lastReceivedTick = tick;
    }

    public static void reset() {
        active = false;
        forward = SignedUnit.ZERO;
        strafe = SignedUnit.ZERO;
        yaw = YawDegrees.ZERO;
        jumping = false;
        lastReceivedTick = 0L;
    }

    public static void clientTick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            active = false;
            return;
        }
        if (mc.player.getVehicle() instanceof Player && mc.gui.screen() == null) {
            float fwd = (mc.options.keyUp.isDown() ? 1.0f : 0.0f) - (mc.options.keyDown.isDown() ? 1.0f : 0.0f);
            float str = (mc.options.keyLeft.isDown() ? 1.0f : 0.0f) - (mc.options.keyRight.isDown() ? 1.0f : 0.0f);
            boolean jmp = mc.options.keyJump.isDown();
            ClientPlayNetworking.send(new MountSteerInputPayload(
                    SignedUnit.ofClamped(fwd),
                    SignedUnit.ofClamped(str),
                    YawDegrees.ofWrapped(mc.player.getYRot()),
                    jmp
            ));
        }
        if (!active) {
            return;
        }
        long now = mc.level.getGameTime();
        if (now - lastReceivedTick > 8L || mc.player.getPassengers().isEmpty()) {
            active = false;
            return;
        }
        float yawVal = yaw.value();
        float fwdVal = forward.value();
        float strVal = strafe.value();
        mc.player.setYRot(yawVal);
        mc.player.yBodyRot = yawVal;
        mc.player.yHeadRot = yawVal;

        double rad = Math.toRadians(yawVal);
        double sin = Math.sin(rad);
        double cos = Math.cos(rad);
        double dx = strVal * cos - fwdVal * sin;
        double dz = fwdVal * cos + strVal * sin;
        double len = Math.sqrt(dx * dx + dz * dz);
        Vec3 cur = mc.player.getDeltaMovement();
        double speed = 0.36;
        double vx = len > 0.001 ? (dx / len) * speed : cur.x * 0.65;
        double vz = len > 0.001 ? (dz / len) * speed : cur.z * 0.65;
        double vy = cur.y;
        if (jumping && mc.player.onGround()) {
            vy = 0.64;
        }
        mc.player.setDeltaMovement(vx, vy, vz);
    }
}

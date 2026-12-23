package dev.biosplice.client;

import dev.biosplice.morph.LeashTarget;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.PhobiaRule;
import dev.biosplice.morph.TemptRule;
import dev.biosplice.morph.VanillaShapeBehaviorExtractor;
import dev.biosplice.network.LeashSyncPayload;
import dev.biosplice.network.MountSteerApplyPayload;
import dev.biosplice.network.MountSteerInputPayload;
import dev.biosplice.type.SignedUnit;
import dev.biosplice.type.YawDegrees;
import dev.tocraft.walkers.api.PlayerShape;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NullMarked;

import java.util.List;

@NullMarked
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
        long tick = mc.level instanceof ClientLevel level ? level.getGameTime() : 0L;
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

    public static boolean isBeingSteered() {
        return active;
    }

    public static void clientTick(Minecraft mc) {
        if (!(mc.player instanceof LocalPlayer player) || !(mc.level instanceof ClientLevel level)) {
            active = false;
            return;
        }
        if (player.getVehicle() instanceof Player) {
            boolean freeInput = !(mc.gui.screen() instanceof Screen);
            float fwd = freeInput ? ((mc.options.keyUp.isDown() ? 1.0f : 0.0f) - (mc.options.keyDown.isDown() ? 1.0f : 0.0f)) : 0.0f;
            float str = freeInput ? ((mc.options.keyLeft.isDown() ? 1.0f : 0.0f) - (mc.options.keyRight.isDown() ? 1.0f : 0.0f)) : 0.0f;
            boolean jmp = freeInput && mc.options.keyJump.isDown();
            ClientPlayNetworking.send(new MountSteerInputPayload(
                    SignedUnit.ofClamped(fwd),
                    SignedUnit.ofClamped(str),
                    YawDegrees.ofWrapped(player.getYRot()),
                    jmp
            ));
        }

        applyLocalLeashRestraint(player, level);
        applyLocalPhobiaRepulsion(player, level);

        if (!active) {
            return;
        }
        long now = level.getGameTime();
        if (now - lastReceivedTick > 8L || player.getPassengers().isEmpty()) {
            active = false;
            return;
        }
        float yawVal = yaw.value();
        float fwdVal = forward.value();
        float strVal = strafe.value();
        player.setYRot(yawVal);
        player.yBodyRot = yawVal;
        player.yHeadRot = yawVal;

        double rad = Math.toRadians(yawVal);
        double sin = Math.sin(rad);
        double cos = Math.cos(rad);
        double dx = strVal * cos - fwdVal * sin;
        double dz = fwdVal * cos + strVal * sin;
        double len = Math.sqrt(dx * dx + dz * dz);
        Vec3 cur = player.getDeltaMovement();
        double speed = 0.36;
        if (player.getEffect(MobEffects.SPEED) instanceof MobEffectInstance speedEffect) {
            speed *= 1.0 + 0.2 * (speedEffect.getAmplifier() + 1);
        }
        double vx = len > 0.001 ? (dx / len) * speed : cur.x * 0.15;
        double vz = len > 0.001 ? (dz / len) * speed : cur.z * 0.15;
        double vy = cur.y;
        if (jumping && player.onGround()) {
            vy = 0.64;
        }
        player.setDeltaMovement(vx, vy, vz);
    }

    private static void applyLocalLeashRestraint(LocalPlayer player, ClientLevel level) {
        int localId = player.getId();
        for (LeashSyncPayload.LeashLink link : ClientMorphState.activeLeashes()) {
            if (link.leashedEntityId() != localId) {
                continue;
            }
            Vec3 anchor;
            if (link.fenceAnchored()) {
                anchor = new Vec3(link.anchorX(), link.anchorY(), link.anchorZ());
            } else if (level.getEntity(link.holderEntityId()) instanceof Entity holder) {
                anchor = holder.position();
            } else {
                continue;
            }
            Vec3 pos = player.position();
            double dist = pos.distanceTo(anchor);
            if (dist > LeashTarget.ELASTIC_PULL_START) {
                Vec3 nextVel = LeashTarget.computeTetherVelocity(
                        pos, anchor, player.getDeltaMovement(),
                        player.onGround(), player.horizontalCollision
                );
                player.setDeltaMovement(nextVel);
            }
            break;
        }
    }

    private static void applyLocalPhobiaRepulsion(LocalPlayer local, ClientLevel level) {
        if (active || ClientMorphState.phase() != MorphPhase.MORPHED) {
            return;
        }
        if (local.isCreative() || local.isSpectator() || local.isPassenger()) {
            return;
        }
        VanillaShapeBehaviorExtractor.ShapePresence shape = PlayerShape.getCurrentShape(local) instanceof LivingEntity entity
                ? new VanillaShapeBehaviorExtractor.ShapePresence.Active(entity)
                : VanillaShapeBehaviorExtractor.ShapePresence.None.INSTANCE;
        Vec3 cur = local.getDeltaMovement();
        Vec3 next = cur;

        List<PhobiaRule.ThreatPoint> threats = VanillaShapeBehaviorExtractor.collectAvoidThreats(
                level, local, shape, ClientMorphState.mobPath()
        );
        if (!threats.isEmpty()) {
            next = PhobiaRule.computeMagneticRepulsionWithDistances(next, local.position(), threats, PhobiaRule.DEFAULT_MAX_PUSH_SPEED);
        }

        List<Vec3> lures = VanillaShapeBehaviorExtractor.collectTemptLures(level, local, shape);
        if (!lures.isEmpty()) {
            next = TemptRule.computeMagneticTemptation(next, local.position(), lures, TemptRule.DEFAULT);
        }

        if (next != cur) {
            local.setDeltaMovement(next);
        }
    }
}

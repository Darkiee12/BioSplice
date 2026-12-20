package dev.biosplice.client;

import dev.biosplice.morph.LeashTarget;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.MorphSpeciesTraits;
import dev.biosplice.morph.PhobiaRule;
import dev.biosplice.network.LeashSyncPayload;
import dev.biosplice.network.MountSteerApplyPayload;
import dev.biosplice.network.MountSteerInputPayload;
import dev.biosplice.type.SignedUnit;
import dev.biosplice.type.YawDegrees;
import dev.tocraft.walkers.api.PlayerShape;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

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

    public static boolean isBeingSteered() {
        return active;
    }

    public static void clientTick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            active = false;
            return;
        }
        if (mc.player.getVehicle() instanceof Player) {
            boolean freeInput = mc.gui.screen() == null;
            float fwd = freeInput ? ((mc.options.keyUp.isDown() ? 1.0f : 0.0f) - (mc.options.keyDown.isDown() ? 1.0f : 0.0f)) : 0.0f;
            float str = freeInput ? ((mc.options.keyLeft.isDown() ? 1.0f : 0.0f) - (mc.options.keyRight.isDown() ? 1.0f : 0.0f)) : 0.0f;
            boolean jmp = freeInput && mc.options.keyJump.isDown();
            ClientPlayNetworking.send(new MountSteerInputPayload(
                    SignedUnit.ofClamped(fwd),
                    SignedUnit.ofClamped(str),
                    YawDegrees.ofWrapped(mc.player.getYRot()),
                    jmp
            ));
        }

        applyLocalLeashRestraint(mc);
        applyLocalPhobiaRepulsion(mc);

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
        double vx = len > 0.001 ? (dx / len) * speed : cur.x * 0.15;
        double vz = len > 0.001 ? (dz / len) * speed : cur.z * 0.15;
        double vy = cur.y;
        if (jumping && mc.player.onGround()) {
            vy = 0.64;
        }
        mc.player.setDeltaMovement(vx, vy, vz);
    }

    private static void applyLocalLeashRestraint(Minecraft mc) {
        int localId = mc.player.getId();
        for (LeashSyncPayload.LeashLink link : ClientMorphState.activeLeashes()) {
            if (link.leashedEntityId() != localId) {
                continue;
            }
            Vec3 anchor;
            if (link.fenceAnchored()) {
                anchor = new Vec3(link.anchorX(), link.anchorY(), link.anchorZ());
            } else {
                Entity holder = mc.level.getEntity(link.holderEntityId());
                if (holder == null) {
                    continue;
                }
                anchor = holder.position();
            }
            Vec3 pos = mc.player.position();
            double dist = pos.distanceTo(anchor);
            if (dist > LeashTarget.ELASTIC_PULL_START) {
                Vec3 nextVel = LeashTarget.computeTetherVelocity(
                        pos, anchor, mc.player.getDeltaMovement(),
                        mc.player.onGround(), mc.player.horizontalCollision
                );
                mc.player.setDeltaMovement(nextVel);
            }
            break;
        }
    }

    private static void applyLocalPhobiaRepulsion(Minecraft mc) {
        if (active || ClientMorphState.phase() != MorphPhase.MORPHED) {
            return;
        }
        Player local = mc.player;
        if (local == null || mc.level == null || local.isCreative() || local.isSpectator() || local.isPassenger()) {
            return;
        }
        PhobiaRule rule = MorphSpeciesTraits.forSpecies(ClientMorphState.mobPath()).phobia();
        if (!rule.isActive()) {
            return;
        }
        AABB scan = local.getBoundingBox().inflate(rule.keepDistance());
        List<Vec3> threats = new ArrayList<>();
        for (Mob mob : mc.level.getEntitiesOfClass(Mob.class, scan, Mob::isAlive)) {
            String mobPath = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath();
            if (rule.fears(mobPath)) {
                threats.add(mob.position());
            }
        }
        for (Player other : mc.level.getEntitiesOfClass(Player.class, scan, p -> p != local && p.isAlive() && !p.isSpectator())) {
            LivingEntity otherShape = PlayerShape.getCurrentShape(other);
            if (otherShape != null) {
                String otherPath = BuiltInRegistries.ENTITY_TYPE.getKey(otherShape.getType()).getPath();
                if (rule.fears(otherPath)) {
                    threats.add(other.position());
                }
            }
        }
        if (threats.isEmpty()) {
            return;
        }
        Vec3 cur = local.getDeltaMovement();
        Vec3 next = PhobiaRule.computeMagneticRepulsion(cur, local.position(), threats, rule);
        if (next != cur) {
            local.setDeltaMovement(next);
        }
    }
}

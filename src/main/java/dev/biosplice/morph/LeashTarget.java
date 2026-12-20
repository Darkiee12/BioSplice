package dev.biosplice.morph;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;
import java.util.UUID;

public sealed interface LeashTarget permits LeashTarget.HeldByPlayer, LeashTarget.TiedToFence {
    double ELASTIC_PULL_START = 3.5;
    double MAX_FENCE_RADIUS = 5.0;
    double FENCE_CLAMP_THRESHOLD = 5.25;
    double MAX_HOLDER_SNAP_DISTANCE = 12.0;

    record HeldByPlayer(UUID holderPlayerId) implements LeashTarget {
        public HeldByPlayer {
            Objects.requireNonNull(holderPlayerId, "holderPlayerId");
        }
    }

    record TiedToFence(ResourceKey<Level> dimension, BlockPos fencePos) implements LeashTarget {
        public TiedToFence {
            Objects.requireNonNull(dimension, "dimension");
            fencePos = Objects.requireNonNull(fencePos, "fencePos").immutable();
        }
    }

    static Vec3 computeTetherVelocity(
            Vec3 subjectPos,
            Vec3 anchorPos,
            Vec3 currentVel,
            boolean onGround,
            boolean horizontalCollision
    ) {
        Vec3 delta = anchorPos.subtract(subjectPos);
        double dist = delta.length();
        if (!Double.isFinite(dist) || dist <= ELASTIC_PULL_START) {
            return currentVel;
        }
        Vec3 dir = delta.scale(1.0 / dist);
        double outwardDot = currentVel.x * (-dir.x) + currentVel.z * (-dir.z);
        double vx = currentVel.x;
        double vz = currentVel.z;
        if (outwardDot > 0.0) {
            vx += dir.x * outwardDot;
            vz += dir.z * outwardDot;
        }
        double strength = Math.min(0.55, (dist - ELASTIC_PULL_START) * 0.14);
        vx = vx * 0.55 + dir.x * strength;
        vz = vz * 0.55 + dir.z * strength;
        double vy = currentVel.y;
        if (onGround && (horizontalCollision || anchorPos.y - subjectPos.y > 0.65)) {
            vy = Math.max(vy, 0.42);
        } else if (dir.y > 0.25) {
            vy = currentVel.y * 0.72 + dir.y * strength * 0.65;
        }
        return new Vec3(vx, vy, vz);
    }

    static Vec3 clampToRadius(Vec3 subjectPos, Vec3 anchorPos, double maxRadius) {
        if (!Double.isFinite(maxRadius) || maxRadius <= 0.0) {
            return anchorPos;
        }
        Vec3 offset = subjectPos.subtract(anchorPos);
        double dist = offset.length();
        if (!Double.isFinite(dist) || dist <= maxRadius || dist < 1.0e-6) {
            return subjectPos;
        }
        return anchorPos.add(offset.scale(maxRadius / dist));
    }
}

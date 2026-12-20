package dev.biosplice.morph;

import net.minecraft.world.phys.Vec3;

import java.util.List;

public record TemptRule(double pullDistance, double maxPullSpeed) {
    public static final TemptRule DEFAULT = new TemptRule(8.0, 0.14);
    public static final double VERTICAL_RANGE = 4.0;
    public static final double STOP_DISTANCE = 1.6;
    public static final double BASE_PULL = 0.04;
    public static final double PROXIMITY_PULL_GAIN = 0.10;

    public TemptRule {
        if (!Double.isFinite(pullDistance) || pullDistance < 0.0) {
            throw new IllegalArgumentException("pullDistance must be non-negative and finite");
        }
        if (!Double.isFinite(maxPullSpeed) || maxPullSpeed < 0.0) {
            throw new IllegalArgumentException("maxPullSpeed must be non-negative and finite");
        }
    }

    public boolean isActive() {
        return pullDistance > STOP_DISTANCE && maxPullSpeed > 0.0;
    }

    public static Vec3 computeMagneticTemptation(
            Vec3 currentVel,
            Vec3 subjectPos,
            List<Vec3> lurePositions,
            TemptRule rule
    ) {
        if (currentVel == null || subjectPos == null || lurePositions == null || lurePositions.isEmpty() || rule == null || !rule.isActive()) {
            return currentVel;
        }
        double pullX = 0.0;
        double pullZ = 0.0;
        boolean tempted = false;
        double pullDist = rule.pullDistance();

        for (Vec3 lure : lurePositions) {
            if (lure == null) {
                continue;
            }
            if (Math.abs(subjectPos.y - lure.y) > VERTICAL_RANGE) {
                continue;
            }
            double dx = lure.x - subjectPos.x;
            double dz = lure.z - subjectPos.z;
            double dist = Math.hypot(dx, dz);
            if (dist >= pullDist || dist <= STOP_DISTANCE) {
                continue;
            }
            double dirX = dx / dist;
            double dirZ = dz / dist;
            double proximity = 1.0 - ((dist - STOP_DISTANCE) / (pullDist - STOP_DISTANCE));
            double strength = BASE_PULL + PROXIMITY_PULL_GAIN * proximity * proximity;
            pullX += dirX * strength;
            pullZ += dirZ * strength;
            tempted = true;
        }

        if (!tempted) {
            return currentVel;
        }

        double pullMag = Math.hypot(pullX, pullZ);
        if (pullMag <= 1.0e-6) {
            return currentVel;
        }
        double clampedMag = Math.min(pullMag, rule.maxPullSpeed());
        double unitX = pullX / pullMag;
        double unitZ = pullZ / pullMag;
        return new Vec3(currentVel.x + unitX * clampedMag, currentVel.y, currentVel.z + unitZ * clampedMag);
    }
}

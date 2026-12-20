package dev.biosplice.morph;

import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Objects;
import java.util.Set;

public record PhobiaRule(Set<String> fearedSpecies, double keepDistance, double maxPushSpeed) {
    public static final PhobiaRule NONE = new PhobiaRule(Set.of(), 0.0, 0.0);
    public static final double VERTICAL_RANGE = 4.0;
    public static final double BASE_REPULSION = 0.08;
    public static final double PROXIMITY_REPULSION_GAIN = 0.34;

    public PhobiaRule {
        Objects.requireNonNull(fearedSpecies, "fearedSpecies");
        if (!Double.isFinite(keepDistance) || keepDistance < 0.0) {
            throw new IllegalArgumentException("keepDistance must be non-negative and finite");
        }
        if (!Double.isFinite(maxPushSpeed) || maxPushSpeed < 0.0) {
            throw new IllegalArgumentException("maxPushSpeed must be non-negative and finite");
        }
        fearedSpecies = Set.copyOf(fearedSpecies);
    }

    public boolean isActive() {
        return !fearedSpecies.isEmpty() && keepDistance > 0.0 && maxPushSpeed > 0.0;
    }

    public boolean fears(String mobPath) {
        return mobPath != null && fearedSpecies.contains(mobPath);
    }

    public static Vec3 computeMagneticRepulsion(
            Vec3 currentVel,
            Vec3 subjectPos,
            List<Vec3> threatPositions,
            PhobiaRule rule
    ) {
        if (currentVel == null || subjectPos == null || threatPositions == null || threatPositions.isEmpty() || rule == null || !rule.isActive()) {
            return currentVel;
        }
        double pushX = 0.0;
        double pushZ = 0.0;
        boolean repelled = false;
        double keepDist = rule.keepDistance();

        for (Vec3 threat : threatPositions) {
            if (threat == null) {
                continue;
            }
            if (Math.abs(subjectPos.y - threat.y) > VERTICAL_RANGE) {
                continue;
            }
            double dx = subjectPos.x - threat.x;
            double dz = subjectPos.z - threat.z;
            double dist = Math.hypot(dx, dz);
            if (dist >= keepDist) {
                continue;
            }
            double dirX;
            double dirZ;
            if (dist > 1.0e-4) {
                dirX = dx / dist;
                dirZ = dz / dist;
            } else {
                dirX = 1.0;
                dirZ = 0.0;
            }
            double proximity = 1.0 - (dist / keepDist);
            double strength = BASE_REPULSION + PROXIMITY_REPULSION_GAIN * proximity * proximity;
            pushX += dirX * strength;
            pushZ += dirZ * strength;
            repelled = true;
        }

        if (!repelled) {
            return currentVel;
        }

        double pushMag = Math.hypot(pushX, pushZ);
        if (pushMag <= 1.0e-6) {
            return currentVel;
        }
        double clampedMag = Math.min(pushMag, rule.maxPushSpeed());
        double unitX = pushX / pushMag;
        double unitZ = pushZ / pushMag;
        double finalPushX = unitX * clampedMag;
        double finalPushZ = unitZ * clampedMag;

        double vx = currentVel.x;
        double vz = currentVel.z;
        double inwardDot = vx * unitX + vz * unitZ;
        if (inwardDot < 0.0) {
            vx -= unitX * inwardDot;
            vz -= unitZ * inwardDot;
        }

        return new Vec3(vx + finalPushX, currentVel.y, vz + finalPushZ);
    }
}

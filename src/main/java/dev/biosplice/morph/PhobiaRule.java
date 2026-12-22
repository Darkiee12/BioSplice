package dev.biosplice.morph;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.NullMarked;

@NullMarked
public record PhobiaRule(Set<String> fearedSpecies, double keepDistance, double maxPushSpeed) {
    public static final PhobiaRule NONE = new PhobiaRule(Set.of(), 0.0, 0.0);
    public static final double DEFAULT_MAX_PUSH_SPEED = 0.42;
    public static final double VERTICAL_RANGE = 4.0;
    public static final double BASE_REPULSION = 0.08;
    public static final double PROXIMITY_REPULSION_GAIN = 0.34;

    public record ThreatPoint(Vec3 position, double keepDistance) {
        public ThreatPoint {
            if (!Double.isFinite(keepDistance) || keepDistance <= 0.0) {
                throw new IllegalArgumentException("keepDistance must be positive and finite");
            }
        }
    }

    public PhobiaRule {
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
        return fearedSpecies.contains(mobPath);
    }

    public static Vec3 computeMagneticRepulsion(
            Vec3 currentVel,
            Vec3 subjectPos,
            List<Vec3> threatPositions,
            PhobiaRule rule
    ) {
        if (threatPositions.isEmpty() || !rule.isActive()) {
            return currentVel;
        }
        List<ThreatPoint> points = new ArrayList<>(threatPositions.size());
        for (Vec3 pos : threatPositions) {
            points.add(new ThreatPoint(pos, rule.keepDistance()));
        }
        return computeMagneticRepulsionWithDistances(currentVel, subjectPos, points, rule.maxPushSpeed());
    }

    public static Vec3 computeMagneticRepulsionWithDistances(
            Vec3 currentVel,
            Vec3 subjectPos,
            List<ThreatPoint> threats,
            double maxPushSpeed
    ) {
        if (threats.isEmpty() || !Double.isFinite(maxPushSpeed) || maxPushSpeed <= 0.0) {
            return currentVel;
        }
        double pushX = 0.0;
        double pushZ = 0.0;
        boolean repelled = false;

        for (ThreatPoint threat : threats) {
            Vec3 threatPos = threat.position();
            if (Math.abs(subjectPos.y - threatPos.y) > VERTICAL_RANGE) {
                continue;
            }
            double keepDist = threat.keepDistance();
            double dx = subjectPos.x - threatPos.x;
            double dz = subjectPos.z - threatPos.z;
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
        double clampedMag = Math.min(pushMag, maxPushSpeed);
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

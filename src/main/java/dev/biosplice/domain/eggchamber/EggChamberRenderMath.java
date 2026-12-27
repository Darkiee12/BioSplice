package dev.biosplice.domain.eggchamber;

import java.util.Objects;
import java.util.Optional;

public final class EggChamberRenderMath {
    public static final double SOCKET_ALIGNMENT_TOLERANCE = 0.01;

    public record Vec3d(double x, double y, double z) {
        public Vec3d {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
                throw new IllegalArgumentException("Vec3d coordinates must be finite");
            }
        }

        public double distanceTo(Vec3d other) {
            double dx = x - other.x;
            double dy = y - other.y;
            double dz = z - other.z;
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        public Vec3d lerp(Vec3d target, double t) {
            double c = Math.max(0.0, Math.min(1.0, t));
            return new Vec3d(
                    x + (target.x - x) * c,
                    y + (target.y - y) * c,
                    z + (target.z - z) * c
            );
        }
    }

    public record ArmIKSolution(Vec3d elbow, Vec3d tip) {
        public ArmIKSolution {
            Objects.requireNonNull(elbow, "elbow");
            Objects.requireNonNull(tip, "tip");
        }
    }

    private EggChamberRenderMath() {}

    public static float smoothstep(float raw) {
        if (!Float.isFinite(raw)) {
            return 0.0f;
        }
        float c = Math.max(0.0f, Math.min(1.0f, raw));
        return c * c * (3.0f - 2.0f * c);
    }

    public static double clampStreamTipY(double rawStreamTipY, double playerCollisionY, double liquidY) {
        if (!Double.isFinite(rawStreamTipY) || !Double.isFinite(playerCollisionY) || !Double.isFinite(liquidY)) {
            throw new IllegalArgumentException("Stream height inputs must be finite");
        }
        return Math.max(rawStreamTipY, Math.max(playerCollisionY, liquidY));
    }

    public static Vec3d computeArmTipForDock(Vec3d retractedTip, Vec3d eggTopSocket, ArmDockProgress dock) {
        Objects.requireNonNull(retractedTip, "retractedTip");
        Objects.requireNonNull(eggTopSocket, "eggTopSocket");
        Objects.requireNonNull(dock, "dock");
        double eased = smoothstep(dock.value());
        return retractedTip.lerp(eggTopSocket, eased);
    }

    public static ArmIKSolution solveTwoLinkArmIK(
            Vec3d shoulder,
            Vec3d target,
            double upperLen,
            double foreLen,
            boolean bendUp
    ) {
        Objects.requireNonNull(shoulder, "shoulder");
        Objects.requireNonNull(target, "target");
        if (!Double.isFinite(upperLen) || !Double.isFinite(foreLen) || upperLen <= 0.0 || foreLen <= 0.0) {
            throw new IllegalArgumentException("Arm link lengths must be finite and > 0");
        }
        double dx = target.x() - shoulder.x();
        double dy = target.y() - shoulder.y();
        double dz = target.z() - shoulder.z();
        double rawDist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (rawDist < 1.0e-6) {
            Vec3d elbow = new Vec3d(shoulder.x(), shoulder.y() + (bendUp ? upperLen : -upperLen), shoulder.z());
            return new ArmIKSolution(elbow, target);
        }
        double minReach = Math.abs(upperLen - foreLen) + 1.0e-4;
        double maxReach = upperLen + foreLen - 1.0e-4;
        double d = Math.max(minReach, Math.min(maxReach, rawDist));
        double ux = dx / rawDist;
        double uy = dy / rawDist;
        double uz = dz / rawDist;

        double a = (upperLen * upperLen - foreLen * foreLen + d * d) / (2.0 * d);
        double hSq = Math.max(0.0, upperLen * upperLen - a * a);
        double h = Math.sqrt(hSq);

        double px = 0.0;
        double py = bendUp ? 1.0 : -1.0;
        double pz = 0.0;
        double dot = px * ux + py * uy + pz * uz;
        px -= dot * ux;
        py -= dot * uy;
        pz -= dot * uz;
        double pLen = Math.sqrt(px * px + py * py + pz * pz);
        if (pLen < 1.0e-5) {
            px = -uz;
            py = 0.0;
            pz = ux;
            pLen = Math.sqrt(px * px + pz * pz);
            if (pLen < 1.0e-5) {
                px = 1.0;
                pz = 0.0;
                pLen = 1.0;
            }
        }
        px /= pLen;
        py /= pLen;
        pz /= pLen;

        Vec3d elbow = new Vec3d(
                shoulder.x() + ux * a + px * h,
                shoulder.y() + uy * a + py * h,
                shoulder.z() + uz * a + pz * h
        );
        Vec3d tip = rawDist <= maxReach && rawDist >= minReach
                ? target
                : new Vec3d(shoulder.x() + ux * d, shoulder.y() + uy * d, shoulder.z() + uz * d);
        return new ArmIKSolution(elbow, tip);
    }

    public static boolean isSocketAligned(Vec3d tip, Vec3d socket) {
        return tip.distanceTo(socket) <= SOCKET_ALIGNMENT_TOLERANCE;
    }

    public static double clampCameraDistance(
            double desiredDistance,
            double hitDistance,
            double wallMargin,
            double minDistance
    ) {
        double safeMin = Double.isFinite(minDistance) && minDistance > 0.0 ? minDistance : 0.35;
        double safeMargin = Double.isFinite(wallMargin) && wallMargin >= 0.0 ? wallMargin : 0.22;
        if (!Double.isFinite(desiredDistance)) {
            return safeMin;
        }
        double boundedDesired = Math.max(safeMin, desiredDistance);
        if (!Double.isFinite(hitDistance) || hitDistance <= 0.0) {
            return boundedDesired;
        }
        return Math.max(safeMin, Math.min(boundedDesired, hitDistance - safeMargin));
    }

    public static Vec3d clampCameraPoint(
            Vec3d target,
            Vec3d desired,
            Optional<Vec3d> wallHit,
            double wallMargin,
            double minDistance
    ) {
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(desired, "desired");
        Objects.requireNonNull(wallHit, "wallHit");
        double desiredDist = target.distanceTo(desired);
        if (desiredDist < 1.0e-6 || wallHit.isEmpty()) {
            return desired;
        }
        double hitDist = target.distanceTo(wallHit.orElseThrow());
        double clamped = clampCameraDistance(desiredDist, hitDist, wallMargin, minDistance);
        double ratio = clamped / desiredDist;
        return target.lerp(desired, ratio);
    }
}

package dev.biosplice.drone;

import net.minecraft.world.phys.Vec3;

public final class DroneFlightPlanner {
    public static final double DRONE_HITBOX_HEIGHT = 1.05;
    public static final double DOOR_APPROACH_OUTWARD = 2.35;
    public static final double HITBOX_CLEARANCE_MARGIN = 0.10;
    public static final double HOME_HOVER_OFFSET_Y = 1.55;

    private DroneFlightPlanner() {
    }

    public record CollisionState(boolean horizontal, boolean vertical) {
        public static final CollisionState NONE = new CollisionState(false, false);

        public boolean any() {
            return horizontal || vertical;
        }
    }

    public record ChamberGeometry(
            double centerX,
            double centerZ,
            double podFloorY,
            double podRoofY,
            double doorCenterX,
            double doorCenterZ,
            double doorFloorY,
            double doorClearTopY
    ) {
    }

    public record StepCommand(
            Vec3 waypoint,
            double speed,
            DroneMissionState.ObstaclePolicy obstaclePolicy,
            DroneMissionState.TransportLeg nextLeg,
            boolean arrivedAtPod
    ) {
    }

    public record ReturnStepCommand(
            Vec3 waypoint,
            double speed,
            DroneMissionState.ObstaclePolicy obstaclePolicy,
            DroneMissionState.ReturnLeg nextLeg,
            boolean arrivedAtStation
    ) {
    }

    public static double computeCarryOffset(double targetHeight) {
        return Math.max(1.20, targetHeight + 0.80);
    }

    public static double computeCarryY(double droneY, double carryOffset, double podFloorY) {
        return Math.max(podFloorY + 0.08, droneY - carryOffset);
    }

    public static Vec3 computeDoorApproach(ChamberGeometry chamber, double outwardDistance) {
        double dx = chamber.doorCenterX() - chamber.centerX();
        double dz = chamber.doorCenterZ() - chamber.centerZ();
        double len = Math.hypot(dx, dz);
        if (len < 1e-3) {
            dx = 0.0;
            dz = 1.0;
            len = 1.0;
        }
        return new Vec3(
                chamber.doorCenterX() + (dx / len) * outwardDistance,
                chamber.doorFloorY(),
                chamber.doorCenterZ() + (dz / len) * outwardDistance
        );
    }

    public static DroneMissionState.TransportLeg planInitialLeg(
            Vec3 dronePos,
            double targetY,
            double targetHeight,
            ChamberGeometry chamber
    ) {
        double carryOffset = computeCarryOffset(targetHeight);
        Vec3 doorApproach = computeDoorApproach(chamber, DOOR_APPROACH_OUTWARD);
        double maxDroneYInside = Math.min(
                chamber.podRoofY() - (DRONE_HITBOX_HEIGHT + HITBOX_CLEARANCE_MARGIN),
                chamber.doorClearTopY() - (DRONE_HITBOX_HEIGHT + HITBOX_CLEARANCE_MARGIN)
        );
        double entryDroneY = Math.max(
                chamber.podFloorY() + 0.15,
                Math.min(maxDroneYInside, chamber.podFloorY() + carryOffset + 0.10)
        );
        double horizDistSq = Math.pow(doorApproach.x - dronePos.x, 2) + Math.pow(doorApproach.z - dronePos.z, 2);
        if (horizDistSq <= 4.0) {
            return new DroneMissionState.TransportLeg.DescendingToDoor(
                    doorApproach.x, entryDroneY, doorApproach.z, chamber.centerX(), chamber.centerZ()
            );
        }
        double startY = Math.max(dronePos.y, targetY + carryOffset);
        double roofClearY = chamber.podRoofY() + 2.2 + carryOffset;
        double cruiseY = Math.max(roofClearY, Math.max(doorApproach.y + carryOffset + 1.8, startY + 1.5));
        return new DroneMissionState.TransportLeg.ClimbingToCruise(
                cruiseY, doorApproach.x, doorApproach.z, entryDroneY, chamber.centerX(), chamber.centerZ()
        );
    }

    public static StepCommand stepTransport(
            Vec3 dronePos,
            boolean verticalCollision,
            DroneMissionState.TransportLeg leg
    ) {
        return switch (leg) {
            case DroneMissionState.TransportLeg.ClimbingToCruise(
                    double cruiseY,
                    double doorApproachX,
                    double doorApproachZ,
                    double entryDroneY,
                    double podCenterX,
                    double podCenterZ
            ) -> {
                Vec3 waypoint = new Vec3(dronePos.x, cruiseY, dronePos.z);
                DroneMissionState.TransportLeg nextLeg = leg;
                if (dronePos.y >= cruiseY - 0.45 || verticalCollision) {
                    double lockedCruiseY = verticalCollision ? dronePos.y : cruiseY;
                    nextLeg = new DroneMissionState.TransportLeg.CruisingToDoor(
                            lockedCruiseY, doorApproachX, doorApproachZ, entryDroneY, podCenterX, podCenterZ
                    );
                }
                yield new StepCommand(waypoint, 0.45, DroneMissionState.ObstaclePolicy.DIRECT_PRECISION, nextLeg, false);
            }
            case DroneMissionState.TransportLeg.CruisingToDoor(
                    double cruiseY,
                    double doorApproachX,
                    double doorApproachZ,
                    double entryDroneY,
                    double podCenterX,
                    double podCenterZ
            ) -> {
                Vec3 waypoint = new Vec3(doorApproachX, cruiseY, doorApproachZ);
                double horizDistSq = Math.pow(doorApproachX - dronePos.x, 2) + Math.pow(doorApproachZ - dronePos.z, 2);
                DroneMissionState.TransportLeg nextLeg = horizDistSq <= 1.25
                        ? new DroneMissionState.TransportLeg.DescendingToDoor(
                                doorApproachX, entryDroneY, doorApproachZ, podCenterX, podCenterZ)
                        : leg;
                yield new StepCommand(waypoint, 0.50, DroneMissionState.ObstaclePolicy.CLIMB_OVER, nextLeg, false);
            }
            case DroneMissionState.TransportLeg.DescendingToDoor(
                    double doorApproachX,
                    double entryDroneY,
                    double doorApproachZ,
                    double podCenterX,
                    double podCenterZ
            ) -> {
                Vec3 waypoint = new Vec3(doorApproachX, entryDroneY, doorApproachZ);
                DroneMissionState.TransportLeg nextLeg = dronePos.distanceToSqr(waypoint) <= 0.81
                        ? new DroneMissionState.TransportLeg.EnteringPod(podCenterX, entryDroneY, podCenterZ)
                        : leg;
                yield new StepCommand(waypoint, 0.38, DroneMissionState.ObstaclePolicy.DIRECT_PRECISION, nextLeg, false);
            }
            case DroneMissionState.TransportLeg.EnteringPod(
                    double podCenterX,
                    double entryDroneY,
                    double podCenterZ
            ) -> {
                Vec3 waypoint = new Vec3(podCenterX, entryDroneY, podCenterZ);
                double horizDistSq = Math.pow(podCenterX - dronePos.x, 2) + Math.pow(podCenterZ - dronePos.z, 2);
                boolean arrived = dronePos.distanceToSqr(waypoint) <= 0.81 || horizDistSq <= 0.49;
                yield new StepCommand(waypoint, 0.36, DroneMissionState.ObstaclePolicy.DIRECT_PRECISION, leg, arrived);
            }
        };
    }

    public static DroneMissionState.ReturnLeg planReturnLeg(Vec3 dronePos, Vec3 dockGoal) {
        double horizDistSq = Math.pow(dockGoal.x - dronePos.x, 2) + Math.pow(dockGoal.z - dronePos.z, 2);
        if (horizDistSq <= 9.0) {
            return new DroneMissionState.ReturnLeg.DescendingToDock(dockGoal.x, dockGoal.y, dockGoal.z);
        }
        double cruiseY = Math.max(dronePos.y + 1.5, dockGoal.y + 2.5);
        return new DroneMissionState.ReturnLeg.ClimbingClear(cruiseY, dockGoal.x, dockGoal.y, dockGoal.z);
    }

    public static ReturnStepCommand stepReturn(
            Vec3 dronePos,
            boolean verticalCollision,
            DroneMissionState.ReturnLeg leg
    ) {
        return switch (leg) {
            case DroneMissionState.ReturnLeg.ClimbingClear(
                    double cruiseY,
                    double homeX,
                    double homeY,
                    double homeZ
            ) -> {
                Vec3 waypoint = new Vec3(dronePos.x, cruiseY, dronePos.z);
                DroneMissionState.ReturnLeg nextLeg = leg;
                if (dronePos.y >= cruiseY - 0.45 || verticalCollision) {
                    double lockedCruiseY = verticalCollision ? dronePos.y : cruiseY;
                    nextLeg = new DroneMissionState.ReturnLeg.CruisingHome(lockedCruiseY, homeX, homeY, homeZ);
                }
                yield new ReturnStepCommand(waypoint, 0.45, DroneMissionState.ObstaclePolicy.DIRECT_PRECISION, nextLeg, false);
            }
            case DroneMissionState.ReturnLeg.CruisingHome(
                    double cruiseY,
                    double homeX,
                    double homeY,
                    double homeZ
            ) -> {
                Vec3 waypoint = new Vec3(homeX, cruiseY, homeZ);
                double horizDistSq = Math.pow(homeX - dronePos.x, 2) + Math.pow(homeZ - dronePos.z, 2);
                DroneMissionState.ReturnLeg nextLeg = horizDistSq <= 1.5
                        ? new DroneMissionState.ReturnLeg.DescendingToDock(homeX, homeY, homeZ)
                        : leg;
                yield new ReturnStepCommand(waypoint, 0.48, DroneMissionState.ObstaclePolicy.CLIMB_OVER, nextLeg, false);
            }
            case DroneMissionState.ReturnLeg.DescendingToDock(
                    double homeX,
                    double homeY,
                    double homeZ
            ) -> {
                Vec3 waypoint = new Vec3(homeX, homeY, homeZ);
                boolean arrived = dronePos.distanceToSqr(waypoint) <= 1.0;
                yield new ReturnStepCommand(waypoint, 0.38, DroneMissionState.ObstaclePolicy.DIRECT_PRECISION, leg, arrived);
            }
        };
    }

    public static Vec3 computeStepVelocity(
            Vec3 currentPos,
            Vec3 waypoint,
            double speed,
            boolean horizontalCollision,
            DroneMissionState.ObstaclePolicy policy
    ) {
        return computeStepVelocity(
                currentPos,
                waypoint,
                speed,
                new CollisionState(horizontalCollision, false),
                policy,
                DroneMissionState.LateralBias.NONE
        );
    }

    public static Vec3 computeStepVelocity(
            Vec3 currentPos,
            Vec3 waypoint,
            double speed,
            CollisionState collision,
            DroneMissionState.ObstaclePolicy policy,
            DroneMissionState.LateralBias lateralBias
    ) {
        Vec3 delta = waypoint.subtract(currentPos);
        double dist = delta.length();
        if (dist < 0.05) {
            return Vec3.ZERO;
        }
        Vec3 step = delta.normalize().scale(Math.min(speed, dist));
        double horizLen = Math.hypot(delta.x, delta.z);
        double perpX = horizLen > 1e-3 ? (-delta.z / horizLen) : 1.0;
        double perpZ = horizLen > 1e-3 ? (delta.x / horizLen) : 0.0;

        if (collision.horizontal() && policy == DroneMissionState.ObstaclePolicy.CLIMB_OVER) {
            if (collision.vertical()) {
                double dir = lateralBias.ensureActive().sign();
                double strafeSpeed = Math.max(0.28, speed * 0.85);
                return new Vec3(
                        step.x * 0.25 + perpX * dir * strafeSpeed,
                        -0.12,
                        step.z * 0.25 + perpZ * dir * strafeSpeed
                );
            }
            double strafe = lateralBias.sign() * Math.min(0.22, speed * 0.5);
            return new Vec3(
                    step.x * 0.5 + perpX * strafe,
                    Math.max(0.38, step.y + 0.38),
                    step.z * 0.5 + perpZ * strafe
            );
        }
        if (collision.horizontal() && lateralBias != DroneMissionState.LateralBias.NONE) {
            double strafe = lateralBias.sign() * Math.min(0.20, speed * 0.55);
            return new Vec3(step.x + perpX * strafe, step.y, step.z + perpZ * strafe);
        }
        return step;
    }

    public static float smoothYawDeg(float currentYaw, float targetYaw, float maxStepDeg) {
        float diff = ((targetYaw - currentYaw + 540.0f) % 360.0f) - 180.0f;
        if (Math.abs(diff) <= maxStepDeg) {
            return targetYaw;
        }
        return currentYaw + Math.copySign(maxStepDeg, diff);
    }

    public static Vec3 computeOutsideControllerGoal(
            double podBlockCenterX,
            double podBlockCenterY,
            double podBlockCenterZ,
            ChamberGeometry chamber
    ) {
        double dx = podBlockCenterX - chamber.centerX();
        double dz = podBlockCenterZ - chamber.centerZ();
        double len = Math.hypot(dx, dz);
        if (len < 1e-3) {
            return new Vec3(podBlockCenterX, podBlockCenterY + 1.35, podBlockCenterZ);
        }
        return new Vec3(
                podBlockCenterX + (dx / len) * 1.15,
                podBlockCenterY + 1.10,
                podBlockCenterZ + (dz / len) * 1.15
        );
    }

    public static boolean isClearedOutside(Vec3 dronePos, double minX, double minY, double minZ, double maxX, double maxY, double maxZ, double margin) {
        return dronePos.x < minX - margin || dronePos.x > maxX + margin
                || dronePos.y < minY - margin || dronePos.y > maxY + margin
                || dronePos.z < minZ - margin || dronePos.z > maxZ + margin;
    }
}

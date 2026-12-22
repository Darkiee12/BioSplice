package dev.biosplice.drone;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.NullMarked;

import java.util.UUID;

@NullMarked
public sealed interface DroneMissionState permits
        DroneMissionState.Idle,
        DroneMissionState.SearchingTarget,
        DroneMissionState.ApproachingTarget,
        DroneMissionState.CapturingTarget,
        DroneMissionState.TransportingToPod,
        DroneMissionState.InjectingSlowness,
        DroneMissionState.RetractingHelmet,
        DroneMissionState.ExitingChamber,
        DroneMissionState.LockingDoor,
        DroneMissionState.ApproachingController,
        DroneMissionState.LoadingVialAndStarting,
        DroneMissionState.ReturningToStation {

    enum VialTransfer {
        CARRYING,
        LOADED_IN_POD
    }

    enum ObstaclePolicy {
        CLIMB_OVER,
        DIRECT_PRECISION
    }

    enum LateralBias {
        NONE(0.0),
        LEFT(1.0),
        RIGHT(-1.0);

        private final double sign;

        LateralBias(double sign) {
            this.sign = sign;
        }

        public double sign() {
            return sign;
        }

        public LateralBias flipped() {
            return switch (this) {
                case NONE, RIGHT -> LEFT;
                case LEFT -> RIGHT;
            };
        }

        public LateralBias ensureActive() {
            return this == NONE ? LEFT : this;
        }
    }

    record FlightProgress(
            int elapsedTicks,
            int stuckTicks,
            double anchorX,
            double anchorY,
            double anchorZ,
            LateralBias lateralBias
    ) {
        private static final double PROGRESS_RESET_DIST_SQ = 0.09;
        private static final int BIAS_FLIP_INTERVAL_TICKS = 12;

        public static FlightProgress start(Vec3 origin) {
            return new FlightProgress(0, 0, origin.x, origin.y, origin.z, LateralBias.NONE);
        }

        public FlightProgress advance(Vec3 currentPos, boolean collisionDetected) {
            int nextElapsed = elapsedTicks + 1;
            double dx = currentPos.x - anchorX;
            double dy = currentPos.y - anchorY;
            double dz = currentPos.z - anchorZ;
            double movedSq = dx * dx + dy * dy + dz * dz;
            if (movedSq >= PROGRESS_RESET_DIST_SQ) {
                LateralBias nextBias = collisionDetected ? lateralBias : LateralBias.NONE;
                return new FlightProgress(nextElapsed, 0, currentPos.x, currentPos.y, currentPos.z, nextBias);
            }
            int nextStuck = stuckTicks + 1;
            LateralBias nextBias = nextStuck % BIAS_FLIP_INTERVAL_TICKS == 0
                    ? lateralBias.flipped()
                    : (collisionDetected ? lateralBias.ensureActive() : lateralBias);
            return new FlightProgress(nextElapsed, nextStuck, anchorX, anchorY, anchorZ, nextBias);
        }

        public boolean isStuck(int thresholdTicks) {
            return stuckTicks >= thresholdTicks;
        }

        public boolean isTimedOut(int maxTicks) {
            return elapsedTicks >= maxTicks;
        }
    }

    enum AbortReason {
        OPERATOR_CANCELLED("Drone mission cancelled — vial returned", ChatFormatting.YELLOW, true),
        VIAL_REMOVED("Drone mission cancelled — vial removed", ChatFormatting.YELLOW, false),
        INVALID_VIAL("Drone mission aborted — invalid vial", ChatFormatting.RED, false),
        NO_TARGET_FOUND("Drone mission aborted — no matching subject nearby", ChatFormatting.YELLOW, false),
        TARGET_DISCONNECTED("Drone mission aborted — subject disconnected", ChatFormatting.YELLOW, false),
        TARGET_LOST("Drone mission aborted — subject unavailable", ChatFormatting.YELLOW, false),
        POD_UNAVAILABLE("Drone mission aborted — Transformation Pod unavailable", ChatFormatting.RED, false),
        POD_START_FAILED("Drone could not start Pod sequence — returned to station", ChatFormatting.RED, false),
        MISSING_SLOWNESS_POTION("Drone mission aborted — Slowness potion missing", ChatFormatting.RED, false),
        NAVIGATION_STUCK("Drone navigation blocked — returned to station", ChatFormatting.YELLOW, false),
        TIMEOUT("Drone mission timed out — returned to station", ChatFormatting.YELLOW, false);

        private final String message;
        private final ChatFormatting color;
        private final boolean returnsVialToOperator;

        AbortReason(String message, ChatFormatting color, boolean returnsVialToOperator) {
            this.message = message;
            this.color = color;
            this.returnsVialToOperator = returnsVialToOperator;
        }

        public String message() {
            return message;
        }

        public ChatFormatting color() {
            return color;
        }

        public boolean returnsVialToOperator() {
            return returnsVialToOperator;
        }
    }

    sealed interface TransportLeg permits
            TransportLeg.ClimbingToCruise,
            TransportLeg.CruisingToDoor,
            TransportLeg.DescendingToDoor,
            TransportLeg.EnteringPod {

        record ClimbingToCruise(
                double cruiseY,
                double doorApproachX,
                double doorApproachZ,
                double entryDroneY,
                double podCenterX,
                double podCenterZ
        ) implements TransportLeg {
        }

        record CruisingToDoor(
                double cruiseY,
                double doorApproachX,
                double doorApproachZ,
                double entryDroneY,
                double podCenterX,
                double podCenterZ
        ) implements TransportLeg {
        }

        record DescendingToDoor(
                double doorApproachX,
                double entryDroneY,
                double doorApproachZ,
                double podCenterX,
                double podCenterZ
        ) implements TransportLeg {
        }

        record EnteringPod(
                double podCenterX,
                double entryDroneY,
                double podCenterZ
        ) implements TransportLeg {
        }
    }

    sealed interface ReturnLeg permits
            ReturnLeg.ClimbingClear,
            ReturnLeg.CruisingHome,
            ReturnLeg.DescendingToDock {

        record ClimbingClear(
                double cruiseY,
                double homeX,
                double homeY,
                double homeZ
        ) implements ReturnLeg {
        }

        record CruisingHome(
                double cruiseY,
                double homeX,
                double homeY,
                double homeZ
        ) implements ReturnLeg {
        }

        record DescendingToDock(
                double homeX,
                double homeY,
                double homeZ
        ) implements ReturnLeg {
        }
    }

    enum GripMode {
        STASIS_HELMET,
        CENTER_ROBOTIC_ARM
    }

    enum WireState {
        IDLE(0),
        SEARCHING(1),
        APPROACHING(2),
        CAPTURING(3),
        TRANSPORTING(4),
        INJECTING(5),
        EXITING(6),
        LOADING_VIAL(7),
        RETURNING(8),
        RETRACTING(9);

        private final int id;

        WireState(int id) {
            this.id = id;
        }

        public int id() {
            return id;
        }

        public static WireState fromId(int id) {
            return switch (id) {
                case 1 -> SEARCHING;
                case 2 -> APPROACHING;
                case 3 -> CAPTURING;
                case 4 -> TRANSPORTING;
                case 5 -> INJECTING;
                case 6 -> EXITING;
                case 7 -> LOADING_VIAL;
                case 8 -> RETURNING;
                case 9 -> RETRACTING;
                default -> IDLE;
            };
        }
    }

    default WireState wireState() {
        return switch (this) {
            case Idle() -> WireState.IDLE;
            case SearchingTarget(_, _) -> WireState.SEARCHING;
            case ApproachingTarget(_, _, _) -> WireState.APPROACHING;
            case CapturingTarget(_, _, _) -> WireState.CAPTURING;
            case TransportingToPod(_, _, _, _) -> WireState.TRANSPORTING;
            case InjectingSlowness(_, _, _) -> WireState.INJECTING;
            case RetractingHelmet(_, _, _) -> WireState.RETRACTING;
            case ExitingChamber(_, _, _, _, _, _) -> WireState.EXITING;
            case LockingDoor(_, _, _) -> WireState.EXITING;
            case ApproachingController(_, _, _, _, _) -> WireState.EXITING;
            case LoadingVialAndStarting(_, _, _) -> WireState.LOADING_VIAL;
            case ReturningToStation(_, _, _) -> WireState.RETURNING;
        };
    }

    default boolean requiresStoredVial() {
        return switch (this) {
            case Idle(), ReturningToStation(_, _, _) -> false;
            case LoadingVialAndStarting(_, _, VialTransfer transfer) -> transfer == VialTransfer.CARRYING;
            case SearchingTarget(_, _),
                 ApproachingTarget(_, _, _),
                 CapturingTarget(_, _, _),
                 TransportingToPod(_, _, _, _),
                 InjectingSlowness(_, _, _),
                 RetractingHelmet(_, _, _),
                 ExitingChamber(_, _, _, _, _, _),
                 LockingDoor(_, _, _),
                 ApproachingController(_, _, _, _, _) -> true;
        };
    }

    sealed interface ActiveTarget permits ActiveTarget.None, ActiveTarget.Assigned {
        record None() implements ActiveTarget {
        }

        record Assigned(UUID targetId) implements ActiveTarget {
        }
    }

    default ActiveTarget activeTarget() {
        return switch (this) {
            case ApproachingTarget(UUID targetId, _, _) -> new ActiveTarget.Assigned(targetId);
            case CapturingTarget(UUID targetId, _, _) -> new ActiveTarget.Assigned(targetId);
            case TransportingToPod(UUID targetId, _, _, _) -> new ActiveTarget.Assigned(targetId);
            case InjectingSlowness(UUID targetId, _, _) -> new ActiveTarget.Assigned(targetId);
            case RetractingHelmet(UUID targetId, _, _) -> new ActiveTarget.Assigned(targetId);
            case ExitingChamber(UUID targetId, _, _, _, _, _) -> new ActiveTarget.Assigned(targetId);
            case LockingDoor(UUID targetId, _, _) -> new ActiveTarget.Assigned(targetId);
            case Idle(),
                 SearchingTarget(_, _),
                 ApproachingController(_, _, _, _, _),
                 LoadingVialAndStarting(_, _, _),
                 ReturningToStation(_, _, _) -> new ActiveTarget.None();
        };
    }

    record Idle() implements DroneMissionState {
    }

    record SearchingTarget(BlockPos targetPod, int searchTicks) implements DroneMissionState {
    }

    record ApproachingTarget(UUID targetId, BlockPos targetPod, FlightProgress progress) implements DroneMissionState {
    }

    record CapturingTarget(UUID targetId, BlockPos targetPod, int ticks) implements DroneMissionState {
    }

    record TransportingToPod(
            UUID targetId,
            BlockPos targetPod,
            TransportLeg leg,
            FlightProgress progress
    ) implements DroneMissionState {
    }

    record InjectingSlowness(UUID targetId, BlockPos targetPod, int ticks) implements DroneMissionState {
    }

    record RetractingHelmet(UUID targetId, BlockPos targetPod, int ticks) implements DroneMissionState {
    }

    record ExitingChamber(
            UUID targetId,
            BlockPos targetPod,
            double doorOutX,
            double doorOutY,
            double doorOutZ,
            FlightProgress progress
    ) implements DroneMissionState {
    }

    record LockingDoor(UUID targetId, BlockPos targetPod, int ticks) implements DroneMissionState {
    }

    record ApproachingController(
            BlockPos targetPod,
            double goalX,
            double goalY,
            double goalZ,
            FlightProgress progress
    ) implements DroneMissionState {
    }

    record LoadingVialAndStarting(
            BlockPos targetPod,
            int delayTicks,
            VialTransfer vialTransfer
    ) implements DroneMissionState {
    }

    record ReturningToStation(
            BlockPos homeStation,
            ReturnLeg leg,
            FlightProgress progress
    ) implements DroneMissionState {
    }
}

package dev.biosplice.drone;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DroneSystemTest {
    @Test
    void gripModeUsesCenterRoboticArmForHeadlessMobsAndHelmetForHeaded() {
        assertEquals(DroneMissionState.GripMode.CENTER_ROBOTIC_ARM, DronePolicy.resolveGripMode("slime"));
        assertEquals(DroneMissionState.GripMode.CENTER_ROBOTIC_ARM, DronePolicy.resolveGripMode("bee"));
        assertEquals(DroneMissionState.GripMode.CENTER_ROBOTIC_ARM, DronePolicy.resolveGripMode("guardian"));
        assertEquals(DroneMissionState.GripMode.STASIS_HELMET, DronePolicy.resolveGripMode("ravager"));
        assertEquals(DroneMissionState.GripMode.STASIS_HELMET, DronePolicy.resolveGripMode("villager"));
    }

    @Test
    void transitScaleShrinksOversizedMobsLikeRavagerAndPreservesSmallMobs() {
        assertEquals(1.0f, DronePolicy.computeTransitScale(0.6f, 1.7f), 0.001f);
        assertFalse(DronePolicy.requiresTransitShrink(0.6f, 1.7f));

        float ravagerScale = DronePolicy.computeTransitScale(1.95f, 2.2f);
        assertTrue(DronePolicy.requiresTransitShrink(1.95f, 2.2f));
        assertTrue(ravagerScale * 1.95f <= DronePolicy.MAX_DOORWAY_CARRY_WIDTH + 0.01f);
        assertTrue(ravagerScale >= DronePolicy.MIN_TRANSIT_SCALE);
    }

    @Test
    void targetEligibilityRejectsBossesNametaggedTamedAndMissingPotion() {
        var boss = DronePolicy.evaluateTargetEligibility(true, false, false, true, false, true, true);
        assertEquals(DronePolicy.TargetRejectionReason.BOSS_ENTITY,
                assertInstanceOf(DronePolicy.TargetEligibility.Rejected.class, boss).reason());

        var named = DronePolicy.evaluateTargetEligibility(false, true, false, true, false, true, true);
        assertEquals(DronePolicy.TargetRejectionReason.NAMETAGGED,
                assertInstanceOf(DronePolicy.TargetEligibility.Rejected.class, named).reason());

        var tamed = DronePolicy.evaluateTargetEligibility(false, false, true, true, false, true, true);
        assertEquals(DronePolicy.TargetRejectionReason.TAMED,
                assertInstanceOf(DronePolicy.TargetEligibility.Rejected.class, tamed).reason());

        var noPotion = DronePolicy.evaluateTargetEligibility(false, false, false, true, false, true, false);
        assertEquals(DronePolicy.TargetRejectionReason.NO_SLOWNESS_POTION,
                assertInstanceOf(DronePolicy.TargetEligibility.Rejected.class, noPotion).reason());

        var allowed = DronePolicy.evaluateTargetEligibility(false, false, false, true, false, true, true);
        assertInstanceOf(DronePolicy.TargetEligibility.Allowed.class, allowed);
    }

    @Test
    void droneStationValidatorRequiresCoreSupplyBayAndCompleteBase() {
        BlockPos core = new BlockPos(0, 64, 0);
        var valid = DroneStationStructureValidator.validate(core, pos -> {
            if (pos.equals(core)) return DroneStationStructureValidator.BlockKind.CORE;
            if (pos.equals(core.east())) return DroneStationStructureValidator.BlockKind.SUPPLY_BAY;
            return DroneStationStructureValidator.BlockKind.LAB_CASING;
        });
        var ok = assertInstanceOf(DroneStationStructureValidator.ValidationResult.Valid.class, valid);
        assertEquals(9, ok.structureBlocks().size());
        assertEquals(1, ok.supplyBays().size());

        var missingBay = DroneStationStructureValidator.validate(core, pos ->
                pos.equals(core)
                        ? DroneStationStructureValidator.BlockKind.CORE
                        : DroneStationStructureValidator.BlockKind.LAB_CASING);
        assertInstanceOf(DroneStationStructureValidator.ValidationResult.Invalid.class, missingBay);
    }

    @Test
    void transportStateMachineConvergesFromBehindPodWithoutInfiniteClimb() {
        DroneFlightPlanner.ChamberGeometry chamber = new DroneFlightPlanner.ChamberGeometry(
                10.5, 10.5,
                64.0, 68.0,
                10.5, 13.5,
                64.0, 67.0
        );
        double playerHeight = 1.80;
        double carryOffset = DroneFlightPlanner.computeCarryOffset(playerHeight);
        assertTrue(carryOffset - playerHeight >= 0.75);

        Vec3 dronePos = new Vec3(10.5, 64.0 + carryOffset, 4.5);
        DroneMissionState.TransportLeg leg = DroneFlightPlanner.planInitialLeg(dronePos, 64.0, playerHeight, chamber);
        var climb = assertInstanceOf(DroneMissionState.TransportLeg.ClimbingToCruise.class, leg);
        double plannedCruiseY = climb.cruiseY();

        List<Class<?>> visitedStages = new ArrayList<>();
        visitedStages.add(leg.getClass());
        boolean arrived = false;
        double maxYSeen = dronePos.y;

        for (int tick = 0; tick < 250; tick++) {
            DroneFlightPlanner.StepCommand cmd = DroneFlightPlanner.stepTransport(dronePos, false, leg);
            if (leg instanceof DroneMissionState.TransportLeg.DescendingToDoor
                    || leg instanceof DroneMissionState.TransportLeg.EnteringPod) {
                assertEquals(DroneMissionState.ObstaclePolicy.DIRECT_PRECISION, cmd.obstaclePolicy());
            }
            if (leg instanceof DroneMissionState.TransportLeg.EnteringPod ep) {
                assertTrue(ep.entryDroneY() + DroneFlightPlanner.DRONE_HITBOX_HEIGHT <= chamber.doorClearTopY());
                assertTrue(ep.entryDroneY() + DroneFlightPlanner.DRONE_HITBOX_HEIGHT <= chamber.podRoofY());
            }
            Vec3 vel = DroneFlightPlanner.computeStepVelocity(dronePos, cmd.waypoint(), cmd.speed(), false, cmd.obstaclePolicy());
            dronePos = dronePos.add(vel);
            maxYSeen = Math.max(maxYSeen, dronePos.y);
            assertTrue(dronePos.y <= plannedCruiseY + 0.5, "Drone climbed past frozen cruiseY: " + dronePos.y);

            if (cmd.arrivedAtPod()) {
                arrived = true;
                break;
            }
            if (cmd.nextLeg().getClass() != leg.getClass()) {
                visitedStages.add(cmd.nextLeg().getClass());
            }
            leg = cmd.nextLeg();
        }

        assertTrue(arrived, "Drone did not arrive at pod within 250 ticks");
        assertTrue(maxYSeen <= plannedCruiseY + 0.5);
        assertEquals(List.of(
                DroneMissionState.TransportLeg.ClimbingToCruise.class,
                DroneMissionState.TransportLeg.CruisingToDoor.class,
                DroneMissionState.TransportLeg.DescendingToDoor.class,
                DroneMissionState.TransportLeg.EnteringPod.class
        ), visitedStages);
    }

    @Test
    void transportShortcutsToDoorDescentWhenAlreadyInFrontOfDoor() {
        DroneFlightPlanner.ChamberGeometry chamber = new DroneFlightPlanner.ChamberGeometry(
                10.5, 10.5,
                64.0, 68.0,
                10.5, 13.5,
                64.0, 67.0
        );
        Vec3 nearDoor = new Vec3(10.5, 66.5, 15.8);
        DroneMissionState.TransportLeg leg = DroneFlightPlanner.planInitialLeg(nearDoor, 64.0, 1.80, chamber);
        assertInstanceOf(DroneMissionState.TransportLeg.DescendingToDoor.class, leg);
    }

    @Test
    void verticalCollisionDuringClimbLocksAltitudeAndTransitionsToCruise() {
        DroneFlightPlanner.ChamberGeometry chamber = new DroneFlightPlanner.ChamberGeometry(
                10.5, 10.5,
                64.0, 68.0,
                10.5, 13.5,
                64.0, 67.0
        );
        Vec3 dronePos = new Vec3(10.5, 67.0, 4.5);
        DroneMissionState.TransportLeg leg = DroneFlightPlanner.planInitialLeg(dronePos, 64.0, 1.80, chamber);
        assertInstanceOf(DroneMissionState.TransportLeg.ClimbingToCruise.class, leg);

        DroneFlightPlanner.StepCommand cmd = DroneFlightPlanner.stepTransport(dronePos, true, leg);
        var cruising = assertInstanceOf(DroneMissionState.TransportLeg.CruisingToDoor.class, cmd.nextLeg());
        assertEquals(dronePos.y, cruising.cruiseY(), 0.001);
    }

    @Test
    void droneTexturesExistAndRendererAvoidsNegativeDeterminantFlipOrRemovedVanillaTextures() throws Exception {
        Path resources = Path.of("src/main/resources/assets/biosplice/textures");
        List<String> requiredPngs = List.of(
                "mob_effect/stasis_paralyze.png",
                "entity/stasis_rig.png",
                "block/drone_station_core_top.png",
                "block/drone_station_core_side.png",
                "block/drone_supply_bay_top.png",
                "block/drone_supply_bay_side.png",
                "item/lab_assist_drone_spawn_egg.png"
        );
        for (String rel : requiredPngs) {
            Path p = resources.resolve(rel);
            assertTrue(Files.exists(p), "Missing required texture: " + rel);
            byte[] bytes = Files.readAllBytes(p);
            assertTrue(bytes.length > 24, "Empty PNG: " + rel);
            assertEquals((byte) 0x89, bytes[0], "Invalid PNG header: " + rel);
            assertEquals((byte) 0x50, bytes[1], "Invalid PNG header: " + rel);
        }

        String rendererSrc = Files.readString(Path.of("src/client/java/dev/biosplice/client/LabAssistDroneRenderer.java"));
        assertFalse(rendererSrc.contains("textures/misc/white.png"), "Removed 26.3 texture referenced");
        assertFalse(rendererSrc.contains("poseStack.scale(1.0f, -1.0f, 1.0f)"), "Negative-determinant mirror scale culls front faces");
        assertTrue(rendererSrc.contains("RestraintBoxRenderer.renderStasisHelmetAssembly"), "Drone must reuse Pod Stasis Helmet renderer");
        assertTrue(rendererSrc.contains("RestraintBoxRenderer.renderGrapplingHookAndCuff"), "Drone must reuse Pod Grappling Hook renderer");
    }

    @Test
    void droneConstructValidatorMatchesXAndZAxisTFramesAndRejectsIncomplete() {
        BlockPos head = new BlockPos(0, 66, 0);
        BlockPos body = head.below();

        var matchX = DroneConstructValidator.matchFromHead(head, pos -> {
            if (pos.equals(head)) return DroneConstructValidator.BlockKind.STASIS_HELMET_RIG;
            if (pos.equals(body)) return DroneConstructValidator.BlockKind.LAB_CASING;
            if (pos.equals(body.west()) || pos.equals(body.east())) return DroneConstructValidator.BlockKind.RESTRAINT_ARM;
            return DroneConstructValidator.BlockKind.OTHER;
        });
        var matchedX = assertInstanceOf(DroneConstructValidator.MatchResult.Matched.class, matchX);
        assertEquals(DroneConstructValidator.Axis2D.X, matchedX.axis());
        assertEquals(4, matchedX.allBlocks().size());

        var matchZ = DroneConstructValidator.matchFromHead(head, pos -> {
            if (pos.equals(head)) return DroneConstructValidator.BlockKind.STASIS_HELMET_RIG;
            if (pos.equals(body)) return DroneConstructValidator.BlockKind.LAB_CASING;
            if (pos.equals(body.north()) || pos.equals(body.south())) return DroneConstructValidator.BlockKind.RESTRAINT_ARM;
            return DroneConstructValidator.BlockKind.OTHER;
        });
        var matchedZ = assertInstanceOf(DroneConstructValidator.MatchResult.Matched.class, matchZ);
        assertEquals(DroneConstructValidator.Axis2D.Z, matchedZ.axis());

        var missingArm = DroneConstructValidator.matchFromHead(head, pos -> {
            if (pos.equals(head)) return DroneConstructValidator.BlockKind.STASIS_HELMET_RIG;
            if (pos.equals(body)) return DroneConstructValidator.BlockKind.LAB_CASING;
            if (pos.equals(body.west())) return DroneConstructValidator.BlockKind.RESTRAINT_ARM;
            return DroneConstructValidator.BlockKind.OTHER;
        });
        assertInstanceOf(DroneConstructValidator.MatchResult.NotMatched.class, missingArm);
    }

    @Test
    void manualDocumentsDroneConstructLayersAndCoreDoesNotAutoSpawnFreeDrones() throws Exception {
        String manualSrc = Files.readString(Path.of("src/client/java/dev/biosplice/client/screen/LabManualScreen.java"));
        assertTrue(manualSrc.contains("Layer 1 — Drone Pad Base (Y+0)"));
        assertTrue(manualSrc.contains("Layer 2 — Drone Frame Body (Y+1)"));
        assertTrue(manualSrc.contains("Layer 3 — Drone Frame Head (Y+2)"));

        String coreSrc = Files.readString(Path.of("src/main/java/dev/biosplice/block/DroneStationCoreBlockEntity.java"));
        assertFalse(coreSrc.contains("spawnAndBindDrone"), "Station Core should bind constructed drones instead of auto-spawning for free");
    }

    @Test
    void postInjectionGeometryClearsChamberSmoothlyTurnsAndComputesOutsideControllerGoal() {
        DroneFlightPlanner.ChamberGeometry chamber = new DroneFlightPlanner.ChamberGeometry(
                10.5, 10.5,
                64.0, 68.0,
                10.5, 13.5,
                64.0, 67.0
        );
        assertFalse(DroneFlightPlanner.isClearedOutside(new Vec3(10.5, 65.5, 10.5), 8.0, 64.0, 8.0, 13.0, 68.0, 13.0, 0.55));
        assertFalse(DroneFlightPlanner.isClearedOutside(new Vec3(10.5, 65.5, 13.3), 8.0, 64.0, 8.0, 13.0, 68.0, 13.0, 0.55));
        assertTrue(DroneFlightPlanner.isClearedOutside(new Vec3(10.5, 65.5, 15.8), 8.0, 64.0, 8.0, 13.0, 68.0, 13.0, 0.55));

        Vec3 ctrlGoal = DroneFlightPlanner.computeOutsideControllerGoal(13.5, 65.5, 10.5, chamber);
        assertTrue(ctrlGoal.x > 14.0, "Controller hover goal must stay outside the pod wall");

        float stepped = DroneFlightPlanner.smoothYawDeg(175.0f, -175.0f, 5.0f);
        assertEquals(180.0f, stepped, 0.01f);
        float snapped = DroneFlightPlanner.smoothYawDeg(10.0f, 18.0f, 14.0f);
        assertEquals(18.0f, snapped, 0.01f);
    }

    @Test
    void abortMissionTeleportsHomePreservesPotionsAndVialAndFlushesOnlyCargoHold() throws Exception {
        String droneSrc = Files.readString(Path.of("src/main/java/dev/biosplice/drone/LabAssistDroneEntity.java"));
        assertTrue(droneSrc.contains("ExitingChamber"), "Must have dedicated ExitingChamber stage");
        assertTrue(droneSrc.contains("LockingDoor"), "Must have dedicated LockingDoor stage");
        assertTrue(droneSrc.contains("ApproachingController"), "Must have dedicated ApproachingController stage");
        assertTrue(droneSrc.contains("ReturningToStation"), "Must have dedicated ReturningToStation stage");
        assertTrue(droneSrc.contains("TargetResolution.Disconnected"), "Must handle player disconnect explicitly");
        assertTrue(droneSrc.contains("takeStoredVialAtomically"), "Must extract vial atomically from stateful slot");
        int cleanupIdx = droneSrc.indexOf("private void finishAbortCleanup(");
        assertTrue(cleanupIdx > 0);
        String cleanupBody = droneSrc.substring(cleanupIdx, Math.min(droneSrc.length(), cleanupIdx + 2200));
        assertTrue(cleanupBody.contains("teleportToHome(level, homeStationPos)"), "Abort cleanup must teleport drone back to homeStationPos");
        assertTrue(cleanupBody.contains("flushCargoHold(level)"), "Abort cleanup must flush only cargo hold items");
        assertFalse(cleanupBody.contains("potionInventory"), "Abort cleanup must never drain potion slots");
        assertTrue(cleanupBody.contains("missionState = new DroneMissionState.Idle()"), "Abort cleanup must reset state to Idle");
    }

    @Test
    void inventoryLayoutSeparatesVialPotionAndTakeOnlyCargoHold() {
        assertEquals(18, DroneInventoryLayout.TOTAL_SLOTS);
        assertEquals(DroneInventoryLayout.SlotSection.VIAL, DroneInventoryLayout.sectionFor(0));
        assertEquals(DroneInventoryLayout.SlotSection.POTION, DroneInventoryLayout.sectionFor(1));
        assertEquals(DroneInventoryLayout.SlotSection.POTION, DroneInventoryLayout.sectionFor(8));
        assertEquals(DroneInventoryLayout.SlotSection.CARGO_HOLD, DroneInventoryLayout.sectionFor(9));
        assertEquals(DroneInventoryLayout.SlotSection.CARGO_HOLD, DroneInventoryLayout.sectionFor(17));
        assertTrue(DroneInventoryLayout.SlotSection.VIAL.access().allowsPlayerInsertion());
        assertTrue(DroneInventoryLayout.SlotSection.POTION.access().allowsPlayerInsertion());
        assertFalse(DroneInventoryLayout.SlotSection.CARGO_HOLD.access().allowsPlayerInsertion());
    }

    @Test
    void returnFlightStateMachineConvergesHomeAndEscapesCeilingWallDeadlock() {
        Vec3 start = new Vec3(24.5, 65.5, 10.5);
        Vec3 dock = new Vec3(10.5, 65.55, 10.5);
        DroneMissionState.ReturnLeg leg = DroneFlightPlanner.planReturnLeg(start, dock);
        assertInstanceOf(DroneMissionState.ReturnLeg.ClimbingClear.class, leg);

        Vec3 pos = start;
        boolean arrived = false;
        for (int tick = 0; tick < 200; tick++) {
            DroneFlightPlanner.ReturnStepCommand cmd = DroneFlightPlanner.stepReturn(pos, false, leg);
            Vec3 vel = DroneFlightPlanner.computeStepVelocity(
                    pos,
                    cmd.waypoint(),
                    cmd.speed(),
                    DroneFlightPlanner.CollisionState.NONE,
                    cmd.obstaclePolicy(),
                    DroneMissionState.LateralBias.NONE
            );
            pos = pos.add(vel);
            if (cmd.arrivedAtStation()) {
                arrived = true;
                break;
            }
            leg = cmd.nextLeg();
        }
        assertTrue(arrived, "Drone return flight must converge to station dock");

        Vec3 cornerVel = DroneFlightPlanner.computeStepVelocity(
                new Vec3(0.0, 66.0, 0.0),
                new Vec3(10.0, 66.0, 0.0),
                0.45,
                new DroneFlightPlanner.CollisionState(true, true),
                DroneMissionState.ObstaclePolicy.CLIMB_OVER,
                DroneMissionState.LateralBias.NONE
        );
        assertTrue(Math.abs(cornerVel.z) > 0.20, "Wall + ceiling collision must strafe laterally instead of grinding");
        assertTrue(cornerVel.y < 0.0, "Wall + ceiling collision must dip slightly below ceiling");
        assertTrue(cornerVel.x < -0.20, "Wall + ceiling collision must back off from recessed pane/overhang wall");

        Vec3 overhangVel = DroneFlightPlanner.computeStepVelocity(
                new Vec3(0.0, 66.0, 0.0),
                new Vec3(10.0, 68.0, 0.0),
                0.45,
                new DroneFlightPlanner.CollisionState(false, true),
                DroneMissionState.ObstaclePolicy.CLIMB_OVER,
                DroneMissionState.LateralBias.NONE
        );
        assertTrue(overhangVel.x < -0.20, "Overhang ceiling collision while climbing must back off clear of full-block lip");
        assertTrue(overhangVel.y < 0.0, "Overhang ceiling collision must dip slightly to clear overhang");
    }

    @Test
    void flightProgressDetectsStuckStateAndFlipsLateralBias() {
        Vec3 stuckPos = new Vec3(5.0, 65.0, 5.0);
        DroneMissionState.FlightProgress progress = DroneMissionState.FlightProgress.start(stuckPos);
        for (int i = 0; i < 12; i++) {
            progress = progress.advance(stuckPos, true);
        }
        assertEquals(DroneMissionState.LateralBias.RIGHT, progress.lateralBias());
        for (int i = 0; i < 38; i++) {
            progress = progress.advance(stuckPos, true);
        }
        assertTrue(progress.isStuck(50));
        DroneMissionState.FlightProgress moved = progress.advance(stuckPos.add(1.0, 0.0, 0.0), false);
        assertFalse(moved.isStuck(1));
        assertEquals(DroneMissionState.LateralBias.NONE, moved.lateralBias());
    }

    @Test
    void slownessEffectPolicyAcceptsTurtleMasterAndSlownessOnly() {
        assertTrue(DronePolicy.hasSlownessEffect(List.of("slowness")));
        assertTrue(DronePolicy.hasSlownessEffect(List.of("resistance", "slowness")));
        assertFalse(DronePolicy.hasSlownessEffect(List.of("speed", "jump_boost")));
        assertFalse(DronePolicy.hasSlownessEffect(List.of()));
    }

    @Test
    void gripAnimationCoversDeployHoldHelicalInjectAndSmoothRetract() {
        var stowed = DroneGripAnimation.evaluate(DroneMissionState.WireState.IDLE, true, 0.5f, 10.0f);
        assertInstanceOf(DroneGripAnimation.GripPose.Stowed.class, stowed);

        var deploy = assertInstanceOf(
                DroneGripAnimation.GripPose.Deploying.class,
                DroneGripAnimation.evaluate(DroneMissionState.WireState.CAPTURING, true, 0.5f, 10.0f)
        );
        assertEquals(0.5f, deploy.dropFraction(), 0.001f);

        assertInstanceOf(
                DroneGripAnimation.GripPose.Holding.class,
                DroneGripAnimation.evaluate(DroneMissionState.WireState.TRANSPORTING, true, 1.0f, 10.0f)
        );

        var injectStart = assertInstanceOf(
                DroneGripAnimation.GripPose.Injecting.class,
                DroneGripAnimation.evaluate(DroneMissionState.WireState.INJECTING, true, 0.10f, 5.0f)
        );
        var injectMid = assertInstanceOf(
                DroneGripAnimation.GripPose.Injecting.class,
                DroneGripAnimation.evaluate(DroneMissionState.WireState.INJECTING, true, 0.65f, 12.0f)
        );
        assertTrue(injectMid.helixFillFraction() > injectStart.helixFillFraction());
        assertEquals(1.0f, injectMid.helixFillFraction(), 0.001f);
        assertTrue(injectMid.crownGlow() > 0.9f);

        var retractMid = assertInstanceOf(
                DroneGripAnimation.GripPose.Retracting.class,
                DroneGripAnimation.evaluate(DroneMissionState.WireState.RETRACTING, true, 0.5f, 20.0f)
        );
        assertEquals(0.5f, retractMid.dropFraction(), 0.001f);
        assertInstanceOf(
                DroneGripAnimation.GripPose.Stowed.class,
                DroneGripAnimation.evaluate(DroneMissionState.WireState.RETRACTING, true, 0.0f, 25.0f)
        );
        assertEquals(
                DroneMissionState.WireState.RETRACTING,
                DroneMissionState.WireState.fromId(DroneMissionState.WireState.RETRACTING.id())
        );
    }

    @Test
    void postDropSequenceRetractsHelmetSmoothlyCarriesAndAutoResolvesHomeStation() throws Exception {
        String droneSrc = Files.readString(Path.of("src/main/java/dev/biosplice/drone/LabAssistDroneEntity.java"));
        assertTrue(droneSrc.contains("RetractingHelmet"), "Drone must have dedicated RetractingHelmet stage");
        assertTrue(droneSrc.contains("resolveHomeStation(level)"), "Drone must auto-resolve home station so it always returns to base");
        assertTrue(droneSrc.contains("PLAYER_DESYNC_CORRECTION_DIST_SQ"), "Carry movement must avoid unconditional per-tick player teleports");

        String rendererSrc = Files.readString(Path.of("src/client/java/dev/biosplice/client/LabAssistDroneRenderer.java"));
        assertTrue(rendererSrc.contains("renderHelicalSlownessFlow"), "Renderer must animate liquid flowing down helical wire");
        assertTrue(rendererSrc.contains("Mth.lerp(partialTick, target.xo"), "Renderer must interpolate target positions smoothly");

        String clientCarrySrc = Files.readString(Path.of("src/client/java/dev/biosplice/client/ClientDroneCarryController.java"));
        assertTrue(clientCarrySrc.contains("CarryMode.Carried"), "Client carry controller must smoothly predict player carry movement");
    }

    @Test
    void droneDispatchesWhenVialIsPlacedInInventorySlotOrTargetAppearsWhileIdle() throws Exception {
        String droneSrc = Files.readString(Path.of("src/main/java/dev/biosplice/drone/LabAssistDroneEntity.java"));
        assertTrue(droneSrc.contains("pendingSlotDispatch = true"), "Drone inventory must flag GUI vial insertion on setChanged");
        assertTrue(droneSrc.contains("tryDispatchFromStoredVial(level, true)"), "Idle tick must immediately dispatch freshly inserted vial");
        assertTrue(droneSrc.contains("tryDispatchFromStoredVial(level, false)"), "Idle tick must wake up when a matching target appears for a stored vial");
    }

    @Test
    void furthestDropPointTargetsOppositeWallWithSafeClearance() {
        var chamber = new DroneFlightPlanner.ChamberGeometry(
                10.5, 20.5, 65.0, 70.0,
                10.5, 15.5, 65.0, 69.0,
                7.0, 14.0, 16.0, 25.0
        );
        var drop = DroneFlightPlanner.computeFurthestDropPoint(chamber, 0.6);
        assertEquals(10.5, drop.x(), 0.001);
        assertEquals(65.05, drop.y(), 0.001);
        assertTrue(drop.z() > chamber.centerZ() + 2.0, "Drop point should be pushed toward the far wall opposite the door");
        assertTrue(drop.z() <= chamber.interiorMaxZ() - 0.65, "Drop point must keep safe wall clearance");

        var diagonalChamber = new DroneFlightPlanner.ChamberGeometry(
                10.5, 20.5, 65.0, 70.0,
                7.5, 16.5, 65.0, 69.0,
                7.0, 14.0, 16.0, 25.0
        );
        var diagDrop = DroneFlightPlanner.computeFurthestDropPoint(diagonalChamber, 0.6);
        assertTrue(diagDrop.x() > diagonalChamber.centerX());
        assertTrue(diagDrop.z() > diagonalChamber.centerZ());
        assertTrue(diagDrop.x() <= diagonalChamber.interiorMaxX() - 0.65);
        assertTrue(diagDrop.z() <= diagonalChamber.interiorMaxZ() - 0.65);

        var leg = DroneFlightPlanner.planInitialLeg(new Vec3(10.5, 67.0, 13.5), 65.0, 1.8, 0.6, chamber);
        var descending = assertInstanceOf(DroneMissionState.TransportLeg.DescendingToDoor.class, leg);
        assertEquals(drop.x(), descending.podCenterX(), 0.001);
        assertEquals(drop.z(), descending.podCenterZ(), 0.001);
    }

    @Test
    void stasisLocksMovementAttributesAndPinsTargetUntilDoorCloses() throws Exception {
        String stasisSrc = Files.readString(Path.of("src/main/java/dev/biosplice/drone/StasisParalyzeEffect.java"));
        assertTrue(stasisSrc.contains("Attributes.MOVEMENT_SPEED"), "Stasis effect must lock movement speed attribute");
        assertTrue(stasisSrc.contains("Attributes.JUMP_STRENGTH"), "Stasis effect must lock jump strength attribute");
        assertTrue(stasisSrc.contains("setSprinting(false)"), "Stasis effect must cancel sprinting");

        String droneSrc = Files.readString(Path.of("src/main/java/dev/biosplice/drone/LabAssistDroneEntity.java"));
        assertTrue(droneSrc.contains("computeFurthestDropPoint(toChamberGeometry(chamber), target.getBbWidth())"), "Drone must compute furthest drop point in chamber");
        assertTrue(droneSrc.contains("pinSubjectToDropZone(target, chamber)"), "Drone must pin subject to drop zone while injecting and exiting");
        assertTrue(droneSrc.contains("applyExactPotionEffects(target, potion)"), "Drone must apply exact potion effects from the loaded slowness potion");
        int closeIdx = droneSrc.indexOf("openPodDoors(level, chamber, false)");
        int releaseIdx = droneSrc.indexOf("clearCaptureEffectsAndRestoreScale(target)", closeIdx);
        assertTrue(closeIdx > 0 && releaseIdx > closeIdx, "Drone must close chamber doors before releasing stasis");
    }

    @Test
    void cruisingToDoorRatchetsHeightUpwardOverGlassWall() {
        var leg = new DroneMissionState.TransportLeg.CruisingToDoor(66.0, 20.0, 20.0, 65.5, 10.0, 10.0);
        DroneFlightPlanner.StepCommand cmd = DroneFlightPlanner.stepTransport(new Vec3(10.0, 71.0, 10.0), false, leg);
        assertEquals(71.0, cmd.waypoint().y, 1e-6);
        var next = assertInstanceOf(DroneMissionState.TransportLeg.CruisingToDoor.class, cmd.nextLeg());
        assertEquals(71.0, next.cruiseY(), 1e-6);
    }

    @Test
    void offCenterDoorApproachUsesAxisAlignedWallNormal() {
        var chamber = new DroneFlightPlanner.ChamberGeometry(
                10.0, 10.0, 64.0, 72.0,
                13.0, 15.5, 64.0, 67.0,
                6.0, 14.0, 6.0, 14.0
        );
        Vec3 approach = DroneFlightPlanner.computeDoorApproach(chamber, 2.35);
        assertEquals(13.0, approach.x, 1e-6);
        assertEquals(17.85, approach.z, 1e-6);
    }
}

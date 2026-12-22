package dev.biosplice.client;

import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;
import dev.biosplice.drone.DroneFlightPlanner;
import dev.biosplice.drone.DroneMissionState;
import dev.biosplice.drone.LabAssistDroneEntity;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class ClientDroneCarryController {
    private static boolean carriedNoGravityActive;

    private sealed interface CarryMode permits CarryMode.None, CarryMode.Carried, CarryMode.Paralyzed {
        record None() implements CarryMode {
        }

        record Carried(LabAssistDroneEntity drone) implements CarryMode {
        }

        record Paralyzed() implements CarryMode {
        }
    }

    private ClientDroneCarryController() {
    }

    public static void clientTick(Minecraft client) {
        LocalPlayer player = client.player;
        if (!(player instanceof LocalPlayer) || !(client.level instanceof ClientLevel)) {
            carriedNoGravityActive = false;
            return;
        }
        CarryMode mode = resolveCarryMode(client, player);
        switch (mode) {
            case CarryMode.Carried(LabAssistDroneEntity drone) -> {
                double carryOffset = DroneFlightPlanner.computeCarryOffset(player.getBbHeight());
                double desiredY = drone.getY() - carryOffset;
                player.setNoGravity(true);
                carriedNoGravityActive = true;
                player.setJumping(false);
                player.fallDistance = 0.0f;
                player.setPos(drone.getX(), desiredY, drone.getZ());
                player.setDeltaMovement(drone.getDeltaMovement());
            }
            case CarryMode.Paralyzed() -> {
                releaseCarryGravityIfOwned(player);
                Vec3 vel = player.getDeltaMovement();
                player.setDeltaMovement(0.0, Math.min(0.0, vel.y), 0.0);
                player.setJumping(false);
            }
            case CarryMode.None() -> releaseCarryGravityIfOwned(player);
        }
    }

    private static CarryMode resolveCarryMode(Minecraft client, LocalPlayer player) {
        if (!(client.level instanceof ClientLevel)) return new CarryMode.None();
        AABB search = player.getBoundingBox().inflate(10.0);
        List<LabAssistDroneEntity> drones = client.level.getEntitiesOfClass(
                LabAssistDroneEntity.class,
                search,
                e -> e.isAlive() && e.syncedTargetEntityId() == player.getId()
        );
        for (LabAssistDroneEntity drone : drones) {
            DroneMissionState.WireState ws = drone.syncedWireState();
            if (ws == DroneMissionState.WireState.TRANSPORTING) {
                return new CarryMode.Carried(drone);
            }
            if (ws == DroneMissionState.WireState.CAPTURING
                    || ws == DroneMissionState.WireState.INJECTING
                    || ws == DroneMissionState.WireState.RETRACTING) {
                return new CarryMode.Paralyzed();
            }
        }
        if (player.hasEffect(BioSpliceRegistries.STASIS_PARALYZE_EFFECT)) {
            return new CarryMode.Paralyzed();
        }
        return new CarryMode.None();
    }

    private static void releaseCarryGravityIfOwned(LocalPlayer player) {
        if (carriedNoGravityActive) {
            player.setNoGravity(false);
            carriedNoGravityActive = false;
        }
    }
}

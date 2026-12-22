package dev.biosplice.block;

import org.jspecify.annotations.Nullable;
import dev.biosplice.assembly.AssemblyLockManager;
import dev.biosplice.drone.DroneStationStructureValidator;
import dev.biosplice.drone.LabAssistDroneEntity;
import dev.biosplice.item.SplicedVialItem;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class DroneStationCoreBlockEntity extends BlockEntity implements LockedStructureController {
    private sealed interface BoundDroneId permits BoundDroneId.Unbound, BoundDroneId.Bound {
        enum Unbound implements BoundDroneId { INSTANCE }
        record Bound(UUID uuid) implements BoundDroneId {}
    }

    public sealed interface BoundPodRef permits BoundPodRef.Unbound, BoundPodRef.Bound {
        enum Unbound implements BoundPodRef { INSTANCE }
        record Bound(BlockPos pos) implements BoundPodRef {}
    }

    private sealed interface LastDroneLocation permits LastDroneLocation.Unknown, LastDroneLocation.At {
        enum Unknown implements LastDroneLocation { INSTANCE }
        record At(BlockPos pos) implements LastDroneLocation {}
    }

    private sealed interface NearestDroneResult permits NearestDroneResult.None, NearestDroneResult.Bound {
        enum None implements NearestDroneResult { INSTANCE }
        record Bound(LabAssistDroneEntity drone) implements NearestDroneResult {}
    }

    private BoundDroneId boundDroneId = BoundDroneId.Unbound.INSTANCE;
    private BoundPodRef boundPodPos = BoundPodRef.Unbound.INSTANCE;
    private LastDroneLocation lastKnownDronePos = LastDroneLocation.Unknown.INSTANCE;

    public DroneStationCoreBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.DRONE_STATION_CORE_BE, pos, state);
    }

    @Override
    public AssemblyKind assemblyKind() {
        return AssemblyKind.DRONE_STATION;
    }

    @Override
    public BlockPos structureControllerPos() {
        return this.worldPosition;
    }

    @Override
    public net.minecraft.world.level.@Nullable Level structureLevel() {
        return this.level;
    }

    @Override
    public UnlockCheck checkCanUnlock(ServerLevel level) {
        if (lookupBoundDrone(level) instanceof DroneLookup.Found(LabAssistDroneEntity activeDrone)
                && activeDrone.hasActiveMission()) {
            return new UnlockCheck.Blocked("Cannot unlock Drone Station while drone mission is active");
        }
        return new UnlockCheck.Allowed();
    }

    @Override
    public LockValidation validateForLock(ServerLevel level) {
        var validation = validateStructure(level);
        if (validation instanceof DroneStationStructureValidator.ValidationResult.Invalid(String reason)) {
            return new LockValidation.Invalid(reason);
        }
        var valid = (DroneStationStructureValidator.ValidationResult.Valid) validation;
        Set<BlockPos> exclusive = new HashSet<>();
        Set<BlockPos> shared = new HashSet<>();
        exclusive.add(worldPosition.immutable());
        exclusive.addAll(valid.supplyBays());
        for (BlockPos p : valid.structureBlocks()) {
            if (!exclusive.contains(p)) {
                shared.add(p.immutable());
            }
        }
        return new LockValidation.Ready(exclusive, shared);
    }

    public DroneStationStructureValidator.ValidationResult validateStructure(ServerLevel level) {
        return DroneStationStructureValidator.validate(worldPosition, pos -> {
            Block b = level.getBlockState(pos).getBlock();
            if (b instanceof DroneStationCoreBlock) {
                return DroneStationStructureValidator.BlockKind.CORE;
            }
            if (b instanceof DroneSupplyBayBlock) {
                return DroneStationStructureValidator.BlockKind.SUPPLY_BAY;
            }
            if (b instanceof LabCasingBlock) {
                return DroneStationStructureValidator.BlockKind.LAB_CASING;
            }
            return DroneStationStructureValidator.BlockKind.OTHER;
        });
    }

    private sealed interface DroneLookup permits DroneLookup.Found, DroneLookup.InUnloadedChunk, DroneLookup.Missing {
        record Found(LabAssistDroneEntity drone) implements DroneLookup {}
        record InUnloadedChunk(BlockPos lastKnownPos) implements DroneLookup {}
        record Missing() implements DroneLookup {}
    }

    public InteractionResult handlePlayerInteract(ServerLevel level, ServerPlayer player, ItemStack held) {
        if (!AssemblyLockManager.isAssemblyLocked(level, worldPosition)) {
            player.sendOverlayMessage(Component.literal("Lock Drone Station with Assembly Hammer first").withStyle(ChatFormatting.YELLOW));
            return InteractionResult.SUCCESS;
        }
        LabAssistDroneEntity drone;
        switch (lookupBoundDrone(level)) {
            case DroneLookup.Found(LabAssistDroneEntity found) -> drone = found;
            case DroneLookup.InUnloadedChunk(BlockPos _) -> {
                player.sendOverlayMessage(Component.literal("Bound Drone is in an unloaded chunk").withStyle(ChatFormatting.YELLOW));
                return InteractionResult.FAIL;
            }
            case DroneLookup.Missing() -> {
                if (bindNearestUnboundDrone(level) instanceof NearestDroneResult.Bound(LabAssistDroneEntity nearby)) {
                    drone = nearby;
                } else {
                    player.sendOverlayMessage(Component.literal(
                            "No Drone bound — build T-frame (Casing + 2 Restraint Arms + Stasis Helmet Rig)"
                    ).withStyle(ChatFormatting.YELLOW));
                    return InteractionResult.FAIL;
                }
            }
        }
        if (player.isShiftKeyDown()) {
            if (drone.hasActiveMission()) {
                drone.cancelMissionByOperator(level, player);
                return InteractionResult.SUCCESS;
            }
            if (drone.hasStoredVial()) {
                drone.retrieveStoredVial(level, player);
                return InteractionResult.SUCCESS;
            }
        }
        if (held.getItem() instanceof SplicedVialItem) {
            boolean accepted = drone.assignVialMission(level, player, held);
            return accepted ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        }
        player.openMenu(drone);
        return InteractionResult.SUCCESS;
    }

    public void recordDronePosition(BlockPos pos) {
        if (!(lastKnownDronePos instanceof LastDroneLocation.At(BlockPos existing)) || !existing.equals(pos)) {
            this.lastKnownDronePos = new LastDroneLocation.At(pos.immutable());
            setChanged();
        }
    }

    private DroneLookup lookupBoundDrone(ServerLevel level) {
        if (boundDroneId instanceof BoundDroneId.Bound(UUID uuid)) {
            Entity existing = level.getEntity(uuid);
            if (existing instanceof LabAssistDroneEntity drone && drone.isAlive()) {
                drone.setHomeStationPos(worldPosition);
                recordDronePosition(drone.blockPosition());
                return new DroneLookup.Found(drone);
            }
            if (existing == null && lastKnownDronePos instanceof LastDroneLocation.At(BlockPos knownPos) && !level.isLoaded(knownPos)) {
                return new DroneLookup.InUnloadedChunk(knownPos);
            }
        }
        return new DroneLookup.Missing();
    }

    public boolean hasLiveBoundDrone(ServerLevel level) {
        return lookupBoundDrone(level) instanceof DroneLookup.Found;
    }

    public boolean bindConstructedDrone(ServerLevel level, LabAssistDroneEntity drone) {
        if (!drone.isAlive()) {
            return false;
        }
        drone.setHomeStationPos(worldPosition);
        if (boundPodPos instanceof BoundPodRef.Bound(BlockPos podPos)) {
            drone.setBoundPodPos(podPos);
        }
        this.boundDroneId = new BoundDroneId.Bound(drone.getUUID());
        this.lastKnownDronePos = new LastDroneLocation.At(drone.blockPosition().immutable());
        setChanged();
        return true;
    }

    private NearestDroneResult bindNearestUnboundDrone(ServerLevel level) {
        AABB box = new AABB(worldPosition).inflate(12.0, 6.0, 12.0);
        List<LabAssistDroneEntity> drones = level.getEntitiesOfClass(LabAssistDroneEntity.class, box, Entity::isAlive);
        NearestDroneResult best = NearestDroneResult.None.INSTANCE;
        double bestDistSq = Double.MAX_VALUE;
        for (LabAssistDroneEntity candidate : drones) {
            double d = candidate.blockPosition().distSqr(worldPosition);
            if (d < bestDistSq) {
                bestDistSq = d;
                best = new NearestDroneResult.Bound(candidate);
            }
        }
        if (best instanceof NearestDroneResult.Bound(LabAssistDroneEntity chosen) && bindConstructedDrone(level, chosen)) {
            return best;
        }
        return NearestDroneResult.None.INSTANCE;
    }

    public List<DroneSupplyBayBlockEntity> findSupplyBays(ServerLevel level) {
        List<DroneSupplyBayBlockEntity> bays = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                BlockPos p = worldPosition.offset(dx, 0, dz);
                if (level.getBlockEntity(p) instanceof DroneSupplyBayBlockEntity bay) {
                    bays.add(bay);
                }
            }
        }
        return bays;
    }

    public ItemStack extractSlownessPotion(ServerLevel level) {
        for (DroneSupplyBayBlockEntity bay : findSupplyBays(level)) {
            ItemStack found = bay.extractSlownessPotion();
            if (!found.isEmpty()) {
                return found;
            }
        }
        return ItemStack.EMPTY;
    }

    public ItemStack depositRecoveredItem(ServerLevel level, ItemStack stack) {
        ItemStack remaining = stack.copy();
        for (DroneSupplyBayBlockEntity bay : findSupplyBays(level)) {
            remaining = bay.storeRecoveredItem(remaining);
            if (remaining.isEmpty()) {
                return ItemStack.EMPTY;
            }
        }
        return depositIntoNearbyContainer(level, worldPosition, remaining);
    }

    public static ItemStack depositIntoNearbyContainer(ServerLevel level, BlockPos origin, ItemStack stack) {
        if (stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack remaining = stack.copy();
        for (int dx = -6; dx <= 6 && !remaining.isEmpty(); dx++) {
            for (int dy = -2; dy <= 3 && !remaining.isEmpty(); dy++) {
                for (int dz = -6; dz <= 6 && !remaining.isEmpty(); dz++) {
                    BlockPos p = origin.offset(dx, dy, dz);
                    BlockEntity be = level.getBlockEntity(p);
                    if (be instanceof DroneSupplyBayBlockEntity bay) {
                        remaining = bay.storeRecoveredItem(remaining);
                    } else if (be instanceof Container container
                            && !(be instanceof TransformationPodBlockEntity)) {
                        remaining = insertIntoContainer(container, remaining);
                    }
                }
            }
        }
        return remaining;
    }

    private static ItemStack insertIntoContainer(Container container, ItemStack stack) {
        ItemStack remaining = stack.copy();
        for (int i = 0; i < container.getContainerSize() && !remaining.isEmpty(); i++) {
            ItemStack slot = container.getItem(i);
            if (!slot.isEmpty() && ItemStack.isSameItemSameComponents(slot, remaining)) {
                int space = Math.min(slot.getMaxStackSize(), container.getMaxStackSize()) - slot.getCount();
                if (space > 0) {
                    int move = Math.min(space, remaining.getCount());
                    slot.grow(move);
                    remaining.shrink(move);
                    container.setChanged();
                }
            }
        }
        for (int i = 0; i < container.getContainerSize() && !remaining.isEmpty(); i++) {
            if (container.getItem(i).isEmpty()) {
                int move = Math.min(remaining.getMaxStackSize(), remaining.getCount());
                container.setItem(i, remaining.split(move));
                container.setChanged();
            }
        }
        return remaining;
    }

    public void setBoundPodPos(BlockPos podPos) {
        this.boundPodPos = new BoundPodRef.Bound(podPos.immutable());
        setChanged();
    }

    public void clearBoundPodPos() {
        this.boundPodPos = BoundPodRef.Unbound.INSTANCE;
        setChanged();
    }

    public BoundPodRef boundPodRef() {
        return boundPodPos;
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (boundDroneId instanceof BoundDroneId.Bound(UUID uuid)) {
            output.putString("BoundDrone", uuid.toString());
        }
        if (boundPodPos instanceof BoundPodRef.Bound(BlockPos podPos)) {
            output.putLong("BoundPod", podPos.asLong());
        }
        if (lastKnownDronePos instanceof LastDroneLocation.At(BlockPos knownPos)) {
            output.putLong("LastDronePos", knownPos.asLong());
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        String uuidStr = input.getStringOr("BoundDrone", "");
        if (!uuidStr.isBlank()) {
            try {
                boundDroneId = new BoundDroneId.Bound(UUID.fromString(uuidStr));
            } catch (IllegalArgumentException ignored) {
                boundDroneId = BoundDroneId.Unbound.INSTANCE;
            }
        } else {
            boundDroneId = BoundDroneId.Unbound.INSTANCE;
        }
        long podLong = input.getLongOr("BoundPod", Long.MIN_VALUE);
        boundPodPos = podLong != Long.MIN_VALUE ? new BoundPodRef.Bound(BlockPos.of(podLong)) : BoundPodRef.Unbound.INSTANCE;
        long dronePosLong = input.getLongOr("LastDronePos", Long.MIN_VALUE);
        lastKnownDronePos = dronePosLong != Long.MIN_VALUE ? new LastDroneLocation.At(BlockPos.of(dronePosLong)) : LastDroneLocation.Unknown.INSTANCE;
    }
}

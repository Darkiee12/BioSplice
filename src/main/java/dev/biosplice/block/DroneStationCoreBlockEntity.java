package dev.biosplice.block;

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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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

public final class DroneStationCoreBlockEntity extends BlockEntity {
    private UUID boundDroneUuid;
    private BlockPos boundPodPos;
    private BlockPos lastKnownDronePos;

    public DroneStationCoreBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.DRONE_STATION_CORE_BE, pos, state);
    }

    public InteractionResult toggleHammerLock(ServerLevel level, ServerPlayer player) {
        if (AssemblyLockManager.isAssemblyLocked(level, worldPosition)) {
            if (lookupBoundDrone(level) instanceof DroneLookup.Found(LabAssistDroneEntity activeDrone)
                    && activeDrone.hasActiveMission()) {
                player.sendOverlayMessage(Component.literal("Cannot unlock Drone Station while drone mission is active").withStyle(ChatFormatting.RED));
                level.playSound(null, worldPosition, SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 0.8f, 0.9f);
                return InteractionResult.FAIL;
            }
            AssemblyLockManager.unlock(level, worldPosition);
            level.playSound(null, worldPosition, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 0.8f, 1.1f);
            player.sendOverlayMessage(Component.literal("Drone Station assembly unlocked").withStyle(ChatFormatting.YELLOW));
            return InteractionResult.SUCCESS;
        }
        var validation = validateStructure(level);
        if (validation instanceof DroneStationStructureValidator.ValidationResult.Invalid(String reason)) {
            player.sendOverlayMessage(Component.literal("Cannot form Drone Station: " + reason).withStyle(ChatFormatting.RED));
            level.playSound(null, worldPosition, SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 0.8f, 0.8f);
            return InteractionResult.FAIL;
        }
        var valid = (DroneStationStructureValidator.ValidationResult.Valid) validation;
        Set<BlockPos> exclusive = new HashSet<>();
        Set<BlockPos> shared = new HashSet<>();
        exclusive.add(worldPosition);
        exclusive.addAll(valid.supplyBays());
        for (BlockPos p : valid.structureBlocks()) {
            if (!exclusive.contains(p)) {
                shared.add(p);
            }
        }
        AssemblyLockManager.LockResult lockResult = AssemblyLockManager.tryLock(level, "drone_station", worldPosition, exclusive, shared);
        if (!lockResult.locked()) {
            player.sendOverlayMessage(Component.literal("Cannot form Drone Station: " + lockResult.message()).withStyle(ChatFormatting.RED));
            level.playSound(null, worldPosition, SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 0.8f, 0.8f);
            return InteractionResult.FAIL;
        }
        level.playSound(null, worldPosition, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.7f, 1.35f);
        player.sendOverlayMessage(Component.literal("Drone Station assembly locked").withStyle(ChatFormatting.GREEN));
        return InteractionResult.SUCCESS;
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
        record Found(LabAssistDroneEntity drone) implements DroneLookup {
        }

        record InUnloadedChunk(BlockPos lastKnownPos) implements DroneLookup {
        }

        record Missing() implements DroneLookup {
        }
    }

    public InteractionResult handlePlayerInteract(ServerLevel level, ServerPlayer player, ItemStack held) {
        if (!AssemblyLockManager.isAssemblyLocked(level, worldPosition)) {
            player.sendOverlayMessage(Component.literal("Lock Drone Station with Assembly Hammer first").withStyle(ChatFormatting.YELLOW));
            return InteractionResult.SUCCESS;
        }
        LabAssistDroneEntity drone = switch (lookupBoundDrone(level)) {
            case DroneLookup.Found(LabAssistDroneEntity found) -> found;
            case DroneLookup.InUnloadedChunk(BlockPos _) -> {
                player.sendOverlayMessage(Component.literal("Bound Drone is in an unloaded chunk").withStyle(ChatFormatting.YELLOW));
                yield null;
            }
            case DroneLookup.Missing() -> {
                LabAssistDroneEntity nearby = bindNearestUnboundDrone(level);
                if (nearby == null) {
                    player.sendOverlayMessage(Component.literal(
                            "No Drone bound — build T-frame (Casing + 2 Restraint Arms + Stasis Helmet Rig)"
                    ).withStyle(ChatFormatting.YELLOW));
                }
                yield nearby;
            }
        };
        if (drone == null) {
            return InteractionResult.FAIL;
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
        if (pos != null && !pos.equals(lastKnownDronePos)) {
            this.lastKnownDronePos = pos.immutable();
            setChanged();
        }
    }

    private DroneLookup lookupBoundDrone(ServerLevel level) {
        if (boundDroneUuid != null) {
            Entity existing = level.getEntity(boundDroneUuid);
            if (existing instanceof LabAssistDroneEntity drone && drone.isAlive()) {
                drone.setHomeStationPos(worldPosition);
                recordDronePosition(drone.blockPosition());
                return new DroneLookup.Found(drone);
            }
            if (existing == null && lastKnownDronePos != null && !level.isLoaded(lastKnownDronePos)) {
                return new DroneLookup.InUnloadedChunk(lastKnownDronePos);
            }
        }
        return new DroneLookup.Missing();
    }

    public boolean hasLiveBoundDrone(ServerLevel level) {
        return lookupBoundDrone(level) instanceof DroneLookup.Found;
    }

    public boolean bindConstructedDrone(ServerLevel level, LabAssistDroneEntity drone) {
        if (drone == null || !drone.isAlive()) {
            return false;
        }
        drone.setHomeStationPos(worldPosition);
        if (boundPodPos != null) {
            drone.setBoundPodPos(boundPodPos);
        }
        this.boundDroneUuid = drone.getUUID();
        this.lastKnownDronePos = drone.blockPosition().immutable();
        setChanged();
        return true;
    }

    private LabAssistDroneEntity bindNearestUnboundDrone(ServerLevel level) {
        AABB box = new AABB(worldPosition).inflate(12.0, 6.0, 12.0);
        List<LabAssistDroneEntity> drones = level.getEntitiesOfClass(LabAssistDroneEntity.class, box, Entity::isAlive);
        LabAssistDroneEntity best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (LabAssistDroneEntity candidate : drones) {
            double d = candidate.blockPosition().distSqr(worldPosition);
            if (d < bestDistSq) {
                bestDistSq = d;
                best = candidate;
            }
        }
        if (best != null && bindConstructedDrone(level, best)) {
            return best;
        }
        return null;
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
        this.boundPodPos = podPos != null ? podPos.immutable() : null;
        setChanged();
    }

    public BlockPos boundPodPos() {
        return boundPodPos;
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        if (boundDroneUuid != null) {
            output.putString("BoundDrone", boundDroneUuid.toString());
        }
        if (boundPodPos != null) {
            output.putLong("BoundPod", boundPodPos.asLong());
        }
        if (lastKnownDronePos != null) {
            output.putLong("LastDronePos", lastKnownDronePos.asLong());
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        String uuidStr = input.getStringOr("BoundDrone", "");
        if (!uuidStr.isBlank()) {
            try {
                boundDroneUuid = UUID.fromString(uuidStr);
            } catch (IllegalArgumentException ignored) {
                boundDroneUuid = null;
            }
        } else {
            boundDroneUuid = null;
        }
        long podLong = input.getLongOr("BoundPod", Long.MIN_VALUE);
        boundPodPos = podLong != Long.MIN_VALUE ? BlockPos.of(podLong) : null;
        long dronePosLong = input.getLongOr("LastDronePos", Long.MIN_VALUE);
        lastKnownDronePos = dronePosLong != Long.MIN_VALUE ? BlockPos.of(dronePosLong) : null;
    }
}

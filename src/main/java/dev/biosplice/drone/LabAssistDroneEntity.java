package dev.biosplice.drone;

import dev.biosplice.util.WorldAudio;
import dev.biosplice.assembly.AssemblyLockManager;
import dev.biosplice.block.AirlockDoorBlock;
import dev.biosplice.block.DroneStationCoreBlockEntity;
import dev.biosplice.block.DroneSupplyBayBlockEntity;
import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.SplicedVialComponent;
import dev.biosplice.menu.DroneInventoryMenu;
import dev.biosplice.morph.MorphInteractionManager;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

public final class LabAssistDroneEntity extends PathfinderMob implements MenuProvider {
    public static final int POTION_SLOTS = DroneInventoryLayout.SlotSection.POTION.slotCount();
    public static final double IRON_GOLEM_HEALTH = 100.0;
    private static final double SEARCH_RADIUS = 48.0;
    private static final int SEARCH_TIMEOUT_TICKS = 200;
    private static final int APPROACH_TIMEOUT_TICKS = 360;
    private static final int TRANSPORT_TIMEOUT_TICKS = 480;
    private static final int CAPTURE_DURATION_TICKS = 22;
    private static final int INJECT_DURATION_TICKS = 40;
    private static final int RETRACT_DURATION_TICKS = 18;
    private static final int EXIT_CHAMBER_TIMEOUT_TICKS = 120;
    private static final int LOCK_DOOR_HOLD_TICKS = 10;
    private static final int APPROACH_CONTROLLER_TIMEOUT_TICKS = 160;
    private static final int VIAL_INSERT_DELAY_TICKS = 30;
    private static final int RETURN_TIMEOUT_TICKS = 260;
    private static final int STUCK_ABORT_TICKS = 50;
    private static final int RETURN_STUCK_TICKS = 45;
    private static final double PLAYER_DESYNC_CORRECTION_DIST_SQ = 6.25;
    private static final double MOB_TELEPORT_CORRECTION_DIST_SQ = 9.0;
    private static final float MAX_TURN_DEG_PER_TICK = 14.0f;
    private static final Identifier TRANSIT_SHRINK_MODIFIER_ID = BioSpliceRegistries.id("drone_transit_shrink");

    private static final EntityDataAccessor<Integer> DATA_WIRE_STATE =
            SynchedEntityData.defineId(LabAssistDroneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_GRIP_MODE =
            SynchedEntityData.defineId(LabAssistDroneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_TARGET_ENTITY_ID =
            SynchedEntityData.defineId(LabAssistDroneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_INJECT_PROGRESS =
            SynchedEntityData.defineId(LabAssistDroneEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_VIAL_ARM_PROGRESS =
            SynchedEntityData.defineId(LabAssistDroneEntity.class, EntityDataSerializers.FLOAT);

    private sealed interface TargetResolution permits TargetResolution.Active, TargetResolution.Disconnected, TargetResolution.Gone {
        record Active(LivingEntity entity) implements TargetResolution {
        }

        record Disconnected() implements TargetResolution {
        }

        record Gone() implements TargetResolution {
        }
    }

    private sealed interface HomeStation permits HomeStation.Unbound, HomeStation.Bound {
        record Unbound() implements HomeStation {
        }

        record Bound(BlockPos pos) implements HomeStation {
        }
    }

    private sealed interface BoundPod permits BoundPod.Unbound, BoundPod.Bound {
        record Unbound() implements BoundPod {
        }

        record Bound(BlockPos pos) implements BoundPod {
        }
    }

    private sealed interface DroneOwner permits DroneOwner.Unclaimed, DroneOwner.Claimed {
        record Unclaimed() implements DroneOwner {
        }

        record Claimed(UUID uuid) implements DroneOwner {
        }
    }

    private sealed interface ShrunkTarget permits ShrunkTarget.None, ShrunkTarget.Tracking {
        record None() implements ShrunkTarget {
        }

        record Tracking(UUID uuid) implements ShrunkTarget {
        }
    }

    private sealed interface ActiveTargetCheck permits ActiveTargetCheck.Aborted, ActiveTargetCheck.Ready {
        record Aborted() implements ActiveTargetCheck {
        }

        record Ready(LivingEntity entity) implements ActiveTargetCheck {
        }
    }

    private sealed interface PodLookup permits PodLookup.Missing, PodLookup.Present {
        record Missing() implements PodLookup {
        }

        record Present(TransformationPodBlockEntity pod) implements PodLookup {
        }
    }

    private sealed interface ValidatedPod permits ValidatedPod.Unavailable, ValidatedPod.Valid {
        record Unavailable() implements ValidatedPod {
        }

        record Valid(TransformationPodBlockEntity pod, TransformationPodBlockEntity.ChamberLayout chamber) implements ValidatedPod {
        }
    }

    private sealed interface LivingLookup permits LivingLookup.Missing, LivingLookup.Found {
        record Missing() implements LivingLookup {
        }

        record Found(LivingEntity entity) implements LivingLookup {
        }
    }

    private final SimpleContainer droneInventory = new SimpleContainer(DroneInventoryLayout.TOTAL_SLOTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            if (!suppressSlotListener
                    && missionState instanceof DroneMissionState.Idle
                    && DroneInventoryLayout.isValidMissionVial(storedVial())) {
                pendingSlotDispatch = true;
            }
        }
    };
    private DroneMissionState missionState = new DroneMissionState.Idle();
    private HomeStation homeStationPos = new HomeStation.Unbound();
    private BoundPod boundPodPos = new BoundPod.Unbound();
    private DroneOwner ownerUuid = new DroneOwner.Unclaimed();
    private boolean allowTargetOwner = false;
    private ShrunkTarget activeShrunkTarget = new ShrunkTarget.None();
    private boolean pendingSlotDispatch = false;
    private boolean suppressSlotListener = false;

    public LabAssistDroneEntity(EntityType<? extends PathfinderMob> entityType, Level level) {
        super(entityType, level);
        this.setNoGravity(true);
        this.setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, IRON_GOLEM_HEALTH)
                .add(Attributes.MOVEMENT_SPEED, 0.35)
                .add(Attributes.FLYING_SPEED, 0.55)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.85);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_WIRE_STATE, DroneMissionState.WireState.IDLE.id());
        builder.define(DATA_GRIP_MODE, 0);
        builder.define(DATA_TARGET_ENTITY_ID, -1);
        builder.define(DATA_INJECT_PROGRESS, 0.0f);
        builder.define(DATA_VIAL_ARM_PROGRESS, 0.0f);
    }

    public DroneMissionState.WireState syncedWireState() {
        return DroneMissionState.WireState.fromId(entityData.get(DATA_WIRE_STATE));
    }

    public DroneMissionState.GripMode syncedGripMode() {
        return entityData.get(DATA_GRIP_MODE) == 1
                ? DroneMissionState.GripMode.CENTER_ROBOTIC_ARM
                : DroneMissionState.GripMode.STASIS_HELMET;
    }

    public int syncedTargetEntityId() {
        return entityData.get(DATA_TARGET_ENTITY_ID);
    }

    public float syncedInjectProgress() {
        return entityData.get(DATA_INJECT_PROGRESS);
    }

    public float syncedVialArmProgress() {
        return entityData.get(DATA_VIAL_ARM_PROGRESS);
    }

    public void setHomeStationPos(BlockPos pos) {
        this.homeStationPos = new HomeStation.Bound(pos.immutable());
    }

    public void setBoundPodPos(BlockPos pos) {
        this.boundPodPos = new BoundPod.Bound(pos.immutable());
    }

    public void setOwnerUuid(UUID uuid) {
        this.ownerUuid = new DroneOwner.Claimed(uuid);
    }

    private int vialSlotIndex() {
        return DroneInventoryLayout.SlotSection.VIAL.startIndex();
    }

    private ItemStack storedVial() {
        return droneInventory.getItem(vialSlotIndex());
    }

    public boolean hasStoredVial() {
        return !storedVial().isEmpty();
    }

    private void setStoredVial(ItemStack stack) {
        droneInventory.setItem(vialSlotIndex(), stack);
    }

    private ItemStack takeStoredVialAtomically() {
        ItemStack out = droneInventory.removeItemNoUpdate(vialSlotIndex());
        if (!out.isEmpty()) {
            droneInventory.setChanged();
        }
        return out;
    }

    public boolean retrieveStoredVial(ServerLevel level, ServerPlayer operator) {
        if (hasActiveMission() || !hasStoredVial()) {
            return false;
        }
        ItemStack vial = takeStoredVialAtomically();
        if (vial.isEmpty()) {
            return false;
        }
        if (!operator.getInventory().add(vial)) {
            setStoredVial(vial);
            operator.sendOverlayMessage(Component.literal("Inventory full — vial kept in drone").withStyle(ChatFormatting.YELLOW));
            return false;
        }
        playDroneSound(level, blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.7f, 1.2f);
        operator.sendOverlayMessage(Component.literal("Retrieved vial from Lab Assist Drone").withStyle(ChatFormatting.AQUA));
        return true;
    }

    public boolean assignVialMission(ServerLevel level, ServerPlayer actor, ItemStack vialStack) {
        if (!DroneInventoryLayout.isValidMissionVial(vialStack)) {
            return false;
        }
        if (hasActiveMission()) {
            actor.sendOverlayMessage(Component.literal("Lab Assist Drone is busy").withStyle(ChatFormatting.YELLOW));
            return false;
        }
        if (hasStoredVial()) {
            actor.sendOverlayMessage(Component.literal("Retrieve the current vial from the drone first").withStyle(ChatFormatting.YELLOW));
            return false;
        }
        resolveHomeStation(level);
        if (!(resolveTargetPod(level) instanceof BoundPod.Bound(BlockPos podPos))) {
            actor.sendOverlayMessage(Component.literal("No valid Transformation Pod found nearby").withStyle(ChatFormatting.RED));
            return false;
        }
        if (!hasAvailableSlownessPotion(level)) {
            actor.sendOverlayMessage(Component.literal("Load a Slowness Potion into the drone or Supply Bay first").withStyle(ChatFormatting.RED));
            return false;
        }
        suppressSlotListener = true;
        try {
            setStoredVial(vialStack.split(1));
        } finally {
            suppressSlotListener = false;
        }
        pendingSlotDispatch = false;
        this.boundPodPos = new BoundPod.Bound(podPos.immutable());
        if (this.ownerUuid instanceof DroneOwner.Unclaimed) {
            this.ownerUuid = new DroneOwner.Claimed(actor.getUUID());
        }
        this.missionState = new DroneMissionState.SearchingTarget(podPos.immutable(), 0);
        syncVisualState(-1, DroneMissionState.GripMode.STASIS_HELMET, 0.0f, 0.0f);
        playDroneSound(level, blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.NEUTRAL, 0.7f, 1.45f);
        actor.sendOverlayMessage(Component.literal("Lab Assist Drone dispatched").withStyle(ChatFormatting.AQUA));
        return true;
    }

    private boolean tryDispatchFromStoredVial(ServerLevel level, boolean immediateOnInsert) {
        ItemStack vial = storedVial();
        if (!DroneInventoryLayout.isValidMissionVial(vial)) {
            return false;
        }
        SplicedVialComponent vialComp = vial.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT);
        if (!(vialComp instanceof dev.biosplice.dna.SplicedVialComponent)) {
            return false;
        }
        resolveHomeStation(level);
        if (!(resolveTargetPod(level) instanceof BoundPod.Bound(BlockPos podPos))) {
            if (immediateOnInsert) {
                notifyOwner(level, "No valid Transformation Pod found nearby", ChatFormatting.RED);
            }
            return false;
        }
        if (!hasAvailableSlownessPotion(level)) {
            if (immediateOnInsert) {
                notifyOwner(level, "Load a Slowness Potion into the drone or Supply Bay first", ChatFormatting.RED);
            }
            return false;
        }
        if (!immediateOnInsert
                && !(findNearestMatchingTarget(level, vialComp.source(), podPos) instanceof LivingLookup.Found)) {
            return false;
        }
        this.boundPodPos = new BoundPod.Bound(podPos.immutable());
        this.missionState = new DroneMissionState.SearchingTarget(podPos.immutable(), 0);
        syncVisualState(-1, DroneMissionState.GripMode.STASIS_HELMET, 0.0f, 0.0f);
        playDroneSound(level, blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.NEUTRAL, 0.7f, 1.45f);
        notifyOwner(level, "Lab Assist Drone dispatched", ChatFormatting.AQUA);
        return true;
    }

    public boolean hasActiveMission() {
        return !(missionState instanceof DroneMissionState.Idle);
    }

    public boolean cancelMissionByOperator(ServerLevel level, ServerPlayer operator) {
        if (!hasActiveMission()) {
            return false;
        }
        DroneMissionState previous = this.missionState;
        this.missionState = new DroneMissionState.Idle();
        DroneMissionState.ActiveTarget activeTarget = switch (previous.activeTarget()) {
            case DroneMissionState.ActiveTarget.Assigned assigned -> assigned;
            case DroneMissionState.ActiveTarget.None() -> switch (activeShrunkTarget) {
                case ShrunkTarget.Tracking(UUID uuid) -> new DroneMissionState.ActiveTarget.Assigned(uuid);
                case ShrunkTarget.None() -> new DroneMissionState.ActiveTarget.None();
            };
        };
        ItemStack returnedVial = extractMissionVialAtomically(level, previous);
        if (!returnedVial.isEmpty() && !operator.getInventory().add(returnedVial)) {
            setStoredVial(returnedVial);
        }
        finishAbortCleanup(level, activeTarget, previous, DroneMissionState.AbortReason.OPERATOR_CANCELLED, false);
        playDroneSound(level, blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.NEUTRAL, 0.7f, 1.1f);
        operator.sendOverlayMessage(
                Component.literal(DroneMissionState.AbortReason.OPERATOR_CANCELLED.message())
                        .withStyle(DroneMissionState.AbortReason.OPERATOR_CANCELLED.color())
        );
        return true;
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getItemInHand(hand);
        if (level().isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (level() instanceof ServerLevel sl && player instanceof ServerPlayer sp) {
            if (DroneInventoryLayout.isValidMissionVial(held)) {
                return assignVialMission(sl, sp, held) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
            }
            if (sp.isShiftKeyDown()) {
                if (hasActiveMission()) {
                    cancelMissionByOperator(sl, sp);
                    return InteractionResult.SUCCESS;
                }
                if (hasStoredVial()) {
                    retrieveStoredVial(sl, sp);
                    return InteractionResult.SUCCESS;
                }
                this.allowTargetOwner = !this.allowTargetOwner;
                sp.sendOverlayMessage(Component.literal(
                        allowTargetOwner ? "Drone Owner Targeting: Enabled" : "Drone Owner Targeting: Protected"
                ).withStyle(allowTargetOwner ? ChatFormatting.YELLOW : ChatFormatting.GREEN));
                return InteractionResult.SUCCESS;
            }
            sp.openMenu(this);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        this.setNoGravity(true);
        this.fallDistance = 0.0f;
        if (homeStationPos instanceof HomeStation.Bound(BlockPos stationPos)
                && tickCount % 20 == 0
                && level.isLoaded(stationPos)
                && level.getBlockEntity(stationPos) instanceof DroneStationCoreBlockEntity core) {
            core.recordDronePosition(blockPosition());
        }
        if (missionState.requiresStoredVial() && !hasStoredVial()) {
            abortMission(level, missionState.activeTarget(), DroneMissionState.AbortReason.VIAL_REMOVED);
            return;
        }
        switch (missionState) {
            case DroneMissionState.Idle() -> tickIdle(level);
            case DroneMissionState.SearchingTarget(BlockPos podPos, int searchTicks) -> tickSearching(level, podPos, searchTicks);
            case DroneMissionState.ApproachingTarget(UUID targetId, BlockPos podPos, DroneMissionState.FlightProgress progress) ->
                    tickApproaching(level, targetId, podPos, progress);
            case DroneMissionState.CapturingTarget(UUID targetId, BlockPos podPos, int ticks) -> tickCapturing(level, targetId, podPos, ticks);
            case DroneMissionState.TransportingToPod(
                    UUID targetId,
                    BlockPos podPos,
                    DroneMissionState.TransportLeg leg,
                    DroneMissionState.FlightProgress progress
            ) -> tickTransporting(level, targetId, podPos, leg, progress);
            case DroneMissionState.InjectingSlowness(UUID targetId, BlockPos podPos, int ticks) -> tickInjecting(level, targetId, podPos, ticks);
            case DroneMissionState.RetractingHelmet(UUID targetId, BlockPos podPos, int ticks) -> tickRetractingHelmet(level, targetId, podPos, ticks);
            case DroneMissionState.ExitingChamber(
                    UUID targetId,
                    BlockPos podPos,
                    double outX,
                    double outY,
                    double outZ,
                    DroneMissionState.FlightProgress progress
            ) -> tickExitingChamber(level, targetId, podPos, outX, outY, outZ, progress);
            case DroneMissionState.LockingDoor(UUID targetId, BlockPos podPos, int ticks) -> tickLockingDoor(level, targetId, podPos, ticks);
            case DroneMissionState.ApproachingController(
                    BlockPos podPos,
                    double gx,
                    double gy,
                    double gz,
                    DroneMissionState.FlightProgress progress
            ) -> tickApproachingController(level, podPos, gx, gy, gz, progress);
            case DroneMissionState.LoadingVialAndStarting(BlockPos podPos, int delayTicks, DroneMissionState.VialTransfer transfer) ->
                    tickLoadingVial(level, podPos, delayTicks, transfer);
            case DroneMissionState.ReturningToStation(
                    BlockPos home,
                    DroneMissionState.ReturnLeg leg,
                    DroneMissionState.FlightProgress progress
            ) -> tickReturning(level, home, leg, progress);
        }
    }

    private void tickIdle(ServerLevel level) {
        if (activeShrunkTarget instanceof ShrunkTarget.Tracking(UUID shrunkId)) {
            switch (findLivingByUuid(level, shrunkId)) {
                case LivingLookup.Found(LivingEntity shrunk) -> clearCaptureEffectsAndRestoreScale(shrunk);
                case LivingLookup.Missing() -> activeShrunkTarget = new ShrunkTarget.None();
            }
        }
        if (homeStationPos instanceof HomeStation.Unbound && tickCount % 40 == 0) {
            resolveHomeStation(level);
        }
        if (pendingSlotDispatch) {
            pendingSlotDispatch = false;
            if (tryDispatchFromStoredVial(level, true)) {
                return;
            }
        } else if (tickCount % 20 == 0 && hasStoredVial() && tryDispatchFromStoredVial(level, false)) {
            return;
        }
        if (homeStationPos instanceof HomeStation.Bound(BlockPos stationPos)) {
            Vec3 dockGoal = homeHoverPos(stationPos);
            if (position().distanceToSqr(dockGoal) > 9.0) {
                DroneMissionState.ReturnLeg returnLeg = DroneFlightPlanner.planReturnLeg(position(), dockGoal);
                missionState = new DroneMissionState.ReturningToStation(
                        stationPos,
                        returnLeg,
                        DroneMissionState.FlightProgress.start(position())
                );
                syncVisualState(-1, DroneMissionState.GripMode.STASIS_HELMET, 0.0f, 0.0f);
                return;
            }
            Vec3 hover = dockGoal.add(0.0, Math.sin(tickCount * 0.08) * 0.12, 0.0);
            flyToward(hover, 0.22, DroneMissionState.ObstaclePolicy.DIRECT_PRECISION, DroneMissionState.LateralBias.NONE);
            if (tickCount % 20 == 0 && hasCargoHoldItems() && position().distanceToSqr(dockGoal) <= 16.0) {
                flushCargoHold(level);
            }
        } else {
            setDeltaMovement(getDeltaMovement().scale(0.8));
        }
        syncVisualState(-1, DroneMissionState.GripMode.STASIS_HELMET, 0.0f, 0.0f);
    }

    private void tickSearching(ServerLevel level, BlockPos podPos, int searchTicks) {
        SplicedVialComponent vialComp = storedVial().get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT);
        if (!(vialComp instanceof dev.biosplice.dna.SplicedVialComponent)) {
            abortMission(level, new DroneMissionState.ActiveTarget.None(), DroneMissionState.AbortReason.INVALID_VIAL);
            return;
        }
        if (findNearestMatchingTarget(level, vialComp.source(), podPos) instanceof LivingLookup.Found(LivingEntity found)) {
            missionState = new DroneMissionState.ApproachingTarget(
                    found.getUUID(),
                    podPos,
                    DroneMissionState.FlightProgress.start(position())
            );
            syncVisualState(found.getId(), resolveGripFor(found), 0.0f, 0.0f);
            return;
        }
        if (searchTicks >= SEARCH_TIMEOUT_TICKS) {
            abortMission(level, new DroneMissionState.ActiveTarget.None(), DroneMissionState.AbortReason.NO_TARGET_FOUND);
            return;
        }
        missionState = new DroneMissionState.SearchingTarget(podPos, searchTicks + 1);
        syncVisualState(-1, DroneMissionState.GripMode.STASIS_HELMET, 0.0f, 0.0f);
    }

    private void tickApproaching(
            ServerLevel level,
            UUID targetId,
            BlockPos podPos,
            DroneMissionState.FlightProgress progress
    ) {
        if (!(requireActiveTarget(level, targetId) instanceof ActiveTargetCheck.Ready(LivingEntity target))) {
            return;
        }
        DroneFlightPlanner.CollisionState collision = currentCollision();
        DroneMissionState.FlightProgress nextProgress = progress.advance(position(), collision.any());
        if (nextProgress.isStuck(STUCK_ABORT_TICKS)) {
            abortMission(level, new DroneMissionState.ActiveTarget.Assigned(targetId), DroneMissionState.AbortReason.NAVIGATION_STUCK);
            return;
        }
        if (nextProgress.isTimedOut(APPROACH_TIMEOUT_TICKS)) {
            abortMission(level, new DroneMissionState.ActiveTarget.Assigned(targetId), DroneMissionState.AbortReason.TIMEOUT);
            return;
        }
        Vec3 goal = target.position().add(0.0, computeCarryOffset(target), 0.0);
        flyToward(goal, 0.42, DroneMissionState.ObstaclePolicy.CLIMB_OVER, nextProgress.lateralBias());
        if (position().distanceToSqr(goal) <= 2.25) {
            missionState = new DroneMissionState.CapturingTarget(targetId, podPos, 0);
        } else {
            missionState = new DroneMissionState.ApproachingTarget(targetId, podPos, nextProgress);
        }
        syncVisualState(target.getId(), resolveGripFor(target), 0.0f, 0.0f);
    }

    private void tickCapturing(ServerLevel level, UUID targetId, BlockPos podPos, int ticks) {
        if (!(requireActiveTarget(level, targetId) instanceof ActiveTargetCheck.Ready(LivingEntity target))) {
            return;
        }
        Vec3 hover = target.position().add(0.0, computeCarryOffset(target), 0.0);
        flyToward(hover, 0.35, DroneMissionState.ObstaclePolicy.DIRECT_PRECISION, DroneMissionState.LateralBias.NONE);
        applyCaptureStasis(target);
        if (ticks == 1) {
            stripSubjectGearForPod(level, target);
            applyTransitShrinkIfNeeded(target);
            playDroneSound(level, target.blockPosition(), SoundEvents.PISTON_EXTEND, SoundSource.NEUTRAL, 0.8f, 1.25f);
        }
        float dropProgress = Math.clamp(ticks / (float) CAPTURE_DURATION_TICKS, 0.0f, 1.0f);
        syncVisualState(target.getId(), resolveGripFor(target), dropProgress, 0.0f);
        if (ticks >= CAPTURE_DURATION_TICKS) {
            if (!(getValidatedPod(level, podPos) instanceof ValidatedPod.Valid(var _, var chamber))) {
                abortMission(level, new DroneMissionState.ActiveTarget.Assigned(targetId), DroneMissionState.AbortReason.POD_UNAVAILABLE);
                return;
            }
            DroneMissionState.TransportLeg initialLeg = planTransportLeg(target, chamber);
            missionState = new DroneMissionState.TransportingToPod(
                    targetId,
                    podPos,
                    initialLeg,
                    DroneMissionState.FlightProgress.start(position())
            );
        } else {
            missionState = new DroneMissionState.CapturingTarget(targetId, podPos, ticks + 1);
        }
    }

    private static double computeCarryOffset(LivingEntity target) {
        return DroneFlightPlanner.computeCarryOffset(target.getBbHeight());
    }

    private DroneFlightPlanner.ChamberGeometry toChamberGeometry(TransformationPodBlockEntity.ChamberLayout chamber) {
        return toChamberGeometryForPos(chamber, position());
    }

    static DroneFlightPlanner.ChamberGeometry toChamberGeometryForPos(
            TransformationPodBlockEntity.ChamberLayout chamber,
            Vec3 referencePos
    ) {
        Vec3 center = chamber.center();
        AABB bounds = chamber.interiorBounds();
        double podFloorY = bounds.minY;
        double podRoofY = bounds.maxY;
        List<BlockPos> allDoors = chamber.doorBlocks();
        if (allDoors.isEmpty()) {
            return new DroneFlightPlanner.ChamberGeometry(
                    center.x, center.z, podFloorY, podRoofY,
                    center.x, center.z + 1.0, podFloorY, podRoofY,
                    bounds.minX, bounds.maxX, bounds.minZ, bounds.maxZ
            );
        }
        java.util.Set<BlockPos> remaining = new java.util.HashSet<>(allDoors);
        List<BlockPos> bestCluster = allDoors;
        double bestDistSq = Double.MAX_VALUE;
        for (BlockPos seed : allDoors) {
            if (!remaining.remove(seed)) {
                continue;
            }
            List<BlockPos> cluster = new java.util.ArrayList<>();
            java.util.ArrayDeque<BlockPos> queue = new java.util.ArrayDeque<>();
            queue.add(seed);
            while (!queue.isEmpty()) {
                BlockPos cur = queue.poll();
                cluster.add(cur);
                for (Direction d : Direction.values()) {
                    BlockPos adj = cur.relative(d);
                    if (remaining.remove(adj)) {
                        queue.add(adj);
                    }
                }
            }
            double cx = 0.0;
            double cz = 0.0;
            for (BlockPos p : cluster) {
                cx += p.getX() + 0.5;
                cz += p.getZ() + 0.5;
            }
            cx /= cluster.size();
            cz /= cluster.size();
            double dSq = Math.pow(cx - referencePos.x, 2) + Math.pow(cz - referencePos.z, 2);
            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                bestCluster = cluster;
            }
        }
        double sumX = 0.0;
        double sumZ = 0.0;
        double minDoorY = Double.MAX_VALUE;
        double maxDoorY = Double.NEGATIVE_INFINITY;
        for (BlockPos dp : bestCluster) {
            sumX += dp.getX() + 0.5;
            sumZ += dp.getZ() + 0.5;
            minDoorY = Math.min(minDoorY, dp.getY());
            maxDoorY = Math.max(maxDoorY, dp.getY());
        }
        return new DroneFlightPlanner.ChamberGeometry(
                center.x,
                center.z,
                podFloorY,
                podRoofY,
                sumX / bestCluster.size(),
                sumZ / bestCluster.size(),
                minDoorY,
                maxDoorY + 1.0,
                bounds.minX,
                bounds.maxX,
                bounds.minZ,
                bounds.maxZ
        );
    }

    private DroneMissionState.TransportLeg planTransportLeg(
            LivingEntity target,
            TransformationPodBlockEntity.ChamberLayout chamber
    ) {
        return DroneFlightPlanner.planInitialLeg(position(), target.getY(), target.getBbHeight(), target.getBbWidth(), toChamberGeometry(chamber));
    }

    private Vec3 computeDoorApproach(TransformationPodBlockEntity.ChamberLayout chamber, double outwardDistance) {
        return DroneFlightPlanner.computeDoorApproach(toChamberGeometry(chamber), outwardDistance);
    }

    private void tickTransporting(
            ServerLevel level,
            UUID targetId,
            BlockPos podPos,
            DroneMissionState.TransportLeg leg,
            DroneMissionState.FlightProgress progress
    ) {
        if (!(requireActiveTarget(level, targetId) instanceof ActiveTargetCheck.Ready(LivingEntity target))) {
            return;
        }
        if (!(getValidatedPod(level, podPos) instanceof ValidatedPod.Valid(var _, var chamber))) {
            abortMission(level, new DroneMissionState.ActiveTarget.Assigned(targetId), DroneMissionState.AbortReason.POD_UNAVAILABLE);
            return;
        }
        DroneFlightPlanner.CollisionState collision = currentCollision();
        DroneMissionState.FlightProgress nextProgress = progress.advance(position(), collision.any());
        if (nextProgress.isStuck(STUCK_ABORT_TICKS)) {
            abortMission(level, new DroneMissionState.ActiveTarget.Assigned(targetId), DroneMissionState.AbortReason.NAVIGATION_STUCK);
            return;
        }
        if (nextProgress.isTimedOut(TRANSPORT_TIMEOUT_TICKS)) {
            abortMission(level, new DroneMissionState.ActiveTarget.Assigned(targetId), DroneMissionState.AbortReason.TIMEOUT);
            return;
        }
        openPodDoors(level, chamber, true);
        applyCaptureStasis(target);

        if (leg instanceof DroneMissionState.TransportLeg.DescendingToDoor
                || leg instanceof DroneMissionState.TransportLeg.EnteringPod) {
            openPodDoors(level, chamber, true);
        }
        double carryOffset = computeCarryOffset(target);
        double podFloorY = chamber.interiorBounds().minY;
        DroneFlightPlanner.StepCommand cmd = DroneFlightPlanner.stepTransport(position(), collision.vertical(), leg);
        flyToward(cmd.waypoint(), cmd.speed(), cmd.obstaclePolicy(), nextProgress.lateralBias());
        if (cmd.arrivedAtPod()) {
            Vec3 dropPoint = DroneFlightPlanner.computeFurthestDropPoint(toChamberGeometry(chamber), target.getBbWidth());
            target.setNoGravity(false);
            positionSubject(target, dropPoint.x, dropPoint.y, dropPoint.z, true);
            missionState = new DroneMissionState.InjectingSlowness(targetId, podPos, 0);
            syncVisualState(target.getId(), resolveGripFor(target), 0.0f, 0.0f);
            return;
        }

        double carryY = DroneFlightPlanner.computeCarryY(getY(), carryOffset, podFloorY);
        target.setNoGravity(true);
        positionSubject(target, getX(), carryY, getZ(), false);
        syncVisualState(target.getId(), resolveGripFor(target), 1.0f, 0.0f);
        missionState = new DroneMissionState.TransportingToPod(targetId, podPos, cmd.nextLeg(), nextProgress);
    }

    private void positionSubject(LivingEntity target, double x, double y, double z, boolean snapFinal) {
        if (target instanceof ServerPlayer sp) {
            if (snapFinal || sp.position().distanceToSqr(x, y, z) > PLAYER_DESYNC_CORRECTION_DIST_SQ) {
                sp.connection.teleport(x, y, z, sp.getYRot(), sp.getXRot());
                sp.setDeltaMovement(Vec3.ZERO);
            } else {
                sp.setDeltaMovement(getDeltaMovement());
            }
            sp.fallDistance = 0.0f;
            return;
        }
        if (snapFinal || target.position().distanceToSqr(x, y, z) > MOB_TELEPORT_CORRECTION_DIST_SQ) {
            target.teleportTo(x, y, z);
            target.setDeltaMovement(Vec3.ZERO);
        } else {
            target.setPos(x, y, z);
            target.setDeltaMovement(getDeltaMovement());
        }
        target.fallDistance = 0.0f;
    }

    private void pinSubjectToDropZone(LivingEntity target, TransformationPodBlockEntity.ChamberLayout chamber) {
        Vec3 dropPoint = DroneFlightPlanner.computeFurthestDropPoint(toChamberGeometry(chamber), target.getBbWidth());
        double horizDistSq = Math.pow(target.getX() - dropPoint.x, 2) + Math.pow(target.getZ() - dropPoint.z, 2);
        if (horizDistSq > 0.16) {
            positionSubject(target, dropPoint.x, Math.max(dropPoint.y, target.getY()), dropPoint.z, true);
        } else {
            Vec3 vel = target.getDeltaMovement();
            target.setDeltaMovement(0.0, Math.min(0.0, vel.y), 0.0);
        }
    }

    private void tickInjecting(ServerLevel level, UUID targetId, BlockPos podPos, int ticks) {
        if (!(requireActiveTarget(level, targetId) instanceof ActiveTargetCheck.Ready(LivingEntity target))) {
            return;
        }
        if (!(getValidatedPod(level, podPos) instanceof ValidatedPod.Valid(var _, var chamber))) {
            abortMission(level, new DroneMissionState.ActiveTarget.Assigned(targetId), DroneMissionState.AbortReason.POD_UNAVAILABLE);
            return;
        }
        Vec3 hover = target.position().add(0.0, computeCarryOffset(target), 0.0);
        flyToward(hover, 0.24, DroneMissionState.ObstaclePolicy.DIRECT_PRECISION, DroneMissionState.LateralBias.NONE);
        target.setNoGravity(false);
        applyCaptureStasis(target);
        pinSubjectToDropZone(target, chamber);
        float progress = Math.clamp(ticks / (float) INJECT_DURATION_TICKS, 0.0f, 1.0f);
        syncVisualState(target.getId(), resolveGripFor(target), progress, 0.0f);
        if (ticks == 1) {
            playDroneSound(level, target.blockPosition(), SoundEvents.BOTTLE_EMPTY, SoundSource.NEUTRAL, 0.65f, 1.15f);
        }
        if (ticks == INJECT_DURATION_TICKS - 6) {
            ItemStack potion = consumeSlownessPotion(level);
            if (potion.isEmpty()) {
                abortMission(level, new DroneMissionState.ActiveTarget.Assigned(targetId), DroneMissionState.AbortReason.MISSING_SLOWNESS_POTION);
                return;
            }
            applyExactPotionEffects(target, potion);
            storeInCargoHold(level, new ItemStack(Items.GLASS_BOTTLE));
            playDroneSound(level, target.blockPosition(), SoundEvents.BREWING_STAND_BREW, SoundSource.NEUTRAL, 0.75f, 1.35f);
            level.sendParticles(
                    ParticleTypes.BUBBLE_POP,
                    target.getX(),
                    target.getEyeY(),
                    target.getZ(),
                    10,
                    0.22,
                    0.18,
                    0.22,
                    0.02
            );
        }
        if (ticks >= INJECT_DURATION_TICKS) {
            if (!target.hasEffect(MobEffects.SLOWNESS)) {
                ItemStack retryPotion = consumeSlownessPotion(level);
                if (!retryPotion.isEmpty()) {
                    applyExactPotionEffects(target, retryPotion);
                    storeInCargoHold(level, new ItemStack(Items.GLASS_BOTTLE));
                }
            }
            playDroneSound(level, target.blockPosition(), SoundEvents.PISTON_CONTRACT, SoundSource.NEUTRAL, 0.75f, 1.2f);
            missionState = new DroneMissionState.RetractingHelmet(targetId, podPos, 0);
        } else {
            missionState = new DroneMissionState.InjectingSlowness(targetId, podPos, ticks + 1);
        }
    }

    private void tickRetractingHelmet(ServerLevel level, UUID targetId, BlockPos podPos, int ticks) {
        if (!(requireActiveTarget(level, targetId) instanceof ActiveTargetCheck.Ready(LivingEntity target))) {
            return;
        }
        if (!(getValidatedPod(level, podPos) instanceof ValidatedPod.Valid(var _, var chamber))) {
            abortMission(level, new DroneMissionState.ActiveTarget.Assigned(targetId), DroneMissionState.AbortReason.POD_UNAVAILABLE);
            return;
        }
        Vec3 hover = target.position().add(0.0, computeCarryOffset(target), 0.0);
        flyToward(hover, 0.24, DroneMissionState.ObstaclePolicy.DIRECT_PRECISION, DroneMissionState.LateralBias.NONE);
        target.setNoGravity(false);
        applyCaptureStasis(target);
        pinSubjectToDropZone(target, chamber);
        float retractProgress = Math.clamp(1.0f - (ticks / (float) RETRACT_DURATION_TICKS), 0.0f, 1.0f);
        syncVisualState(target.getId(), resolveGripFor(target), retractProgress, 0.0f);
        if (ticks >= RETRACT_DURATION_TICKS) {
            Vec3 doorOut = computeDoorApproach(chamber, DroneFlightPlanner.DOOR_APPROACH_OUTWARD);
            double exitY = Math.min(chamber.interiorBounds().maxY - 1.15, doorOut.y + 1.25);
            missionState = new DroneMissionState.ExitingChamber(
                    targetId,
                    podPos,
                    doorOut.x,
                    exitY,
                    doorOut.z,
                    DroneMissionState.FlightProgress.start(position())
            );
            syncVisualState(-1, DroneMissionState.GripMode.STASIS_HELMET, 0.0f, 0.0f);
        } else {
            missionState = new DroneMissionState.RetractingHelmet(targetId, podPos, ticks + 1);
        }
    }

    private void tickExitingChamber(
            ServerLevel level,
            UUID targetId,
            BlockPos podPos,
            double outX,
            double outY,
            double outZ,
            DroneMissionState.FlightProgress progress
    ) {
        if (!(requireActiveTarget(level, targetId) instanceof ActiveTargetCheck.Ready(LivingEntity target))) {
            return;
        }
        if (!(getValidatedPod(level, podPos) instanceof ValidatedPod.Valid(var _, var chamber))) {
            abortMission(level, new DroneMissionState.ActiveTarget.Assigned(targetId), DroneMissionState.AbortReason.POD_UNAVAILABLE);
            return;
        }
        applyCaptureStasis(target);
        pinSubjectToDropZone(target, chamber);
        DroneFlightPlanner.CollisionState collision = currentCollision();
        DroneMissionState.FlightProgress nextProgress = progress.advance(position(), collision.any());
        if (nextProgress.isStuck(STUCK_ABORT_TICKS)) {
            abortMission(level, new DroneMissionState.ActiveTarget.Assigned(targetId), DroneMissionState.AbortReason.NAVIGATION_STUCK);
            return;
        }
        if (nextProgress.isTimedOut(EXIT_CHAMBER_TIMEOUT_TICKS)) {
            abortMission(level, new DroneMissionState.ActiveTarget.Assigned(targetId), DroneMissionState.AbortReason.TIMEOUT);
            return;
        }
        openPodDoors(level, chamber, true);
        Vec3 outside = new Vec3(outX, outY, outZ);
        flyToward(outside, 0.42, DroneMissionState.ObstaclePolicy.DIRECT_PRECISION, nextProgress.lateralBias());
        syncVisualState(-1, DroneMissionState.GripMode.STASIS_HELMET, 0.0f, 0.0f);
        AABB bounds = chamber.interiorBounds();
        boolean outsideBounds = DroneFlightPlanner.isClearedOutside(
                position(), bounds.minX, bounds.minY, bounds.minZ, bounds.maxX, bounds.maxY, bounds.maxZ, 0.55
        );
        if (outsideBounds && position().distanceToSqr(outside) <= 1.0) {
            setDeltaMovement(Vec3.ZERO);
            missionState = new DroneMissionState.LockingDoor(targetId, podPos, 0);
            return;
        }
        missionState = new DroneMissionState.ExitingChamber(targetId, podPos, outX, outY, outZ, nextProgress);
    }

    private void tickLockingDoor(ServerLevel level, UUID targetId, BlockPos podPos, int ticks) {
        if (!(requireActiveTarget(level, targetId) instanceof ActiveTargetCheck.Ready(LivingEntity target))) {
            return;
        }
        if (!(getValidatedPod(level, podPos) instanceof ValidatedPod.Valid(var _, var chamber))) {
            abortMission(level, new DroneMissionState.ActiveTarget.Assigned(targetId), DroneMissionState.AbortReason.POD_UNAVAILABLE);
            return;
        }
        setDeltaMovement(getDeltaMovement().scale(0.5));
        turnSmoothlyToward(chamber.center());
        syncVisualState(-1, DroneMissionState.GripMode.STASIS_HELMET, 0.0f, 0.0f);
        if (ticks == 0) {
            applyCaptureStasis(target);
            pinSubjectToDropZone(target, chamber);
        }
        if (ticks == 1) {
            openPodDoors(level, chamber, false);
            playDroneSound(level, podPos, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 0.9f, 0.78f);
            clearCaptureEffectsAndRestoreScale(target);
        }
        if (ticks >= LOCK_DOOR_HOLD_TICKS) {
            Vec3 ctrlGoal = DroneFlightPlanner.computeOutsideControllerGoal(
                    podPos.getX() + 0.5,
                    podPos.getY() + 0.5,
                    podPos.getZ() + 0.5,
                    toChamberGeometry(chamber)
            );
            missionState = new DroneMissionState.ApproachingController(
                    podPos,
                    ctrlGoal.x,
                    ctrlGoal.y,
                    ctrlGoal.z,
                    DroneMissionState.FlightProgress.start(position())
            );
        } else {
            missionState = new DroneMissionState.LockingDoor(targetId, podPos, ticks + 1);
        }
    }

    private void tickApproachingController(
            ServerLevel level,
            BlockPos podPos,
            double goalX,
            double goalY,
            double goalZ,
            DroneMissionState.FlightProgress progress
    ) {
        if (!(getValidatedPod(level, podPos) instanceof ValidatedPod.Valid(var _, var chamber))) {
            abortMission(level, new DroneMissionState.ActiveTarget.None(), DroneMissionState.AbortReason.POD_UNAVAILABLE);
            return;
        }
        DroneFlightPlanner.CollisionState collision = currentCollision();
        DroneMissionState.FlightProgress nextProgress = progress.advance(position(), collision.any());
        if (nextProgress.isStuck(STUCK_ABORT_TICKS)) {
            abortMission(level, new DroneMissionState.ActiveTarget.None(), DroneMissionState.AbortReason.NAVIGATION_STUCK);
            return;
        }
        if (nextProgress.isTimedOut(APPROACH_CONTROLLER_TIMEOUT_TICKS)) {
            abortMission(level, new DroneMissionState.ActiveTarget.None(), DroneMissionState.AbortReason.TIMEOUT);
            return;
        }
        Vec3 goal = new Vec3(goalX, goalY, goalZ);
        flyToward(goal, 0.42, DroneMissionState.ObstaclePolicy.CLIMB_OVER, nextProgress.lateralBias());
        syncVisualState(-1, DroneMissionState.GripMode.STASIS_HELMET, 0.0f, 0.0f);
        AABB bounds = chamber.interiorBounds();
        boolean outsideBounds = DroneFlightPlanner.isClearedOutside(
                position(), bounds.minX, bounds.minY, bounds.minZ, bounds.maxX, bounds.maxY, bounds.maxZ, 0.35
        );
        if (outsideBounds && position().distanceToSqr(goal) <= 1.25) {
            setDeltaMovement(Vec3.ZERO);
            missionState = new DroneMissionState.LoadingVialAndStarting(podPos, 0, DroneMissionState.VialTransfer.CARRYING);
            return;
        }
        missionState = new DroneMissionState.ApproachingController(podPos, goalX, goalY, goalZ, nextProgress);
    }

    private void tickLoadingVial(ServerLevel level, BlockPos podPos, int delayTicks, DroneMissionState.VialTransfer transfer) {
        if (!(getValidatedPod(level, podPos) instanceof ValidatedPod.Valid(var pod, var chamber))) {
            abortMission(level, new DroneMissionState.ActiveTarget.None(), DroneMissionState.AbortReason.POD_UNAVAILABLE);
            return;
        }
        Vec3 consoleHover = DroneFlightPlanner.computeOutsideControllerGoal(
                podPos.getX() + 0.5,
                podPos.getY() + 0.5,
                podPos.getZ() + 0.5,
                toChamberGeometry(chamber)
        );
        flyToward(consoleHover, 0.25, DroneMissionState.ObstaclePolicy.DIRECT_PRECISION, DroneMissionState.LateralBias.NONE);
        turnSmoothlyToward(Vec3.atCenterOf(podPos));
        float armP = Math.clamp(delayTicks / (float) (VIAL_INSERT_DELAY_TICKS / 2), 0.0f, 1.0f);
        syncVisualState(-1, DroneMissionState.GripMode.STASIS_HELMET, 0.0f, armP);
        DroneMissionState.VialTransfer nextTransfer = transfer;
        if (delayTicks == VIAL_INSERT_DELAY_TICKS / 2 && transfer == DroneMissionState.VialTransfer.CARRYING) {
            ItemStack vial = takeStoredVialAtomically();
            if (vial.isEmpty()) {
                abortMission(level, new DroneMissionState.ActiveTarget.None(), DroneMissionState.AbortReason.VIAL_REMOVED);
                return;
            }
            boolean loaded = pod.loadVial(vial);
            if (!loaded) {
                setStoredVial(vial);
                abortMission(level, new DroneMissionState.ActiveTarget.None(), DroneMissionState.AbortReason.POD_UNAVAILABLE);
                return;
            }
            nextTransfer = DroneMissionState.VialTransfer.LOADED_IN_POD;
        }
        if (delayTicks >= VIAL_INSERT_DELAY_TICKS) {
            boolean started = pod.startSequence(TransformationPodBlockEntity.PodOperator.Automated.DRONE);
            if (!started) {
                abortMission(level, new DroneMissionState.ActiveTarget.None(), DroneMissionState.AbortReason.POD_START_FAILED);
                return;
            }
            if (resolveHomeStation(level) instanceof HomeStation.Bound(BlockPos home)) {
                Vec3 dockGoal = homeHoverPos(home);
                DroneMissionState.ReturnLeg returnLeg = DroneFlightPlanner.planReturnLeg(position(), dockGoal);
                missionState = new DroneMissionState.ReturningToStation(
                        home,
                        returnLeg,
                        DroneMissionState.FlightProgress.start(position())
                );
            } else {
                flushCargoHold(level);
                missionState = new DroneMissionState.Idle();
            }
            syncVisualState(-1, DroneMissionState.GripMode.STASIS_HELMET, 0.0f, 0.0f);
        } else {
            missionState = new DroneMissionState.LoadingVialAndStarting(podPos, delayTicks + 1, nextTransfer);
        }
    }

    private void tickReturning(
            ServerLevel level,
            BlockPos home,
            DroneMissionState.ReturnLeg leg,
            DroneMissionState.FlightProgress progress
    ) {
        DroneFlightPlanner.CollisionState collision = currentCollision();
        DroneMissionState.FlightProgress nextProgress = progress.advance(position(), collision.any());
        if (!level.isLoaded(home)
                || nextProgress.isStuck(RETURN_STUCK_TICKS)
                || nextProgress.isTimedOut(RETURN_TIMEOUT_TICKS)) {
            teleportToHome(level, new HomeStation.Bound(home));
            flushCargoHold(level);
            missionState = new DroneMissionState.Idle();
            syncVisualState(-1, DroneMissionState.GripMode.STASIS_HELMET, 0.0f, 0.0f);
            return;
        }
        DroneFlightPlanner.ReturnStepCommand cmd = DroneFlightPlanner.stepReturn(position(), collision.vertical(), leg);
        flyToward(cmd.waypoint(), cmd.speed(), cmd.obstaclePolicy(), nextProgress.lateralBias());
        syncVisualState(-1, DroneMissionState.GripMode.STASIS_HELMET, 0.0f, 0.0f);
        if (cmd.arrivedAtStation()) {
            setDeltaMovement(Vec3.ZERO);
            flushCargoHold(level);
            missionState = new DroneMissionState.Idle();
            return;
        }
        missionState = new DroneMissionState.ReturningToStation(home, cmd.nextLeg(), nextProgress);
    }

    private ActiveTargetCheck requireActiveTarget(ServerLevel level, UUID targetId) {
        return switch (resolveTarget(level, targetId)) {
            case TargetResolution.Active(LivingEntity entity) -> new ActiveTargetCheck.Ready(entity);
            case TargetResolution.Disconnected() -> {
                abortMission(level, new DroneMissionState.ActiveTarget.Assigned(targetId), DroneMissionState.AbortReason.TARGET_DISCONNECTED);
                yield new ActiveTargetCheck.Aborted();
            }
            case TargetResolution.Gone() -> {
                abortMission(level, new DroneMissionState.ActiveTarget.Assigned(targetId), DroneMissionState.AbortReason.TARGET_LOST);
                yield new ActiveTargetCheck.Aborted();
            }
        };
    }

    private TargetResolution resolveTarget(ServerLevel level, UUID targetId) {
        Entity entity = level.getEntity(targetId);
        if (entity instanceof ServerPlayer sp) {
            if (sp.hasDisconnected() || sp.isRemoved()) {
                return new TargetResolution.Disconnected();
            }
            if (!sp.isAlive() || sp.isSpectator() || sp.level() != level) {
                return new TargetResolution.Gone();
            }
            return new TargetResolution.Active(sp);
        }
        if (!(entity instanceof Entity)) {
            ServerPlayer elsewhere = level.getServer().getPlayerList().getPlayer(targetId);
            if (elsewhere instanceof Entity) {
                return new TargetResolution.Gone();
            }
            return new TargetResolution.Disconnected();
        }
        if (entity instanceof LivingEntity le && le.isAlive() && !le.isRemoved()) {
            return new TargetResolution.Active(le);
        }
        return new TargetResolution.Gone();
    }

    private void applyCaptureStasis(LivingEntity target) {
        target.addEffect(new MobEffectInstance(BioSpliceRegistries.STASIS_PARALYZE_EFFECT, 40, 0, false, false, true));
        target.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 40, 0, false, false, true));
    }

    private void clearCaptureEffectsAndRestoreScale(LivingEntity target) {
        target.removeEffect(BioSpliceRegistries.STASIS_PARALYZE_EFFECT);
        target.removeEffect(MobEffects.DARKNESS);
        target.setNoGravity(false);
        restoreTransitScale(target);
    }

    private void applyTransitShrinkIfNeeded(LivingEntity target) {
        float w = target.getBbWidth();
        float h = target.getBbHeight();
        if (!DronePolicy.requiresTransitShrink(w, h)) {
            return;
        }
        float targetScale = DronePolicy.computeTransitScale(w, h);
        AttributeInstance scaleAttr = target.getAttribute(Attributes.SCALE);
        if (scaleAttr instanceof AttributeInstance) {
            scaleAttr.removeModifier(TRANSIT_SHRINK_MODIFIER_ID);
            scaleAttr.addTransientModifier(new AttributeModifier(
                    TRANSIT_SHRINK_MODIFIER_ID,
                    targetScale - 1.0,
                    AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL
            ));
            this.activeShrunkTarget = new ShrunkTarget.Tracking(target.getUUID());
        }
    }

    private void restoreTransitScale(LivingEntity target) {
        AttributeInstance scaleAttr = target.getAttribute(Attributes.SCALE);
        if (scaleAttr instanceof AttributeInstance) {
            scaleAttr.removeModifier(TRANSIT_SHRINK_MODIFIER_ID);
        }
        if (activeShrunkTarget instanceof ShrunkTarget.Tracking(UUID shrunkId) && shrunkId.equals(target.getUUID())) {
            activeShrunkTarget = new ShrunkTarget.None();
        }
    }

    private void stripSubjectGearForPod(ServerLevel level, LivingEntity target) {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack armor = target.getItemBySlot(slot);
            if (!armor.isEmpty()) {
                storeInCargoHold(level, armor.copy());
                target.setItemSlot(slot, ItemStack.EMPTY);
            }
        }
        if (target instanceof ServerPlayer sp) {
            for (ItemStack gear : MorphInteractionManager.extractEquippedGearForDrone(sp)) {
                storeInCargoHold(level, gear);
            }
        }
    }

    private void storeInCargoHold(ServerLevel level, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        ItemStack remaining = stack.copy();
        int start = DroneInventoryLayout.SlotSection.CARGO_HOLD.startIndex();
        int end = DroneInventoryLayout.SlotSection.CARGO_HOLD.endExclusive();
        for (int i = start; i < end && !remaining.isEmpty(); i++) {
            ItemStack slot = droneInventory.getItem(i);
            if (!slot.isEmpty() && ItemStack.isSameItemSameComponents(slot, remaining)) {
                int space = Math.min(slot.getMaxStackSize(), DroneInventoryLayout.SlotSection.CARGO_HOLD.maxStackSize()) - slot.getCount();
                if (space > 0) {
                    int move = Math.min(space, remaining.getCount());
                    slot.grow(move);
                    remaining.shrink(move);
                    droneInventory.setChanged();
                }
            }
        }
        for (int i = start; i < end && !remaining.isEmpty(); i++) {
            if (droneInventory.getItem(i).isEmpty()) {
                int move = Math.min(remaining.getMaxStackSize(), remaining.getCount());
                droneInventory.setItem(i, remaining.split(move));
            }
        }
        if (!remaining.isEmpty()) {
            if (homeStationPos instanceof HomeStation.Bound(BlockPos stationPos)
                    && level.isLoaded(stationPos)
                    && level.getBlockEntity(stationPos) instanceof DroneStationCoreBlockEntity core) {
                remaining = core.depositRecoveredItem(level, remaining);
            }
            if (!remaining.isEmpty()) {
                spawnAtLocation(level, remaining);
            }
        }
    }

    private boolean hasCargoHoldItems() {
        int start = DroneInventoryLayout.SlotSection.CARGO_HOLD.startIndex();
        int end = DroneInventoryLayout.SlotSection.CARGO_HOLD.endExclusive();
        for (int i = start; i < end; i++) {
            if (!droneInventory.getItem(i).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private void flushCargoHold(ServerLevel level) {
        int start = DroneInventoryLayout.SlotSection.CARGO_HOLD.startIndex();
        int end = DroneInventoryLayout.SlotSection.CARGO_HOLD.endExclusive();
        for (int i = start; i < end; i++) {
            ItemStack item = droneInventory.getItem(i);
            if (item.isEmpty()) {
                continue;
            }
            ItemStack remaining;
            if (homeStationPos instanceof HomeStation.Bound(BlockPos stationPos)
                    && level.isLoaded(stationPos)
                    && level.getBlockEntity(stationPos) instanceof DroneStationCoreBlockEntity core) {
                remaining = core.depositRecoveredItem(level, item);
            } else {
                remaining = DroneStationCoreBlockEntity.depositIntoNearbyContainer(level, blockPosition(), item);
            }
            droneInventory.setItem(i, remaining);
        }
    }

    private void applyExactPotionEffects(LivingEntity target, ItemStack potionStack) {
        PotionContents contents = potionStack.get(DataComponents.POTION_CONTENTS);
        if (!(contents instanceof net.minecraft.world.item.alchemy.PotionContents)) {
            return;
        }
        for (MobEffectInstance inst : contents.getAllEffects()) {
            target.addEffect(new MobEffectInstance(inst));
        }
    }

    private boolean hasAvailableSlownessPotion(ServerLevel level) {
        int start = DroneInventoryLayout.SlotSection.POTION.startIndex();
        int end = DroneInventoryLayout.SlotSection.POTION.endExclusive();
        for (int i = start; i < end; i++) {
            if (DroneSupplyBayBlockEntity.isSlownessPotion(droneInventory.getItem(i))) {
                return true;
            }
        }
        if (homeStationPos instanceof HomeStation.Bound(BlockPos stationPos)
                && level.isLoaded(stationPos)
                && level.getBlockEntity(stationPos) instanceof DroneStationCoreBlockEntity core) {
            for (DroneSupplyBayBlockEntity bay : core.findSupplyBays(level)) {
                for (int i = 0; i < DroneSupplyBayBlockEntity.POTION_SLOT_END; i++) {
                    if (DroneSupplyBayBlockEntity.isSlownessPotion(bay.getItem(i))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private ItemStack consumeSlownessPotion(ServerLevel level) {
        int start = DroneInventoryLayout.SlotSection.POTION.startIndex();
        int end = DroneInventoryLayout.SlotSection.POTION.endExclusive();
        for (int i = start; i < end; i++) {
            ItemStack s = droneInventory.getItem(i);
            if (DroneSupplyBayBlockEntity.isSlownessPotion(s)) {
                ItemStack consumed = s.split(1);
                droneInventory.setChanged();
                return consumed;
            }
        }
        if (homeStationPos instanceof HomeStation.Bound(BlockPos stationPos)
                && level.isLoaded(stationPos)
                && level.getBlockEntity(stationPos) instanceof DroneStationCoreBlockEntity core) {
            return core.extractSlownessPotion(level);
        }
        return ItemStack.EMPTY;
    }

    private LivingLookup findNearestMatchingTarget(ServerLevel level, DnaVialComponent expectedSource, BlockPos podPos) {
        boolean chamberFits = getValidatedPod(level, podPos) instanceof ValidatedPod.Valid;
        boolean hasPotion = hasAvailableSlownessPotion(level);
        AABB box = getBoundingBox().inflate(SEARCH_RADIUS);
        List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class, box, e -> e != this && e.isAlive());
        LivingLookup best = new LivingLookup.Missing();
        double bestDistSq = Double.MAX_VALUE;
        for (LivingEntity candidate : candidates) {
            if (candidate instanceof LabAssistDroneEntity) {
                continue;
            }
            if (candidate instanceof ServerPlayer sp && (sp.isSpectator() || sp.hasDisconnected() || sp.isRemoved())) {
                continue;
            }
            String path = EntityType.getKey(candidate.getType()).getPath();
            boolean isBoss = DronePolicy.isBossSpecies(path);
            boolean hasName = candidate.hasCustomName();
            boolean isTamed = isTamedMob(candidate);
            boolean ownerProtected = !allowTargetOwner
                    && ownerUuid instanceof DroneOwner.Claimed(UUID claimedId)
                    && candidate.getUUID().equals(claimedId);
            boolean dnaMatches;
            if (candidate instanceof ServerPlayer sp) {
                dnaMatches = TransformationPodBlockEntity.matchesSubjectDna(sp, expectedSource);
            } else {
                dnaMatches = !expectedSource.isHuman()
                        && EntityType.getKey(candidate.getType()).equals(expectedSource.mobId());
            }
            var eligibility = DronePolicy.evaluateTargetEligibility(
                    isBoss,
                    hasName,
                    isTamed,
                    dnaMatches,
                    ownerProtected,
                    chamberFits,
                    hasPotion
            );
            if (eligibility instanceof DronePolicy.TargetEligibility.Allowed) {
                double d = candidate.distanceToSqr(this);
                if (d < bestDistSq) {
                    bestDistSq = d;
                    best = new LivingLookup.Found(candidate);
                }
            }
        }
        return best;
    }

    private static boolean isTamedMob(LivingEntity entity) {
        if (entity instanceof TamableAnimal tamable && tamable.isTame()) {
            return true;
        }
        if (entity instanceof AbstractHorse horse && horse.isTamed()) {
            return true;
        }
        return entity instanceof OwnableEntity ownable && ownable.getOwnerReference() instanceof Object;
    }

    private HomeStation resolveHomeStation(ServerLevel level) {
        if (homeStationPos instanceof HomeStation.Bound(BlockPos stationPos)) {
            if (!level.isLoaded(stationPos)
                    || level.getBlockEntity(stationPos) instanceof DroneStationCoreBlockEntity) {
                return homeStationPos;
            }
            homeStationPos = new HomeStation.Unbound();
        }
        BlockPos origin = blockPosition();
        HomeStation bestLocked = new HomeStation.Unbound();
        double bestLockedDistSq = Double.MAX_VALUE;
        HomeStation bestAny = new HomeStation.Unbound();
        double bestAnyDistSq = Double.MAX_VALUE;
        for (int dx = -32; dx <= 32; dx++) {
            for (int dy = -10; dy <= 10; dy++) {
                for (int dz = -32; dz <= 32; dz++) {
                    BlockPos p = origin.offset(dx, dy, dz);
                    if (!level.isLoaded(p)) {
                        continue;
                    }
                    if (level.getBlockEntity(p) instanceof DroneStationCoreBlockEntity core) {
                        double d = p.distSqr(origin);
                        boolean locked = AssemblyLockManager.isAssemblyLocked(level, p);
                        if (locked && !core.hasLiveBoundDrone(level) && d < bestLockedDistSq) {
                            bestLockedDistSq = d;
                            bestLocked = new HomeStation.Bound(p.immutable());
                        }
                        if (d < bestAnyDistSq) {
                            bestAnyDistSq = d;
                            bestAny = new HomeStation.Bound(p.immutable());
                        }
                    }
                }
            }
        }
        HomeStation resolved = bestLocked instanceof HomeStation.Bound ? bestLocked : bestAny;
        if (resolved instanceof HomeStation.Bound(BlockPos resolvedPos)) {
            homeStationPos = resolved;
            if (level.getBlockEntity(resolvedPos) instanceof DroneStationCoreBlockEntity core && !core.hasLiveBoundDrone(level)) {
                core.bindConstructedDrone(level, this);
            }
        }
        return homeStationPos;
    }

    private BoundPod resolveTargetPod(ServerLevel level) {
        if (boundPodPos instanceof BoundPod.Bound(BlockPos existingPos)
                && level.getBlockEntity(existingPos) instanceof TransformationPodBlockEntity pod
                && pod.validateChamber().isValid()) {
            return boundPodPos;
        }
        BlockPos origin = homeStationPos instanceof HomeStation.Bound(BlockPos stationPos) ? stationPos : blockPosition();
        BoundPod best = new BoundPod.Unbound();
        double bestDistSq = Double.MAX_VALUE;
        for (int dx = -16; dx <= 16; dx++) {
            for (int dy = -6; dy <= 6; dy++) {
                for (int dz = -16; dz <= 16; dz++) {
                    BlockPos p = origin.offset(dx, dy, dz);
                    if (level.getBlockEntity(p) instanceof TransformationPodBlockEntity pod && pod.validateChamber().isValid()) {
                        double d = p.distSqr(origin);
                        if (d < bestDistSq) {
                            bestDistSq = d;
                            best = new BoundPod.Bound(p.immutable());
                        }
                    }
                }
            }
        }
        return best;
    }

    private static PodLookup getPod(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof TransformationPodBlockEntity pod
                ? new PodLookup.Present(pod)
                : new PodLookup.Missing();
    }

    private static ValidatedPod getValidatedPod(ServerLevel level, BlockPos pos) {
        if (getPod(level, pos) instanceof PodLookup.Present(TransformationPodBlockEntity pod)
                && pod.validateChamber() instanceof TransformationPodBlockEntity.ValidationResult.Valid(var chamber)) {
            return new ValidatedPod.Valid(pod, chamber);
        }
        return new ValidatedPod.Unavailable();
    }

    private static void openPodDoors(ServerLevel level, TransformationPodBlockEntity.ChamberLayout chamber, boolean open) {
        for (BlockPos dp : chamber.doorBlocks()) {
            BlockState st = level.getBlockState(dp);
            if (st.getBlock() instanceof AirlockDoorBlock) {
                level.setBlock(dp, st.setValue(AirlockDoorBlock.OPEN, open).setValue(AirlockDoorBlock.SEALED, !open), 3);
            }
        }
    }

    private static DroneMissionState.GripMode resolveGripFor(LivingEntity target) {
        if (target instanceof Player) {
            return DroneMissionState.GripMode.STASIS_HELMET;
        }
        return DronePolicy.resolveGripMode(EntityType.getKey(target.getType()).getPath());
    }

    private static LivingLookup findLivingByUuid(ServerLevel level, UUID uuid) {
        Entity e = level.getEntity(uuid);
        return e instanceof LivingEntity le ? new LivingLookup.Found(le) : new LivingLookup.Missing();
    }

    private DroneFlightPlanner.CollisionState currentCollision() {
        return new DroneFlightPlanner.CollisionState(this.horizontalCollision, this.verticalCollision);
    }

    private static Vec3 homeHoverPos(BlockPos home) {
        return new Vec3(home.getX() + 0.5, home.getY() + DroneFlightPlanner.HOME_HOVER_OFFSET_Y, home.getZ() + 0.5);
    }

    private void teleportToHome(ServerLevel level, HomeStation station) {
        if (!(station instanceof HomeStation.Bound(BlockPos home))) {
            return;
        }
        Vec3 dest = homeHoverPos(home);
        teleportTo(dest.x, dest.y, dest.z);
        setDeltaMovement(Vec3.ZERO);
        fallDistance = 0.0f;
        if (level.isLoaded(home) && level.getBlockEntity(home) instanceof DroneStationCoreBlockEntity core) {
            core.recordDronePosition(blockPosition());
        }
    }

    private void flyToward(
            Vec3 target,
            double speed,
            DroneMissionState.ObstaclePolicy policy,
            DroneMissionState.LateralBias lateralBias
    ) {
        Vec3 step = DroneFlightPlanner.computeStepVelocity(
                position(),
                target,
                speed,
                currentCollision(),
                policy,
                lateralBias
        );
        setDeltaMovement(step);
        turnSmoothlyToward(target);
    }

    private void turnSmoothlyToward(Vec3 target) {
        Vec3 delta = target.subtract(position());
        double horiz = Math.hypot(delta.x, delta.z);
        if (horiz > 1e-3) {
            float targetYaw = (float) (Math.atan2(delta.z, delta.x) * (180.0 / Math.PI)) - 90.0f;
            float smooth = DroneFlightPlanner.smoothYawDeg(getYRot(), targetYaw, MAX_TURN_DEG_PER_TICK);
            setYRot(smooth);
            yBodyRot = smooth;
            yHeadRot = smooth;
        }
    }

    private void notifyOwner(ServerLevel level, String message, ChatFormatting color) {
        if (ownerUuid instanceof DroneOwner.Claimed(UUID claimedId)) {
            ServerPlayer owner = level.getServer().getPlayerList().getPlayer(claimedId);
            if (owner instanceof ServerPlayer) {
                owner.sendOverlayMessage(Component.literal(message).withStyle(color));
            }
        }
    }

    private ItemStack extractMissionVialAtomically(ServerLevel level, DroneMissionState state) {
        ItemStack inSlot = takeStoredVialAtomically();
        if (!inSlot.isEmpty()) {
            return inSlot;
        }
        if (state instanceof DroneMissionState.LoadingVialAndStarting(
                BlockPos podPos, int _, DroneMissionState.VialTransfer transfer)
                && transfer == DroneMissionState.VialTransfer.LOADED_IN_POD
                && getPod(level, podPos) instanceof PodLookup.Present(TransformationPodBlockEntity pod)) {
            return pod.ejectLastVial();
        }
        return ItemStack.EMPTY;
    }

    private void abortMission(ServerLevel level, DroneMissionState.ActiveTarget target, DroneMissionState.AbortReason reason) {
        DroneMissionState previous = this.missionState;
        this.missionState = new DroneMissionState.Idle();
        finishAbortCleanup(level, target, previous, reason, true);
        notifyOwner(level, reason.message(), reason.color());
    }

    private void finishAbortCleanup(
            ServerLevel level,
            DroneMissionState.ActiveTarget target,
            DroneMissionState previousState,
            DroneMissionState.AbortReason reason,
            boolean preservePodVialInSlot
    ) {
        if (boundPodPos instanceof BoundPod.Bound(BlockPos podPos)
                && getValidatedPod(level, podPos) instanceof ValidatedPod.Valid(var _, var chamber)) {
            openPodDoors(level, chamber, true);
        }
        if (target instanceof DroneMissionState.ActiveTarget.Assigned(UUID targetId)
                && findLivingByUuid(level, targetId) instanceof LivingLookup.Found(LivingEntity foundTarget)) {
            clearCaptureEffectsAndRestoreScale(foundTarget);
        }
        if (activeShrunkTarget instanceof ShrunkTarget.Tracking(UUID shrunkId)) {
            switch (findLivingByUuid(level, shrunkId)) {
                case LivingLookup.Found(LivingEntity shrunk) -> clearCaptureEffectsAndRestoreScale(shrunk);
                case LivingLookup.Missing() -> activeShrunkTarget = new ShrunkTarget.None();
            }
        }
        if (preservePodVialInSlot
                && !hasStoredVial()
                && previousState instanceof DroneMissionState.LoadingVialAndStarting(
                        BlockPos podPos, int _, DroneMissionState.VialTransfer transfer)
                && transfer == DroneMissionState.VialTransfer.LOADED_IN_POD
                && getPod(level, podPos) instanceof PodLookup.Present(TransformationPodBlockEntity pod)) {
            ItemStack ejected = pod.ejectLastVial();
            if (!ejected.isEmpty()) {
                setStoredVial(ejected);
            }
        }
        resolveHomeStation(level);
        teleportToHome(level, homeStationPos);
        flushCargoHold(level);
        missionState = new DroneMissionState.Idle();
        syncVisualState(-1, DroneMissionState.GripMode.STASIS_HELMET, 0.0f, 0.0f);
    }

    private void syncVisualState(int targetEntityId, DroneMissionState.GripMode grip, float injectProgress, float vialArmProgress) {
        entityData.set(DATA_WIRE_STATE, missionState.wireState().id());
        entityData.set(DATA_GRIP_MODE, grip == DroneMissionState.GripMode.CENTER_ROBOTIC_ARM ? 1 : 0);
        entityData.set(DATA_TARGET_ENTITY_ID, targetEntityId);
        entityData.set(DATA_INJECT_PROGRESS, injectProgress);
        entityData.set(DATA_VIAL_ARM_PROGRESS, vialArmProgress);
    }

    @Override
    public void die(DamageSource cause) {
        if (level() instanceof ServerLevel sl) {
            DroneMissionState.ActiveTarget target = switch (activeShrunkTarget) {
                case ShrunkTarget.Tracking(UUID shrunkId) -> new DroneMissionState.ActiveTarget.Assigned(shrunkId);
                case ShrunkTarget.None() -> new DroneMissionState.ActiveTarget.None();
            };
            abortMission(sl, target, DroneMissionState.AbortReason.OPERATOR_CANCELLED);
            for (int i = 0; i < droneInventory.getContainerSize(); i++) {
                ItemStack s = droneInventory.getItem(i);
                if (!s.isEmpty()) {
                    spawnAtLocation(sl, s.copy());
                    droneInventory.setItem(i, ItemStack.EMPTY);
                }
            }
        }
        super.die(cause);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("entity.biosplice.lab_assist_drone");
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInv, Player player) {
        if (this.ownerUuid instanceof DroneOwner.Unclaimed) {
            this.ownerUuid = new DroneOwner.Claimed(player.getUUID());
        }
        ContainerData data = new ContainerData() {
            @Override
            public int get(int index) {
                return index == 0 ? missionState.wireState().id() : (allowTargetOwner ? 1 : 0);
            }

            @Override
            public void set(int index, int value) {
                if (index == 1) {
                    allowTargetOwner = value != 0;
                }
            }

            @Override
            public int getCount() {
                return 2;
            }
        };
        return new DroneInventoryMenu(containerId, playerInv, droneInventory, data);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (reason.shouldDestroy()
                && level() instanceof ServerLevel sl
                && activeShrunkTarget instanceof ShrunkTarget.Tracking(UUID shrunkId)
                && findLivingByUuid(sl, shrunkId) instanceof LivingLookup.Found(LivingEntity shrunk)) {
            clearCaptureEffectsAndRestoreScale(shrunk);
        }
        super.remove(reason);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        if (homeStationPos instanceof HomeStation.Bound(BlockPos stationPos)) {
            output.putLong("HomeStation", stationPos.asLong());
        }
        if (boundPodPos instanceof BoundPod.Bound(BlockPos podPos)) {
            output.putLong("BoundPod", podPos.asLong());
        }
        if (ownerUuid instanceof DroneOwner.Claimed(UUID claimedId)) {
            output.putString("OwnerUuid", claimedId.toString());
        }
        if (activeShrunkTarget instanceof ShrunkTarget.Tracking(UUID shrunkId)) {
            output.putString("ActiveShrunkTarget", shrunkId.toString());
        }
        output.putBoolean("AllowTargetOwner", allowTargetOwner);
        NonNullList<ItemStack> persisted = NonNullList.withSize(DroneInventoryLayout.TOTAL_SLOTS, ItemStack.EMPTY);
        for (int i = 0; i < DroneInventoryLayout.TOTAL_SLOTS; i++) {
            persisted.set(i, droneInventory.getItem(i).copy());
        }
        ContainerHelper.saveAllItems(output, persisted);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        long homeLong = input.getLongOr("HomeStation", Long.MIN_VALUE);
        homeStationPos = homeLong != Long.MIN_VALUE
                ? new HomeStation.Bound(BlockPos.of(homeLong))
                : new HomeStation.Unbound();
        long podLong = input.getLongOr("BoundPod", Long.MIN_VALUE);
        boundPodPos = podLong != Long.MIN_VALUE
                ? new BoundPod.Bound(BlockPos.of(podLong))
                : new BoundPod.Unbound();
        String ownerStr = input.getStringOr("OwnerUuid", "");
        if (!ownerStr.isBlank()) {
            try {
                ownerUuid = new DroneOwner.Claimed(UUID.fromString(ownerStr));
            } catch (IllegalArgumentException ignored) {
                ownerUuid = new DroneOwner.Unclaimed();
            }
        }
        String shrunkStr = input.getStringOr("ActiveShrunkTarget", "");
        if (!shrunkStr.isBlank()) {
            try {
                activeShrunkTarget = new ShrunkTarget.Tracking(UUID.fromString(shrunkStr));
            } catch (IllegalArgumentException ignored) {
                activeShrunkTarget = new ShrunkTarget.None();
            }
        } else {
            activeShrunkTarget = new ShrunkTarget.None();
        }
        allowTargetOwner = input.getBooleanOr("AllowTargetOwner", false);
        NonNullList<ItemStack> persisted = NonNullList.withSize(DroneInventoryLayout.TOTAL_SLOTS, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(input, persisted);
        suppressSlotListener = true;
        try {
            for (int i = 0; i < DroneInventoryLayout.TOTAL_SLOTS; i++) {
                droneInventory.setItem(i, persisted.get(i));
            }
        } finally {
            suppressSlotListener = false;
        }
        pendingSlotDispatch = false;
    }

    private static void playDroneSound(ServerLevel level, BlockPos pos, net.minecraft.sounds.SoundEvent sound, SoundSource source, float volume, float pitch) {
        WorldAudio.play(level, pos, sound, source, volume, pitch);
    }
}

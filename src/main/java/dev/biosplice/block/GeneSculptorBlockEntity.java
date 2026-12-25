package dev.biosplice.block;

import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.SplicedVialComponent;
import dev.biosplice.domain.trait.BuiltInTraits;
import dev.biosplice.domain.trait.ChamberColorPalette;
import dev.biosplice.domain.trait.ChamberLogBuffer;
import dev.biosplice.domain.trait.ChamberValidator;
import dev.biosplice.domain.trait.MobTraitMapping;
import dev.biosplice.domain.trait.PlayerTraitProfile;
import dev.biosplice.domain.trait.SplicePhase;
import dev.biosplice.domain.trait.TraitBayValidator;
import dev.biosplice.domain.trait.TraitChamberState;
import dev.biosplice.domain.trait.TraitChamberTimelineMath;
import dev.biosplice.domain.trait.TraitConflictEngine;
import dev.biosplice.domain.trait.TraitDefinition;
import dev.biosplice.domain.trait.TraitDurationMath;
import dev.biosplice.domain.trait.TraitRegistry;
import dev.biosplice.menu.TraitSplicerMenu;
import dev.biosplice.network.ChamberAbortC2SPayload;
import dev.biosplice.network.ChamberLogAppendS2CPayload;
import dev.biosplice.network.ChamberLogSnapshotS2CPayload;
import dev.biosplice.network.ChamberRemoveTraitC2SPayload;
import dev.biosplice.network.ChamberStartAnalyzeC2SPayload;
import dev.biosplice.network.ChamberStartTrainC2SPayload;
import dev.biosplice.network.ChamberStateSyncS2CPayload;
import dev.biosplice.network.ForceCloseChamberGuiS2CPayload;
import dev.biosplice.network.TraitSplicerActionPayload;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.trait.TraitAttachments;
import dev.biosplice.util.PlayerItemDelivery;
import dev.biosplice.util.WorldAudio;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public final class GeneSculptorBlockEntity extends BlockEntity implements WorldlyContainer, MenuProvider, LockedStructureController {
    private static final Set<BlockPos> ACTIVE_TRAIT_BAYS = ConcurrentHashMap.newKeySet();
    private static final int[] VIAL_SLOTS = {0};

    public static final int DATA_COUNT = 8;

    public record TelemetrySnapshot(
            String phaseName,
            int progressPercent,
            boolean locked,
            boolean chamberValid,
            String operationSummary,
            String subjectName
    ) {}

    public static Set<BlockPos> activeTraitBays() { return Collections.unmodifiableSet(ACTIVE_TRAIT_BAYS); }
    public static void clearActiveTraitBays() { ACTIVE_TRAIT_BAYS.clear(); }
    public static void onPlayerDisconnect(UUID playerId) {}

    public static float clientRestraintProgress(Level level, UUID subjectId) {
        if (ACTIVE_TRAIT_BAYS.isEmpty()) {
            return 0.0f;
        }
        for (BlockPos pos : ACTIVE_TRAIT_BAYS) {
            if (!level.isLoaded(pos)) continue;
            if (level.getBlockEntity(pos) instanceof GeneSculptorBlockEntity bay
                    && bay.chamberState.phase().isRigDeployed()
                    && bay.activeSubject instanceof ActiveSubject.Bound bound
                    && subjectId.equals(bound.id())) {
                return bay.armClampProgress01();
            }
        }
        return 0.0f;
    }

    public static float clientSpineTilt(Level level, UUID subjectId) {
        if (ACTIVE_TRAIT_BAYS.isEmpty()) {
            return -1.0f;
        }
        for (BlockPos pos : ACTIVE_TRAIT_BAYS) {
            if (!level.isLoaded(pos)) continue;
            if (level.getBlockEntity(pos) instanceof GeneSculptorBlockEntity bay
                    && bay.chamberState.phase().isActiveRun()
                    && bay.activeSpineTransition != 0
                    && bay.activeSubject instanceof ActiveSubject.Bound bound
                    && subjectId.equals(bound.id())) {
                return bay.spineTiltProgress();
            }
        }
        return -1.0f;
    }

    public static boolean isClientSubjectLocked(Level level, UUID subjectId) {
        return clientRestraintProgress(level, subjectId) > 0.01f;
    }

    private final NonNullList<ItemStack> slots = NonNullList.withSize(1, ItemStack.EMPTY);
    private final ChamberLogBuffer logBuffer = new ChamberLogBuffer();
    private TraitChamberState chamberState = TraitChamberState.Idle.INSTANCE;

    private sealed interface ActiveSubject permits ActiveSubject.None, ActiveSubject.Bound {
        enum None implements ActiveSubject { INSTANCE }
        record Bound(UUID id, String name) implements ActiveSubject {}
    }

    private sealed interface ChamberBounds permits ChamberBounds.Unbound, ChamberBounds.Measured {
        enum Unbound implements ChamberBounds { INSTANCE }
        record Measured(AABB bounds) implements ChamberBounds {}
    }

    private sealed interface DetectedSubject permits DetectedSubject.None, DetectedSubject.Present {
        enum None implements DetectedSubject { INSTANCE }
        record Present(UUID id) implements DetectedSubject {}
    }

    private sealed interface SyncedTrait permits SyncedTrait.None, SyncedTrait.Selected {
        enum None implements SyncedTrait { INSTANCE }
        record Selected(Identifier id) implements SyncedTrait {}
    }

    private sealed interface ReagentReturnTarget permits ReagentReturnTarget.ToPlayer, ReagentReturnTarget.DropAtBlock {
        record ToPlayer(ServerPlayer player) implements ReagentReturnTarget {}
        enum DropAtBlock implements ReagentReturnTarget { INSTANCE }
    }

    private int activeSpineTransition = 0;
    private ActiveSubject activeSubject = ActiveSubject.None.INSTANCE;
    private List<BlockPos> activeAirlocks = List.of();
    private ChamberBounds activeInteriorBounds = ChamberBounds.Unbound.INSTANCE;
    private double activeHelmetY = 0.0;
    private sealed interface LockedScanCache permits LockedScanCache.Empty, LockedScanCache.Cached {
        enum Empty implements LockedScanCache { INSTANCE }
        record Cached(TraitChamberStructureScanner.ChamberScan scan) implements LockedScanCache {}
    }

    private boolean cachedChamberValid = false;
    private LockedScanCache lockedScanCache = LockedScanCache.Empty.INSTANCE;
    private DetectedSubject lastDetectedSubject = DetectedSubject.None.INSTANCE;
    private int syncTicker = 0;

    private int syncedFluidColorRgb = ChamberColorPalette.SCAN_CYAN;
    private String syncedMobId = "";
    private boolean syncedBabyVial = false;
    private SyncedTrait syncedTrait = SyncedTrait.None.INSTANCE;
    private int syncedElapsedTicks = 0;
    private int syncedTotalTicks = 200;
    private dev.biosplice.domain.trait.ReagentDockState syncedDockState = dev.biosplice.domain.trait.ReagentDockState.Empty.INSTANCE;
    private List<BlockPos> syncedFeedPipes = List.of();

    private final ContainerData dataAccess = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> chamberState.phase().ordinal();
                case 1 -> progressPercent();
                case 2 -> cachedChamberValid ? 1 : 0;
                case 3 -> getBlockState().getValue(GeneSculptorBlock.LOCKED) ? 1 : 0;
                case 4 -> chamberState.phase().locksVialSlot() ? 1 : 0;
                case 5 -> worldPosition.getX();
                case 6 -> worldPosition.getY();
                case 7 -> worldPosition.getZ();
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {}

        @Override
        public int getCount() {
            return DATA_COUNT;
        }
    };

    public GeneSculptorBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.GENE_SCULPTOR_BE, pos, state);
    }

    public static boolean isMilkPurgeAgent(ItemStack stack) { return !stack.isEmpty() && stack.is(net.minecraft.world.item.Items.MILK_BUCKET); }
    public static boolean isValidChamberInput(ItemStack stack) { return isValidTraitVial(stack) || isMilkPurgeAgent(stack); }
    public static boolean isValidTraitVial(ItemStack stack) { return extractMobIdFromStack(stack).map(mobId -> !MobTraitMapping.traitsForMob(mobId, isBabyVial(stack)).isEmpty()).orElse(false); }

    public static Optional<String> extractMobIdFromStack(ItemStack stack) {
        if (stack.isEmpty()) return Optional.empty();
        if (stack.is(BioSpliceRegistries.DNA_VIAL)
                && stack.get(BioSpliceRegistries.DNA_VIAL_COMPONENT) instanceof DnaVialComponent dna) {
            return Optional.of(dna.mobId().toString());
        }
        if (stack.is(BioSpliceRegistries.SPLICED_DNA_VIAL)
                && stack.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT) instanceof SplicedVialComponent spliced) {
            return Optional.of(spliced.target().mobId().toString());
        }
        return Optional.empty();
    }

    public static boolean isBabyVial(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.is(BioSpliceRegistries.DNA_VIAL)
                && stack.get(BioSpliceRegistries.DNA_VIAL_COMPONENT) instanceof DnaVialComponent dna) {
            return dna.isBaby();
        }
        return false;
    }

    public TelemetrySnapshot telemetrySnapshot() {
        String opSummary = switch (chamberState) {
            case TraitChamberState.Idle _ -> "Standby";
            case TraitChamberState.Analyzing _ -> "Analyzing DNA & Brain";
            case TraitChamberState.AnalyzedReady _ -> "Analyzed — Ready";
            case TraitChamberState.Training t -> "Training " + TraitRegistry.instance().getTrait(t.traitId())
                    .map(TraitDefinition::displayNameText).orElse(t.traitId().getPath());
            case TraitChamberState.Purging _ -> "Purging Manifold";
            case TraitChamberState.Aborting a -> "Aborting (" + a.reason().name() + ")";
        };
        return new TelemetrySnapshot(
                chamberState.phase().label(),
                progressPercent(),
                getBlockState().getValue(GeneSculptorBlock.LOCKED),
                cachedChamberValid,
                opSummary,
                activeSubjectName()
        );
    }

    private String activeSubjectName() {
        return activeSubject instanceof ActiveSubject.Bound bound ? bound.name() : "";
    }

    public ChamberLogBuffer logBuffer() {
        return logBuffer;
    }

    public void handleAction(ServerPlayer actor, TraitSplicerActionPayload payload) {
        if (!(level instanceof ServerLevel sl)) return;
        if (actor.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) > ChamberValidator.MAX_INTERACTION_DIST_SQR) return;
        switch (payload.action()) {
            case TraitSplicerActionPayload.ACTION_TOGGLE_SADDLE -> {
                PlayerTraitProfile current = TraitAttachments.get(actor);
                TraitAttachments.set(actor, new PlayerTraitProfile(current.sculpt(), current.traits(), !current.allowSaddleRiding(), current.allowLeashing()));
                broadcastState(sl);
            }
            case TraitSplicerActionPayload.ACTION_TOGGLE_LEASH -> {
                PlayerTraitProfile current = TraitAttachments.get(actor);
                TraitAttachments.set(actor, new PlayerTraitProfile(current.sculpt(), current.traits(), current.allowSaddleRiding(), !current.allowLeashing()));
                broadcastState(sl);
            }
            default -> {}
        }
    }

    public void handleStartAnalyze(ServerPlayer actor, ChamberStartAnalyzeC2SPayload payload) {
        if (!(level instanceof ServerLevel sl)) return;
        TraitChamberStructureScanner.ChamberScan scan = scanChamber(sl);
        boolean valid = TraitChamberStructureScanner.validate(scan) instanceof TraitBayValidator.Verdict.Valid;
        cachedChamberValid = valid;
        Optional<ServerPlayer> detected = findSingleSubject(sl, scan.interiorBounds());
        double distSqr = actor.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);

        ChamberValidator.ValidationOutcome outcome = ChamberValidator.validateStartAnalyze(
                distSqr, valid, chamberState, detected.map(ServerPlayer::getUUID)
        );
        if (outcome instanceof ChamberValidator.ValidationOutcome.Denied denied) {
            actor.sendSystemMessage(Component.literal(denied.reason()).withStyle(ChatFormatting.RED));
            appendLog(sl, ChamberLogBuffer.EventType.ERROR, "Analyze rejected: " + denied.reason());
            return;
        }
        ServerPlayer subject = detected.get();
        int totalTicks = TraitDurationMath.computeAnalyzeTicks(
                TraitDurationMath.DEFAULT_BASE_ANALYZE_TICKS,
                BioSpliceConfig.get().effectiveTraitSpliceSpeed()
        );
        activeAirlocks = scan.airlockDoors();
        activeInteriorBounds = new ChamberBounds.Measured(scan.interiorBounds());
        activeHelmetY = scan.interiorBounds().maxY - 0.1;
        syncedFeedPipes = List.copyOf(scan.feedPipeBlocks());
        syncedDockState = GeneSculptorReagentCodec.resolveDockState(slots.get(0), TraitChamberState.Phase.ANALYZING, "", false, ChamberColorPalette.BLOOD_CRIMSON_PRIMARY);
        String subjectName = subject.getGameProfile().name();
        activeSubject = new ActiveSubject.Bound(subject.getUUID(), subjectName);
        activeSpineTransition = 0;
        syncedFluidColorRgb = ChamberColorPalette.BLOOD_CRIMSON_PRIMARY;
        syncedMobId = "";
        syncedBabyVial = false;
        syncedTrait = SyncedTrait.None.INSTANCE;
        syncedElapsedTicks = 0;
        syncedTotalTicks = totalTicks;
        chamberState = new TraitChamberState.Analyzing(subject.getUUID(), subjectName, 0, totalTicks);

        ACTIVE_TRAIT_BAYS.add(worldPosition.immutable());
        setAirlocksSealed(sl, true);
        if (subject.containerMenu instanceof TraitSplicerMenu menu && menu.controllerPos().equals(worldPosition)) {
            ServerPlayNetworking.send(subject, new ForceCloseChamberGuiS2CPayload(worldPosition));
        }
        appendLog(sl, ChamberLogBuffer.EventType.ANALYSIS_STARTED, "Analyzing subject " + subjectName + " (" + totalTicks + "t).");
        sl.playSound(null, worldPosition, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0f, 0.85f);
        markDirtyAndSync(sl);
    }

    public void handleStartTrain(ServerPlayer actor, ChamberStartTrainC2SPayload payload) {
        if (!(level instanceof ServerLevel sl)) return;
        TraitChamberStructureScanner.ChamberScan scan = scanChamber(sl);
        boolean valid = TraitChamberStructureScanner.validate(scan) instanceof TraitBayValidator.Verdict.Valid;
        cachedChamberValid = valid;
        Optional<ServerPlayer> present = findSingleSubject(sl, scan.interiorBounds());
        double distSqr = actor.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);

        ItemStack vial = slots.get(0);
        Optional<String> mobIdOpt = extractMobIdFromStack(vial);
        boolean babyVial = isBabyVial(vial);
        List<Identifier> vialTraits = mobIdOpt.map(m -> MobTraitMapping.traitsForMob(m, babyVial)).orElse(List.of());
        java.util.Map<Identifier, dev.biosplice.domain.trait.TraitLevel> currentTraitLevels =
                present.map(p -> TraitAttachments.get(p).traitLevels()).orElse(java.util.Map.of());
        Set<Identifier> currentTraits = currentTraitLevels.keySet();
        TraitRegistry registry = TraitRegistry.instance();

        ChamberValidator.ValidationOutcome outcome = ChamberValidator.validateStartTrain(
                distSqr, valid, chamberState, payload.subjectUuid(),
                present.map(ServerPlayer::getUUID), payload.traitId(),
                vialTraits, currentTraitLevels, payload.confirmedReplaceIds(), registry
        );
        if (outcome instanceof ChamberValidator.ValidationOutcome.Denied denied) {
            actor.sendSystemMessage(Component.literal(denied.reason()).withStyle(ChatFormatting.RED));
            appendLog(sl, ChamberLogBuffer.EventType.ERROR, "Train rejected: " + denied.reason());
            return;
        }

        ServerPlayer subject = present.get();
        TraitDefinition def = registry.getTrait(payload.traitId()).orElseThrow();
        List<Identifier> replaced = TraitConflictEngine.conflictsFor(def.id(), currentTraits, registry);
        String mobId = mobIdOpt.orElse("minecraft:pig");
        int primaryRgb = ChamberColorPalette.resolvePrimaryRgb(mobId, Optional.empty(), registry);
        int secondaryRgb = ChamberColorPalette.brightenRgb(primaryRgb, 1.35f);

        vial.shrink(1);
        if (vial.isEmpty()) {
            slots.set(0, ItemStack.EMPTY);
        }

        BioSpliceConfig cfg = BioSpliceConfig.get();
        int totalTicks = TraitDurationMath.computeTrainingTicks(
                def.trainingTimeMultiplier(),
                cfg.baseTrainingTicks,
                cfg.effectiveTraitSpliceSpeed(),
                cfg.categoryTimeMultiplier(def.category()),
                TraitDurationMath.MIN_TRAINING_TICKS,
                TraitDurationMath.MAX_TRAINING_TICKS
        );

        activeAirlocks = scan.airlockDoors();
        activeInteriorBounds = new ChamberBounds.Measured(scan.interiorBounds());
        activeHelmetY = scan.interiorBounds().maxY - 0.1;
        String subjectName = subject.getGameProfile().name();
        activeSubject = new ActiveSubject.Bound(subject.getUUID(), subjectName);
        activeSpineTransition = def.id().equals(BuiltInTraits.HORIZONTAL_SPINE) ? 1
                : (def.id().equals(BuiltInTraits.UPRIGHT_SPINE) ? -1 : 0);
        syncedFluidColorRgb = primaryRgb;
        syncedMobId = mobId;
        syncedBabyVial = babyVial;
        syncedTrait = new SyncedTrait.Selected(def.id());
        syncedElapsedTicks = 0;
        syncedTotalTicks = totalTicks;
        syncedFeedPipes = List.copyOf(scan.feedPipeBlocks());
        syncedDockState = new dev.biosplice.domain.trait.ReagentDockState.DnaVial(mobId, babyVial, primaryRgb);

        chamberState = new TraitChamberState.Training(
                subject.getUUID(), subjectName, def.id(), replaced,
                mobId, babyVial, primaryRgb, secondaryRgb, 0, totalTicks, false
        );

        ACTIVE_TRAIT_BAYS.add(worldPosition.immutable());
        setAirlocksSealed(sl, true);
        if (subject.containerMenu instanceof TraitSplicerMenu menu && menu.controllerPos().equals(worldPosition)) {
            ServerPlayNetworking.send(subject, new ForceCloseChamberGuiS2CPayload(worldPosition));
        }
        if (!replaced.isEmpty()) {
            appendLog(sl, ChamberLogBuffer.EventType.CONFLICT_OVERRIDE,
                    "Conflict override confirmed for " + def.displayNameText() + " replacing " + replaced.size() + " trait(s).");
        }
        appendLog(sl, ChamberLogBuffer.EventType.TRAINING_STARTED,
                "Training " + def.displayNameText() + " on " + subjectName + " (" + totalTicks + "t).");
        sl.playSound(null, worldPosition, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0f, 0.8f);
        markDirtyAndSync(sl);
    }

    public void handleRemoveTrait(ServerPlayer actor, ChamberRemoveTraitC2SPayload payload) {
        if (!(level instanceof ServerLevel sl)) return;
        TraitChamberStructureScanner.ChamberScan scan = scanChamber(sl);
        Optional<ServerPlayer> present = findSingleSubject(sl, scan.interiorBounds());
        double distSqr = actor.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
        Set<Identifier> currentTraits = present.map(p -> TraitAttachments.get(p).traits()).orElse(Set.of());
        TraitRegistry registry = TraitRegistry.instance();

        ChamberValidator.ValidationOutcome outcome = ChamberValidator.validateRemoveTrait(
                distSqr, chamberState, payload.subjectUuid(), present.map(ServerPlayer::getUUID),
                payload.traitId(), currentTraits, isMilkPurgeAgent(slots.get(0)), registry
        );
        if (outcome instanceof ChamberValidator.ValidationOutcome.Denied denied) {
            actor.sendSystemMessage(Component.literal(denied.reason()).withStyle(ChatFormatting.RED));
            appendLog(sl, ChamberLogBuffer.EventType.ERROR, "Remove rejected: " + denied.reason());
            return;
        }
        ServerPlayer subject = present.get();
        slots.set(0, new ItemStack(net.minecraft.world.item.Items.BUCKET));
        TraitAttachments.set(subject, TraitAttachments.get(subject).withRemovedTrait(payload.traitId(), registry));
        dev.biosplice.trait.TraitRuntimeHandler.syncTrainingScale(subject, payload.traitId(), 1.0f, true);
        syncedFluidColorRgb = 0xF2EFE6;
        syncedElapsedTicks = 0;
        syncedTotalTicks = 40;
        syncedFeedPipes = List.copyOf(scan.feedPipeBlocks());
        syncedDockState = dev.biosplice.domain.trait.ReagentDockState.MilkBucket.INSTANCE;
        chamberState = new TraitChamberState.Purging(subject.getUUID(), activeSubjectName(), 0xF2EFE6, 0, 40);
        String name = registry.getTrait(payload.traitId()).map(TraitDefinition::displayNameText).orElse(payload.traitId().getPath());
        appendLog(sl, ChamberLogBuffer.EventType.TRAIT_PURGED, "Purged trait " + name + " from " + subject.getGameProfile().name() + " using Milk Bucket.");
        sl.playSound(null, worldPosition, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.9f, 1.05f);
        markDirtyAndSync(sl);
    }

    public void handleAbort(ServerPlayer actor, ChamberAbortC2SPayload payload) {
        if (!(level instanceof ServerLevel sl)) return;
        double distSqr = actor.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
        boolean hasOp = Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(actor.createCommandSourceStack());
        ChamberValidator.ValidationOutcome outcome = ChamberValidator.validateAbort(distSqr, chamberState, actor.getUUID(), hasOp);
        if (outcome instanceof ChamberValidator.ValidationOutcome.Denied denied) {
            actor.sendSystemMessage(Component.literal(denied.reason()).withStyle(ChatFormatting.RED));
            return;
        }
        ejectDockedReagent(sl, new ReagentReturnTarget.ToPlayer(actor));
        triggerAbort(sl, TraitChamberState.AbortReason.OPERATOR_ABORT, "Aborted by " + actor.getGameProfile().name() + ".");
    }

    public static void tickServer(Level level, BlockPos pos, BlockState state, GeneSculptorBlockEntity be) {
        if (!(level instanceof ServerLevel sl)) return;

        if (be.chamberState.phase().isDoorSealed() && be.activeAirlocks.isEmpty()) {
            TraitChamberStructureScanner.ChamberScan scan = be.scanChamber(sl);
            be.activeAirlocks = scan.airlockDoors();
            be.activeInteriorBounds = new ChamberBounds.Measured(scan.interiorBounds());
            be.activeHelmetY = scan.interiorBounds().maxY - 0.1;
            be.cachedChamberValid = TraitChamberStructureScanner.validate(scan) instanceof TraitBayValidator.Verdict.Valid;
            be.setAirlocksSealed(sl, true);
        }

        be.syncTicker++;

        if (be.chamberState instanceof TraitChamberState.Idle) {
            if ((be.syncTicker + Math.floorMod(pos.hashCode(), 20)) % 20 == 0) {
                boolean prevValid = be.cachedChamberValid;
                TraitChamberStructureScanner.ChamberScan scan = be.scanChamber(sl);
                be.cachedChamberValid = TraitChamberStructureScanner.validate(scan) instanceof TraitBayValidator.Verdict.Valid;
                Optional<ServerPlayer> detected = be.findSingleSubject(sl, scan.interiorBounds());
                DetectedSubject nextDetected = detected.<DetectedSubject>map(p -> new DetectedSubject.Present(p.getUUID()))
                        .orElse(DetectedSubject.None.INSTANCE);
                boolean subjectChanged = !nextDetected.equals(be.lastDetectedSubject);
                if (subjectChanged) {
                    if (detected.isPresent()) {
                        ServerPlayer found = detected.get();
                        be.appendLog(sl, ChamberLogBuffer.EventType.SUBJECT_ENTERED,
                                "Subject detected: " + found.getGameProfile().name() + ".");
                        be.activeSubject = new ActiveSubject.Bound(found.getUUID(), found.getGameProfile().name());
                    } else if (be.lastDetectedSubject instanceof DetectedSubject.Present) {
                        be.appendLog(sl, ChamberLogBuffer.EventType.SUBJECT_LEFT, "Subject exited chamber.");
                        be.activeSubject = ActiveSubject.None.INSTANCE;
                    } else {
                        be.activeSubject = ActiveSubject.None.INSTANCE;
                    }
                    be.lastDetectedSubject = nextDetected;
                }
                if (subjectChanged || prevValid != be.cachedChamberValid) {
                    be.broadcastState(sl);
                }
            }
            return;
        }

        if (be.chamberState instanceof TraitChamberState.AnalyzedReady ready) {
            TraitChamberStructureScanner.ChamberScan scan = be.syncTicker % 20 == 0 ? be.scanChamber(sl) : null;
            if (scan != null) {
                be.cachedChamberValid = TraitChamberStructureScanner.validate(scan) instanceof TraitBayValidator.Verdict.Valid;
                be.activeInteriorBounds = new ChamberBounds.Measured(scan.interiorBounds());
            }
            if (!be.cachedChamberValid) {
                be.triggerAbort(sl, TraitChamberState.AbortReason.CHAMBER_BROKEN, "Analysis invalidated: chamber integrity lost.");
                return;
            }
            AABB bounds = be.activeInteriorBounds instanceof ChamberBounds.Measured(var measured)
                    ? measured
                    : new AABB(pos).inflate(2.0);
            List<ServerPlayer> inside = sl.getEntitiesOfClass(ServerPlayer.class, bounds, p -> p.isAlive() && !p.isSpectator());
            boolean exactSubjectPresent = inside.size() == 1 && inside.getFirst().getUUID().equals(ready.subjectUuid());
            boolean secondPlayerEntered = inside.size() > 1 || (inside.size() == 1 && !inside.getFirst().getUUID().equals(ready.subjectUuid()));
            if (secondPlayerEntered) {
                be.triggerAbort(sl, TraitChamberState.AbortReason.SUBJECT_LEFT, "Analysis invalidated: occupant changed.");
                return;
            }
            if (exactSubjectPresent) {
                be.holdSubjectCentered(inside.getFirst());
            }
            TraitChamberState.AnalyzedReady next = ready.tick(exactSubjectPresent);
            if (next.isExpired()) {
                be.triggerAbort(sl, TraitChamberState.AbortReason.SUBJECT_LEFT, "Analysis session expired; ejecting subject.");
                return;
            }
            be.chamberState = next;
            if (be.syncTicker % 10 == 0) {
                be.broadcastState(sl);
            }
            return;
        }

        if (be.chamberState instanceof TraitChamberState.Analyzing analyzing) {
            ServerPlayer subject = sl.getServer().getPlayerList().getPlayer(analyzing.subjectUuid());
            if (subject == null || !subject.isAlive() || subject.level() != sl) {
                be.triggerAbort(sl, subject == null ? TraitChamberState.AbortReason.DISCONNECT : TraitChamberState.AbortReason.SUBJECT_DIED,
                        "Subject lost during analysis.");
                return;
            }
            be.holdSubjectCentered(subject);
            TraitChamberState.Analyzing next = analyzing.advance();
            be.chamberState = next;
            be.syncedElapsedTicks = next.elapsedTicks();
            be.syncedTotalTicks = next.totalTicks();

            float u = next.progress01();
            if (u >= 0.38f && u <= 0.80f && be.syncTicker % 5 == 0) {
                sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, subject.getX(), subject.getY() + subject.getBbHeight() * 0.85, subject.getZ(), 4, 0.2, 0.1, 0.2, 0.02);
            }
            if (next.elapsedTicks() >= next.totalTicks()) {
                be.chamberState = new TraitChamberState.AnalyzedReady(subject.getUUID(), analyzing.subjectName(), 0, 0);
                be.syncedElapsedTicks = 0;
                be.appendLog(sl, ChamberLogBuffer.EventType.ANALYSIS_COMPLETED, "Analysis complete for " + analyzing.subjectName() + "; restraints held until Train or Eject.");
                sl.playSound(null, pos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.9f, 1.2f);
                be.markDirtyAndSync(sl);
            } else if (be.syncTicker % 4 == 0) {
                be.markDirtyAndSync(sl);
            }
            return;
        }

        if (be.chamberState instanceof TraitChamberState.Training training) {
            ServerPlayer subject = sl.getServer().getPlayerList().getPlayer(training.subjectUuid());
            if (subject == null || !subject.isAlive() || subject.level() != sl) {
                be.triggerAbort(sl, subject == null ? TraitChamberState.AbortReason.DISCONNECT : TraitChamberState.AbortReason.SUBJECT_DIED,
                        "Subject lost during training.");
                return;
            }
            be.holdSubjectCentered(subject);
            boolean commitNow = training.shouldCommitNow();
            if (commitNow) {
                PlayerTraitProfile current = TraitAttachments.get(subject);
                TraitRegistry registry = TraitRegistry.instance();
                PlayerTraitProfile updated = current.withTrainedTrait(training.traitId(), registry);
                TraitAttachments.set(subject, updated);
                String traitName = registry.getTrait(training.traitId()).map(TraitDefinition::displayNameText).orElse(training.traitId().getPath());
                be.appendLog(sl, ChamberLogBuffer.EventType.TRAIT_ACQUIRED, "Acquired trait " + traitName + " for " + training.subjectName() + ".");
                if (!training.replacedTraits().isEmpty()) {
                    String repNames = training.replacedTraits().stream()
                            .map(id -> registry.getTrait(id).map(TraitDefinition::displayNameText).orElse(id.getPath()))
                            .collect(Collectors.joining(", "));
                    be.appendLog(sl, ChamberLogBuffer.EventType.TRAIT_REPLACED, "Replaced conflicting trait(s): " + repNames + ".");
                }
                sl.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.0f, 1.15f);
            }
            dev.biosplice.trait.TraitRuntimeHandler.syncTrainingScale(subject, training.traitId(), training.progress01(), training.committed() || commitNow);
            TraitChamberState.Training next = training.advance(commitNow);
            be.chamberState = next;
            be.syncedElapsedTicks = next.elapsedTicks();
            be.syncedTotalTicks = next.totalTicks();
            if (next.elapsedTicks() >= next.totalTicks()) {
                be.chamberState = new TraitChamberState.Purging(
                        training.subjectUuid(), training.subjectName(),
                        training.primaryFluidRgb(), 0, TraitChamberState.PURGING_DURATION_TICKS
                );
                be.syncedElapsedTicks = 0;
                be.syncedTotalTicks = TraitChamberState.PURGING_DURATION_TICKS;
                be.appendLog(sl, ChamberLogBuffer.EventType.TRAINING_COMPLETED, "Training sequence complete; purging lines.");
                be.markDirtyAndSync(sl);
            } else if (be.syncTicker % 4 == 0) {
                be.markDirtyAndSync(sl);
            }
            return;
        }

        if (be.chamberState instanceof TraitChamberState.Purging purging) {
            ServerPlayer subject = sl.getServer().getPlayerList().getPlayer(purging.subjectUuid());
            if (subject != null && subject.isAlive() && subject.level() == sl) {
                be.holdSubjectCentered(subject);
            }
            TraitChamberState.Purging next = purging.advance();
            be.chamberState = next;
            be.syncedElapsedTicks = next.elapsedTicks();
            be.syncedTotalTicks = next.totalTicks();
            if (next.elapsedTicks() >= next.totalTicks()) {
                be.activeSpineTransition = 0;
                be.syncedElapsedTicks = 0;
                be.clearSyncedVialState();
                be.syncedDockState = GeneSculptorReagentCodec.resolveDockState(be.slots.get(0), TraitChamberState.Phase.ANALYZED_READY, "", false, ChamberColorPalette.SCAN_CYAN);
                be.chamberState = new TraitChamberState.AnalyzedReady(purging.subjectUuid(), purging.subjectName(), 0, 0);
                sl.playSound(null, pos, SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.BLOCKS, 0.9f, 1.2f);
                be.appendLog(sl, ChamberLogBuffer.EventType.TRAIT_PURGED, "Purge complete; subject ready for next splice.");
                be.markDirtyAndSync(sl);
            } else if (be.syncTicker % 5 == 0) {
                be.markDirtyAndSync(sl);
            }
            return;
        }

        if (be.chamberState instanceof TraitChamberState.Aborting aborting) {
            TraitChamberState.Aborting next = aborting.advance();
            be.chamberState = next;
            be.syncedElapsedTicks = next.elapsedTicks();
            be.syncedTotalTicks = next.totalTicks();
            if (next.elapsedTicks() >= next.totalTicks()) {
                be.setAirlocksSealed(sl, false);
                ACTIVE_TRAIT_BAYS.remove(pos);
                be.activeSpineTransition = 0;
                be.clearSyncedVialState();
                be.chamberState = TraitChamberState.Idle.INSTANCE;
                sl.playSound(null, pos, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 0.9f, 1.0f);
                be.markDirtyAndSync(sl);
            } else if (be.syncTicker % 5 == 0) {
                be.markDirtyAndSync(sl);
            }
        }
    }

    private void triggerAbort(ServerLevel sl, TraitChamberState.AbortReason reason, String message) {
        ejectDockedReagent(sl, ReagentReturnTarget.DropAtBlock.INSTANCE);
        clearSyncedVialState();
        syncedDockState = dev.biosplice.domain.trait.ReagentDockState.Empty.INSTANCE;
        chamberState = TraitChamberState.Aborting.create(reason);
        syncedElapsedTicks = 0;
        syncedTotalTicks = TraitChamberState.ABORTING_DURATION_TICKS;
        appendLog(sl, ChamberLogBuffer.EventType.PROCESS_ABORTED, message);
        markDirtyAndSync(sl);
    }

    private void ejectDockedReagent(ServerLevel sl, ReagentReturnTarget target) {
        ItemStack leftover = slots.get(0);
        if (leftover.isEmpty()) {
            return;
        }
        slots.set(0, ItemStack.EMPTY);
        syncedDockState = dev.biosplice.domain.trait.ReagentDockState.Empty.INSTANCE;
        if (target instanceof ReagentReturnTarget.ToPlayer(var receiver)
                && receiver.isAlive()
                && !receiver.hasDisconnected()) {
            PlayerItemDelivery.giveOrDrop(sl, receiver, leftover);
        } else {
            Containers.dropItemStack(sl, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, leftover);
        }
    }

    private void clearSyncedVialState() { syncedMobId = ""; syncedBabyVial = false; syncedTrait = SyncedTrait.None.INSTANCE; syncedFluidColorRgb = ChamberColorPalette.SCAN_CYAN; }

    private void holdSubjectCentered(ServerPlayer subject) {
        if (!(activeInteriorBounds instanceof ChamberBounds.Measured(var bounds))) return;
        double cx = (bounds.minX + bounds.maxX) * 0.5;
        double cz = (bounds.minZ + bounds.maxZ) * 0.5;
        double dx = cx - subject.getX();
        double dz = cz - subject.getZ();
        if (dx * dx + dz * dz > 0.04) {
            subject.setDeltaMovement(dx * 0.35, subject.getDeltaMovement().y, dz * 0.35);
            subject.needsSync = true;
        }
    }

    private void setAirlocksSealed(ServerLevel sl, boolean sealed) {
        for (BlockPos doorPos : activeAirlocks) {
            if (!sl.isLoaded(doorPos)) continue;
            BlockState ds = sl.getBlockState(doorPos);
            if (ds.getBlock() instanceof AirlockDoorBlock) {
                BlockState next = ds.setValue(AirlockDoorBlock.SEALED, sealed);
                if (sealed) {
                    next = next.setValue(AirlockDoorBlock.OPEN, false);
                }
                sl.setBlock(doorPos, next, 3);
            }
        }
    }

    private Optional<ServerPlayer> findSingleSubject(ServerLevel sl, AABB bounds) {
        List<ServerPlayer> players = sl.getEntitiesOfClass(ServerPlayer.class, bounds, p -> p.isAlive() && !p.isSpectator());
        return players.size() == 1 ? Optional.of(players.getFirst()) : Optional.empty();
    }

    private TraitChamberStructureScanner.ChamberScan scanChamber(ServerLevel sl) {
        if (isAssemblyLocked() && this.lockedScanCache instanceof LockedScanCache.Cached(var cached)) {
            return cached;
        }
        TraitChamberStructureScanner.ChamberScan scan = TraitChamberStructureScanner.scanChamber(
                sl, worldPosition, getBlockState().getValue(GeneSculptorBlock.FACING));
        if (isAssemblyLocked() && TraitChamberStructureScanner.validate(scan) instanceof TraitBayValidator.Verdict.Valid) {
            this.lockedScanCache = new LockedScanCache.Cached(scan);
        }
        return scan;
    }

    private void appendLog(ServerLevel sl, ChamberLogBuffer.EventType type, String msg) {
        ChamberLogBuffer.LogEntry entry = logBuffer.append(sl.getGameTime(), type, msg);
        ChamberLogAppendS2CPayload packet = new ChamberLogAppendS2CPayload(worldPosition, entry);
        for (ServerPlayer viewer : openViewers(sl)) {
            ServerPlayNetworking.send(viewer, packet);
        }
    }

    public void syncFullToViewer(ServerPlayer viewer) {
        if (!(level instanceof ServerLevel sl)) return;
        ServerPlayNetworking.send(viewer, buildStatePayload(sl));
        ServerPlayNetworking.send(viewer, new ChamberLogSnapshotS2CPayload(worldPosition, logBuffer.snapshot()));
    }

    private void broadcastState(ServerLevel sl) {
        ChamberStateSyncS2CPayload payload = buildStatePayload(sl);
        for (ServerPlayer viewer : openViewers(sl)) {
            ServerPlayNetworking.send(viewer, payload);
        }
    }

    private List<ServerPlayer> openViewers(ServerLevel sl) {
        List<ServerPlayer> list = new ArrayList<>();
        for (ServerPlayer p : sl.players()) {
            if (p.containerMenu instanceof TraitSplicerMenu menu && menu.controllerPos().equals(worldPosition)) {
                list.add(p);
            }
        }
        return list;
    }

    private ChamberStateSyncS2CPayload buildStatePayload(ServerLevel sl) {
        Optional<UUID> subjId = activeSubject instanceof ActiveSubject.Bound bound ? Optional.of(bound.id()) : Optional.empty();
        List<Identifier> subjTraits = List.of();
        java.util.Map<Identifier, dev.biosplice.domain.trait.TraitLevel> subjLevels = java.util.Map.of();
        boolean spineHoriz = false;
        boolean allowSaddle = false;
        boolean allowLeash = false;
        if (activeSubject instanceof ActiveSubject.Bound bound) {
            ServerPlayer subj = sl.getServer().getPlayerList().getPlayer(bound.id());
            if (subj != null) {
                PlayerTraitProfile prof = TraitAttachments.get(subj);
                subjTraits = new ArrayList<>(prof.traits());
                subjLevels = prof.traitLevels();
                spineHoriz = prof.isHorizontalSpine();
                allowSaddle = prof.allowSaddleRiding();
                allowLeash = prof.allowLeashing();
            }
        }
        int remaining = chamberState instanceof TraitChamberState.AnalyzedReady r ? r.remainingTicks() : 0;
        boolean liveVial = chamberState.phase() == TraitChamberState.Phase.ANALYZED_READY || syncedMobId.isEmpty();
        Optional<String> mobOpt = liveVial ? extractMobIdFromStack(slots.get(0)) : Optional.of(syncedMobId);
        boolean baby = liveVial ? isBabyVial(slots.get(0)) : syncedBabyVial;
        Optional<Identifier> traitOpt = syncedTrait instanceof SyncedTrait.Selected(var id) ? Optional.of(id) : Optional.empty();
        return new ChamberStateSyncS2CPayload(
                worldPosition,
                chamberState.phase(),
                syncedElapsedTicks,
                Math.max(1, syncedTotalTicks),
                subjId,
                activeSubjectName(),
                cachedChamberValid,
                chamberState.phase().locksVialSlot(),
                traitOpt,
                mobOpt,
                baby,
                syncedFluidColorRgb,
                subjTraits,
                subjLevels,
                spineHoriz,
                allowSaddle,
                allowLeash,
                remaining
        );
    }

    private void markDirtyAndSync(ServerLevel sl) {
        setChanged();
        sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        broadcastState(sl);
    }

    public TraitChamberState.Phase chamberPhase() {
        return chamberState.phase();
    }

    public SplicePhase activePhase() {
        return switch (chamberState.phase()) {
            case IDLE -> SplicePhase.IDLE;
            case ANALYZING, ANALYZED_READY -> SplicePhase.CALIBRATING;
            case TRAINING -> SplicePhase.INFUSING;
            case PURGING -> SplicePhase.STABILIZING;
            case ABORTING -> SplicePhase.COMPLETE;
        };
    }

    public int progressPercent() {
        if (syncedTotalTicks <= 0) return 0;
        return Math.min(100, Math.max(0, (syncedElapsedTicks * 100) / syncedTotalTicks));
    }

    public float normalizedProgress01() {
        if (syncedTotalTicks <= 0) return 0.0f;
        return Math.min(1.0f, Math.max(0.0f, (float) syncedElapsedTicks / (float) syncedTotalTicks));
    }

    public float armClampProgress01() { return TraitChamberTimelineMath.armClampProgress01(chamberState.phase(), normalizedProgress01()); }
    public float helmetDropProgress01() { return TraitChamberTimelineMath.helmetDropProgress01(chamberState.phase(), normalizedProgress01()); }
    public float injectionShakeProgress01() { return TraitChamberTimelineMath.injectionShakeProgress01(chamberState.phase(), normalizedProgress01()); }
    public float physicalVialFluidLevel01() { return TraitChamberTimelineMath.physicalVialFluidLevel01(chamberState.phase(), normalizedProgress01()); }
    public float milkPurgeFluidLevel01() { return TraitChamberTimelineMath.milkPurgeFluidLevel01(chamberState.phase(), normalizedProgress01()); }
    public float fluidFillLevel() { return TraitChamberTimelineMath.fluidFillLevel(chamberState.phase(), normalizedProgress01()); }
    public float spineTiltProgress() { return TraitChamberTimelineMath.spineTiltProgress(activeSpineTransition, normalizedProgress01()); }
    public int fluidColorRgb() { return syncedFluidColorRgb; }
    public int elapsedTicks() { return syncedElapsedTicks; }
    public float progressTicks() { return normalizedProgress01() * 200.0f; }
    public int activeSpineTransition() { return activeSpineTransition; }
    public @Nullable UUID activeSubjectId() { return activeSubject instanceof ActiveSubject.Bound bound ? bound.id() : null; }
    public @Nullable AABB activeInteriorBounds() { return activeInteriorBounds instanceof ChamberBounds.Measured(var bounds) ? bounds : null; }
    public double activeHelmetY() { return activeHelmetY; }
    public dev.biosplice.domain.trait.ReagentDockState dockState() { return syncedDockState; }
    public List<BlockPos> feedPipes() { return syncedFeedPipes; }

    @Override public AssemblyKind assemblyKind() { return AssemblyKind.GENE_SCULPTOR; }
    @Override public BlockPos structureControllerPos() { return worldPosition; }
    @Override
    public LockValidation validateForLock(ServerLevel level) {
        TraitChamberStructureScanner.ChamberScan scan = scanChamber(level);
        TraitBayValidator.Verdict verdict = TraitChamberStructureScanner.validate(scan);
        if (verdict instanceof TraitBayValidator.Verdict.Invalid invalid) {
            return new LockValidation.Invalid(invalid.reason());
        }
        syncedFeedPipes = List.copyOf(scan.feedPipeBlocks());
        return new LockValidation.Ready(Set.of(worldPosition.immutable()), GeneSculptorReagentCodec.mergeLockMembers(scan.shellBlocks(), scan.feedPipeBlocks()));
    }

    @Override
    public UnlockCheck checkCanUnlock(ServerLevel level) {
        if (chamberState.phase().isDoorSealed()) {
            return new UnlockCheck.Blocked("Cannot unlock while Trait Chamber session is active");
        }
        return new UnlockCheck.Allowed();
    }

    @Override
    public void onAssemblyLocked(ServerLevel level, LockedStructureManifest manifest) {
        cachedChamberValid = true;
        lockedScanCache = LockedScanCache.Empty.INSTANCE;
        if (!getBlockState().getValue(GeneSculptorBlock.LOCKED)) {
            level.setBlock(worldPosition, getBlockState().setValue(GeneSculptorBlock.LOCKED, true), 3);
        }
    }

    @Override
    public void onAssemblyUnlocked(ServerLevel level) {
        lockedScanCache = LockedScanCache.Empty.INSTANCE;
        if (getBlockState().getValue(GeneSculptorBlock.LOCKED)) {
            level.setBlock(worldPosition, getBlockState().setValue(GeneSculptorBlock.LOCKED, false), 3);
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        ACTIVE_TRAIT_BAYS.remove(pos);
        if (this.level instanceof ServerLevel sl) {
            setAirlocksSealed(sl, false);
        }
        if (this.level instanceof Level lvl) {
            Containers.dropContents(lvl, pos, this);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    public void setRemoved() {
        ACTIVE_TRAIT_BAYS.remove(this.worldPosition);
        super.setRemoved();
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        ContainerHelper.saveAllItems(output, slots);
        output.putString("ChamberPhase", chamberState.phase().name());
        output.putInt("ElapsedTicks", syncedElapsedTicks);
        output.putInt("TotalTicks", syncedTotalTicks);
        output.putInt("SpineTransition", activeSpineTransition);
        output.putInt("FluidRgb", syncedFluidColorRgb);
        output.putString("MobId", syncedMobId);
        output.putBoolean("BabyVial", syncedBabyVial);
        output.putString("SubjectUuid", activeSubject instanceof ActiveSubject.Bound bound ? bound.id().toString() : "");
        output.putString("SubjectName", activeSubjectName());
        output.putDouble("HelmetY", activeHelmetY);
        GeneSculptorReagentCodec.writeBounds(output, activeInteriorBounds());
        output.store("ChamberLog", CompoundTag.CODEC, logBuffer.toNbt());
        GeneSculptorReagentCodec.writeDockAndPipes(output, syncedDockState, syncedFeedPipes);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        ContainerHelper.loadAllItems(input, slots);
        TraitChamberState.Phase loadedPhase = TraitChamberState.Phase.fromName(input.getStringOr("ChamberPhase", "IDLE"));
        syncedElapsedTicks = input.getIntOr("ElapsedTicks", 0);
        syncedTotalTicks = Math.max(1, input.getIntOr("TotalTicks", 200));
        activeSpineTransition = input.getIntOr("SpineTransition", 0);
        syncedFluidColorRgb = input.getIntOr("FluidRgb", ChamberColorPalette.SCAN_CYAN);
        syncedMobId = input.getStringOr("MobId", "");
        syncedBabyVial = input.getBooleanOr("BabyVial", false);
        UUID parsedSubjectId = GeneSculptorReagentCodec.parseUuid(input.getStringOr("SubjectUuid", ""));
        String parsedSubjectName = input.getStringOr("SubjectName", "");
        activeSubject = parsedSubjectId != null
                ? new ActiveSubject.Bound(parsedSubjectId, parsedSubjectName)
                : ActiveSubject.None.INSTANCE;
        activeHelmetY = input.getDoubleOr("HelmetY", 0.0);
        AABB parsedBounds = GeneSculptorReagentCodec.readBounds(input);
        activeInteriorBounds = parsedBounds != null
                ? new ChamberBounds.Measured(parsedBounds)
                : ChamberBounds.Unbound.INSTANCE;
        input.read("ChamberLog", CompoundTag.CODEC).ifPresent(logBuffer::fromNbt);
        syncedDockState = GeneSculptorReagentCodec.readDock(input);
        syncedFeedPipes = GeneSculptorReagentCodec.readFeedPipes(input);

        if (loadedPhase == TraitChamberState.Phase.ANALYZING || loadedPhase == TraitChamberState.Phase.TRAINING) {
            if (level == null || !level.isClientSide()) {
                chamberState = activeSubject instanceof ActiveSubject.Bound bound
                        ? new TraitChamberState.AnalyzedReady(bound.id(), bound.name(), 0, 0)
                        : TraitChamberState.Aborting.create(TraitChamberState.AbortReason.CHUNK_RELOAD);
            } else {
                UUID clientId = activeSubject instanceof ActiveSubject.Bound bound ? bound.id() : new UUID(0, 0);
                String clientName = activeSubjectName();
                chamberState = loadedPhase == TraitChamberState.Phase.ANALYZING
                        ? new TraitChamberState.Analyzing(clientId, clientName, syncedElapsedTicks, syncedTotalTicks)
                        : new TraitChamberState.Training(clientId, clientName, BuiltInTraits.UPRIGHT_SPINE, List.of(), syncedMobId, syncedBabyVial, syncedFluidColorRgb, syncedFluidColorRgb, syncedElapsedTicks, syncedTotalTicks, false);
            }
        } else if (loadedPhase == TraitChamberState.Phase.PURGING) {
            chamberState = activeSubject instanceof ActiveSubject.Bound bound
                    ? new TraitChamberState.Purging(bound.id(), bound.name(), syncedFluidColorRgb, syncedElapsedTicks, syncedTotalTicks)
                    : TraitChamberState.Aborting.create(TraitChamberState.AbortReason.CHUNK_RELOAD);
        } else if (loadedPhase == TraitChamberState.Phase.ABORTING) {
            chamberState = new TraitChamberState.Aborting(TraitChamberState.AbortReason.OPERATOR_ABORT, syncedElapsedTicks, syncedTotalTicks);
        } else if (loadedPhase == TraitChamberState.Phase.ANALYZED_READY && activeSubject instanceof ActiveSubject.Bound bound) {
            chamberState = new TraitChamberState.AnalyzedReady(bound.id(), bound.name(), 0, 0);
        } else {
            chamberState = TraitChamberState.Idle.INSTANCE;
        }

        if (chamberState.phase().isRigDeployed() && activeInteriorBounds instanceof ChamberBounds.Measured) {
            ACTIVE_TRAIT_BAYS.add(this.worldPosition.immutable());
        } else {
            ACTIVE_TRAIT_BAYS.remove(this.worldPosition);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public Component getDisplayName() {
        return Component.literal("Trait Controller");
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        if (player instanceof ServerPlayer sp) {
            syncFullToViewer(sp);
        }
        return new TraitSplicerMenu(containerId, playerInventory, this, dataAccess);
    }

    @Override public int[] getSlotsForFace(Direction side) { return VIAL_SLOTS; }
    @Override public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction dir) { return !chamberState.phase().locksVialSlot() && slot == 0 && isValidChamberInput(stack); }
    @Override public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction dir) { return !chamberState.phase().locksVialSlot(); }
    @Override public int getContainerSize() { return slots.size(); }
    @Override public boolean isEmpty() { return slots.get(0).isEmpty(); }
    @Override public ItemStack getItem(int slot) { return slots.get(slot); }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        if (chamberState.phase().locksVialSlot()) {
            return ItemStack.EMPTY;
        }
        ItemStack res = ContainerHelper.removeItem(slots, slot, amount);
        if (!res.isEmpty()) {
            syncedDockState = GeneSculptorReagentCodec.resolveDockState(slots.get(0), chamberState.phase(), syncedMobId, syncedBabyVial, syncedFluidColorRgb);
            setChanged();
            if (level instanceof ServerLevel sl) {
                broadcastState(sl);
                sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            }
        }
        return res;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        if (chamberState.phase().locksVialSlot()) {
            return ItemStack.EMPTY;
        }
        return ContainerHelper.takeItem(slots, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (chamberState.phase().locksVialSlot()) {
            return;
        }
        slots.set(slot, stack);
        if (stack.getCount() > getMaxStackSize()) {
            stack.setCount(getMaxStackSize());
        }
        syncedDockState = GeneSculptorReagentCodec.resolveDockState(slots.get(0), chamberState.phase(), syncedMobId, syncedBabyVial, syncedFluidColorRgb);
        setChanged();
        if (level instanceof ServerLevel sl) {
            extractMobIdFromStack(stack).ifPresent(mobId ->
                    appendLog(sl, ChamberLogBuffer.EventType.VIAL_INSERTED, "Vial loaded: " + mobId + (isBabyVial(stack) ? " (Baby)" : "") + ".")
            );
            broadcastState(sl);
            sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        slots.clear();
    }
}

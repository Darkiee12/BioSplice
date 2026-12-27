package dev.biosplice.block;

import dev.biosplice.util.WorldAudio;
import net.minecraft.world.level.Level;
import dev.biosplice.dna.DnaEligibility;
import dev.biosplice.dna.DnaLifeStage;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.SplicedVialComponent;
import dev.biosplice.menu.CreativePodControllerMenu;
import dev.biosplice.menu.PodControllerMenu;
import dev.biosplice.morph.MorphInteractionManager;
import dev.biosplice.domain.containment.IncubationSpecies;
import dev.biosplice.morph.EggIncubationHandler;
import dev.biosplice.morph.MorphManager;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.TransformStage;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.type.SubjectName;
import dev.tocraft.walkers.api.PlayerShape;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import dev.biosplice.assembly.AssemblyLockManager;
import org.jspecify.annotations.Nullable;

public final class TransformationPodBlockEntity extends BlockEntity implements Container, MenuProvider, LockedStructureController {
    private static final Set<BlockPos> ACTIVE_FLUID_PODS = ConcurrentHashMap.newKeySet();

    private final NonNullList<ItemStack> slots = NonNullList.withSize(1, ItemStack.EMPTY);
    private LoadedVial loadedVial = LoadedVial.Empty.INSTANCE;
    private CreativeDnaChoice creativeSource = CreativeDnaChoice.Unset.INSTANCE;
    private CreativeDnaChoice creativeTarget = CreativeDnaChoice.Unset.INSTANCE;
    private MorphPhase activePhase = MorphPhase.IDLE;
    private TransformStage activeStage = TransformStage.IDLE;
    private float scaleProgress;
    private float limbsProgress;
    private float torsoProgress;
    private float headProgress;
    private float overallProgress;
    private int activeElapsedTicks;
    private int activeTotalTicks = MorphPhase.TOTAL_DURATION_TICKS;
    private String statusText = "STANDBY";
    private PodStatus status = PodStatus.STANDBY;
    private String activeSubjectName = "";
    private float activeTargetScaleRatio = 1.0f;
    private ChamberBoundsState activeChamberBounds = ChamberBoundsState.Inactive.INSTANCE;
    private float fluidFillLevel = 0.0f;
    private ValidationResult cachedChamberValidation = new ValidationResult.Invalid("NEED AIR ROOM", PodStatus.NEED_AIR_CHAMBER);
    private long cachedChamberLayoutTick = Long.MIN_VALUE;

    public static Set<BlockPos> activeFluidPods() {
        return Collections.unmodifiableSet(ACTIVE_FLUID_PODS);
    }

    public static void clearActiveFluidPods() {
        ACTIVE_FLUID_PODS.clear();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        ACTIVE_FLUID_PODS.remove(this.worldPosition);
    }

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int index) {
            return switch (index) {
                case 0 -> activePhase.ordinal();
                case 1 -> Math.min(100, (int) Math.round((activeElapsedTicks * 100.0) / Math.max(1, activeTotalTicks)));
                case 2 -> loadedPurity();
                case 3 -> isCreativeController() ? 100 : Math.round(connectedPumpRatio() * 100.0f);
                case 4 -> status.id();
                case 5 -> validateChamberDetailed().isValid() ? 1 : 0;
                case 6 -> worldPosition.getX();
                case 7 -> worldPosition.getY();
                case 8 -> worldPosition.getZ();
                default -> 0;
            };
        }

        @Override public void set(int index, int value) {}
        @Override public int getCount() { return 9; }
    };

    public TransformationPodBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.TRANSFORMATION_POD_BE, pos, state);
    }

    public boolean isCreativeController() {
        return getBlockState().getBlock() instanceof CreativePodControllerBlock;
    }

    public CreativeDnaChoice creativeSource() {
        if (this.creativeSource instanceof CreativeDnaChoice.Selected) {
            return this.creativeSource;
        }
        return this.loadedVial instanceof LoadedVial.Loaded(SplicedVialComponent vial)
                ? new CreativeDnaChoice.Selected(vial.source())
                : CreativeDnaChoice.Unset.INSTANCE;
    }

    public CreativeDnaChoice creativeTarget() {
        if (this.creativeTarget instanceof CreativeDnaChoice.Selected) {
            return this.creativeTarget;
        }
        return this.loadedVial instanceof LoadedVial.Loaded(SplicedVialComponent vial)
                ? new CreativeDnaChoice.Selected(vial.target())
                : CreativeDnaChoice.Unset.INSTANCE;
    }

    public void setCreativeSelection(CreativeDnaChoice source, CreativeDnaChoice target) {
        if (!isCreativeController() || this.activePhase != MorphPhase.IDLE) {
            return;
        }
        this.creativeSource = (source instanceof CreativeDnaChoice.Selected(DnaVialComponent s) && s.isValid())
                ? source
                : CreativeDnaChoice.Unset.INSTANCE;
        this.creativeTarget = (target instanceof CreativeDnaChoice.Selected(DnaVialComponent t) && t.isValid())
                ? target
                : CreativeDnaChoice.Unset.INSTANCE;
        if (this.creativeSource instanceof CreativeDnaChoice.Selected(DnaVialComponent src)
                && this.creativeTarget instanceof CreativeDnaChoice.Selected(DnaVialComponent dst)) {
            this.loadedVial = new LoadedVial.Loaded(new SplicedVialComponent(src, dst, 0L));
            this.statusText = "READY";
            this.status = PodStatus.READY;
        } else {
            this.loadedVial = LoadedVial.Empty.INSTANCE;
            this.statusText = "STANDBY";
            this.status = PodStatus.STANDBY;
        }
        this.slots.set(0, ItemStack.EMPTY);
        setChanged();
        if (this.level instanceof Level) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public static boolean isValidSplicedStack(ItemStack stack) {
        if (!stack.is(BioSpliceRegistries.SPLICED_DNA_VIAL)) return false;
        SplicedVialComponent comp = stack.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT);
        return comp instanceof SplicedVialComponent && comp.source().isValid() && comp.target().isValid();
    }

    private void syncFromSlot() {
        ItemStack s = slots.get(0);
        this.loadedVial = isValidSplicedStack(s)
                ? java.util.Optional.ofNullable(s.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT))
                        .<LoadedVial>map(LoadedVial.Loaded::new)
                        .orElse(LoadedVial.Empty.INSTANCE)
                : LoadedVial.Empty.INSTANCE;
        if (this.activePhase == MorphPhase.IDLE) {
            if (this.loadedVial instanceof LoadedVial.Loaded) {
                this.statusText = "READY";
                this.status = PodStatus.READY;
            } else {
                this.statusText = "STANDBY";
                this.status = PodStatus.STANDBY;
            }
        }
        setChanged();
        if (this.level instanceof Level) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    private void rebuildSlot() {
        if (this.loadedVial instanceof LoadedVial.Loaded(SplicedVialComponent vial)) {
            ItemStack s = new ItemStack(BioSpliceRegistries.SPLICED_DNA_VIAL);
            s.set(BioSpliceRegistries.SPLICED_VIAL_COMPONENT, vial);
            this.slots.set(0, s);
        } else {
            this.slots.set(0, ItemStack.EMPTY);
        }
    }

    public boolean loadVial(ItemStack stack) {
        if (this.activePhase != MorphPhase.IDLE || this.loadedVial instanceof LoadedVial.Loaded) return false;
        if (!isValidSplicedStack(stack)) return false;
        SplicedVialComponent comp = stack.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT);
        if (!(comp instanceof SplicedVialComponent)) return false;
        this.slots.set(0, stack.split(1));
        syncFromSlot();
        playPodSound(SoundEvents.PISTON_CONTRACT, 0.7f, 1.5f);
        return true;
    }

    public ItemStack ejectLastVial() {
        if (this.activePhase != MorphPhase.IDLE || this.slots.get(0).isEmpty()) return ItemStack.EMPTY;
        ItemStack out = this.slots.get(0).copy();
        this.slots.set(0, ItemStack.EMPTY);
        syncFromSlot();
        playPodSound(SoundEvents.PISTON_EXTEND, 0.6f, 1.4f);
        return out;
    }

    public void resetEggStageStatus() {
        if ("EGG STAGE".equals(this.statusText) && this.activePhase == MorphPhase.IDLE) {
            this.statusText = "STANDBY";
            this.status = PodStatus.STANDBY;
            setChanged();
            if (this.level instanceof ServerLevel sl) {
                sl.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
            }
        }
    }

    public void startFromRedstone() {
        if (!(this.level instanceof ServerLevel sl)
                || this.activePhase != MorphPhase.IDLE
                || EggIncubationHandler.isPodRunningEggSequence(sl.dimension(), this.worldPosition)
                || this.loadedVial instanceof LoadedVial.Empty) {
            return;
        }
        if (!(validateChamberDetailed() instanceof ValidationResult.Valid(ChamberLayout chamber))) {
            return;
        }
        int subjectCount = countLivingSubjectsInside(sl, chamber);
        if (subjectCount > 1) {
            failStart("MULTIPLE SUBJECTS (" + subjectCount + ")", PodStatus.MULTIPLE_SUBJECTS, 0.4f);
            return;
        }
        if (!(findChamberSubject(sl, chamber) instanceof ChamberSubject.None)) {
            startSequence(PodOperator.Automated.REDSTONE);
        }
    }

    public boolean startSequence(PodOperator operator) {
        return startSequence(operator, SubjectName.DEFAULT);
    }

    public boolean startSequence(PodOperator operator, SubjectName subjectName) {
        return startSequence(operator, subjectName, false);
    }

    public boolean startSequence(PodOperator operator, SubjectName subjectName, boolean eggStageMode) {
        if (!(this.level instanceof ServerLevel sl)) return false;
        if (EggIncubationHandler.isPodRunningEggSequence(sl.dimension(), this.worldPosition)) {
            failStart("EGG STAGE ACTIVE", PodStatus.TRANSFORMING, 0.5f);
            return false;
        }
        if (this.activePhase != MorphPhase.IDLE) {
            return switch (operator) {
                case PodOperator.PlayerOperator(ServerPlayer p) ->
                        MorphManager.tryAbort(p) || MorphManager.tryAbortAtPod(sl, this.worldPosition);
                case PodOperator.Automated _ -> MorphManager.tryAbortAtPod(sl, this.worldPosition);
            };
        }
        if (!(this.loadedVial instanceof LoadedVial.Loaded(SplicedVialComponent vial))) {
            failStart("NEED SPLICED VIAL", PodStatus.NEED_SPLICED_VIAL, 0.6f);
            return false;
        }
        if (!DnaEligibility.isBiologicalId(vial.source().mobId())
                || !DnaEligibility.isBiologicalId(vial.target().mobId())) {
            failStart("NON-BIOLOGICAL DNA", PodStatus.DNA_MISMATCH, 0.45f);
            return false;
        }
        ChamberLayout chamber;
        switch (validateChamberDetailed()) {
            case ValidationResult.Valid(ChamberLayout validLayout) -> chamber = validLayout;
            case ValidationResult.Invalid(String errorText, PodStatus errStatus) -> {
                failStart(errorText, errStatus, 0.5f);
                return false;
            }
        }
        int subjectCount = countLivingSubjectsInside(sl, chamber);
        if (subjectCount > 1) {
            failStart("MULTIPLE SUBJECTS (" + subjectCount + ")", PodStatus.MULTIPLE_SUBJECTS, 0.4f);
            return false;
        }
        ServerPlayer subject;
        switch (findChamberSubject(sl, chamber)) {
            case ChamberSubject.None _ -> {
                failStart("NO SUBJECT INSIDE", PodStatus.NO_SUBJECT_INSIDE, 0.55f);
                return false;
            }
            case ChamberSubject.MobSubject(LivingEntity mobSubject) -> {
                return startMobSequence(sl, mobSubject, chamber, vial, subjectName);
            }
            case ChamberSubject.PlayerSubject(ServerPlayer playerSubject) -> subject = playerSubject;
        }
        if (!matchesSubjectDna(subject, vial.source())) {
            failStart("DNA MISMATCH", PodStatus.DNA_MISMATCH, 0.45f);
            return false;
        }
        if (hasPlayerArmorEquipped(subject)) {
            failStart("REMOVE ARMOR", PodStatus.REMOVE_ARMOR, 0.5f);
            return false;
        }
        if (MorphInteractionManager.hasEquippedBodyArmor(subject.getUUID())) {
            if (MorphInteractionManager.hasWolfArmor(subject.getUUID())) {
                failStart("REMOVE WOLF ARMOR", PodStatus.REMOVE_WOLF_ARMOR, 0.5f);
            } else {
                failStart("REMOVE HORSE ARMOR", PodStatus.REMOVE_HORSE_ARMOR, 0.5f);
            }
            return false;
        }
        if (MorphInteractionManager.hasEquippedSaddle(subject.getUUID())) {
            failStart("REMOVE SADDLE", PodStatus.REMOVE_SADDLE, 0.5f);
            return false;
        }
        if (MorphInteractionManager.hasNonEmptySaddlebag(subject.getUUID())) {
            failStart("EMPTY SADDLEBAG", PodStatus.EMPTY_SADDLEBAG, 0.5f);
            return false;
        }
        if (MorphInteractionManager.isLeashed(subject.getUUID())
                || !subject.getPassengers().isEmpty()
                || subject.isPassenger()) {
            failStart("DISMOUNT / UNLEASH", PodStatus.DISMOUNT_UNLEASH, 0.5f);
            return false;
        }
        if (!checkChamberFitsTarget(vial.target(), chamber, new FitNoticeTarget.NotifyPlayer(subject))) {
            failStart("CHAMBER TOO SMALL", PodStatus.CHAMBER_TOO_SMALL, 0.45f);
            return false;
        }
        if (!isCreativeController()) {
            if (!(findConnectedPump(chamber.structureBlocks()) instanceof ConnectedPump.Found(BioFluidPumpBlockEntity pump))
                    || !pump.consumeWater(1)) {
                failStart("NO WATER PUMP", PodStatus.NO_WATER_PUMP, 0.7f);
                return false;
            }
        }
        if (eggStageMode) {
            java.util.Optional<IncubationSpecies> eggSpeciesOpt = IncubationSpecies.forMobId(vial.target().mobId().toString());
            if (eggSpeciesOpt.isPresent()) {
                java.util.List<BlockPos> airlocks = new java.util.ArrayList<>();
                java.util.List<BlockPos> conduits = new java.util.ArrayList<>();
                java.util.List<BlockPos> arms = new java.util.ArrayList<>();
                @Nullable BlockPos helmetPos = null;
                for (BlockPos sp : chamber.structureBlocks()) {
                    Block sb = sl.getBlockState(sp).getBlock();
                    if (sb instanceof AirlockDoorBlock) {
                        airlocks.add(sp.immutable());
                    } else if (sb instanceof StasisHelmetRigBlock && helmetPos == null) {
                        helmetPos = sp.immutable();
                    } else if (sb instanceof RestraintArmBlock || sb instanceof BioEmitterArmBlock) {
                        arms.add(sp.immutable());
                    }
                    for (Direction d : Direction.values()) {
                        BlockPos adj = sp.relative(d);
                        if (sl.getBlockState(adj).getBlock() instanceof BioPipeBlock && !conduits.contains(adj)) {
                            conduits.add(adj.immutable());
                        }
                    }
                }
                AABB bounds = chamber.interiorBounds();
                int floorY = (int) Math.floor(bounds.minY);
                BlockPos subjectPos = helmetPos != null
                        && helmetPos.getX() >= Math.floor(bounds.minX) && helmetPos.getX() < Math.ceil(bounds.maxX)
                        && helmetPos.getZ() >= Math.floor(bounds.minZ) && helmetPos.getZ() < Math.ceil(bounds.maxZ)
                        ? new BlockPos(helmetPos.getX(), floorY, helmetPos.getZ())
                        : BlockPos.containing(bounds.getCenter().x, bounds.minY, bounds.getCenter().z);
                BlockPos eggPos = subjectPos;
                int[][] offsets = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, 1}, {1, -1}, {-1, -1}};
                for (int[] off : offsets) {
                    BlockPos cand = subjectPos.offset(off[0], 0, off[1]);
                    if (cand.getX() >= Math.floor(bounds.minX) && cand.getX() < Math.ceil(bounds.maxX)
                            && cand.getZ() >= Math.floor(bounds.minZ) && cand.getZ() < Math.ceil(bounds.maxZ)
                            && sl.getBlockState(cand).canBeReplaced()
                            && !sl.getBlockState(cand.below()).isAir()) {
                        eggPos = cand.immutable();
                        break;
                    }
                }
                @Nullable BlockPos bestArm = null;
                double bestArmDist = Double.MAX_VALUE;
                for (BlockPos arm : arms) {
                    double d = arm.distSqr(eggPos);
                    if (d < bestArmDist) {
                        bestArmDist = d;
                        bestArm = arm;
                    }
                }
                EggIncubationHandler.StartResult eggRes = EggIncubationHandler.startChamberEggSequence(
                        subject,
                        eggSpeciesOpt.get(),
                        this.worldPosition,
                        airlocks,
                        conduits,
                        subjectPos,
                        eggPos,
                        helmetPos,
                        bestArm
                );
                if (eggRes instanceof EggIncubationHandler.StartResult.Started) {
                    if (!subject.isCreative()) {
                        this.slots.set(0, ItemStack.EMPTY);
                        syncFromSlot();
                    }
                    this.statusText = "EGG STAGE";
                    this.status = PodStatus.TRANSFORMING;
                    setChanged();
                    sl.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
                    return true;
                }
                if (eggRes instanceof EggIncubationHandler.StartResult.Rejected rejected) {
                    failStart(rejected.reason().toUpperCase(java.util.Locale.ROOT), PodStatus.STANDBY, 0.5f);
                    return false;
                }
            }
        }
        int effectivePurity = vial.combinedPurity(sl.getGameTime());
        boolean started = MorphManager.startPodSequence(
                subject,
                this.worldPosition,
                chamber,
                vial.source(),
                vial.target(),
                effectivePurity,
                subjectName
        );
        if (started) {
            this.activePhase = MorphPhase.LOCKING;
            this.activeElapsedTicks = 0;
            this.activeChamberBounds = new ChamberBoundsState.Active(chamber.interiorBounds());
            this.fluidFillLevel = 0.02f;
            this.statusText = "LOCKING";
            this.status = PodStatus.ENGAGING_RESTRAINTS;
            setChanged();
            sl.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
        return started;
    }

    private boolean startMobSequence(
            ServerLevel sl,
            LivingEntity mobSubject,
            ChamberLayout chamber,
            SplicedVialComponent vial,
            SubjectName subjectName
    ) {
        if (!matchesMobSubjectDna(mobSubject, vial.source())) {
            failStart("DNA MISMATCH", PodStatus.DNA_MISMATCH, 0.45f);
            return false;
        }
        if (vial.target().isHuman()) {
            failStart("MOBS CANNOT TURN HUMAN", PodStatus.DNA_MISMATCH, 0.45f);
            return false;
        }
        if ((mobSubject instanceof Mob mob && mob.isLeashed())
                || !mobSubject.getPassengers().isEmpty()
                || mobSubject.isPassenger()) {
            failStart("DISMOUNT / UNLEASH", PodStatus.DISMOUNT_UNLEASH, 0.5f);
            return false;
        }
        if (!checkChamberFitsTarget(vial.target(), chamber, FitNoticeTarget.Silent.INSTANCE)) {
            failStart("CHAMBER TOO SMALL", PodStatus.CHAMBER_TOO_SMALL, 0.45f);
            return false;
        }
        if (!isCreativeController()) {
            if (!(findConnectedPump(chamber.structureBlocks()) instanceof ConnectedPump.Found(BioFluidPumpBlockEntity pump))
                    || !pump.consumeWater(1)) {
                failStart("NO WATER PUMP", PodStatus.NO_WATER_PUMP, 0.7f);
                return false;
            }
        }
        int effectivePurity = vial.combinedPurity(sl.getGameTime());
        boolean started = MorphManager.startMobPodSequence(
                sl,
                mobSubject,
                this.worldPosition,
                chamber,
                vial.source(),
                vial.target(),
                effectivePurity,
                subjectName
        );
        if (started) {
            this.activePhase = MorphPhase.LOCKING;
            this.activeElapsedTicks = 0;
            this.activeChamberBounds = new ChamberBoundsState.Active(chamber.interiorBounds());
            this.fluidFillLevel = 0.02f;
            this.statusText = "LOCKING";
            this.status = PodStatus.ENGAGING_RESTRAINTS;
            setChanged();
            sl.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
        return started;
    }

    private boolean checkChamberFitsTarget(DnaVialComponent target, ChamberLayout chamber, FitNoticeTarget noticeTarget) {
        float reqW = 0.6f;
        float reqH = 1.8f;
        if (!target.isHuman()) {
            var opt = BuiltInRegistries.ENTITY_TYPE.getOptional(target.mobId());
            if (opt.isPresent()) {
                var dims = opt.get().getDimensions();
                float scale = target.isBaby() ? 0.5f : 1.0f;
                reqW = dims.width() * scale;
                reqH = dims.height() * scale;
            }
        }
        AABB bounds = chamber.interiorBounds();
        double availW = bounds.getXsize();
        double availH = bounds.getYsize();
        double availD = bounds.getZsize();
        boolean fits = reqW <= availW + 0.05 && reqW <= availD + 0.05 && reqH <= availH + 0.15;
        if (!fits && noticeTarget instanceof FitNoticeTarget.NotifyPlayer(ServerPlayer subject)) {
            int needW = Math.max(1, (int) Math.ceil(reqW));
            int needH = Math.max(1, (int) Math.ceil(reqH));
            subject.sendOverlayMessage(Component.literal(
                    "Chamber too small (" + (int) Math.round(availW) + "x" + (int) Math.round(availH) + "x" + (int) Math.round(availD)
                            + ") — need at least " + needW + "x" + needH + "x" + needW + " interior"));
        }
        return fits;
    }

    private void failStart(String text, PodStatus status, float pitch) {
        this.statusText = text;
        this.status = status;
        playPodSound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.75f, pitch);
        setChanged();
    }

    private static int countLivingSubjectsInside(ServerLevel level, ChamberLayout chamber) {
        return level.getEntitiesOfClass(
                LivingEntity.class,
                chamber.interiorBounds(),
                e -> e.isAlive() && !e.isSpectator() && DnaEligibility.isBiologicalSubject(e)
        ).size();
    }

    private static ChamberSubject findChamberSubject(ServerLevel level, ChamberLayout chamber) {
        List<ServerPlayer> players = level.getEntitiesOfClass(ServerPlayer.class, chamber.interiorBounds());
        if (!players.isEmpty()) {
            return new ChamberSubject.PlayerSubject(players.getFirst());
        }
        List<LivingEntity> mobs = level.getEntitiesOfClass(
                LivingEntity.class,
                chamber.interiorBounds(),
                e -> !(e instanceof Player) && e.isAlive() && DnaEligibility.isBiologicalSubject(e) && !MorphManager.isMobSubjectActive(e.getUUID())
        );
        if (!mobs.isEmpty()) {
            return new ChamberSubject.MobSubject(mobs.getFirst());
        }
        return ChamberSubject.None.INSTANCE;
    }

    private static boolean matchesMobSubjectDna(LivingEntity subject, DnaVialComponent expectedSource) {
        if (expectedSource.isHuman()) {
            return false;
        }
        Identifier currentId = EntityType.getKey(subject.getType());
        return currentId.equals(expectedSource.mobId());
    }

    private static boolean hasPlayerArmorEquipped(ServerPlayer subject) {
        return !subject.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                || !subject.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                || !subject.getItemBySlot(EquipmentSlot.LEGS).isEmpty()
                || !subject.getItemBySlot(EquipmentSlot.FEET).isEmpty();
    }

    public static boolean matchesSubjectDna(ServerPlayer subject, DnaVialComponent expectedSource) {
        LivingEntity currentShape = PlayerShape.getCurrentShape(subject);
        if (!(currentShape instanceof LivingEntity)) {
            java.util.Optional<DnaVialComponent> activeAvatar = MorphManager.activeMorphDna(subject.getUUID())
                    .filter(DnaVialComponent::isCustomAvatar);
            if (activeAvatar.isPresent()) {
                return expectedSource.isCustomAvatar()
                        && expectedSource.avatarTarget().map(t -> t.ref().canonicalKey())
                                .equals(activeAvatar.get().avatarTarget().map(t -> t.ref().canonicalKey()));
            }
            if (!expectedSource.isHuman()) {
                return false;
            }
            dev.biosplice.dna.HumanSubjectIdentityMatcher.ActiveHumanForm activeForm = resolveActiveHumanForm(subject);
            return dev.biosplice.dna.HumanSubjectIdentityMatcher.matches(activeForm, expectedSource);
        }
        if (expectedSource.isHuman() || expectedSource.isCustomAvatar()) {
            return false;
        }
        Identifier currentId = EntityType.getKey(currentShape.getType());
        return currentId.equals(expectedSource.mobId());
    }

    private static dev.biosplice.dna.HumanSubjectIdentityMatcher.ActiveHumanForm resolveActiveHumanForm(ServerPlayer subject) {
        if (dev.biosplice.identity.PlayerDisguiseManager.getDisguise(subject.getUUID()) instanceof dev.biosplice.identity.PlayerDisguiseManager.DisguiseLookup.Active(var disguise)) {
            return new dev.biosplice.dna.HumanSubjectIdentityMatcher.ActiveHumanForm.DisguisedSkin(
                    disguise.skinUrl(),
                    disguise.displayName(),
                    disguise.overrideName()
            );
        }
        java.util.Optional<DnaVialComponent> humanMorph = MorphManager.activeHumanMorphDna(subject.getUUID());
        if (humanMorph.isPresent()) {
            DnaVialComponent active = humanMorph.get();
            if (active.hasCustomSkinUrl()) {
                return new dev.biosplice.dna.HumanSubjectIdentityMatcher.ActiveHumanForm.DisguisedSkin(
                        active.customSkinUrl(),
                        active.ownerName(),
                        active.overridesPlayerName()
                );
            }
            try {
                java.util.UUID morphedUuid = java.util.UUID.fromString(active.variant().trim());
                return new dev.biosplice.dna.HumanSubjectIdentityMatcher.ActiveHumanForm.MorphedIntoPlayer(
                        morphedUuid,
                        active.ownerName()
                );
            } catch (IllegalArgumentException ignored) {
            }
        }
        return new dev.biosplice.dna.HumanSubjectIdentityMatcher.ActiveHumanForm.NaturalSelf(
                subject.getUUID(),
                subject.getGameProfile().name()
        );
    }

    public ValidationResult validateChamber() {
        ValidationResult result = validateChamberDetailed();
        if (this.level instanceof Level) {
            this.cachedChamberValidation = result;
            this.cachedChamberLayoutTick = this.level.getGameTime();
        }
        return result;
    }

    public ValidationResult validateChamberCached() {
        if (!(this.level instanceof Level)) {
            return new ValidationResult.Invalid("NEED AIR ROOM", PodStatus.NEED_AIR_CHAMBER);
        }
        if (isAssemblyLocked() && this.cachedChamberValidation instanceof ValidationResult.Valid) {
            return this.cachedChamberValidation;
        }
        long now = this.level.getGameTime();
        if (this.cachedChamberLayoutTick != Long.MIN_VALUE && now >= this.cachedChamberLayoutTick && (now - this.cachedChamberLayoutTick) < 20L) {
            return this.cachedChamberValidation;
        }
        return validateChamber();
    }

    private record ChamberBoxKey(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {}

    public ValidationResult validateChamberDetailed() {
        if (!(this.level instanceof Level lvl)) return new ValidationResult.Invalid("NEED AIR ROOM", PodStatus.NEED_AIR_CHAMBER);
        Direction facing = getBlockState().hasProperty(TransformationPodBlock.FACING)
                ? getBlockState().getValue(TransformationPodBlock.FACING)
                : Direction.SOUTH;

        ChunkSectionScanner.FastBlockReader reader = new ChunkSectionScanner.FastBlockReader(lvl);
        List<BlockPos> candidates = new ArrayList<>(18);
        candidates.add(this.worldPosition.relative(facing.getOpposite()));
        candidates.add(this.worldPosition.relative(facing.getOpposite()).above());
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                candidates.add(this.worldPosition.offset(dx, 0, dz));
                candidates.add(this.worldPosition.offset(dx, 1, dz));
            }
        }

        ValidationResult.Invalid bestError = new ValidationResult.Invalid("NEED AIR ROOM", PodStatus.NEED_AIR_CHAMBER);
        Set<BlockPos> triedSeeds = new HashSet<>(24);
        Set<ChamberBoxKey> triedBoxes = new HashSet<>(8);
        for (BlockPos seed : candidates) {
            if (!triedSeeds.add(seed) || !isInteriorSeed(reader, seed)) continue;
            ValidationResult attempt = validateFromSeed(reader, seed, triedBoxes);
            switch (attempt) {
                case ValidationResult.Valid valid -> {
                    return valid;
                }
                case ValidationResult.Invalid invalid -> {
                    if (invalid.status().id() > bestError.status().id()) {
                        bestError = invalid;
                    }
                }
            }
        }
        return bestError;
    }

    private boolean isForeignExclusive(Block block, BlockPos pos) {
        return this.level instanceof ServerLevel sl
                && !AssemblyLockManager.isSharedShellBlock(block)
                && AssemblyLockManager.isOwnedExclusivelyByOther(sl, pos, this.worldPosition);
    }

    private boolean isInteriorSeed(ChunkSectionScanner.FastBlockReader reader, BlockPos pos) {
        BlockState st = reader.getBlockState(pos);
        if (st.isAir()) return true;
        Block b = st.getBlock();
        return b instanceof RestraintArmBlock || b instanceof StasisHelmetRigBlock;
    }

    private boolean canExpandInterior(ChunkSectionScanner.FastBlockReader reader, int x, int y, int z, Direction dir) {
        BlockState st = reader.getBlockState(x, y, z);
        if (st.isAir()) return true;
        Block b = st.getBlock();
        if (b instanceof RestraintArmBlock || b instanceof StasisHelmetRigBlock) {
            Block beyond = reader.getBlockState(x + dir.getStepX(), y + dir.getStepY(), z + dir.getStepZ()).getBlock();
            return isSolidShellBlock(beyond);
        }
        return false;
    }

    private static boolean isSolidShellBlock(Block b) {
        return b instanceof LabCasingBlock
                || b instanceof ContainmentGlassBlock
                || b instanceof ContainmentGlassCubeBlock
                || b instanceof AirlockDoorBlock
                || b instanceof TransformationPodBlock
                || b instanceof LabMonitorBlock
                || b instanceof LabCameraBlock
                || b instanceof BioPipeBlock
                || b instanceof BioFluidPumpBlock;
    }

    private ValidationResult validateFromSeed(
            ChunkSectionScanner.FastBlockReader reader,
            BlockPos seed,
            Set<ChamberBoxKey> triedBoxes
    ) {
        if (!(this.level instanceof Level)) {
            return new ValidationResult.Invalid("NEED AIR ROOM", PodStatus.NEED_AIR_CHAMBER);
        }
        int sx = seed.getX(), sy = seed.getY(), sz = seed.getZ();
        int minX = sx, maxX = sx;
        int minY = sy, maxY = sy;
        int minZ = sz, maxZ = sz;

        while (minX > sx - 32 && canExpandInterior(reader, minX - 1, sy, sz, Direction.WEST)) minX--;
        while (maxX < sx + 32 && canExpandInterior(reader, maxX + 1, sy, sz, Direction.EAST)) maxX++;
        while (minZ > sz - 32 && canExpandInterior(reader, sx, sy, minZ - 1, Direction.NORTH)) minZ--;
        while (maxZ < sz + 32 && canExpandInterior(reader, sx, sy, maxZ + 1, Direction.SOUTH)) maxZ++;
        while (minY > sy - 32 && canExpandInterior(reader, sx, minY - 1, sz, Direction.DOWN)) minY--;
        while (maxY < sy + 32 && canExpandInterior(reader, sx, maxY + 1, sz, Direction.UP)) maxY++;

        int innerW = maxX - minX + 1;
        int innerH = maxY - minY + 1;
        int innerD = maxZ - minZ + 1;
        if (innerW < 1 || innerD < 1 || innerH < 2) return new ValidationResult.Invalid("NEED AIR ROOM", PodStatus.NEED_AIR_CHAMBER);
        if (innerW > 32 || innerD > 32 || innerH > 32) return new ValidationResult.Invalid("CHAMBER TOO BIG", PodStatus.CHAMBER_TOO_LARGE);

        if (!triedBoxes.add(new ChamberBoxKey(minX, minY, minZ, maxX, maxY, maxZ))) {
            return new ValidationResult.Invalid("NEED AIR ROOM", PodStatus.NEED_AIR_CHAMBER);
        }

        int wx = this.worldPosition.getX();
        int wy = this.worldPosition.getY();
        int wz = this.worldPosition.getZ();
        boolean ctrlInOuter = wx >= minX - 1 && wx <= maxX + 1 && wy >= minY - 1 && wy <= maxY + 1 && wz >= minZ - 1 && wz <= maxZ + 1;
        boolean ctrlInInner = wx >= minX && wx <= maxX && wy >= minY && wy <= maxY && wz >= minZ && wz <= maxZ;
        if (!ctrlInOuter || ctrlInInner) {
            return new ValidationResult.Invalid("Wall Gap Detected", PodStatus.WALL_GAP_DETECTED);
        }

        Set<BlockPos> structure = new HashSet<>();
        List<BlockPos> doors = new ArrayList<>();
        List<BlockPos> arms = new ArrayList<>();
        HelmetMount helmetMount = HelmetMount.Missing.INSTANCE;

        var lockedOpt = this.lockedManifest();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (int x = minX - 1; x <= maxX + 1; x++) {
            boolean inX = x >= minX && x <= maxX;
            for (int y = minY - 1; y <= maxY + 1; y++) {
                boolean inXY = inX && y >= minY && y <= maxY;
                for (int z = minZ - 1; z <= maxZ + 1; z++) {
                    boolean inside = inXY && z >= minZ && z <= maxZ;
                    BlockState st = reader.getBlockState(x, y, z);
                    if (inside) {
                        if (st.isAir()) {
                            continue;
                        }
                        Block b = st.getBlock();
                        if (b instanceof RestraintArmBlock || b instanceof StasisHelmetRigBlock) {
                            cursor.set(x, y, z);
                            boolean allowedMember = !isForeignExclusive(b, cursor)
                                    && (lockedOpt.isEmpty() || lockedOpt.get().contains(cursor));
                            if (allowedMember) {
                                BlockPos imm = cursor.immutable();
                                if (b instanceof RestraintArmBlock) {
                                    arms.add(imm);
                                } else {
                                    helmetMount = new HelmetMount.Placed(imm);
                                }
                                structure.add(imm);
                            }
                        } else {
                            return new ValidationResult.Invalid("Need Air Chamber", PodStatus.NEED_AIR_CHAMBER);
                        }
                    } else {
                        Block b = st.getBlock();
                        if (!isValidChamberBlock(b)) return new ValidationResult.Invalid("Wall Gap Detected", PodStatus.WALL_GAP_DETECTED);
                        BlockPos imm = new BlockPos(x, y, z);
                        structure.add(imm);
                        if (b instanceof AirlockDoorBlock || b instanceof RestraintArmBlock || b instanceof StasisHelmetRigBlock) {
                            boolean allowedMember = !isForeignExclusive(b, imm)
                                    && (lockedOpt.isEmpty() || lockedOpt.get().contains(imm));
                            if (allowedMember) {
                                if (b instanceof AirlockDoorBlock) doors.add(imm);
                                if (b instanceof RestraintArmBlock) arms.add(imm);
                                if (b instanceof StasisHelmetRigBlock) helmetMount = new HelmetMount.Placed(imm);
                            }
                        }
                    }
                }
            }
        }
        boolean hasHelmet = helmetMount instanceof HelmetMount.Placed;
        int hwErr = validateHardwareCounts(doors.size(), arms.size(), hasHelmet);
        if (hwErr != 0) {
            PodStatus errStatus = PodStatus.fromId(hwErr);
            return new ValidationResult.Invalid(errStatus.displayText(), errStatus);
        }
        if (!(helmetMount instanceof HelmetMount.Placed(BlockPos helmetPos))) {
            return new ValidationResult.Invalid("NEED HELMET RIG", PodStatus.NEED_HELMET_RIG);
        }
        Vec3 center = new Vec3((minX + maxX + 1) / 2.0, minY, (minZ + maxZ + 1) / 2.0);
        AABB bounds = new AABB(minX, minY, minZ, maxX + 1.0, maxY + 1.0, maxZ + 1.0);
        return new ValidationResult.Valid(new ChamberLayout(center, bounds, structure, doors, arms, helmetPos));
    }

    private static boolean isValidChamberBlock(Block b) {
        return isSolidShellBlock(b)
                || b instanceof RestraintArmBlock
                || b instanceof StasisHelmetRigBlock;
    }

    public ConnectedPump findConnectedPump(Set<BlockPos> seeds) {
        if (!(this.level instanceof Level)) return ConnectedPump.Absent.INSTANCE;
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        Set<BlockPos> origins = new HashSet<>(seeds);
        origins.add(this.worldPosition);
        visited.addAll(origins);
        for (BlockPos origin : origins) {
            for (Direction dir : Direction.values()) {
                BlockPos next = origin.relative(dir);
                if (!visited.add(next)) continue;
                BlockEntity be = this.level.getBlockEntity(next);
                if (be instanceof BioFluidPumpBlockEntity pump) return new ConnectedPump.Found(pump);
                if (isPipeConduit(this.level.getBlockState(next).getBlock())) {
                    queue.add(next);
                }
            }
        }
        int steps = 0;
        while (!queue.isEmpty() && steps < 1024) {
            BlockPos cur = queue.poll();
            steps++;
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (!visited.add(next)) continue;
                BlockEntity be = this.level.getBlockEntity(next);
                if (be instanceof BioFluidPumpBlockEntity pump) return new ConnectedPump.Found(pump);
                if (isPipeConduit(this.level.getBlockState(next).getBlock())) {
                    queue.add(next);
                }
            }
        }
        return ConnectedPump.Absent.INSTANCE;
    }

    private static boolean isPipeConduit(Block b) {
        return b instanceof BioPipeBlock
                || b instanceof LabCasingBlock
                || b instanceof ContainmentGlassBlock
                || b instanceof ContainmentGlassCubeBlock
                || b instanceof LabMonitorBlock
                || b instanceof LabCameraBlock
                || b instanceof BioIntakePortBlock
                || b instanceof TransformationPodBlock
                || b instanceof RestraintArmBlock
                || b instanceof StasisHelmetRigBlock;
    }

    public float connectedPumpRatio() {
        Set<BlockPos> seeds = validateChamber() instanceof ValidationResult.Valid(ChamberLayout layout)
                ? layout.structureBlocks()
                : Set.of(this.worldPosition);
        return switch (findConnectedPump(seeds)) {
            case ConnectedPump.Found(BioFluidPumpBlockEntity pump) -> pump.fillRatio();
            case ConnectedPump.Absent _ -> 0.0f;
        };
    }

    public static int validateHardwareCounts(int doorCount, int armCount, boolean hasHelmetRig) {
        return ChamberRules.validateHardwareCounts(doorCount, armCount, hasHelmetRig);
    }

    public void updateRuntimeState(MorphPhase phase, int elapsedTicks, int totalTicks) {
        TransformStage fallbackStage = switch (phase) {
            case LOCKING -> TransformStage.LOCKING;
            case INJECTING -> TransformStage.SCALE;
            case PARTIAL_MORPH -> TransformStage.LIMBS;
            case NEURAL_LOCK -> TransformStage.HEAD;
            case STABILIZING -> TransformStage.FINALIZE;
            default -> TransformStage.IDLE;
        };
        float overall = Math.max(0.0f, Math.min(1.0f, elapsedTicks / (float) Math.max(1, totalTicks)));
        updateRuntimeState(phase, fallbackStage, overall, overall, overall, overall, overall, elapsedTicks, totalTicks);
    }

    public void updateRuntimeState(
            MorphPhase phase,
            TransformStage stage,
            float scaleP,
            float limbsP,
            float torsoP,
            float headP,
            float overallP,
            int elapsedTicks,
            int totalTicks
    ) {
        updateRuntimeState(
                phase, stage, scaleP, limbsP, torsoP, headP, overallP,
                elapsedTicks, totalTicks, this.activeSubjectName, this.activeTargetScaleRatio
        );
    }

    public void updateRuntimeState(
            MorphPhase phase,
            TransformStage stage,
            float scaleP,
            float limbsP,
            float torsoP,
            float headP,
            float overallP,
            int elapsedTicks,
            int totalTicks,
            String subjectName,
            float targetScaleRatio
    ) {
        MorphPhase prev = this.activePhase;
        TransformStage prevStage = this.activeStage;
        String prevSubject = this.activeSubjectName;
        this.activePhase = phase;
        this.activeStage = stage;
        this.scaleProgress = Math.max(0.0f, Math.min(1.0f, scaleP));
        this.limbsProgress = Math.max(0.0f, Math.min(1.0f, limbsP));
        this.torsoProgress = Math.max(0.0f, Math.min(1.0f, torsoP));
        this.headProgress = Math.max(0.0f, Math.min(1.0f, headP));
        this.overallProgress = Math.max(0.0f, Math.min(1.0f, overallP));
        this.activeElapsedTicks = elapsedTicks;
        this.activeTotalTicks = Math.max(1, totalTicks);
        if (!subjectName.isBlank()) {
            this.activeSubjectName = subjectName.trim();
        }
        if (targetScaleRatio > 0.01f) {
            this.activeTargetScaleRatio = targetScaleRatio;
        }
        if (this.activeChamberBounds instanceof ChamberBoundsState.Inactive && phase != MorphPhase.IDLE && phase != MorphPhase.FAILED) {
            if (validateChamber() instanceof ValidationResult.Valid(ChamberLayout layout)) {
                this.activeChamberBounds = new ChamberBoundsState.Active(layout.interiorBounds());
            }
        }
        this.fluidFillLevel = computeFluidFill(phase, elapsedTicks, this.activeTotalTicks);
        if (phase == MorphPhase.IDLE || phase == MorphPhase.FAILED) {
            this.activeChamberBounds = ChamberBoundsState.Inactive.INSTANCE;
            this.fluidFillLevel = 0.0f;
            this.activeStage = TransformStage.IDLE;
            this.scaleProgress = 0.0f;
            this.limbsProgress = 0.0f;
            this.torsoProgress = 0.0f;
            this.headProgress = 0.0f;
            this.overallProgress = 0.0f;
            this.activeSubjectName = "";
            this.activeTargetScaleRatio = 1.0f;
            ACTIVE_FLUID_PODS.remove(this.worldPosition);
        }
        if (phase == MorphPhase.IDLE) {
            boolean ready = this.loadedVial instanceof LoadedVial.Loaded;
            this.statusText = ready ? "READY" : "STANDBY";
            this.status = ready ? PodStatus.READY : PodStatus.STANDBY;
        } else {
            this.statusText = this.activeStage == TransformStage.SCALE
                    ? this.activeStage.formatDisplayLabel(this.activeSubjectName, this.activeTargetScaleRatio)
                    : (this.activeStage != TransformStage.IDLE
                    ? this.activeStage.displayLabel()
                    : phase.name().replace('_', ' '));
            this.status = switch (phase) {
                case LOCKING -> PodStatus.ENGAGING_RESTRAINTS;
                case INJECTING -> PodStatus.INJECTING;
                case PARTIAL_MORPH -> PodStatus.TRANSFORMING;
                case NEURAL_LOCK -> PodStatus.NEURAL_REMAP;
                case STABILIZING -> PodStatus.STABILIZING;
                default -> PodStatus.STANDBY;
            };
        }
        setChanged();
        if (this.level instanceof Level && (prev != phase || prevStage != this.activeStage || !prevSubject.equals(this.activeSubjectName) || ((phase == MorphPhase.LOCKING || phase == MorphPhase.STABILIZING) && elapsedTicks % 4 == 0))) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    private static float computeFluidFill(MorphPhase phase, int elapsedTicks, int totalTicks) {
        return switch (phase) {
            case LOCKING -> Math.max(0.02f, Math.min(1.0f, elapsedTicks / (float) Math.max(1, MorphPhase.lockingEnd(totalTicks))));
            case INJECTING, PARTIAL_MORPH, NEURAL_LOCK -> 1.0f;
            case STABILIZING -> {
                int start = MorphPhase.neuralEnd(totalTicks);
                float frac = (elapsedTicks - start) / (float) Math.max(1, totalTicks - start);
                yield Math.max(0.0f, Math.min(1.0f, 1.0f - frac));
            }
            default -> 0.0f;
        };
    }

    public void consumeVialsAndReset() {
        boolean creative = isCreativeController();
        if (!creative) {
            Set<BlockPos> seeds = validateChamber() instanceof ValidationResult.Valid(ChamberLayout layout)
                    ? layout.structureBlocks()
                    : Set.of(this.worldPosition);
            if (findConnectedPurifier(seeds) instanceof ConnectedPurifier.Found(VialPurifierBlockEntity purifier)) {
                purifier.acceptDirtyVial(1);
            }
            this.loadedVial = LoadedVial.Empty.INSTANCE;
            this.slots.set(0, ItemStack.EMPTY);
        }
        this.activePhase = MorphPhase.IDLE;
        this.activeStage = TransformStage.IDLE;
        this.scaleProgress = 0.0f;
        this.limbsProgress = 0.0f;
        this.torsoProgress = 0.0f;
        this.headProgress = 0.0f;
        this.overallProgress = 0.0f;
        this.activeElapsedTicks = 0;
        this.activeTotalTicks = MorphPhase.TOTAL_DURATION_TICKS;
        this.activeChamberBounds = ChamberBoundsState.Inactive.INSTANCE;
        this.fluidFillLevel = 0.0f;
        ACTIVE_FLUID_PODS.remove(this.worldPosition);
        boolean ready = creative && this.loadedVial instanceof LoadedVial.Loaded;
        this.statusText = ready ? "READY" : "STANDBY";
        this.status = ready ? PodStatus.READY : PodStatus.STANDBY;
        this.activeSubjectName = "";
        this.activeTargetScaleRatio = 1.0f;
        setChanged();
        if (this.level instanceof Level) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    private ConnectedPurifier findConnectedPurifier(Set<BlockPos> seeds) {
        if (!(this.level instanceof Level)) return ConnectedPurifier.Absent.INSTANCE;
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>(seeds);
        visited.add(this.worldPosition);
        for (BlockPos origin : new HashSet<>(visited)) {
            for (Direction dir : Direction.values()) {
                BlockPos next = origin.relative(dir);
                if (!visited.add(next)) continue;
                BlockEntity be = this.level.getBlockEntity(next);
                if (be instanceof VialPurifierBlockEntity purifier) return new ConnectedPurifier.Found(purifier);
                if (isPipeConduit(this.level.getBlockState(next).getBlock())) {
                    queue.add(next);
                }
            }
        }
        int steps = 0;
        while (!queue.isEmpty() && steps < 256) {
            BlockPos cur = queue.poll();
            steps++;
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (!visited.add(next)) continue;
                BlockEntity be = this.level.getBlockEntity(next);
                if (be instanceof VialPurifierBlockEntity purifier) return new ConnectedPurifier.Found(purifier);
                if (isPipeConduit(this.level.getBlockState(next).getBlock())) {
                    queue.add(next);
                }
            }
        }
        return ConnectedPurifier.Absent.INSTANCE;
    }

    public String sourceLabel() {
        return switch (this.loadedVial) {
            case LoadedVial.Empty _ -> "EMPTY";
            case LoadedVial.Loaded(SplicedVialComponent vial) -> vial.source().displayLabel().toUpperCase();
        };
    }

    public String targetLabel() {
        return switch (this.loadedVial) {
            case LoadedVial.Empty _ -> "EMPTY";
            case LoadedVial.Loaded(SplicedVialComponent vial) -> vial.target().displayLabel().toUpperCase();
        };
    }

    public String statusText() { return statusText; }
    public int activeElapsedTicks() { return activeElapsedTicks; }

    public int loadedPurity() {
        return switch (this.loadedVial) {
            case LoadedVial.Empty _ -> 0;
            case LoadedVial.Loaded(SplicedVialComponent vial) -> !(this.level instanceof Level)
                    ? Math.min(vial.source().purity(), vial.target().purity())
                    : vial.combinedPurity(this.level.getGameTime());
        };
    }

    public boolean hasVial() { return this.loadedVial instanceof LoadedVial.Loaded; }
    public LoadedVial loadedVial() { return this.loadedVial; }
    public boolean isRunning() { return activePhase != MorphPhase.IDLE; }
    public MorphPhase activePhase() { return activePhase; }
    public TransformStage activeStage() { return activeStage; }
    public float scaleProgress() { return scaleProgress; }
    public float limbsProgress() { return limbsProgress; }
    public float torsoProgress() { return torsoProgress; }
    public float headProgress() { return headProgress; }
    public float overallProgress() { return overallProgress; }
    public float fluidFillLevel() { return fluidFillLevel; }
    public ChamberBoundsState activeChamberBounds() { return activeChamberBounds; }
    public String activeSubjectName() { return activeSubjectName; }
    public float activeTargetScaleRatio() { return activeTargetScaleRatio; }
    public boolean isLimblessTarget() {
        return this.loadedVial instanceof LoadedVial.Loaded(SplicedVialComponent vial)
                && dev.biosplice.morph.MorphProportionMath.isLimblessSpecies(vial.target().mobId().getPath());
    }

    public sealed interface LoadedVial permits LoadedVial.Empty, LoadedVial.Loaded {
        enum Empty implements LoadedVial {
            INSTANCE
        }

        record Loaded(SplicedVialComponent vial) implements LoadedVial {
        }
    }

    public sealed interface CreativeDnaChoice permits CreativeDnaChoice.Unset, CreativeDnaChoice.Selected {
        enum Unset implements CreativeDnaChoice {
            INSTANCE
        }

        record Selected(DnaVialComponent dna) implements CreativeDnaChoice {
        }

        static CreativeDnaChoice fromOptional(java.util.Optional<DnaVialComponent> opt) {
            return opt.filter(DnaVialComponent::isValid)
                    .<CreativeDnaChoice>map(Selected::new)
                    .orElse(Unset.INSTANCE);
        }
    }

    public sealed interface ChamberBoundsState permits ChamberBoundsState.Inactive, ChamberBoundsState.Active {
        enum Inactive implements ChamberBoundsState {
            INSTANCE
        }

        record Active(AABB bounds) implements ChamberBoundsState {
        }
    }

    public sealed interface ConnectedPump permits ConnectedPump.Absent, ConnectedPump.Found {
        enum Absent implements ConnectedPump {
            INSTANCE
        }

        record Found(BioFluidPumpBlockEntity pump) implements ConnectedPump {
        }
    }

    private sealed interface ConnectedPurifier permits ConnectedPurifier.Absent, ConnectedPurifier.Found {
        enum Absent implements ConnectedPurifier {
            INSTANCE
        }

        record Found(VialPurifierBlockEntity purifier) implements ConnectedPurifier {
        }
    }

    private sealed interface ChamberSubject permits ChamberSubject.None, ChamberSubject.PlayerSubject, ChamberSubject.MobSubject {
        enum None implements ChamberSubject {
            INSTANCE
        }

        record PlayerSubject(ServerPlayer player) implements ChamberSubject {
        }

        record MobSubject(LivingEntity mob) implements ChamberSubject {
        }
    }

    private sealed interface HelmetMount permits HelmetMount.Missing, HelmetMount.Placed {
        enum Missing implements HelmetMount {
            INSTANCE
        }

        record Placed(BlockPos pos) implements HelmetMount {
        }
    }

    private sealed interface FitNoticeTarget permits FitNoticeTarget.Silent, FitNoticeTarget.NotifyPlayer {
        enum Silent implements FitNoticeTarget {
            INSTANCE
        }

        record NotifyPlayer(ServerPlayer player) implements FitNoticeTarget {
        }
    }

    public sealed interface PodOperator permits PodOperator.PlayerOperator, PodOperator.Automated {
        record PlayerOperator(ServerPlayer player) implements PodOperator {
        }

        enum Automated implements PodOperator {
            DRONE,
            REDSTONE
        }
    }

    public record ChamberLayout(Vec3 center, AABB interiorBounds, Set<BlockPos> structureBlocks, List<BlockPos> doorBlocks, List<BlockPos> restraintArms, BlockPos helmetRigPos) {}

    public sealed interface ValidationResult permits ValidationResult.Valid, ValidationResult.Invalid {
        record Valid(ChamberLayout layout) implements ValidationResult {
        }

        record Invalid(String errorText, PodStatus status) implements ValidationResult {
        }

        default boolean isValid() {
            return this instanceof Valid;
        }
    }

    @Override public Component getDisplayName() { return Component.literal(isCreativeController() ? "Creative Pod Controller" : "BioSplice Pod Controller"); }
    @Override public @Nullable AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        if (isCreativeController()) {
            return new CreativePodControllerMenu(id, inv, this, this.data);
        }
        rebuildSlot();
        return new PodControllerMenu(id, inv, this, this.data);
    }
    @Override public int getContainerSize() { return 1; }
    @Override public boolean isEmpty() { return slots.get(0).isEmpty(); }
    @Override public ItemStack getItem(int slot) { return slots.get(slot); }
    @Override public ItemStack removeItem(int slot, int amount) { if (activePhase != MorphPhase.IDLE) return ItemStack.EMPTY; ItemStack o = ContainerHelper.removeItem(slots, slot, amount); if (!o.isEmpty()) syncFromSlot(); return o; }
    @Override public ItemStack removeItemNoUpdate(int slot) { if (activePhase != MorphPhase.IDLE) return ItemStack.EMPTY; ItemStack o = ContainerHelper.takeItem(slots, slot); syncFromSlot(); return o; }
    @Override public void setItem(int slot, ItemStack stack) { if (activePhase != MorphPhase.IDLE) return; slots.set(slot, stack); syncFromSlot(); }
    @Override public boolean stillValid(Player player) { return player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) <= 64.0; }
    @Override public void clearContent() { slots.clear(); syncFromSlot(); }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof ServerLevel sl) {
            MorphManager.onPodRemoved(sl, pos);
            EggIncubationHandler.onPodRemoved(sl, pos);
        }
        if (this.level instanceof Level) {
            Containers.dropContents(this.level, pos, this);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        ContainerHelper.saveAllItems(output, slots);
        output.putBoolean("has_spliced", this.loadedVial instanceof LoadedVial.Loaded);
        output.putString("status_text", statusText);
        output.putInt("status_code", status.id());
        output.putString("subject_name", activeSubjectName);
        output.putFloat("target_scale_ratio", activeTargetScaleRatio);
        output.putInt("active_phase", activePhase.ordinal());
        output.putFloat("fluid_fill", fluidFillLevel);
        if (this.activeChamberBounds instanceof ChamberBoundsState.Active(AABB bounds) && fluidFillLevel > 0.005f) {
            output.putBoolean("has_bounds", true);
            output.putDouble("b_min_x", bounds.minX);
            output.putDouble("b_min_y", bounds.minY);
            output.putDouble("b_min_z", bounds.minZ);
            output.putDouble("b_max_x", bounds.maxX);
            output.putDouble("b_max_y", bounds.maxY);
            output.putDouble("b_max_z", bounds.maxZ);
        } else {
            output.putBoolean("has_bounds", false);
        }
        if (this.loadedVial instanceof LoadedVial.Loaded(SplicedVialComponent vial)) {
            saveDna(output, "src_", vial.source());
            saveDna(output, "dst_", vial.target());
        }
        output.putBoolean("has_csrc", this.creativeSource instanceof CreativeDnaChoice.Selected);
        if (this.creativeSource instanceof CreativeDnaChoice.Selected(DnaVialComponent csrc)) {
            saveDna(output, "csrc_", csrc);
        }
        output.putBoolean("has_cdst", this.creativeTarget instanceof CreativeDnaChoice.Selected);
        if (this.creativeTarget instanceof CreativeDnaChoice.Selected(DnaVialComponent cdst)) {
            saveDna(output, "cdst_", cdst);
        }
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.slots.clear();
        ContainerHelper.loadAllItems(input, this.slots);
        this.statusText = input.getStringOr("status_text", "STANDBY");
        this.status = PodStatus.fromId(input.getIntOr("status_code", PodStatus.STANDBY.id()));
        this.activeSubjectName = input.getStringOr("subject_name", "");
        this.activeTargetScaleRatio = input.getFloatOr("target_scale_ratio", 1.0f);
        int phaseOrd = input.getIntOr("active_phase", 0);
        MorphPhase[] phases = MorphPhase.values();
        this.activePhase = (phaseOrd >= 0 && phaseOrd < phases.length) ? phases[phaseOrd] : MorphPhase.IDLE;
        this.fluidFillLevel = input.getFloatOr("fluid_fill", 0.0f);
        if (input.getBooleanOr("has_bounds", false) && this.fluidFillLevel > 0.005f) {
            this.activeChamberBounds = new ChamberBoundsState.Active(new AABB(
                    input.getDoubleOr("b_min_x", 0.0),
                    input.getDoubleOr("b_min_y", 0.0),
                    input.getDoubleOr("b_min_z", 0.0),
                    input.getDoubleOr("b_max_x", 0.0),
                    input.getDoubleOr("b_max_y", 0.0),
                    input.getDoubleOr("b_max_z", 0.0)
            ));
            ACTIVE_FLUID_PODS.add(this.worldPosition.immutable());
        } else {
            this.activeChamberBounds = ChamberBoundsState.Inactive.INSTANCE;
            ACTIVE_FLUID_PODS.remove(this.worldPosition);
        }
        ItemStack loadedSlot = this.slots.get(0);
        if (!loadedSlot.isEmpty()
                && isValidSplicedStack(loadedSlot)
                && loadedSlot.get(BioSpliceRegistries.SPLICED_VIAL_COMPONENT) instanceof SplicedVialComponent slotComp) {
            this.loadedVial = new LoadedVial.Loaded(slotComp);
        } else if (input.getBooleanOr("has_spliced", false)
                && loadDna(input, "src_") instanceof CreativeDnaChoice.Selected(DnaVialComponent s)
                && loadDna(input, "dst_") instanceof CreativeDnaChoice.Selected(DnaVialComponent d)) {
            this.loadedVial = new LoadedVial.Loaded(new SplicedVialComponent(s, d));
        } else {
            this.loadedVial = LoadedVial.Empty.INSTANCE;
        }
        boolean isClientSync = this.level instanceof Level && this.level.isClientSide();
        if (!isClientSync && this.activePhase != MorphPhase.IDLE && !MorphManager.isPodActive(this.worldPosition)) {
            this.activePhase = MorphPhase.IDLE;
            this.activeStage = TransformStage.IDLE;
            this.fluidFillLevel = 0.0f;
            this.activeChamberBounds = ChamberBoundsState.Inactive.INSTANCE;
            ACTIVE_FLUID_PODS.remove(this.worldPosition);
            boolean ready = this.loadedVial instanceof LoadedVial.Loaded;
            this.statusText = ready ? "READY" : "STANDBY";
            this.status = ready ? PodStatus.READY : PodStatus.STANDBY;
        }
        this.creativeSource = input.getBooleanOr("has_csrc", false) ? loadDna(input, "csrc_") : CreativeDnaChoice.Unset.INSTANCE;
        this.creativeTarget = input.getBooleanOr("has_cdst", false) ? loadDna(input, "cdst_") : CreativeDnaChoice.Unset.INSTANCE;
        if (this.loadedVial instanceof LoadedVial.Loaded(SplicedVialComponent vial)) {
            if (this.creativeSource instanceof CreativeDnaChoice.Unset && isCreativeController()) {
                this.creativeSource = new CreativeDnaChoice.Selected(vial.source());
            }
            if (this.creativeTarget instanceof CreativeDnaChoice.Unset && isCreativeController()) {
                this.creativeTarget = new CreativeDnaChoice.Selected(vial.target());
            }
            if (!isCreativeController() && this.slots.get(0).isEmpty()) {
                rebuildSlot();
            }
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    private static void saveDna(ValueOutput out, String p, DnaVialComponent c) {
        out.putString(p + "mob", c.mobId().toString());
        out.putDouble(p + "units", c.sampleUnits());
        out.putInt(p + "purity", c.purity());
        out.putString(p + "var", c.variant());
        out.putString(p + "owner", c.ownerName());
        out.putString(p + "stage", c.stage().getSerializedName());
        out.putLong(p + "tick", c.extractedAtTick());
        CompoundTag extra = c.extraData();
        out.putString(p + "ex_props", extra.getStringOr("pokemon_props", ""));
        out.putString(p + "ex_species", extra.getStringOr("species_id", ""));
        out.putString(p + "ex_display", extra.getStringOr("display_name", ""));
        if (c.avatarTarget().isPresent()) {
            dev.biosplice.dna.AvatarTarget av = c.avatarTarget().get();
            out.putString(p + "av_key", av.ref().canonicalKey());
            out.putString(p + "av_src", av.ref().sourceKind().name());
            out.putString(p + "av_hash", av.ref().contentHash().toHex());
            out.putString(p + "av_lbl", av.ref().displayLabel());
            out.putFloat(p + "av_scale", av.requestedScale().value());
            out.putString(p + "av_pol", av.presentationPolicy().name());
        }
    }

    private static CreativeDnaChoice loadDna(ValueInput in, String p) {
        String raw = in.getStringOr(p + "mob", "");
        if (raw.isEmpty()) return CreativeDnaChoice.Unset.INSTANCE;
        if (!(Identifier.tryParse(raw) instanceof Identifier mob) || mob.getPath().isEmpty()) return CreativeDnaChoice.Unset.INSTANCE;
        CompoundTag extra = new CompoundTag();
        String exProps = in.getStringOr(p + "ex_props", "");
        String exSpecies = in.getStringOr(p + "ex_species", "");
        String exDisplay = in.getStringOr(p + "ex_display", "");
        if (!exProps.isEmpty()) extra.putString("pokemon_props", exProps);
        if (!exSpecies.isEmpty()) extra.putString("species_id", exSpecies);
        if (!exDisplay.isEmpty()) extra.putString("display_name", exDisplay);
        java.util.Optional<dev.biosplice.dna.AvatarTarget> avatarTarget = java.util.Optional.empty();
        if (DnaVialComponent.AVATAR_DNA_ID.equals(mob)) {
            String avKey = in.getStringOr(p + "av_key", "");
            String avSrc = in.getStringOr(p + "av_src", "");
            String avHash = in.getStringOr(p + "av_hash", "");
            String avLbl = in.getStringOr(p + "av_lbl", "");
            float avScale = in.getFloatOr(p + "av_scale", 1.0f);
            String avPol = in.getStringOr(p + "av_pol", "");
            if (avKey.isBlank() || avSrc.isBlank() || avHash.isBlank()) {
                return CreativeDnaChoice.Unset.INSTANCE;
            }
            try {
                dev.biosplice.domain.avatar.AvatarSourceKind srcKind = dev.biosplice.domain.avatar.AvatarSourceKind.valueOf(avSrc);
                dev.biosplice.domain.avatar.AvatarContentHash hash = dev.biosplice.domain.avatar.AvatarContentHash.parseHex(avHash);
                dev.biosplice.domain.avatar.ScaleRatio scale = dev.biosplice.domain.avatar.ScaleRatio.clamp(avScale);
                dev.biosplice.domain.target.MorphTarget.AvatarPresentationPolicy pol = avPol.isBlank()
                        ? dev.biosplice.domain.target.MorphTarget.AvatarPresentationPolicy.STRICT_HASH_MATCH
                        : dev.biosplice.domain.target.MorphTarget.AvatarPresentationPolicy.valueOf(avPol);
                dev.biosplice.domain.avatar.AvatarRef ref = new dev.biosplice.domain.avatar.AvatarRef(avKey, srcKind, hash, avLbl.isBlank() ? avKey : avLbl);
                avatarTarget = java.util.Optional.of(new dev.biosplice.dna.AvatarTarget(ref, scale, pol));
            } catch (IllegalArgumentException ignored) {
                return CreativeDnaChoice.Unset.INSTANCE;
            }
        }
        DnaVialComponent comp = new DnaVialComponent(
                mob,
                in.getDoubleOr(p + "units", 0.0),
                in.getIntOr(p + "purity", 0),
                in.getStringOr(p + "var", ""),
                DnaLifeStage.parseOrAdult(in.getStringOr(p + "stage", DnaLifeStage.ADULT.getSerializedName())),
                in.getLongOr(p + "tick", 0L),
                in.getStringOr(p + "owner", ""),
                extra,
                avatarTarget
        );
        return comp.isValid() ? new CreativeDnaChoice.Selected(comp) : CreativeDnaChoice.Unset.INSTANCE;
    }

    @Override
    public AssemblyKind assemblyKind() {
        return AssemblyKind.TRANSFORMATION_POD;
    }

    @Override
    public BlockPos structureControllerPos() {
        return this.worldPosition;
    }

    @Override
    public void onAssemblyUnlocked(ServerLevel level) {
        this.cachedChamberLayoutTick = Long.MIN_VALUE;
    }

    @Override
    public UnlockCheck checkCanUnlock(ServerLevel level) {
        if (this.isRunning()) {
            return new UnlockCheck.Blocked("Cannot unlock pod while transformation is active");
        }
        return new UnlockCheck.Allowed();
    }

    @Override
    public LockValidation validateForLock(ServerLevel level) {
        return switch (validateChamberDetailed()) {
            case ValidationResult.Invalid(String errorText, _) -> new LockValidation.Invalid(errorText);
            case ValidationResult.Valid(ChamberLayout layout) -> {
                Set<BlockPos> exclusive = new HashSet<>();
                Set<BlockPos> shell = new HashSet<>();
                exclusive.add(this.worldPosition.immutable());
                for (BlockPos member : layout.structureBlocks()) {
                    Block b = level.getBlockState(member).getBlock();
                    if (AssemblyLockManager.isSharedShellBlock(b)) {
                        shell.add(member.immutable());
                    } else {
                        exclusive.add(member.immutable());
                    }
                }
                yield new LockValidation.Ready(exclusive, shell);
            }
        };
    }

    private void playPodSound(net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
        if (this.level instanceof Level) {
            WorldAudio.play(this.level, this.worldPosition, sound, SoundSource.BLOCKS, volume, pitch);
        }
    }
}

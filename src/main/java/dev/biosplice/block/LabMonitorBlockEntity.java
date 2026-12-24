package dev.biosplice.block;

import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import dev.biosplice.assembly.AssemblyLockManager;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.SplicedVialComponent;
import dev.biosplice.morph.EggIncubationHandler;
import dev.biosplice.morph.LabMonitorTelemetry;
import dev.biosplice.morph.TransformStage;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;

public class LabMonitorBlockEntity extends BlockEntity {
    public enum LinkMode {
        NONE,
        ARM,
        HELMET,
        POD,
        BIOLINK,
        ANALYZER,
        TRAIT;

        public boolean supportsAssemblyCameras() {
            return switch (this) {
                case ARM, HELMET, POD, BIOLINK, TRAIT -> true;
                case ANALYZER, NONE -> false;
            };
        }

        public static LinkMode parse(String raw) {
            if (raw.isBlank()) {
                return NONE;
            }
            for (LinkMode mode : values()) {
                if (mode.name().equals(raw)) {
                    return mode;
                }
            }
            return NONE;
        }
    }

    private String mode = "NONE";
    private String leftLabel = "EMPTY";
    private String rightLabel = "EMPTY";
    private String statusLine = "LINK MACHINE";
    private String detailLine = "";
    private String subDetailLine = "";
    private String trafficLight = LabMonitorTelemetry.TrafficLight.GREEN.name();
    private String stageName = TransformStage.IDLE.name();
    private int primaryPercent;
    private int secondaryPercent;
    private int fluidPercent;
    private int scalePercent;
    private int limbsPercent;
    private int torsoPercent;
    private int headPercent;
    private String sourceMobId = "";
    private String sourceVariant = "";
    private boolean sourceIsBaby;
    private String targetMobId = "";
    private String targetVariant = "";
    private boolean targetIsBaby;
    private boolean podRunning;
    private long linkedTraitPos;
    private boolean hasLinkedTraitPos;
    private sealed interface CachedBlockLink permits CachedBlockLink.Unlinked, CachedBlockLink.At {
        enum Unlinked implements CachedBlockLink { INSTANCE }
        record At(BlockPos pos) implements CachedBlockLink {}
    }

    private sealed interface AdjacentBlock permits AdjacentBlock.None, AdjacentBlock.At {
        enum None implements AdjacentBlock { INSTANCE }
        record At(BlockPos pos) implements AdjacentBlock {}
    }

    private sealed interface PodLookup permits PodLookup.None, PodLookup.Found {
        enum None implements PodLookup { INSTANCE }
        record Found(TransformationPodBlockEntity pod) implements PodLookup {}
    }

    public sealed interface MachineLookup permits MachineLookup.None, MachineLookup.Pod, MachineLookup.Reconfigurator, MachineLookup.Analyzer, MachineLookup.TraitController {
        enum None implements MachineLookup { INSTANCE }
        record Pod(TransformationPodBlockEntity pod) implements MachineLookup {}
        record Reconfigurator(DnaReconfiguratorBlockEntity reconfigurator) implements MachineLookup {}
        record Analyzer(DnaAnalyzerBlockEntity analyzer) implements MachineLookup {}
        record TraitController(GeneSculptorBlockEntity traitController) implements MachineLookup {}

        static MachineLookup classify(@Nullable BlockEntity be) {
            if (be instanceof TransformationPodBlockEntity pod) {
                return new Pod(pod);
            }
            if (be instanceof DnaReconfiguratorBlockEntity reconfig) {
                return new Reconfigurator(reconfig);
            }
            if (be instanceof DnaAnalyzerBlockEntity analyzer) {
                return new Analyzer(analyzer);
            }
            if (be instanceof GeneSculptorBlockEntity sculptor) {
                return new TraitController(sculptor);
            }
            return None.INSTANCE;
        }
    }

    private CachedBlockLink cachedLinkedPod = CachedBlockLink.Unlinked.INSTANCE;
    private long lastPodScanTick = Long.MIN_VALUE;
    private CachedBlockLink cachedLinkedMachine = CachedBlockLink.Unlinked.INSTANCE;
    private long lastMachineScanTick = Long.MIN_VALUE;

    public LabMonitorBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.LAB_MONITOR_BE, pos, state);
    }

    public void serverTick() {
        if (!(this.level instanceof Level)) {
            return;
        }
        long interval = this.podRunning ? 10L : 20L;
        if (this.level.getGameTime() % interval != 0L) {
            return;
        }
        refreshNow();
    }

    public void refreshNow() {
        if (!(this.level instanceof Level)) {
            return;
        }
        String nextMode = "NONE";
        String nextLeft = "EMPTY";
        String nextRight = "EMPTY";
        String nextStatus = "LINK MACHINE";
        String nextDetail = "";
        String nextSubDetail = "";
        String nextTrafficLight = LabMonitorTelemetry.TrafficLight.GREEN.name();
        String nextStage = TransformStage.IDLE.name();
        int nextPrimary = 0;
        int nextSecondary = 0;
        int nextFluid = 0;
        int nextScale = 0;
        int nextLimbs = 0;
        int nextTorso = 0;
        int nextHead = 0;
        String nextSourceMobId = "";
        String nextSourceVariant = "";
        boolean nextSourceBaby = false;
        String nextTargetMobId = "";
        String nextTargetVariant = "";
        boolean nextTargetBaby = false;
        boolean nextRunning = false;

        AdjacentBlock adjacentArm = findAdjacentBlock(RestraintArmBlock.class);
        AdjacentBlock adjacentHelmet = adjacentArm instanceof AdjacentBlock.None
                ? findAdjacentBlock(StasisHelmetRigBlock.class)
                : AdjacentBlock.None.INSTANCE;
        if (adjacentArm instanceof AdjacentBlock.At(BlockPos adjacentArmPos)) {
            nextMode = "ARM";
            if (findLinkedPodFrom(adjacentArmPos) instanceof PodLookup.Found(TransformationPodBlockEntity pod)) {
                LabMonitorTelemetry.ArmRole role = pod.validateChamberCached() instanceof TransformationPodBlockEntity.ValidationResult.Valid(var layout)
                        ? LabMonitorTelemetry.classifyArmRole(
                                adjacentArmPos,
                                layout.restraintArms(),
                                layout.center(),
                                pod.isLimblessTarget(),
                                pod.activeStage(),
                                pod.limbsProgress()
                        )
                        : LabMonitorTelemetry.ArmRole.STANDBY;
                LabMonitorTelemetry.MonitorReadout readout = LabMonitorTelemetry.evaluateArmTelemetry(
                        pod.activePhase(),
                        pod.activeStage(),
                        pod.limbsProgress(),
                        pod.torsoProgress(),
                        pod.overallProgress(),
                        pod.isLimblessTarget(),
                        role,
                        pod.activeSubjectName(),
                        pod.targetLabel()
                );
                nextTrafficLight = readout.light().name();
                nextStatus = readout.headline();
                nextDetail = readout.detailLine();
                nextSubDetail = readout.subDetailLine();
                nextPrimary = readout.progressPercent();
                nextRunning = pod.isRunning();
                nextStage = pod.activeStage().name();
                nextLeft = pod.activeSubjectName().isBlank() ? pod.sourceLabel() : pod.activeSubjectName();
                nextRight = pod.targetLabel();
            } else {
                nextTrafficLight = LabMonitorTelemetry.TrafficLight.GREEN.name();
                nextStatus = "AVAILABLE";
                nextDetail = "Arm not linked to pod";
                nextSubDetail = "Standby";
            }
        } else if (adjacentHelmet instanceof AdjacentBlock.At(BlockPos adjacentHelmetPos)) {
            nextMode = "HELMET";
            if (findLinkedPodFrom(adjacentHelmetPos) instanceof PodLookup.Found(TransformationPodBlockEntity pod)) {
                LabMonitorTelemetry.MonitorReadout readout = LabMonitorTelemetry.evaluateHelmetTelemetry(
                        pod.activePhase(),
                        pod.activeStage(),
                        pod.headProgress(),
                        pod.overallProgress(),
                        pod.activeSubjectName(),
                        pod.targetLabel()
                );
                nextTrafficLight = readout.light().name();
                nextStatus = readout.headline();
                nextDetail = readout.detailLine();
                nextSubDetail = readout.subDetailLine();
                nextPrimary = readout.progressPercent();
                nextRunning = pod.isRunning();
                nextStage = pod.activeStage().name();
                nextLeft = pod.activeSubjectName().isBlank() ? pod.sourceLabel() : pod.activeSubjectName();
                nextRight = pod.targetLabel();
            } else {
                nextTrafficLight = LabMonitorTelemetry.TrafficLight.GREEN.name();
                nextStatus = "AVAILABLE";
                nextDetail = "Helmet not linked to pod";
                nextSubDetail = "Standby";
            }
        } else {
            MachineLookup linked = findLinkedMachine();
            if (linked instanceof MachineLookup.Pod(TransformationPodBlockEntity pod)) {
                nextMode = "POD";
                Optional<EggIncubationHandler.IncubationSnapshot> eggOpt = this.level instanceof ServerLevel slEgg
                        ? EggIncubationHandler.activeSnapshotForPod(slEgg.dimension(), pod.getBlockPos())
                        : Optional.empty();
                if (eggOpt.isPresent()) {
                    EggIncubationHandler.IncubationSnapshot snap = eggOpt.get();
                    nextLeft = snap.playerName();
                    nextRight = snap.species().name().replace('_', ' ');
                    nextStatus = "EGG " + snap.phaseName();
                    nextStage = snap.species().name();
                    nextRunning = true;
                    nextPrimary = snap.percent();
                    nextSecondary = snap.heatPercent();
                    nextFluid = Math.round(pod.connectedPumpRatio() * 100.0f);
                } else {
                nextLeft = pod.sourceLabel();
                nextRight = pod.targetLabel();
                nextStatus = pod.statusText();
                nextStage = pod.activeStage().name();
                nextRunning = pod.isRunning();
                nextPrimary = Math.min(100, Math.round(pod.overallProgress() * 100.0f));
                nextSecondary = pod.loadedPurity();
                nextFluid = Math.round(pod.connectedPumpRatio() * 100.0f);
                nextScale = Math.min(100, Math.round(pod.scaleProgress() * 100.0f));
                nextLimbs = Math.min(100, Math.round(pod.limbsProgress() * 100.0f));
                nextTorso = Math.min(100, Math.round(pod.torsoProgress() * 100.0f));
                nextHead = Math.min(100, Math.round(pod.headProgress() * 100.0f));
                if (pod.loadedVial() instanceof TransformationPodBlockEntity.LoadedVial.Loaded(SplicedVialComponent vial)) {
                    DnaVialComponent src = vial.source();
                    DnaVialComponent dst = vial.target();
                    nextSourceMobId = src.mobId().toString();
                    nextSourceVariant = src.variant();
                    nextSourceBaby = src.isBaby();
                    nextTargetMobId = dst.mobId().toString();
                    nextTargetVariant = dst.variant();
                    nextTargetBaby = dst.isBaby();
                }
                }
            } else if (linked instanceof MachineLookup.TraitController(GeneSculptorBlockEntity sculptor)) {
                GeneSculptorBlockEntity.TelemetrySnapshot snap = sculptor.telemetrySnapshot();
                nextMode = "TRAIT";
                nextLeft = snap.subjectName().isEmpty() ? "Trait Chamber" : snap.subjectName();
                nextRight = snap.operationSummary();
                nextStatus = snap.phaseName();
                nextStage = snap.locked() ? "LOCKED" : "UNLOCKED";
                nextRunning = snap.progressPercent() > 0;
                nextPrimary = snap.progressPercent();
                nextSecondary = snap.chamberValid() ? 100 : 0;
                if (!this.hasLinkedTraitPos || this.linkedTraitPos != sculptor.getBlockPos().asLong()) {
                    this.hasLinkedTraitPos = true;
                    this.linkedTraitPos = sculptor.getBlockPos().asLong();
                    setChanged();
                    if (this.level != null) {
                        this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
                    }
                }
            } else if (linked instanceof MachineLookup.Reconfigurator(DnaReconfiguratorBlockEntity reconfig)) {
                nextMode = "BIOLINK";
                nextLeft = "GLOBAL DNA";
                nextRight = reconfig.assemblyStatus().isValid() ? "ONLINE" : "OFFLINE";
                nextStatus = reconfig.isSynthesizing() ? "TRITURATING" : reconfig.assemblyStatus().displayText();
                nextPrimary = reconfig.reconstructionPercent();
                nextSecondary = reconfig.triturationPercent();
                nextFluid = 0;
            } else if (linked instanceof MachineLookup.Analyzer(DnaAnalyzerBlockEntity analyzer)) {
                nextMode = "ANALYZER";
                nextLeft = analyzer.targetMobName().toUpperCase();
                nextRight = analyzer.currentStage().getSerializedName().replace('_', ' ');
                nextStatus = analyzer.isProcessing() ? "SEQUENCING" : (analyzer.hasVial() ? "READY" : "NO VIAL");
                nextPrimary = analyzer.currentPurity();
                nextSecondary = analyzer.progressPercent();
                nextFluid = 0;
            }
        }

        boolean changed = !nextMode.equals(mode)
                || !nextLeft.equals(leftLabel)
                || !nextRight.equals(rightLabel)
                || !nextStatus.equals(statusLine)
                || !nextDetail.equals(detailLine)
                || !nextSubDetail.equals(subDetailLine)
                || !nextTrafficLight.equals(trafficLight)
                || !nextStage.equals(stageName)
                || nextPrimary != primaryPercent
                || nextSecondary != secondaryPercent
                || nextFluid != fluidPercent
                || nextScale != scalePercent
                || nextLimbs != limbsPercent
                || nextTorso != torsoPercent
                || nextHead != headPercent
                || !nextSourceMobId.equals(sourceMobId)
                || !nextSourceVariant.equals(sourceVariant)
                || nextSourceBaby != sourceIsBaby
                || !nextTargetMobId.equals(targetMobId)
                || !nextTargetVariant.equals(targetVariant)
                || nextTargetBaby != targetIsBaby
                || nextRunning != podRunning;

        if (changed) {
            this.mode = nextMode;
            this.leftLabel = nextLeft;
            this.rightLabel = nextRight;
            this.statusLine = nextStatus;
            this.detailLine = nextDetail;
            this.subDetailLine = nextSubDetail;
            this.trafficLight = nextTrafficLight;
            this.stageName = nextStage;
            this.primaryPercent = nextPrimary;
            this.secondaryPercent = nextSecondary;
            this.fluidPercent = nextFluid;
            this.scalePercent = nextScale;
            this.limbsPercent = nextLimbs;
            this.torsoPercent = nextTorso;
            this.headPercent = nextHead;
            this.sourceMobId = nextSourceMobId;
            this.sourceVariant = nextSourceVariant;
            this.sourceIsBaby = nextSourceBaby;
            this.targetMobId = nextTargetMobId;
            this.targetVariant = nextTargetVariant;
            this.targetIsBaby = nextTargetBaby;
            this.podRunning = nextRunning;
            setChanged();
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public List<LabCameraMath.CameraEntry> discoverNearbyCameras() {
        if (!(this.level instanceof Level)) {
            return List.of();
        }
        refreshNow();
        if (!linkMode().supportsAssemblyCameras()) {
            return List.of();
        }
        if (this.level instanceof ServerLevel sl) {
            Optional<LockedStructureController.LockedStructureManifest> manifestOpt =
                    LockedStructureController.findOwningManifest(sl, this.worldPosition);
            if (manifestOpt.isPresent()) {
                List<BlockPos> camPositions = manifestOpt.get().findBlocks(sl, LabCameraBlock.class);
                List<LabCameraMath.CameraEntry> scoped = new ArrayList<>();
                for (BlockPos camPos : camPositions) {
                    if (scoped.size() >= LabCameraMath.MAX_MONITOR_CAMERAS) {
                        break;
                    }
                    BlockState st = sl.getBlockState(camPos);
                    if (st.getBlock() instanceof LabCameraBlock && st.hasProperty(LabCameraBlock.FACING)) {
                        scoped.add(new LabCameraMath.CameraEntry(camPos, st.getValue(LabCameraBlock.FACING), scoped.size() + 1));
                    }
                }
                return List.copyOf(scoped);
            }
        }
        net.minecraft.world.level.Level lvl = this.level;
        if (!(lvl instanceof Level)) return List.of();
        return LabCameraMath.discoverConnectedCameras(
                this.worldPosition,
                LabCameraMath.DEFAULT_DISCOVERY_RADIUS,
                LabCameraMath.MAX_MONITOR_CAMERAS,
                LabCameraMath.MAX_ASSEMBLY_SCAN_BLOCKS,
                pos -> {
                    if (!lvl.isLoaded(pos)) {
                        return false;
                    }
                    return isCameraAssemblyBlock(lvl.getBlockState(pos).getBlock());
                },
                pos -> {
                    if (!lvl.isLoaded(pos)) {
                        return LabCameraMath.CameraFacing.Absent.INSTANCE;
                    }
                    BlockState st = lvl.getBlockState(pos);
                    if (st.getBlock() instanceof LabCameraBlock && st.hasProperty(LabCameraBlock.FACING)) {
                        return new LabCameraMath.CameraFacing.Mounted(st.getValue(LabCameraBlock.FACING));
                    }
                    return LabCameraMath.CameraFacing.Absent.INSTANCE;
                }
        );
    }

    private static boolean isCameraAssemblyBlock(net.minecraft.world.level.block.Block b) {
        return b instanceof BioPipeBlock
                || b instanceof LabCasingBlock
                || b instanceof LabCameraBlock
                || b instanceof BioLinkRouterBlock
                || b instanceof ContainmentGlassBlock
                || b instanceof ContainmentGlassCubeBlock
                || b instanceof CloneVatGlassProxyBlock
                || b instanceof AirlockDoorBlock
                || b instanceof TransformationPodBlock
                || b instanceof GeneSculptorBlock
                || b instanceof BioFluidPumpBlock
                || b instanceof RestraintArmBlock
                || b instanceof StasisHelmetRigBlock
                || b instanceof LabMonitorBlock
                || b instanceof BioIntakePortBlock
                || b instanceof CloneVatIntakeBlock
                || b instanceof CloneVatControllerBlock
                || b instanceof PerfusionTubingBlock
                || b instanceof PerfusionReservoirBlock
                || b instanceof DnaReconfiguratorBlock
                || b instanceof DissolutionBoothCoreBlock
                || b instanceof BioConveyorControllerBlock
                || b instanceof BioConveyorBeltBlock
                || b instanceof BioFusionControllerBlock
                || b instanceof DroneStationCoreBlock
                || b instanceof DroneSupplyBayBlock;
    }

    private AdjacentBlock findAdjacentBlock(Class<?> blockClass) {
        if (!(this.level instanceof Level)) {
            return AdjacentBlock.None.INSTANCE;
        }
        for (Direction dir : Direction.values()) {
            BlockPos next = this.worldPosition.relative(dir);
            if (blockClass.isInstance(this.level.getBlockState(next).getBlock())) {
                return new AdjacentBlock.At(next);
            }
        }
        return AdjacentBlock.None.INSTANCE;
    }

    private PodLookup findLinkedPodFrom(BlockPos origin) {
        if (!(this.level instanceof Level)) {
            return PodLookup.None.INSTANCE;
        }
        if (this.level instanceof ServerLevel sl) {
            Optional<TransformationPodBlockEntity> ownedSelf =
                    LockedStructureController.findOwningController(sl, this.worldPosition, TransformationPodBlockEntity.class);
            if (ownedSelf.isPresent()) {
                TransformationPodBlockEntity pod = ownedSelf.get();
                this.cachedLinkedPod = new CachedBlockLink.At(pod.getBlockPos().immutable());
                return pod.ownsBlock(origin) ? new PodLookup.Found(pod) : PodLookup.None.INSTANCE;
            }
            Optional<TransformationPodBlockEntity> ownedOrigin =
                    LockedStructureController.findOwningController(sl, origin, TransformationPodBlockEntity.class);
            if (ownedOrigin.isPresent()) {
                TransformationPodBlockEntity pod = ownedOrigin.get();
                this.cachedLinkedPod = new CachedBlockLink.At(pod.getBlockPos().immutable());
                return new PodLookup.Found(pod);
            }
        }
        long now = this.level.getGameTime();
        if (this.cachedLinkedPod instanceof CachedBlockLink.At(BlockPos cachedPos) && this.level.isLoaded(cachedPos)) {
            if (this.level.getBlockEntity(cachedPos) instanceof TransformationPodBlockEntity cachedPod) {
                return new PodLookup.Found(cachedPod);
            }
            this.cachedLinkedPod = CachedBlockLink.Unlinked.INSTANCE;
        }
        if (this.lastPodScanTick != Long.MIN_VALUE && now >= this.lastPodScanTick && (now - this.lastPodScanTick) < 60L) {
            return PodLookup.None.INSTANCE;
        }
        this.lastPodScanTick = now;
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(origin);
        visited.add(origin);
        visited.add(this.worldPosition);
        int steps = 0;
        while (!queue.isEmpty() && steps < 192) {
            BlockPos cur = queue.poll();
            steps++;
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (!visited.add(next)) {
                    continue;
                }
                if (this.level instanceof ServerLevel sl && AssemblyLockManager.isProtected(sl, next)) {
                    continue;
                }
                BlockEntity be = this.level.getBlockEntity(next);
                if (be instanceof TransformationPodBlockEntity pod) {
                    this.cachedLinkedPod = new CachedBlockLink.At(next.immutable());
                    return new PodLookup.Found(pod);
                }
                BlockState st = this.level.getBlockState(next);
                if (st.getBlock() instanceof BioPipeBlock
                        || st.getBlock() instanceof LabCasingBlock
                        || st.getBlock() instanceof LabCameraBlock
                        || st.getBlock() instanceof BioLinkRouterBlock
                        || st.getBlock() instanceof ContainmentGlassBlock
                        || st.getBlock() instanceof ContainmentGlassCubeBlock
                        || st.getBlock() instanceof RestraintArmBlock
                        || st.getBlock() instanceof StasisHelmetRigBlock
                        || st.getBlock() instanceof LabMonitorBlock
                        || st.getBlock() instanceof BioIntakePortBlock) {
                    queue.add(next);
                }
            }
        }
        return PodLookup.None.INSTANCE;
    }

    public MachineLookup findLinkedMachine() {
        if (!(this.level instanceof Level)) {
            return MachineLookup.None.INSTANCE;
        }
        if (this.level instanceof ServerLevel sl) {
            Optional<LockedStructureController> owned =
                    LockedStructureController.findOwningController(sl, this.worldPosition);
            if (owned.isPresent()) {
                BlockEntity ownerBe = (BlockEntity) owned.get();
                MachineLookup match = MachineLookup.classify(ownerBe);
                if (!(match instanceof MachineLookup.None)) {
                    this.cachedLinkedMachine = new CachedBlockLink.At(ownerBe.getBlockPos().immutable());
                }
                return match;
            }
        }
        long now = this.level.getGameTime();
        if (this.cachedLinkedMachine instanceof CachedBlockLink.At(BlockPos cachedPos) && this.level.isLoaded(cachedPos)) {
            MachineLookup match = MachineLookup.classify(this.level.getBlockEntity(cachedPos));
            if (!(match instanceof MachineLookup.None)) {
                return match;
            }
            this.cachedLinkedMachine = CachedBlockLink.Unlinked.INSTANCE;
        }
        if (this.lastMachineScanTick != Long.MIN_VALUE && now >= this.lastMachineScanTick && (now - this.lastMachineScanTick) < 60L) {
            return MachineLookup.None.INSTANCE;
        }
        this.lastMachineScanTick = now;
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(this.worldPosition);
        visited.add(this.worldPosition);
        int steps = 0;
        while (!queue.isEmpty() && steps < 192) {
            BlockPos cur = queue.poll();
            steps++;
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (!visited.add(next)) {
                    continue;
                }
                if (this.level instanceof ServerLevel sl && AssemblyLockManager.isProtected(sl, next)) {
                    continue;
                }
                MachineLookup match = MachineLookup.classify(this.level.getBlockEntity(next));
                if (!(match instanceof MachineLookup.None)) {
                    this.cachedLinkedMachine = new CachedBlockLink.At(next.immutable());
                    return match;
                }
                BlockState st = this.level.getBlockState(next);
                if (st.getBlock() instanceof BioPipeBlock
                        || st.getBlock() instanceof LabCasingBlock
                        || st.getBlock() instanceof LabCameraBlock
                        || st.getBlock() instanceof BioLinkRouterBlock
                        || st.getBlock() instanceof ContainmentGlassBlock
                        || st.getBlock() instanceof ContainmentGlassCubeBlock
                        || st.getBlock() instanceof AirlockDoorBlock
                        || st.getBlock() instanceof RestraintArmBlock
                        || st.getBlock() instanceof StasisHelmetRigBlock
                        || st.getBlock() instanceof CloneVatIntakeBlock
                        || st.getBlock() instanceof DroneSupplyBayBlock
                        || st.getBlock() instanceof GeneSculptorBlock
                        || st.getBlock() instanceof LabMonitorBlock) {
                    queue.add(next);
                }
            }
        }
        return MachineLookup.None.INSTANCE;
    }

    public String mode() { return mode; }
    public LinkMode linkMode() { return LinkMode.parse(mode); }
    public String leftLabel() { return leftLabel; }
    public String rightLabel() { return rightLabel; }
    public String statusLine() { return statusLine; }
    public String detailLine() { return detailLine; }
    public String subDetailLine() { return subDetailLine; }
    public LabMonitorTelemetry.TrafficLight trafficLight() { return LabMonitorTelemetry.TrafficLight.parseOrGreen(trafficLight); }
    public String stageName() { return stageName; }
    public int primaryPercent() { return primaryPercent; }
    public int secondaryPercent() { return secondaryPercent; }
    public int fluidPercent() { return fluidPercent; }
    public int scalePercent() { return scalePercent; }
    public int limbsPercent() { return limbsPercent; }
    public int torsoPercent() { return torsoPercent; }
    public int headPercent() { return headPercent; }
    public String sourceMobId() { return sourceMobId; }
    public String sourceVariant() { return sourceVariant; }
    public boolean sourceIsBaby() { return sourceIsBaby; }
    public String targetMobId() { return targetMobId; }
    public String targetVariant() { return targetVariant; }
    public boolean targetIsBaby() { return targetIsBaby; }
    public boolean isPodRunning() { return podRunning; }
    public Optional<BlockPos> linkedTraitPos() { return hasLinkedTraitPos ? Optional.of(BlockPos.of(linkedTraitPos)) : Optional.empty(); }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putString("mode", mode);
        output.putString("left", leftLabel);
        output.putString("right", rightLabel);
        output.putString("status", statusLine);
        output.putString("detail", detailLine);
        output.putString("sub_detail", subDetailLine);
        output.putString("traffic_light", trafficLight);
        output.putString("stage", stageName);
        output.putInt("p1", primaryPercent);
        output.putInt("p2", secondaryPercent);
        output.putInt("fl", fluidPercent);
        output.putInt("sc", scalePercent);
        output.putInt("lm", limbsPercent);
        output.putInt("tr", torsoPercent);
        output.putInt("hd", headPercent);
        output.putString("src_id", sourceMobId);
        output.putString("src_var", sourceVariant);
        output.putBoolean("src_baby", sourceIsBaby);
        output.putString("dst_id", targetMobId);
        output.putString("dst_var", targetVariant);
        output.putBoolean("dst_baby", targetIsBaby);
        output.putBoolean("running", podRunning);
        output.putBoolean("has_trait_pos", hasLinkedTraitPos);
        output.putLong("trait_pos", linkedTraitPos);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.mode = input.getStringOr("mode", "NONE");
        this.leftLabel = input.getStringOr("left", "EMPTY");
        this.rightLabel = input.getStringOr("right", "EMPTY");
        this.statusLine = input.getStringOr("status", "LINK MACHINE");
        this.detailLine = input.getStringOr("detail", "");
        this.subDetailLine = input.getStringOr("sub_detail", "");
        this.trafficLight = input.getStringOr("traffic_light", LabMonitorTelemetry.TrafficLight.GREEN.name());
        this.stageName = input.getStringOr("stage", TransformStage.IDLE.name());
        this.primaryPercent = input.getIntOr("p1", 0);
        this.secondaryPercent = input.getIntOr("p2", 0);
        this.fluidPercent = input.getIntOr("fl", 0);
        this.scalePercent = input.getIntOr("sc", 0);
        this.limbsPercent = input.getIntOr("lm", 0);
        this.torsoPercent = input.getIntOr("tr", 0);
        this.headPercent = input.getIntOr("hd", 0);
        this.sourceMobId = input.getStringOr("src_id", "");
        this.sourceVariant = input.getStringOr("src_var", "");
        this.sourceIsBaby = input.getBooleanOr("src_baby", false);
        this.targetMobId = input.getStringOr("dst_id", "");
        this.targetVariant = input.getStringOr("dst_var", "");
        this.targetIsBaby = input.getBooleanOr("dst_baby", false);
        this.podRunning = input.getBooleanOr("running", false);
        this.hasLinkedTraitPos = input.getBooleanOr("has_trait_pos", false);
        this.linkedTraitPos = input.getLongOr("trait_pos", 0L);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}

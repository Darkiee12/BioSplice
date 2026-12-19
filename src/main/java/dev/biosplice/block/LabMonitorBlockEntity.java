package dev.biosplice.block;

import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.SplicedVialComponent;
import dev.biosplice.morph.TransformStage;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;

public class LabMonitorBlockEntity extends BlockEntity {
    private String mode = "NONE";
    private String leftLabel = "EMPTY";
    private String rightLabel = "EMPTY";
    private String statusLine = "LINK MACHINE";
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

    public LabMonitorBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.LAB_MONITOR_BE, pos, state);
    }

    public void serverTick() {
        if (this.level == null || this.level.getGameTime() % 10 != 0) {
            return;
        }
        refreshNow();
    }

    public void refreshNow() {
        if (this.level == null) {
            return;
        }
        String nextMode = "NONE";
        String nextLeft = "EMPTY";
        String nextRight = "EMPTY";
        String nextStatus = "LINK MACHINE";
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

        BlockEntity linked = findLinkedMachine();
        if (linked instanceof TransformationPodBlockEntity pod) {
            nextMode = "POD";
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
            SplicedVialComponent vial = pod.splicedVial();
            if (vial != null) {
                DnaVialComponent src = vial.source();
                DnaVialComponent dst = vial.target();
                nextSourceMobId = src.mobId().toString();
                nextSourceVariant = src.variant();
                nextSourceBaby = src.isBaby();
                nextTargetMobId = dst.mobId().toString();
                nextTargetVariant = dst.variant();
                nextTargetBaby = dst.isBaby();
            }
        } else if (linked instanceof DnaReconfiguratorBlockEntity reconfig) {
            nextMode = "BIOLINK";
            nextLeft = "GLOBAL DNA";
            nextRight = reconfig.assemblyStatus() == GlobalBioLinkValidator.STATUS_VALID ? "ONLINE" : "OFFLINE";
            nextStatus = reconfig.isSynthesizing() ? "TRITURATING" : GlobalBioLinkValidator.statusTextForCode(reconfig.assemblyStatus());
            nextPrimary = reconfig.reconstructionPercent();
            nextSecondary = reconfig.triturationPercent();
            nextFluid = 0;
        } else if (linked instanceof DnaAnalyzerBlockEntity analyzer) {
            nextMode = "ANALYZER";
            nextLeft = analyzer.targetMobName().toUpperCase();
            nextRight = analyzer.currentStage().replace('_', ' ');
            nextStatus = analyzer.isProcessing() ? "SEQUENCING" : (analyzer.hasVial() ? "READY" : "NO VIAL");
            nextPrimary = analyzer.currentPurity();
            nextSecondary = analyzer.progressPercent();
            nextFluid = 0;
        }

        boolean changed = !nextMode.equals(mode)
                || !nextLeft.equals(leftLabel)
                || !nextRight.equals(rightLabel)
                || !nextStatus.equals(statusLine)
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
        if (this.level == null) {
            return List.of();
        }
        return LabCameraMath.discoverCameras(
                this.worldPosition,
                LabCameraMath.DEFAULT_DISCOVERY_RADIUS,
                LabCameraMath.MAX_MONITOR_CAMERAS,
                pos -> {
                    if (!this.level.isLoaded(pos)) {
                        return null;
                    }
                    BlockState st = this.level.getBlockState(pos);
                    if (st.getBlock() instanceof LabCameraBlock && st.hasProperty(LabCameraBlock.FACING)) {
                        return st.getValue(LabCameraBlock.FACING);
                    }
                    return null;
                }
        );
    }

    public DnaReconfiguratorBlockEntity findLinkedReconfigurator() {
        BlockEntity linked = findLinkedMachine();
        return linked instanceof DnaReconfiguratorBlockEntity reconfig ? reconfig : null;
    }

    private BlockEntity findLinkedMachine() {
        if (this.level == null) {
            return null;
        }
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(this.worldPosition);
        visited.add(this.worldPosition);
        int steps = 0;
        while (!queue.isEmpty() && steps < 48) {
            BlockPos cur = queue.poll();
            steps++;
            for (Direction dir : Direction.values()) {
                BlockPos next = cur.relative(dir);
                if (!visited.add(next)) {
                    continue;
                }
                BlockEntity be = this.level.getBlockEntity(next);
                if (be instanceof DnaReconfiguratorBlockEntity || be instanceof TransformationPodBlockEntity || be instanceof DnaAnalyzerBlockEntity) {
                    return be;
                }
                BlockState st = this.level.getBlockState(next);
                if (st.getBlock() instanceof BioPipeBlock
                        || st.getBlock() instanceof LabCasingBlock
                        || st.getBlock() instanceof LabCameraBlock
                        || st.getBlock() instanceof BioLinkRouterBlock
                        || st.getBlock() instanceof ContainmentGlassBlock
                        || st.getBlock() instanceof ContainmentGlassCubeBlock) {
                    queue.add(next);
                }
            }
        }
        return null;
    }

    public String mode() { return mode; }
    public String leftLabel() { return leftLabel; }
    public String rightLabel() { return rightLabel; }
    public String statusLine() { return statusLine; }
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

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putString("mode", mode);
        output.putString("left", leftLabel);
        output.putString("right", rightLabel);
        output.putString("status", statusLine);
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
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.mode = input.getStringOr("mode", "NONE");
        this.leftLabel = input.getStringOr("left", "EMPTY");
        this.rightLabel = input.getStringOr("right", "EMPTY");
        this.statusLine = input.getStringOr("status", "LINK MACHINE");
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
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}

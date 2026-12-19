package dev.biosplice.block;

import dev.biosplice.morph.MorphPhase;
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
import java.util.Queue;
import java.util.Set;

public class LabMonitorBlockEntity extends BlockEntity {
    private String mode = "NONE";
    private String leftLabel = "EMPTY";
    private String rightLabel = "EMPTY";
    private String statusLine = "LINK MACHINE";
    private int primaryPercent;
    private int secondaryPercent;
    private int fluidPercent;

    public LabMonitorBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.LAB_MONITOR_BE, pos, state);
    }

    public void serverTick() {
        if (this.level == null || this.level.getGameTime() % 10 != 0) {
            return;
        }
        String nextMode = "NONE";
        String nextLeft = "EMPTY";
        String nextRight = "EMPTY";
        String nextStatus = "LINK MACHINE";
        int nextPrimary = 0;
        int nextSecondary = 0;
        int nextFluid = 0;

        BlockEntity linked = findLinkedMachine();
        if (linked instanceof TransformationPodBlockEntity pod) {
            nextMode = "POD";
            nextLeft = pod.sourceLabel();
            nextRight = pod.targetLabel();
            nextStatus = pod.statusText();
            nextPrimary = Math.min(100, (int) Math.round((pod.activeElapsedTicks() * 100.0) / MorphPhase.TOTAL_DURATION_TICKS));
            nextSecondary = pod.loadedPurity();
            nextFluid = Math.round(pod.connectedPumpRatio() * 100.0f);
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
                || nextPrimary != primaryPercent
                || nextSecondary != secondaryPercent
                || nextFluid != fluidPercent;

        if (changed) {
            this.mode = nextMode;
            this.leftLabel = nextLeft;
            this.rightLabel = nextRight;
            this.statusLine = nextStatus;
            this.primaryPercent = nextPrimary;
            this.secondaryPercent = nextSecondary;
            this.fluidPercent = nextFluid;
            setChanged();
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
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
                if (be instanceof TransformationPodBlockEntity || be instanceof DnaAnalyzerBlockEntity) {
                    return be;
                }
                BlockState st = this.level.getBlockState(next);
                if (st.getBlock() instanceof BioPipeBlock || st.getBlock() instanceof LabCasingBlock || st.getBlock() instanceof ContainmentGlassBlock || st.getBlock() instanceof ContainmentGlassCubeBlock) {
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
    public int primaryPercent() { return primaryPercent; }
    public int secondaryPercent() { return secondaryPercent; }
    public int fluidPercent() { return fluidPercent; }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putString("mode", mode);
        output.putString("left", leftLabel);
        output.putString("right", rightLabel);
        output.putString("status", statusLine);
        output.putInt("p1", primaryPercent);
        output.putInt("p2", secondaryPercent);
        output.putInt("fl", fluidPercent);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.mode = input.getStringOr("mode", "NONE");
        this.leftLabel = input.getStringOr("left", "EMPTY");
        this.rightLabel = input.getStringOr("right", "EMPTY");
        this.statusLine = input.getStringOr("status", "LINK MACHINE");
        this.primaryPercent = input.getIntOr("p1", 0);
        this.secondaryPercent = input.getIntOr("p2", 0);
        this.fluidPercent = input.getIntOr("fl", 0);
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

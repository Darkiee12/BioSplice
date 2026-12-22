package dev.biosplice.block;

import net.minecraft.world.level.Level;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;

public class WaterDeionizerBlockEntity extends BlockEntity {
    public static final int MAX_SALINE_UNITS = 8;
    private static final int MAX_PIPE_STEPS = 64;
    private int salineUnits;

    public WaterDeionizerBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.WATER_DEIONIZER_BE, pos, state);
    }

    public int salineUnits() {
        return salineUnits;
    }

    public boolean addRawWater(int units) {
        if (units <= 0 || salineUnits >= MAX_SALINE_UNITS) {
            return false;
        }
        salineUnits = Math.min(MAX_SALINE_UNITS, salineUnits + units);
        setChanged();
        return true;
    }

    public boolean consumeSaline(int units) {
        if (units <= 0 || salineUnits < units) {
            return false;
        }
        salineUnits -= units;
        setChanged();
        return true;
    }

    public void serverTick() {
        if (!(this.level instanceof Level) || this.level.getGameTime() % 40 != 0) {
            return;
        }
        if (salineUnits < MAX_SALINE_UNITS && (hasAdjacentWater() || pullWaterFromConnectedPump())) {
            salineUnits = Math.min(MAX_SALINE_UNITS, salineUnits + 1);
            setChanged();
        }
        if (salineUnits > 0 && pushSalineToConnectedReservoir()) {
            salineUnits--;
            setChanged();
        }
    }

    private boolean hasAdjacentWater() {
        if (!(this.level instanceof Level)) {
            return false;
        }
        for (Direction dir : Direction.values()) {
            BlockPos adj = this.worldPosition.relative(dir);
            if (this.level.isLoaded(adj) && this.level.getFluidState(adj).is(FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    private boolean pullWaterFromConnectedPump() {
        if (!(this.level instanceof Level)) {
            return false;
        }
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(this.worldPosition);
        visited.add(this.worldPosition);
        int steps = 0;
        while (!queue.isEmpty() && steps < MAX_PIPE_STEPS) {
            BlockPos cur = queue.poll();
            if (!cur.equals(this.worldPosition)) {
                steps++;
            }
            for (Direction dir : Direction.values()) {
                if (!PipeNetwork.canTraverse(this.level, cur, dir)) {
                    continue;
                }
                BlockPos next = cur.relative(dir);
                if (!visited.add(next) || !this.level.isLoaded(next)) {
                    continue;
                }
                if (this.level.getBlockEntity(next) instanceof BioFluidPumpBlockEntity pump && pump.consumeWater(1)) {
                    return true;
                }
                Block b = this.level.getBlockState(next).getBlock();
                if (b instanceof BioPipeBlock || b instanceof PerfusionTubingBlock) {
                    queue.add(next);
                }
            }
        }
        return false;
    }

    private boolean pushSalineToConnectedReservoir() {
        if (!(this.level instanceof Level)) {
            return false;
        }
        Queue<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> visited = new HashSet<>();
        queue.add(this.worldPosition);
        visited.add(this.worldPosition);
        int steps = 0;
        while (!queue.isEmpty() && steps < MAX_PIPE_STEPS) {
            BlockPos cur = queue.poll();
            if (!cur.equals(this.worldPosition)) {
                steps++;
            }
            for (Direction dir : Direction.values()) {
                if (!PipeNetwork.canTraverse(this.level, cur, dir)) {
                    continue;
                }
                BlockPos next = cur.relative(dir);
                if (!visited.add(next) || !this.level.isLoaded(next)) {
                    continue;
                }
                if (this.level.getBlockEntity(next) instanceof PerfusionReservoirBlockEntity reservoir && reservoir.addSaline(1)) {
                    return true;
                }
                Block b = this.level.getBlockState(next).getBlock();
                if (b instanceof PerfusionTubingBlock || b instanceof BioPipeBlock) {
                    queue.add(next);
                }
            }
        }
        return false;
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("saline_units", salineUnits);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        salineUnits = Math.max(0, Math.min(MAX_SALINE_UNITS, input.getIntOr("saline_units", 0)));
    }
}

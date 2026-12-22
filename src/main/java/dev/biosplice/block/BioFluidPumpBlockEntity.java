package dev.biosplice.block;

import net.minecraft.world.level.Level;
import dev.biosplice.util.WorldAudio;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public class BioFluidPumpBlockEntity extends BlockEntity {
    public static final int MAX_BUCKETS = 4;
    private int waterBuckets;

    public BioFluidPumpBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.FLUID_PUMP_BE, pos, state);
    }

    public void serverTick() {
        if (!(this.level instanceof Level) || this.level.getGameTime() % 10 != 0 || this.waterBuckets >= MAX_BUCKETS) {
            return;
        }
        refillFromAdjacentWater();
    }

    private boolean refillFromAdjacentWater() {
        if (!(this.level instanceof Level)) {
            return false;
        }
        for (Direction dir : Direction.values()) {
            if (this.level.getBlockState(this.worldPosition.relative(dir)).is(Blocks.WATER)) {
                this.waterBuckets = MAX_BUCKETS;
                setChanged();
                return true;
            }
        }
        return false;
    }

    public boolean addWaterBucket() {
        if (this.waterBuckets >= MAX_BUCKETS) {
            return false;
        }
        this.waterBuckets++;
        setChanged();
        if (this.level instanceof Level) {
            WorldAudio.play(this.level, this.worldPosition, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.8f, 1.1f);
        }
        return true;
    }

    public boolean consumeWater(int amount) {
        if (this.waterBuckets < amount) {
            refillFromAdjacentWater();
        }
        if (this.waterBuckets < amount) {
            return false;
        }
        this.waterBuckets -= amount;
        setChanged();
        return true;
    }

    public int waterBuckets() {
        return waterBuckets;
    }

    public float fillRatio() {
        return Math.min(1.0f, waterBuckets / (float) MAX_BUCKETS);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.putInt("water_buckets", waterBuckets);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.waterBuckets = input.getIntOr("water_buckets", 0);
    }
}

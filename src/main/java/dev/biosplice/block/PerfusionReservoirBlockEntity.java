package dev.biosplice.block;

import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.vat.CloneVatResources;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public class PerfusionReservoirBlockEntity extends BlockEntity implements WorldlyContainer {
    public enum ReservoirFluid {
        EMPTY("empty"),
        SALINE("saline"),
        BLOOD("blood");

        private final String serializedName;

        ReservoirFluid(String serializedName) {
            this.serializedName = serializedName;
        }

        public String serializedName() {
            return serializedName;
        }

        public static ReservoirFluid fromSerializedName(String raw) {
            if ("saline".equals(raw)) {
                return SALINE;
            }
            if ("blood".equals(raw)) {
                return BLOOD;
            }
            return EMPTY;
        }
    }

    public static final int MAX_CAPACITY = 16;
    public static final int MAX_BLOOD_SAMPLES = MAX_CAPACITY;
    private static final int[] INPUT_SLOTS = new int[]{0};
    private static final int[] NO_SLOTS = new int[0];
    private final NonNullList<ItemStack> items = NonNullList.withSize(1, ItemStack.EMPTY);
    private ReservoirFluid fluid = ReservoirFluid.EMPTY;
    private int units;

    public PerfusionReservoirBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.PERFUSION_RESERVOIR_BE, pos, state);
    }

    public ReservoirFluid fluid() {
        absorbBufferedSlot();
        return units <= 0 ? ReservoirFluid.EMPTY : fluid;
    }

    public int units() {
        absorbBufferedSlot();
        return units;
    }

    public int salineUnits() {
        absorbBufferedSlot();
        return fluid == ReservoirFluid.SALINE ? units : 0;
    }

    public int bloodSamples() {
        absorbBufferedSlot();
        return fluid == ReservoirFluid.BLOOD ? units : 0;
    }

    public boolean addSaline(int count) {
        return addFluid(ReservoirFluid.SALINE, count);
    }

    public boolean consumeSaline(int count) {
        return consumeFluid(ReservoirFluid.SALINE, count);
    }

    public boolean addBlood(int count) {
        return addFluid(ReservoirFluid.BLOOD, count);
    }

    public boolean consumeBlood(int count) {
        return consumeFluid(ReservoirFluid.BLOOD, count);
    }

    private boolean addFluid(ReservoirFluid target, int count) {
        absorbBufferedSlot();
        if (target == ReservoirFluid.EMPTY || count <= 0) {
            return false;
        }
        if (units > 0 && fluid != target) {
            return false;
        }
        if (units >= MAX_CAPACITY) {
            return false;
        }
        ReservoirFluid prev = fluid;
        fluid = target;
        units = Math.min(MAX_CAPACITY, units + count);
        setChanged();
        if (fluid != prev) {
            notifyFluidNeighbors();
        }
        return true;
    }

    private boolean consumeFluid(ReservoirFluid target, int count) {
        absorbBufferedSlot();
        if (target == ReservoirFluid.EMPTY || count <= 0 || fluid != target || units < count) {
            return false;
        }
        ReservoirFluid prev = fluid;
        units -= count;
        if (units <= 0) {
            units = 0;
            fluid = ReservoirFluid.EMPTY;
        }
        setChanged();
        if (fluid != prev) {
            notifyFluidNeighbors();
        }
        return true;
    }

    private void absorbBufferedSlot() {
        ItemStack buffered = items.get(0);
        if (buffered.isEmpty()) {
            return;
        }
        ReservoirFluid incoming = classifyInput(buffered);
        if (incoming == ReservoirFluid.EMPTY) {
            return;
        }
        if (units > 0 && fluid != incoming) {
            return;
        }
        int room = MAX_CAPACITY - units;
        if (room <= 0) {
            return;
        }
        ReservoirFluid prev = fluid;
        int take = Math.min(room, buffered.getCount());
        fluid = incoming;
        units += take;
        buffered.shrink(take);
        if (buffered.isEmpty()) {
            items.set(0, ItemStack.EMPTY);
        }
        setChanged();
        if (fluid != prev) {
            notifyFluidNeighbors();
        }
    }

    private void notifyFluidNeighbors() {
        if (this.level instanceof Level && !this.level.isClientSide()) {
            this.level.updateNeighborsAt(this.worldPosition, getBlockState().getBlock());
        }
    }

    public static ReservoirFluid classifyInput(ItemStack stack) {
        if (stack.isEmpty()) {
            return ReservoirFluid.EMPTY;
        }
        if (stack.is(BioSpliceRegistries.SALINE_FLASK)) {
            return ReservoirFluid.SALINE;
        }
        if (stack.is(BioSpliceRegistries.BLOOD_SAMPLE)) {
            return ReservoirFluid.BLOOD;
        }
        return ReservoirFluid.EMPTY;
    }

    public boolean canAcceptSalineBucket(ItemStack stack) {
        absorbBufferedSlot();
        return CloneVatResources.isWaterBucket(stack)
                && (units == 0 || fluid == ReservoirFluid.SALINE)
                && units < MAX_CAPACITY;
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? NO_SLOTS : INPUT_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
        if (index != 0) {
            return false;
        }
        absorbBufferedSlot();
        ReservoirFluid incoming = classifyInput(stack);
        if (incoming == ReservoirFluid.EMPTY) {
            return false;
        }
        return (units == 0 || fluid == incoming) && units < MAX_CAPACITY;
    }

    @Override
    public boolean canTakeItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
        return false;
    }

    @Override
    public int getMaxStackSize() {
        return MAX_CAPACITY;
    }

    @Override
    public int getContainerSize() {
        return items.size();
    }

    @Override
    public boolean isEmpty() {
        return items.get(0).isEmpty();
    }

    @Override
    public ItemStack getItem(int slot) {
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack removed = ContainerHelper.removeItem(items, slot, amount);
        if (!removed.isEmpty()) {
            setChanged();
        }
        return removed;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        items.set(slot, stack);
        absorbBufferedSlot();
        setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return this.level instanceof Level && !this.isRemoved() && this.level.getBlockEntity(this.worldPosition) == this;
    }

    @Override
    public void clearContent() {
        items.clear();
        setChanged();
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        if (this.level instanceof Level) {
            Containers.dropContents(this.level, pos, this);
        }
        super.preRemoveSideEffects(pos, state);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        ContainerHelper.saveAllItems(output, items);
        output.putString("reservoir_fluid", fluid.serializedName());
        output.putInt("reservoir_units", units);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        items.clear();
        ContainerHelper.loadAllItems(input, items);
        ReservoirFluid loadedFluid = ReservoirFluid.fromSerializedName(input.getStringOr("reservoir_fluid", ""));
        int loadedUnits = input.getIntOr("reservoir_units", -1);
        if (loadedUnits < 0) {
            int legacyBlood = Math.max(0, Math.min(MAX_CAPACITY, input.getIntOr("blood_samples", 0)));
            units = legacyBlood;
            fluid = legacyBlood > 0 ? ReservoirFluid.BLOOD : ReservoirFluid.EMPTY;
        } else {
            units = Math.max(0, Math.min(MAX_CAPACITY, loadedUnits));
            fluid = units > 0 ? loadedFluid : ReservoirFluid.EMPTY;
        }
    }
}

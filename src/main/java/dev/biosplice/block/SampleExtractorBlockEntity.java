package dev.biosplice.block;

import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.vat.CloneVatResources;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public class SampleExtractorBlockEntity extends BlockEntity implements WorldlyContainer {
    public static final int MAX_VIAL_CAPACITY = CloneVatResources.OUTPUT_VIAL_COUNT;
    private static final int[] INPUT_SLOTS = new int[]{0};
    private static final int[] OUTPUT_SLOTS = new int[]{1};
    private final NonNullList<ItemStack> items = NonNullList.withSize(2, ItemStack.EMPTY);

    public SampleExtractorBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.SAMPLE_EXTRACTOR_BE, pos, state);
    }

    public int emptyVialCount() {
        ItemStack in = items.get(0);
        return in.is(BioSpliceRegistries.EMPTY_VIAL) ? in.getCount() : 0;
    }

    public int filledVialCount() {
        return items.get(1).getCount();
    }

    public boolean canReceiveLysate(DnaVialComponent component) {
        if (emptyVialCount() <= 0) {
            return false;
        }
        ItemStack out = items.get(1);
        if (out.isEmpty()) {
            return true;
        }
        ItemStack probe = new ItemStack(BioSpliceRegistries.DNA_VIAL, 1);
        probe.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, component);
        return ItemStack.isSameItemSameComponents(out, probe) && out.getCount() < out.getMaxStackSize();
    }

    public int receiveLysate(DnaVialComponent component) {
        return receiveLysate(component, MAX_VIAL_CAPACITY);
    }

    public int receiveLysate(DnaVialComponent component, int maxVials) {
        if (!canReceiveLysate(component) || maxVials <= 0) {
            return 0;
        }
        ItemStack in = items.get(0);
        ItemStack out = items.get(1);
        int availableVials = Math.min(Math.min(MAX_VIAL_CAPACITY, maxVials), in.getCount());
        int outputRoom = out.isEmpty() ? MAX_VIAL_CAPACITY : Math.max(0, out.getMaxStackSize() - out.getCount());
        int fillCount = Math.min(availableVials, outputRoom);
        if (fillCount <= 0) {
            return 0;
        }
        in.shrink(fillCount);
        if (in.isEmpty()) {
            items.set(0, ItemStack.EMPTY);
        }
        if (out.isEmpty()) {
            ItemStack filled = new ItemStack(BioSpliceRegistries.DNA_VIAL, fillCount);
            filled.set(BioSpliceRegistries.DNA_VIAL_COMPONENT, component);
            items.set(1, filled);
        } else {
            out.grow(fillCount);
        }
        syncUpdate();
        return fillCount;
    }

    public boolean insertEmptyVials(ItemStack source) {
        if (source.isEmpty() || !source.is(BioSpliceRegistries.EMPTY_VIAL)) {
            return false;
        }
        ItemStack in = items.get(0);
        if (in.isEmpty()) {
            int move = Math.min(source.getCount(), MAX_VIAL_CAPACITY);
            items.set(0, source.split(move));
            syncUpdate();
            return true;
        }
        if (in.is(BioSpliceRegistries.EMPTY_VIAL) && in.getCount() < MAX_VIAL_CAPACITY) {
            int space = MAX_VIAL_CAPACITY - in.getCount();
            int move = Math.min(source.getCount(), space);
            in.grow(move);
            source.shrink(move);
            syncUpdate();
            return true;
        }
        return false;
    }

    public ItemStack extractFilledVials() {
        ItemStack out = items.get(1);
        if (out.isEmpty()) {
            return ItemStack.EMPTY;
        }
        items.set(1, ItemStack.EMPTY);
        syncUpdate();
        return out;
    }

    private void syncUpdate() {
        setChanged();
        if (this.level instanceof Level) {
            this.level.sendBlockUpdated(this.worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? OUTPUT_SLOTS : INPUT_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
        return index == 0 && stack.is(BioSpliceRegistries.EMPTY_VIAL) && emptyVialCount() < MAX_VIAL_CAPACITY;
    }

    @Override
    public boolean canTakeItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
        return index == 1;
    }

    @Override
    public int getContainerSize() {
        return items.size();
    }

    @Override
    public boolean isEmpty() {
        return items.get(0).isEmpty() && items.get(1).isEmpty();
    }

    @Override
    public ItemStack getItem(int slot) {
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack removed = ContainerHelper.removeItem(items, slot, amount);
        if (!removed.isEmpty()) {
            syncUpdate();
        }
        return removed;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public int getMaxStackSize(ItemStack stack) {
        return stack.is(BioSpliceRegistries.EMPTY_VIAL) ? MAX_VIAL_CAPACITY : WorldlyContainer.super.getMaxStackSize(stack);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        items.set(slot, stack);
        syncUpdate();
    }

    @Override
    public boolean stillValid(Player player) {
        return this.level instanceof Level && !this.isRemoved() && this.level.getBlockEntity(this.worldPosition) == this;
    }

    @Override
    public void clearContent() {
        items.clear();
        syncUpdate();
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
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        items.clear();
        ContainerHelper.loadAllItems(input, items);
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

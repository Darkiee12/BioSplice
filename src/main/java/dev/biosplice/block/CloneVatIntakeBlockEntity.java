package dev.biosplice.block;

import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.vat.CloneVatResources;
import dev.biosplice.vat.CloneVatStructureValidator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public class CloneVatIntakeBlockEntity extends BlockEntity implements WorldlyContainer {
    private static final int[] INPUT_SLOTS = new int[]{0};
    private static final int[] OUTPUT_SLOTS = new int[]{1};
    private final NonNullList<ItemStack> items = NonNullList.withSize(2, ItemStack.EMPTY);

    public sealed interface ControllerLookup permits ControllerLookup.None, ControllerLookup.Found {
        enum None implements ControllerLookup { INSTANCE }
        record Found(CloneVatControllerBlockEntity controller) implements ControllerLookup {}
    }

    public CloneVatIntakeBlockEntity(BlockPos pos, BlockState state) {
        super(BioSpliceRegistries.CLONE_VAT_INTAKE_BE, pos, state);
    }

    public ControllerLookup findController() {
        if (!(this.level instanceof net.minecraft.world.level.Level lvl)) {
            return ControllerLookup.None.INSTANCE;
        }
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos candidate = this.worldPosition.offset(dx, 0, dz);
                if (lvl.isLoaded(candidate)
                        && lvl.getBlockEntity(candidate) instanceof CloneVatControllerBlockEntity vat
                        && belongsToVatBase(vat)) {
                    return new ControllerLookup.Found(vat);
                }
            }
        }
        return ControllerLookup.None.INSTANCE;
    }

    private boolean belongsToVatBase(CloneVatControllerBlockEntity vat) {
        BlockPos center = vat.centerBasePos();
        return this.worldPosition.getY() == center.getY()
                && Math.abs(this.worldPosition.getX() - center.getX()) <= CloneVatStructureValidator.BASE_RADIUS
                && Math.abs(this.worldPosition.getZ() - center.getZ()) <= CloneVatStructureValidator.BASE_RADIUS;
    }

    public void serverTick() {
        if (!(this.level instanceof Level) || this.level.getGameTime() % 4 != 0) {
            return;
        }
        if (!(findController() instanceof ControllerLookup.Found(CloneVatControllerBlockEntity vat))) {
            return;
        }
        pullCompletedOutput(vat);
        for (int n = 0; n < 4; n++) {
            ItemStack stack = this.items.get(0);
            if (stack.isEmpty()) {
                break;
            }
            if (stack.is(BioSpliceRegistries.EMPTY_VIAL)) {
                if (vat.insertEmptyVial(stack)) {
                    if (stack.isEmpty()) {
                        this.items.set(0, ItemStack.EMPTY);
                    }
                    setChanged();
                } else {
                    break;
                }
                continue;
            }
            if (!vat.stage().acceptsResourceInput()) {
                break;
            }
            if (stack.is(Items.GOLDEN_DANDELION)) {
                if (vat.insertGoldenDandelion(stack)) {
                    if (stack.isEmpty()) {
                        this.items.set(0, ItemStack.EMPTY);
                    }
                    setChanged();
                }
                break;
            }
            if (CloneVatResources.isWaterBucket(stack)) {
                ItemStack bucketOut = this.items.get(1);
                if (!bucketOut.isEmpty() && (!bucketOut.is(Items.BUCKET) || bucketOut.getCount() >= bucketOut.getMaxStackSize())) {
                    break;
                }
                if (vat.feedIngredient(stack)) {
                    if (stack.isEmpty()) {
                        this.items.set(0, ItemStack.EMPTY);
                    }
                    if (bucketOut.isEmpty()) {
                        this.items.set(1, new ItemStack(Items.BUCKET));
                    } else {
                        bucketOut.grow(1);
                    }
                    setChanged();
                }
                break;
            }
            if (CloneVatResources.isAnyVatIngredient(stack)) {
                if (vat.feedIngredient(stack)) {
                    if (stack.isEmpty()) {
                        this.items.set(0, ItemStack.EMPTY);
                    }
                    setChanged();
                } else {
                    break;
                }
            } else {
                break;
            }
        }
    }

    private void pullCompletedOutput(CloneVatControllerBlockEntity vat) {
        ItemStack vatOut = vat.getItem(1);
        if (vatOut.isEmpty()) {
            return;
        }
        ItemStack portOut = this.items.get(1);
        if (portOut.isEmpty()) {
            this.items.set(1, vatOut.copy());
            vat.setItem(1, ItemStack.EMPTY);
            setChanged();
            return;
        }
        if (ItemStack.isSameItemSameComponents(portOut, vatOut) && portOut.getCount() < portOut.getMaxStackSize()) {
            int move = Math.min(vatOut.getCount(), portOut.getMaxStackSize() - portOut.getCount());
            portOut.grow(move);
            vatOut.shrink(move);
            if (vatOut.isEmpty()) {
                vat.setItem(1, ItemStack.EMPTY);
            } else {
                vat.setChanged();
            }
            setChanged();
        }
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? OUTPUT_SLOTS : INPUT_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
        if (index != 0) {
            return false;
        }
        if (!(findController() instanceof ControllerLookup.Found(CloneVatControllerBlockEntity vat))) {
            return false;
        }
        if (stack.is(BioSpliceRegistries.EMPTY_VIAL)) {
            ItemStack slot0 = vat.getItem(0);
            return slot0.isEmpty() || (slot0.is(BioSpliceRegistries.EMPTY_VIAL) && slot0.getCount() < CloneVatResources.OUTPUT_VIAL_COUNT);
        }
        if (stack.is(Items.GOLDEN_DANDELION)) {
            return vat.stage().acceptsResourceInput() && vat.isBabyMode() && vat.getItem(2).isEmpty();
        }
        return vat.hasRoomForIngredient(stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
        return index == 1;
    }

    @Override
    public int getContainerSize() {
        return this.items.size();
    }

    @Override
    public boolean isEmpty() {
        return this.items.get(0).isEmpty() && this.items.get(1).isEmpty();
    }

    @Override
    public ItemStack getItem(int slot) {
        return this.items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack removed = ContainerHelper.removeItem(this.items, slot, amount);
        if (!removed.isEmpty()) {
            setChanged();
        }
        return removed;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(this.items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        this.items.set(slot, stack);
        if (stack.getCount() > getMaxStackSize()) {
            stack.setCount(getMaxStackSize());
        }
        setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return this.level instanceof Level && !this.isRemoved() && this.level.getBlockEntity(this.worldPosition) == this;
    }

    @Override
    public void clearContent() {
        this.items.clear();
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
        ContainerHelper.saveAllItems(output, this.items);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        this.items.clear();
        ContainerHelper.loadAllItems(input, this.items);
    }
}

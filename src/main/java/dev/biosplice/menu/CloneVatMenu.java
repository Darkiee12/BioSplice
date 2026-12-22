package dev.biosplice.menu;

import dev.biosplice.block.BioLinkStatus;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.vat.CloneVatResources;
import dev.biosplice.vat.CloneVatStage;
import dev.biosplice.vat.CloneVatStructureValidator;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class CloneVatMenu extends AbstractContainerMenu {
    private final Container container;
    private final ContainerData data;

    public CloneVatMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, new SimpleContainer(4), new SimpleContainerData(17));
    }

    public CloneVatMenu(int containerId, Inventory playerInventory, Container container, ContainerData data) {
        super(BioSpliceRegistries.CLONE_VAT_MENU, containerId);
        checkContainerSize(container, 4);
        checkContainerDataCount(data, 17);
        this.container = container;
        this.data = data;

        addStandardInventorySlots(playerInventory, 94, 158);
        addDataSlots(data);
    }

    public int bones() {
        return data.get(0);
    }

    public int meatUnits() {
        return data.get(1);
    }

    public int bloodSamples() {
        return data.get(2);
    }

    public int waterBuckets() {
        return data.get(3);
    }

    public CloneVatStage stage() {
        return CloneVatStage.fromId(data.get(4));
    }

    public int progressPercent() {
        return data.get(5);
    }

    public boolean isFormed() {
        return data.get(6) != 0;
    }

    public CloneVatStructureValidator.Status structureStatus() {
        int ord = data.get(7);
        CloneVatStructureValidator.Status[] vals = CloneVatStructureValidator.Status.values();
        return (ord >= 0 && ord < vals.length) ? vals[ord] : CloneVatStructureValidator.Status.MISSING_BASE;
    }

    public boolean isBabyMode() {
        return data.get(8) != 0;
    }

    public boolean isAutoSpin() {
        return data.get(9) != 0;
    }

    public int targetYawDegrees() {
        return data.get(10);
    }

    public BioLinkStatus uplinkStatus() {
        return BioLinkStatus.fromId(data.get(16));
    }

    public boolean isUplinkOnline() {
        return uplinkStatus().isValid();
    }

    public boolean hasRequiredEmptyVials() {
        return true;
    }

    public boolean hasOutputVials() {
        return false;
    }

    public boolean hasGoldenDandelion() {
        return container.getItem(2).is(Items.GOLDEN_DANDELION);
    }

    public boolean hasAllResources() {
        return bones() >= CloneVatResources.REQUIRED_BONES
                && meatUnits() >= CloneVatResources.REQUIRED_MEAT_UNITS
                && bloodSamples() >= CloneVatResources.REQUIRED_BLOOD_SAMPLES
                && waterBuckets() >= CloneVatResources.REQUIRED_WATER_BUCKETS;
    }

    public BlockPos vatPos() {
        int x = ((data.get(11) & 0xFFFF) << 16) | (data.get(12) & 0xFFFF);
        int y = data.get(13);
        int z = ((data.get(14) & 0xFFFF) << 16) | (data.get(15) & 0xFFFF);
        return new BlockPos(x, y, z);
    }

    @Override
    public boolean stillValid(Player player) {
        return container.stillValid(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack copy = ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (slot instanceof Slot && slot.hasItem()) {
            ItemStack stack = slot.getItem();
            copy = stack.copy();
            if (index < 27) {
                if (!moveItemStackTo(stack, 27, slots.size(), false)) {
                    return ItemStack.EMPTY;
                }
            } else if (!moveItemStackTo(stack, 0, 27, false)) {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
        }
        return copy;
    }
}

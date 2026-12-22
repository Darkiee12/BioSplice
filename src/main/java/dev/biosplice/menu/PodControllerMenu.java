package dev.biosplice.menu;

import dev.biosplice.block.PodStatus;
import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.registry.BioSpliceRegistries;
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

public class PodControllerMenu extends AbstractContainerMenu {
    private final Container container;
    private final ContainerData data;

    public PodControllerMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, new SimpleContainer(1), new SimpleContainerData(9));
    }

    public PodControllerMenu(int containerId, Inventory playerInventory, Container container, ContainerData data) {
        super(BioSpliceRegistries.POD_CONTROLLER_MENU, containerId);
        checkContainerSize(container, 1);
        checkContainerDataCount(data, 9);
        this.container = container;
        this.data = data;

        addSlot(new Slot(container, 0, 80, 44) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return TransformationPodBlockEntity.isValidSplicedStack(stack);
            }

            @Override
            public int getMaxStackSize() { return 1; }
        });

        addStandardInventorySlots(playerInventory, 8, 114);
        addDataSlots(data);
    }

    public ItemStack splicedVialStack() { return slots.get(0).getItem(); }
    public int phaseOrdinal() { return data.get(0); }
    public int progressPercent() { return data.get(1); }
    public int purity() { return data.get(2); }
    public int fluidPercent() { return data.get(3); }
    public PodStatus status() { return PodStatus.fromId(data.get(4)); }
    public int chamberValid() { return data.get(5); }
    public BlockPos podPos() { return new BlockPos(data.get(6), data.get(7), data.get(8)); }

    @Override
    public boolean stillValid(Player player) { return container.stillValid(player); }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack copy = ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (slot instanceof Slot && slot.hasItem()) {
            ItemStack stack = slot.getItem();
            copy = stack.copy();
            if (index == 0) {
                if (!moveItemStackTo(stack, 1, slots.size(), true)) return ItemStack.EMPTY;
            } else if (TransformationPodBlockEntity.isValidSplicedStack(stack)) {
                if (!moveItemStackTo(stack, 0, 1, false)) return ItemStack.EMPTY;
            } else {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
            else slot.setChanged();
        }
        return copy;
    }
}

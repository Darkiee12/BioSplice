package dev.biosplice.menu;

import dev.biosplice.block.DnaSplicerBlockEntity;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public class DnaSplicerMenu extends AbstractContainerMenu {
    private final Container container;
    private final ContainerData data;

    public DnaSplicerMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, new SimpleContainer(4), new SimpleContainerData(2));
    }

    public DnaSplicerMenu(int containerId, Inventory playerInventory, Container container, ContainerData data) {
        super(BioSpliceRegistries.DNA_SPLICER_MENU, containerId);
        checkContainerSize(container, 4);
        checkContainerDataCount(data, 2);
        this.container = container;
        this.data = data;

        addSlot(new Slot(container, 0, 26, 22) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return DnaSplicerBlockEntity.isValidInputVial(stack);
            }

            @Override
            public int getMaxStackSize() { return 1; }
        });

        addSlot(new Slot(container, 1, 26, 48) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return DnaSplicerBlockEntity.isValidInputVial(stack);
            }

            @Override
            public int getMaxStackSize() { return 1; }
        });

        addSlot(new Slot(container, 2, 114, 35) {
            @Override
            public boolean mayPlace(ItemStack stack) { return false; }
        });

        addSlot(new Slot(container, 3, 142, 35) {
            @Override
            public boolean mayPlace(ItemStack stack) { return false; }
        });

        addStandardInventorySlots(playerInventory, 8, 86);
        addDataSlots(data);
    }

    public int progressPercent() { return data.get(0); }
    public int combinedPurity() { return data.get(1); }

    @Override
    public boolean stillValid(Player player) { return container.stillValid(player); }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack copy = ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (slot instanceof Slot && slot.hasItem()) {
            ItemStack stack = slot.getItem();
            copy = stack.copy();
            if (index < 4) {
                if (!moveItemStackTo(stack, 4, slots.size(), true)) return ItemStack.EMPTY;
            } else if (DnaSplicerBlockEntity.isValidInputVial(stack)) {
                if (!moveItemStackTo(stack, 0, 2, false)) return ItemStack.EMPTY;
            } else {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
            else slot.setChanged();
        }
        return copy;
    }
}

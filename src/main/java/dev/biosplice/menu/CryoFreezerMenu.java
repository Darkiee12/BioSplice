package dev.biosplice.menu;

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
import net.minecraft.world.item.Items;

public class CryoFreezerMenu extends AbstractContainerMenu {
    private final Container container;
    private final ContainerData data;

    public CryoFreezerMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, new SimpleContainer(10), new SimpleContainerData(2));
    }

    public CryoFreezerMenu(int containerId, Inventory playerInventory, Container container, ContainerData data) {
        super(BioSpliceRegistries.CRYO_FREEZER_MENU, containerId);
        checkContainerSize(container, 10);
        checkContainerDataCount(data, 2);
        this.container = container;
        this.data = data;

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                int idx = row * 3 + col;
                addSlot(new Slot(container, idx, 32 + col * 18, 20 + row * 18) {
                    @Override
                    public boolean mayPlace(ItemStack stack) {
                        return stack.is(BioSpliceRegistries.DNA_VIAL) || stack.is(BioSpliceRegistries.SPLICED_DNA_VIAL);
                    }

                    @Override
                    public int getMaxStackSize() {
                        return 1;
                    }
                });
            }
        }

        addSlot(new Slot(container, 9, 124, 38) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.is(Items.ICE) || stack.is(Items.PACKED_ICE) || stack.is(Items.BLUE_ICE);
            }
        });

        addStandardInventorySlots(playerInventory, 8, 86);
        addDataSlots(data);
    }

    public int coolantPercent() {
        return data.get(0);
    }

    public int storedCount() {
        return data.get(1);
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
            if (index < 10) {
                if (!moveItemStackTo(stack, 10, slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
            } else {
                if (stack.is(Items.ICE) || stack.is(Items.PACKED_ICE) || stack.is(Items.BLUE_ICE)) {
                    if (!moveItemStackTo(stack, 9, 10, false)) {
                        return ItemStack.EMPTY;
                    }
                } else if (stack.is(BioSpliceRegistries.DNA_VIAL) || stack.is(BioSpliceRegistries.SPLICED_DNA_VIAL)) {
                    if (!moveItemStackTo(stack, 0, 9, false)) {
                        return ItemStack.EMPTY;
                    }
                } else {
                    return ItemStack.EMPTY;
                }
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

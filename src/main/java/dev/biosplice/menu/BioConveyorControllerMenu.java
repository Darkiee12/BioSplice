package dev.biosplice.menu;

import dev.biosplice.block.BioConveyorControllerBlockEntity;
import dev.biosplice.block.ConveyorStage;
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

public class BioConveyorControllerMenu extends AbstractContainerMenu {
    private final Container container;
    private final ContainerData data;

    public BioConveyorControllerMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, new SimpleContainer(BioConveyorControllerBlockEntity.TOTAL_SLOTS), new SimpleContainerData(6));
    }

    public BioConveyorControllerMenu(int containerId, Inventory playerInventory, Container container, ContainerData data) {
        super(BioSpliceRegistries.BIO_CONVEYOR_CONTROLLER_MENU, containerId);
        checkContainerSize(container, BioConveyorControllerBlockEntity.TOTAL_SLOTS);
        checkContainerDataCount(data, 6);
        this.container = container;
        this.data = data;

        for (int i = 0; i < BioConveyorControllerBlockEntity.INPUT_SLOTS; i++) {
            int col = i % 2;
            int row = i / 2;
            addSlot(new Slot(container, i, 18 + col * 18, 34 + row * 18) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return BioConveyorControllerBlockEntity.isAcceptedInput(stack);
                }
            });
        }

        for (int i = 0; i < BioConveyorControllerBlockEntity.OUTPUT_SLOTS; i++) {
            int col = i % 4;
            int row = i / 4;
            addSlot(new Slot(container, BioConveyorControllerBlockEntity.INPUT_SLOTS + i, 94 + col * 18, 25 + row * 18) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return false;
                }
            });
        }

        addStandardInventorySlots(playerInventory, 8, 96);
        addDataSlots(data);
    }

    public int progressPercent() {
        return data.get(0);
    }

    public ConveyorStage stage() {
        return ConveyorStage.fromId(data.get(1));
    }

    public int structureCode() {
        return data.get(2);
    }

    public int inputVialCount() {
        return data.get(3);
    }

    public int estimatedYield() {
        return data.get(4);
    }

    public int activeSubjectCount() {
        return data.get(5);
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
            int total = BioConveyorControllerBlockEntity.TOTAL_SLOTS;
            if (index < total) {
                if (!moveItemStackTo(stack, total, slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
            } else if (BioConveyorControllerBlockEntity.isAcceptedInput(stack)) {
                if (!moveItemStackTo(stack, 0, BioConveyorControllerBlockEntity.INPUT_SLOTS, false)) {
                    return ItemStack.EMPTY;
                }
            } else {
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

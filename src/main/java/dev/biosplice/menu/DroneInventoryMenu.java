package dev.biosplice.menu;

import dev.biosplice.block.DroneSupplyBayBlockEntity;
import dev.biosplice.drone.DroneInventoryLayout;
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

public final class DroneInventoryMenu extends AbstractContainerMenu {
    private final Container container;
    private final ContainerData data;

    public DroneInventoryMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, new SimpleContainer(DroneInventoryLayout.TOTAL_SLOTS), new SimpleContainerData(2));
    }

    public DroneInventoryMenu(int containerId, Inventory playerInventory, Container container, ContainerData data) {
        super(BioSpliceRegistries.DRONE_INVENTORY_MENU, containerId);
        checkContainerSize(container, DroneInventoryLayout.TOTAL_SLOTS);
        checkContainerDataCount(data, 2);
        this.container = container;
        this.data = data;

        int vialIndex = DroneInventoryLayout.SlotSection.VIAL.startIndex();
        addSlot(createTypedSlot(container, vialIndex, 18, 41));

        int potionStart = DroneInventoryLayout.SlotSection.POTION.startIndex();
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 4; col++) {
                int idx = potionStart + row * 4 + col;
                addSlot(createTypedSlot(container, idx, 79 + col * 18, 33 + row * 18));
            }
        }

        int cargoStart = DroneInventoryLayout.SlotSection.CARGO_HOLD.startIndex();
        for (int col = 0; col < DroneInventoryLayout.SlotSection.CARGO_HOLD.slotCount(); col++) {
            int idx = cargoStart + col;
            addSlot(createTypedSlot(container, idx, 8 + col * 18, 85));
        }

        addStandardInventorySlots(playerInventory, 8, 112);
        addDataSlots(data);
    }

    private static Slot createTypedSlot(Container container, int index, int x, int y) {
        DroneInventoryLayout.SlotSection section = DroneInventoryLayout.sectionFor(index);
        return new Slot(container, index, x, y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return DroneInventoryLayout.mayPlayerPlace(index, stack);
            }

            @Override
            public int getMaxStackSize() {
                return section.maxStackSize();
            }
        };
    }

    public int wireStateId() {
        return data.get(0);
    }

    public boolean allowTargetOwner() {
        return data.get(1) != 0;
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
            if (index < DroneInventoryLayout.TOTAL_SLOTS) {
                if (!moveItemStackTo(stack, DroneInventoryLayout.TOTAL_SLOTS, slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
            } else if (DroneInventoryLayout.isValidMissionVial(stack)) {
                DroneInventoryLayout.SlotSection vial = DroneInventoryLayout.SlotSection.VIAL;
                if (!moveItemStackTo(stack, vial.startIndex(), vial.endExclusive(), false)) {
                    return ItemStack.EMPTY;
                }
            } else if (DroneSupplyBayBlockEntity.isSlownessPotion(stack)) {
                DroneInventoryLayout.SlotSection potion = DroneInventoryLayout.SlotSection.POTION;
                if (!moveItemStackTo(stack, potion.startIndex(), potion.endExclusive(), false)) {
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

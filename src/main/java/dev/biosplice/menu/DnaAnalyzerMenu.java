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

public class DnaAnalyzerMenu extends AbstractContainerMenu {
    private final Container container;
    private final ContainerData data;

    public DnaAnalyzerMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, new SimpleContainer(2), new SimpleContainerData(5));
    }

    public DnaAnalyzerMenu(int containerId, Inventory playerInventory, Container container, ContainerData data) {
        super(BioSpliceRegistries.DNA_ANALYZER_MENU, containerId);
        checkContainerSize(container, 2);
        checkContainerDataCount(data, 5);
        this.container = container;
        this.data = data;

        addSlot(new Slot(container, 0, 34, 36) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.is(Items.GOLDEN_DANDELION);
            }
        });

        addSlot(new Slot(container, 1, 122, 36) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.is(BioSpliceRegistries.EMPTY_VIAL) || stack.is(BioSpliceRegistries.DNA_VIAL);
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });

        addStandardInventorySlots(playerInventory, 8, 86);
        addDataSlots(data);
    }

    public int purity() { return data.get(0); }
    public int progressPercent() { return data.get(1); }
    public int stageCode() { return data.get(2); }
    public int mobCode() { return data.get(3); }
    public boolean assemblyValid() { return data.get(4) != 0; }
    public boolean hasVial() { return !slots.get(1).getItem().isEmpty(); }

    @Override
    public boolean stillValid(Player player) { return container.stillValid(player); }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack copy = ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (slot instanceof Slot && slot.hasItem()) {
            ItemStack stack = slot.getItem();
            copy = stack.copy();
            if (index < 2) {
                if (!moveItemStackTo(stack, 2, slots.size(), true)) return ItemStack.EMPTY;
            } else if (stack.is(BioSpliceRegistries.EMPTY_VIAL) || stack.is(BioSpliceRegistries.DNA_VIAL)) {
                if (!moveItemStackTo(stack, 1, 2, false)) return ItemStack.EMPTY;
            } else if (stack.is(Items.GOLDEN_DANDELION)) {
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

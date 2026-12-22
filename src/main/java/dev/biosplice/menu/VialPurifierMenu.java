package dev.biosplice.menu;

import dev.biosplice.block.VialPurifierBlockEntity;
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

public class VialPurifierMenu extends AbstractContainerMenu {
    private final Container container;
    private final ContainerData data;

    public VialPurifierMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, new SimpleContainer(3), new SimpleContainerData(2));
    }

    public VialPurifierMenu(int containerId, Inventory playerInventory, Container container, ContainerData data) {
        super(BioSpliceRegistries.VIAL_PURIFIER_MENU, containerId);
        checkContainerSize(container, 3);
        checkContainerDataCount(data, 2);
        this.container = container;
        this.data = data;

        addSlot(new Slot(container, 0, 34, 34) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return VialPurifierBlockEntity.isPurifiableVial(stack);
            }
        });

        addSlot(new Slot(container, 1, 78, 56) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.is(Items.WATER_BUCKET);
            }

            @Override
            public int getMaxStackSize() { return 1; }
        });

        addSlot(new Slot(container, 2, 126, 34) {
            @Override
            public boolean mayPlace(ItemStack stack) { return false; }
        });

        addStandardInventorySlots(playerInventory, 8, 86);
        addDataSlots(data);
    }

    public int progressPercent() { return data.get(0); }
    public int waterPercent() { return data.get(1); }

    @Override
    public boolean stillValid(Player player) { return container.stillValid(player); }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack copy = ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (slot instanceof Slot && slot.hasItem()) {
            ItemStack stack = slot.getItem();
            copy = stack.copy();
            if (index < 3) {
                if (!moveItemStackTo(stack, 3, slots.size(), true)) return ItemStack.EMPTY;
            } else if (VialPurifierBlockEntity.isPurifiableVial(stack)) {
                if (!moveItemStackTo(stack, 0, 1, false)) return ItemStack.EMPTY;
            } else if (stack.is(Items.WATER_BUCKET)) {
                if (!moveItemStackTo(stack, 1, 2, false)) return ItemStack.EMPTY;
            } else {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
            else slot.setChanged();
        }
        return copy;
    }
}

package dev.biosplice.menu;

import dev.biosplice.block.BioLinkStatus;
import dev.biosplice.identity.RawProteinRegistry;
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

public class DnaReconfiguratorMenu extends AbstractContainerMenu {
    private final Container container;
    private final ContainerData data;

    public DnaReconfiguratorMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, new SimpleContainer(3), new SimpleContainerData(9));
    }

    public DnaReconfiguratorMenu(int containerId, Inventory playerInventory, Container container, ContainerData data) {
        super(BioSpliceRegistries.DNA_RECONFIGURATOR_MENU, containerId);
        checkContainerSize(container, 3);
        checkContainerDataCount(data, 9);
        this.container = container;
        this.data = data;

        addSlot(new Slot(container, 0, 139, 122) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.is(BioSpliceRegistries.EMPTY_VIAL);
            }
        });

        addSlot(new Slot(container, 1, 308, 122) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }
        });

        addSlot(new Slot(container, 2, 118, 122) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return RawProteinRegistry.isRawProtein(stack);
            }
        });

        addStandardInventorySlots(playerInventory, 89, 166);
        addDataSlots(data);
    }

    public int reconstructionPercent() {
        return data.get(0);
    }

    public int triturationPercent() {
        return data.get(1);
    }

    public BioLinkStatus assemblyStatus() {
        return BioLinkStatus.fromId(data.get(2));
    }

    public boolean isAssemblyValid() {
        return assemblyStatus().isValid();
    }

    public boolean isSynthesizing() {
        return data.get(3) != 0;
    }

    public boolean hasInputVial() {
        return slots.get(0).getItem().is(BioSpliceRegistries.EMPTY_VIAL);
    }

    public boolean hasOutputVial() {
        return !slots.get(1).getItem().isEmpty();
    }

    public BlockPos reconfiguratorPos() {
        int x = ((data.get(4) & 0xFFFF) << 16) | (data.get(5) & 0xFFFF);
        int y = data.get(6);
        int z = ((data.get(7) & 0xFFFF) << 16) | (data.get(8) & 0xFFFF);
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
            if (index < 3) {
                if (!moveItemStackTo(stack, 3, slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
            } else if (stack.is(BioSpliceRegistries.EMPTY_VIAL)) {
                if (!moveItemStackTo(stack, 0, 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (RawProteinRegistry.isRawProtein(stack)) {
                if (!moveItemStackTo(stack, 2, 3, false)) {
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

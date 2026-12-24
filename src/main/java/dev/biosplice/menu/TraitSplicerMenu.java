package dev.biosplice.menu;

import dev.biosplice.block.GeneSculptorBlockEntity;
import dev.biosplice.domain.trait.TraitChamberState;
import dev.biosplice.domain.trait.TraitChamberUiLayout;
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

public final class TraitSplicerMenu extends AbstractContainerMenu {
    private final Container container;
    private final ContainerData data;
    private boolean vialSlotVisible = true;

    public TraitSplicerMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, new SimpleContainer(1), new SimpleContainerData(GeneSculptorBlockEntity.DATA_COUNT));
    }

    public TraitSplicerMenu(int containerId, Inventory playerInventory, Container container, ContainerData data) {
        super(BioSpliceRegistries.TRAIT_SPLICER_MENU, containerId);
        checkContainerSize(container, 1);
        checkContainerDataCount(data, GeneSculptorBlockEntity.DATA_COUNT);
        this.container = container;
        this.data = data;

        addSlot(new Slot(container, 0, TraitChamberUiLayout.SLOT0_MENU_X, TraitChamberUiLayout.SLOT0_MENU_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return phase().allowsVialSlot()
                        && !isSlotLocked()
                        && GeneSculptorBlockEntity.isValidChamberInput(stack);
            }

            @Override
            public boolean mayPickup(Player player) {
                return phase().allowsVialSlot() && !isSlotLocked();
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }

            @Override
            public boolean isActive() {
                return vialSlotVisible && phase().allowsVialSlot();
            }
        });

        addStandardInventorySlots(playerInventory, TraitChamberUiLayout.INV_MENU_X, TraitChamberUiLayout.INV_MENU_Y);
        addDataSlots(data);
    }

    public TraitChamberState.Phase phase() {
        TraitChamberState.Phase[] vals = TraitChamberState.Phase.values();
        int ord = data.get(0);
        return (ord >= 0 && ord < vals.length) ? vals[ord] : TraitChamberState.Phase.IDLE;
    }

    public int progressPercent() {
        return data.get(1);
    }

    public boolean chamberValid() {
        return data.get(2) != 0;
    }

    public boolean locked() {
        return data.get(3) != 0;
    }

    public boolean isSlotLocked() {
        return data.get(4) != 0;
    }

    public void setVialSlotVisible(boolean visible) {
        this.vialSlotVisible = visible;
    }

    public BlockPos controllerPos() {
        return new BlockPos(data.get(5), data.get(6), data.get(7));
    }

    public ItemStack vialStack() {
        return container.getItem(0);
    }

    @Override
    public boolean stillValid(Player player) {
        return container.stillValid(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (!phase().allowsVialSlot() || isSlotLocked()) {
            return ItemStack.EMPTY;
        }
        ItemStack copy = ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (slot != null && slot.hasItem()) {
            ItemStack stack = slot.getItem();
            copy = stack.copy();
            if (index == 0) {
                if (!moveItemStackTo(stack, 1, slots.size(), true)) return ItemStack.EMPTY;
            } else if (GeneSculptorBlockEntity.isValidChamberInput(stack)) {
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

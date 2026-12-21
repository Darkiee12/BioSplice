package dev.biosplice.menu;

import dev.biosplice.block.PodStatus;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;

public final class CreativePodControllerMenu extends AbstractContainerMenu {
    private final Container container;
    private final ContainerData data;

    public CreativePodControllerMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, new SimpleContainer(1), new SimpleContainerData(9));
    }

    public CreativePodControllerMenu(int containerId, Inventory playerInventory, Container container, ContainerData data) {
        super(BioSpliceRegistries.CREATIVE_POD_CONTROLLER_MENU, containerId);
        checkContainerDataCount(data, 9);
        this.container = container;
        this.data = data;
        addDataSlots(data);
    }

    public int phaseOrdinal() {
        return data.get(0);
    }

    public int progressPercent() {
        return data.get(1);
    }

    public int purity() {
        return data.get(2);
    }

    public int fluidPercent() {
        return data.get(3);
    }

    public PodStatus status() {
        return PodStatus.fromId(data.get(4));
    }

    public int chamberValid() {
        return data.get(5);
    }

    public BlockPos podPos() {
        return new BlockPos(data.get(6), data.get(7), data.get(8));
    }

    @Override
    public boolean stillValid(Player player) {
        return container.stillValid(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}

package dev.biosplice.menu;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;

public final class CreativeTraitControllerMenu extends AbstractContainerMenu {
    private final ContainerData data;

    public CreativeTraitControllerMenu(int containerId, Inventory playerInventory) {
        this(containerId, playerInventory, new SimpleContainerData(3));
    }

    public CreativeTraitControllerMenu(int containerId, Inventory playerInventory, BlockPos pos) {
        this(containerId, playerInventory, posData(pos));
    }

    public CreativeTraitControllerMenu(int containerId, Inventory playerInventory, ContainerData data) {
        super(BioSpliceRegistries.CREATIVE_TRAIT_CONTROLLER_MENU, containerId);
        checkContainerDataCount(data, 3);
        this.data = data;
        addDataSlots(data);
    }

    private static ContainerData posData(BlockPos pos) {
        SimpleContainerData d = new SimpleContainerData(3);
        d.set(0, pos.getX());
        d.set(1, pos.getY());
        d.set(2, pos.getZ());
        return d;
    }

    public BlockPos controllerPos() {
        return new BlockPos(data.get(0), data.get(1), data.get(2));
    }

    @Override
    public boolean stillValid(Player player) {
        BlockPos pos = controllerPos();
        return player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) <= 64.0
                && player.level().getBlockState(pos).is(BioSpliceRegistries.CREATIVE_TRAIT_CONTROLLER_BLOCK);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}

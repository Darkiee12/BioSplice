package dev.biosplice.trait;

import dev.biosplice.domain.trait.BuiltInTraits;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

public final class PackInventoryHandler {
    private static final int CHEST_MENU_SLOTS = 27;

    private PackInventoryHandler() {}

    public static boolean openPack(ServerPlayer player) {
        if (!TraitAttachments.get(player).hasTrait(BuiltInTraits.PACK_INVENTORY)) {
            return false;
        }
        List<ItemStack> saved = TraitAttachments.getPackInventory(player);
        SimpleContainer container = new SimpleContainer(CHEST_MENU_SLOTS) {
            @Override
            public boolean canPlaceItem(int slot, ItemStack stack) {
                return slot >= 0 && slot < TraitAttachments.PACK_INVENTORY_SLOTS;
            }

            @Override
            public void setChanged() {
                super.setChanged();
                syncToAttachment(player, this);
            }

            @Override
            public void stopOpen(net.minecraft.world.entity.ContainerUser user) {
                super.stopOpen(user);
                syncToAttachment(player, this);
            }

            @Override
            public boolean stillValid(Player p) {
                return p.isAlive() && TraitAttachments.get(p).hasTrait(BuiltInTraits.PACK_INVENTORY);
            }
        };
        for (int i = 0; i < TraitAttachments.PACK_INVENTORY_SLOTS && i < saved.size(); i++) {
            container.setItem(i, saved.get(i).copy());
        }
        player.openMenu(new SimpleMenuProvider(
                (syncId, inv, p) -> ChestMenu.threeRows(syncId, inv, container),
                Component.literal("Pack Saddle Storage (15 Slots)")
        ));
        return true;
    }

    private static void syncToAttachment(ServerPlayer player, Container container) {
        List<ItemStack> items = new ArrayList<>(TraitAttachments.PACK_INVENTORY_SLOTS);
        for (int i = 0; i < TraitAttachments.PACK_INVENTORY_SLOTS; i++) {
            items.add(container.getItem(i).copy());
        }
        TraitAttachments.setPackInventory(player, items);
    }
}

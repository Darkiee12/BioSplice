package dev.biosplice.trait;

import dev.biosplice.domain.trait.BuiltInTraits;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class PackInventoryHandler {
    private static final int CHEST_MENU_SLOTS = 27;
    private static final int MAIN_INVENTORY_START = 9;
    private static final int MAIN_INVENTORY_END = 36;

    private PackInventoryHandler() {}

    public static boolean openPack(ServerPlayer player) {
        int allowedSlots = TraitAttachments.packSlotsFor(TraitAttachments.get(player));
        if (allowedSlots <= 0) {
            return false;
        }
        List<ItemStack> saved = TraitAttachments.getPackInventory(player);
        SimpleContainer container = new SimpleContainer(CHEST_MENU_SLOTS) {
            @Override
            public boolean canPlaceItem(int slot, ItemStack stack) {
                int currentAllowed = TraitAttachments.packSlotsFor(TraitAttachments.get(player));
                return slot >= 0 && slot < currentAllowed;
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
        for (int i = 0; i < allowedSlots && i < saved.size(); i++) {
            container.setItem(i, saved.get(i).copy());
        }
        player.openMenu(new SimpleMenuProvider(
                (syncId, inv, p) -> ChestMenu.threeRows(syncId, inv, container),
                Component.literal("Pack Saddle Storage (" + allowedSlots + " Slots)")
        ));
        return true;
    }

    private static void syncToAttachment(ServerPlayer player, Container container) {
        int allowedSlots = TraitAttachments.packSlotsFor(TraitAttachments.get(player));
        List<ItemStack> items = new ArrayList<>(TraitAttachments.MAX_PACK_INVENTORY_SLOTS);
        for (int i = 0; i < TraitAttachments.MAX_PACK_INVENTORY_SLOTS; i++) {
            items.add(i < allowedSlots ? container.getItem(i).copy() : ItemStack.EMPTY);
        }
        TraitAttachments.setPackInventory(player, items);
    }

    public static boolean sortMainAndPackInventory(ServerPlayer player) {
        Container inv = player.getInventory();
        List<ItemStack> mainRaw = new ArrayList<>(MAIN_INVENTORY_END - MAIN_INVENTORY_START);
        for (int slot = MAIN_INVENTORY_START; slot < MAIN_INVENTORY_END; slot++) {
            mainRaw.add(inv.getItem(slot).copy());
        }
        List<ItemStack> sortedMain = compactAndSortStacks(mainRaw, MAIN_INVENTORY_END - MAIN_INVENTORY_START);
        for (int i = 0; i < sortedMain.size(); i++) {
            inv.setItem(MAIN_INVENTORY_START + i, sortedMain.get(i));
        }
        inv.setChanged();
        player.inventoryMenu.broadcastChanges();

        int packSlots = TraitAttachments.packSlotsFor(TraitAttachments.get(player));
        if (packSlots > 0) {
            List<ItemStack> packRaw = TraitAttachments.getPackInventory(player);
            List<ItemStack> activeSlice = new ArrayList<>(packSlots);
            for (int i = 0; i < packSlots && i < packRaw.size(); i++) {
                activeSlice.add(packRaw.get(i).copy());
            }
            List<ItemStack> sortedPack = compactAndSortStacks(activeSlice, packSlots);
            List<ItemStack> padded = new ArrayList<>(TraitAttachments.MAX_PACK_INVENTORY_SLOTS);
            for (int i = 0; i < TraitAttachments.MAX_PACK_INVENTORY_SLOTS; i++) {
                padded.add(i < sortedPack.size() ? sortedPack.get(i) : ItemStack.EMPTY);
            }
            TraitAttachments.setPackInventory(player, padded);
        }

        if (player.level() instanceof ServerLevel level) {
            level.playSound(null, player.blockPosition(), SoundEvents.COPPER_PLACE, SoundSource.PLAYERS, 0.8f, 1.25f);
            level.sendParticles(ParticleTypes.WAX_ON, player.getX(), player.getY() + 1.0, player.getZ(), 10, 0.4, 0.4, 0.4, 0.05);
        }
        return true;
    }

    static List<ItemStack> compactAndSortStacks(List<ItemStack> input, int targetSlots) {
        List<ItemStack> merged = new ArrayList<>();
        for (ItemStack raw : input) {
            if (raw.isEmpty()) {
                continue;
            }
            ItemStack remaining = raw.copy();
            for (ItemStack existing : merged) {
                if (remaining.isEmpty()) {
                    break;
                }
                int max = existing.getMaxStackSize();
                if (existing.getCount() < max && ItemStack.isSameItemSameComponents(existing, remaining)) {
                    int move = Math.min(max - existing.getCount(), remaining.getCount());
                    existing.grow(move);
                    remaining.shrink(move);
                }
            }
            if (!remaining.isEmpty()) {
                merged.add(remaining);
            }
        }
        merged.sort(Comparator
                .comparing((ItemStack s) -> BuiltInRegistries.ITEM.getKey(s.getItem()).toString())
                .thenComparing(Comparator.comparingInt(ItemStack::getCount).reversed())
                .thenComparingInt(ItemStack::getDamageValue)
                .thenComparing(s -> s.getHoverName().getString(), String.CASE_INSENSITIVE_ORDER));
        List<ItemStack> result = new ArrayList<>(targetSlots);
        for (int i = 0; i < targetSlots; i++) {
            result.add(i < merged.size() ? merged.get(i) : ItemStack.EMPTY);
        }
        return result;
    }
}

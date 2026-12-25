package dev.biosplice.util;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

public final class PlayerItemDelivery {
    private PlayerItemDelivery() {}

    public static void giveOrDrop(ServerLevel level, ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        if (!player.getInventory().add(stack)) {
            player.spawnAtLocation(level, stack);
        }
    }

    public static void consumeOneIfNotCreative(ServerPlayer player, ItemStack held) {
        if (!player.isCreative()) {
            held.shrink(1);
        }
    }

    public static void damageToolIfNotCreative(ServerPlayer player, InteractionHand hand, ItemStack held, int amount) {
        if (!player.isCreative()) {
            EquipmentSlot slot = hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
            held.hurtAndBreak(amount, player, slot);
        }
    }
}

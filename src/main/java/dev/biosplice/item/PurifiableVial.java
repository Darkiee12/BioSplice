package dev.biosplice.item;

import net.minecraft.world.item.ItemStack;

public interface PurifiableVial {
    static boolean isPurifiable(ItemStack stack) {
        return stack instanceof ItemStack && !stack.isEmpty() && stack.getItem() instanceof PurifiableVial;
    }
}

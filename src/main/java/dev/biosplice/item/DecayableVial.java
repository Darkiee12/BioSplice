package dev.biosplice.item;

import net.minecraft.world.item.ItemStack;

public interface DecayableVial extends PurifiableVial {
    int basePurity(ItemStack stack);

    int effectivePurity(ItemStack stack, long gameTime);

    boolean isPreserved(ItemStack stack);

    boolean refreshCryo(ItemStack stack, long currentGameTime);

    static boolean isDecayable(ItemStack stack) {
        return stack instanceof ItemStack && !stack.isEmpty() && stack.getItem() instanceof DecayableVial;
    }

    static boolean refreshInCryo(ItemStack stack, long currentGameTime) {
        if (!(stack instanceof ItemStack) || stack.isEmpty()) {
            return false;
        }
        if (stack.getItem() instanceof DecayableVial vial) {
            return vial.refreshCryo(stack, currentGameTime);
        }
        return false;
    }
}

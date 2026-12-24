package dev.biosplice.mixin;

import dev.biosplice.morph.MorphBehaviorGapsHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Slot.class)
public abstract class ArmorSlotLockMixin {
    @Shadow
    @Final
    @Nullable
    public Container container;

    @Shadow
    public abstract int getContainerSlot();

    @Inject(method = "mayPickup", at = @At("HEAD"), cancellable = true)
    private void biosplice$lockArmorStandSelfUnequip(Player player, CallbackInfoReturnable<Boolean> cir) {
        if (!(player instanceof ServerPlayer actor)) {
            return;
        }
        if (!(this.container instanceof Inventory inventory)) {
            return;
        }
        int slotIndex = this.getContainerSlot();
        if (slotIndex < 36 || slotIndex > 39) {
            return;
        }
        if (inventory.player instanceof ServerPlayer target && !MorphBehaviorGapsHandler.canModifyArmorSlot(target, actor)) {
            cir.setReturnValue(false);
        }
    }
}

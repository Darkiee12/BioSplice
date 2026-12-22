package dev.biosplice.mixin;

import dev.biosplice.morph.ArmorStandMorphHandler;
import dev.biosplice.morph.BucketedPlayerHandler;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class CreativeArmorStandDupeMixin {
    @Shadow
    public abstract ServerPlayer getPlayer();

    @Inject(
            method = "handleSetCreativeModeSlot",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;hasInfiniteMaterials()Z"),
            cancellable = true
    )
    private void biosplice$guardCreativeArmorStandSlot(
            ServerboundSetCreativeModeSlotPacket packet,
            CallbackInfo ci
    ) {
        ServerPlayer actor = this.getPlayer();
        if (!actor.hasInfiniteMaterials()) {
            return;
        }
        int slotNum = packet.slotNum();
        ItemStack incoming = packet.itemStack();
        if (incoming.isEmpty() && slotNum >= 1 && slotNum <= 45) {
            ItemStack existing = actor.inventoryMenu.getSlot(slotNum).getItem();
            ArmorStandMorphHandler.onCreativeSlotCleared(actor, existing);
            BucketedPlayerHandler.onCreativeSlotCleared(actor, existing);
            return;
        }
        if (!ArmorStandMorphHandler.allowCreativeSlotPacket(actor, slotNum, incoming)
                || !BucketedPlayerHandler.allowCreativeSlotPacket(actor, slotNum, incoming)) {
            actor.inventoryMenu.broadcastFullState();
            ci.cancel();
        }
    }

    @Inject(method = "handleContainerClose", at = @At("TAIL"))
    private void biosplice$clearCreativeCursorGraceOnClose(
            ServerboundContainerClosePacket packet,
            CallbackInfo ci
    ) {
        ArmorStandMorphHandler.onCreativeInventoryClosed(this.getPlayer().getUUID());
        BucketedPlayerHandler.onCreativeInventoryClosed(this.getPlayer().getUUID());
    }
}

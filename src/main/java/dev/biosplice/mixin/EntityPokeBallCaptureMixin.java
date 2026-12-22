package dev.biosplice.mixin;

import dev.biosplice.compat.cobblemon.CobblemonPokeBallHandler;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntityPokeBallCaptureMixin {
    @Inject(method = "remove(Lnet/minecraft/world/entity/Entity$RemovalReason;)V", at = @At("HEAD"), cancellable = true)
    private void biosplice$protectTrackedCaptureBall(Entity.RemovalReason reason, CallbackInfo ci) {
        if (reason != Entity.RemovalReason.DISCARDED) {
            return;
        }
        Entity self = (Entity) (Object) this;
        if (CobblemonPokeBallHandler.shouldProtectCaptureBallFromDiscard(self)) {
            ci.cancel();
        }
    }
}

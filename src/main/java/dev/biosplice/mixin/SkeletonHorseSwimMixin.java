package dev.biosplice.mixin;

import dev.biosplice.morph.MorphBehaviorGapsHandler;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class SkeletonHorseSwimMixin {
    @Inject(method = "dismountsUnderwater", at = @At("HEAD"), cancellable = true)
    private void biosplice$allowSkeletonHorseAndNautilusUnderwaterRide(CallbackInfoReturnable<Boolean> cir) {
        Entity self = (Entity) (Object) this;
        if (MorphBehaviorGapsHandler.preventsUnderwaterDismount(self)) {
            cir.setReturnValue(false);
        }
    }
}

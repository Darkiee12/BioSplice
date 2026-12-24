package dev.biosplice.mixin;

import dev.biosplice.morph.MorphBehaviorGapsHandler;
import dev.biosplice.trait.TraitRuntimeHandler;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMilkProofMixin {
    @Inject(method = "removeAllEffects", at = @At("HEAD"), cancellable = true)
    private void biosplice$preserveMilkProofTraits(CallbackInfoReturnable<Boolean> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        switch (TraitRuntimeHandler.handleRemoveAllEffects(self)) {
            case HANDLED_CHANGED -> cir.setReturnValue(true);
            case HANDLED_NOOP -> cir.setReturnValue(false);
            case NOT_HANDLED -> {}
        }
    }

    @Inject(method = "decreaseAirSupply", at = @At("HEAD"), cancellable = true)
    private void biosplice$pauseNautilusMountAirDrain(int air, CallbackInfoReturnable<Integer> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (MorphBehaviorGapsHandler.pausesAirDrain(self)) {
            cir.setReturnValue(air);
        }
    }
}

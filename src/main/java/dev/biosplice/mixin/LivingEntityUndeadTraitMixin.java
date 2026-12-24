package dev.biosplice.mixin;

import dev.biosplice.trait.TraitRuntimeHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = LivingEntity.class, priority = 1100)
public abstract class LivingEntityUndeadTraitMixin {
    @Inject(method = "isInvertedHealAndHarm", at = @At("HEAD"), cancellable = true)
    private void biosplice$invertHealAndHarmForTrait(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Player player
                && TraitRuntimeHandler.hasDamageBehaviorKind(player, "undead_healing_inversion")) {
            cir.setReturnValue(true);
        }
    }
}

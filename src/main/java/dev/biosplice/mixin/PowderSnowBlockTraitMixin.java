package dev.biosplice.mixin;

import dev.biosplice.trait.TraitRuntimeHandler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.PowderSnowBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PowderSnowBlock.class)
public abstract class PowderSnowBlockTraitMixin {
    @Inject(method = "canEntityWalkOnPowderSnow", at = @At("HEAD"), cancellable = true)
    private static void biosplice$walkOnPowderSnowForTrait(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (entity instanceof Player player && TraitRuntimeHandler.hasPassiveBehaviorKind(player, "powder_snow_step")) {
            cir.setReturnValue(true);
        }
    }
}

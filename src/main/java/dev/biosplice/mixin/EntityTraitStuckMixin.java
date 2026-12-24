package dev.biosplice.mixin;

import dev.biosplice.trait.TraitRuntimeHandler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntityTraitStuckMixin {
    @Inject(method = "makeStuckInBlock", at = @At("HEAD"), cancellable = true)
    private void biosplice$ignoreStuckForTrait(BlockState state, Vec3 motionMultiplier, CallbackInfo ci) {
        if ((Object) this instanceof Player player) {
            if (state.is(Blocks.COBWEB) && TraitRuntimeHandler.hasPassiveBehaviorKind(player, "cobweb_immunity")) {
                ci.cancel();
            } else if (state.is(Blocks.SWEET_BERRY_BUSH) && TraitRuntimeHandler.hasPassiveBehaviorKind(player, "sweet_berry_immunity")) {
                ci.cancel();
            }
        }
    }
}

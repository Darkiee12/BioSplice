package dev.biosplice.mixin;

import dev.biosplice.trait.TraitEcologyRuntime;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
public abstract class MobTargetGuardMixin {
    @Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
    private void biosplice$guardTarget(@Nullable LivingEntity target, CallbackInfo ci) {
        if (target == null) {
            return;
        }
        Mob self = (Mob) (Object) this;
        if (TraitEcologyRuntime.shouldBlockMobTarget(self, target)) {
            ci.cancel();
        }
    }
}

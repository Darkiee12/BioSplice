package dev.biosplice.mixin;

import dev.biosplice.compat.cobblemon.CobblemonPokeBallHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Projectile.class)
public abstract class ProjectilePokeBallMixin {
    @Inject(method = "hitTargetOrDeflectSelf", at = @At("HEAD"), cancellable = true)
    private void biosplice$interceptCobblemonPokeBall(HitResult hitResult, CallbackInfoReturnable<ProjectileDeflection> cir) {
        if (!(hitResult instanceof EntityHitResult entityHit)) {
            return;
        }
        if (!(entityHit.getEntity() instanceof ServerPlayer target)) {
            return;
        }
        Projectile self = (Projectile) (Object) this;
        if (!CobblemonPokeBallHandler.isCobblemonPokeBall(self)) {
            return;
        }
        if (CobblemonPokeBallHandler.onPokeBallHitPlayer(self, target)) {
            cir.setReturnValue(ProjectileDeflection.NONE);
        }
    }
}

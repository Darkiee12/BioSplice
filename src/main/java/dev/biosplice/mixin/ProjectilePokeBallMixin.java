package dev.biosplice.mixin;

import dev.biosplice.compat.cobblemon.CobblemonPokeBallHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Projectile.class)
public abstract class ProjectilePokeBallMixin {
    @Shadow
    protected abstract ProjectileDeflection hitTargetOrDeflectSelf(HitResult hitResult);

    @Inject(method = "hitTargetOrDeflectSelf", at = @At("HEAD"), cancellable = true)
    private void biosplice$interceptCobblemonPokeBall(HitResult hitResult, CallbackInfoReturnable<ProjectileDeflection> cir) {
        Projectile self = (Projectile) (Object) this;
        if (CobblemonPokeBallHandler.isTrackedCaptureBall(self.getUUID())) {
            cir.setReturnValue(ProjectileDeflection.NONE);
            return;
        }
        if (!(hitResult instanceof EntityHitResult entityHit)) {
            return;
        }
        if (!(entityHit.getEntity() instanceof ServerPlayer target)) {
            return;
        }
        if (!CobblemonPokeBallHandler.isCobblemonPokeBall(self)) {
            return;
        }
        switch (CobblemonPokeBallHandler.handlePokeBallHitPlayer(self, target)) {
            case CobblemonPokeBallHandler.HitAction.RedirectToProxy(net.minecraft.world.entity.Entity proxyEntity) ->
                    cir.setReturnValue(this.hitTargetOrDeflectSelf(new EntityHitResult(proxyEntity, entityHit.getLocation())));
            case CobblemonPokeBallHandler.HitAction.HandledFallback _ ->
                    cir.setReturnValue(ProjectileDeflection.NONE);
            case CobblemonPokeBallHandler.HitAction.Ignore _ -> {
            }
        }
    }
}

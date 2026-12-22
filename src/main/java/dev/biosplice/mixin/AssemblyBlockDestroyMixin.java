package dev.biosplice.mixin;

import dev.biosplice.assembly.AssemblyLockManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Level.class)
public abstract class AssemblyBlockDestroyMixin {
    @Inject(
            method = "destroyBlock(Lnet/minecraft/core/BlockPos;ZLnet/minecraft/world/entity/Entity;I)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void biosplice$protectLockedAssembliesFromDestroyBlock(
            BlockPos pos,
            boolean dropBlock,
            @Nullable Entity entity,
            int recursionLeft,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if ((Object) this instanceof ServerLevel serverLevel && AssemblyLockManager.isProtected(serverLevel, pos)) {
            cir.setReturnValue(false);
        }
    }
}

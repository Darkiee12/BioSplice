package dev.biosplice.mixin;

import dev.biosplice.assembly.AssemblyLockManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerExplosion;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(ServerExplosion.class)
public abstract class AssemblyExplosionMixin {
    @Shadow
    public abstract ServerLevel level();

    @Inject(method = "calculateExplodedPositions", at = @At("RETURN"), cancellable = true)
    private void biosplice$protectLockedAssembliesFromExplosions(CallbackInfoReturnable<List<BlockPos>> cir) {
        List<BlockPos> positions = cir.getReturnValue();
        if (positions == null || positions.isEmpty()) {
            return;
        }
        List<BlockPos> filtered = AssemblyLockManager.filterExplosionTargets(this.level(), positions);
        if (filtered.size() != positions.size()) {
            cir.setReturnValue(filtered);
        }
    }
}

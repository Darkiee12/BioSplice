package dev.biosplice.client.mixin;

import dev.biosplice.client.compat.figura.ClientPreviewEntityRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
    @Inject(method = "getEntity(I)Lnet/minecraft/world/entity/Entity;", at = @At("HEAD"), cancellable = true)
    private void biosplice$resolvePreviewEntity(int id, CallbackInfoReturnable<@Nullable Entity> cir) {
        if (id < 0 && ClientPreviewEntityRegistry.lookup(id) instanceof ClientPreviewEntityRegistry.Lookup.Present(Entity entity)) {
            cir.setReturnValue(entity);
        }
    }
}

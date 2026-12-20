package dev.biosplice.mixin;

import dev.biosplice.identity.MorphDisplayNameResolver;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
public abstract class ServerPlayerNameMixin {
    @Inject(method = "getTabListDisplayName", at = @At("RETURN"), cancellable = true)
    private void biosplice$overrideMorphTabListName(CallbackInfoReturnable<Component> cir) {
        MorphDisplayNameResolver.ResolvedName resolved = MorphDisplayNameResolver.resolve((ServerPlayer) (Object) this);
        if (resolved instanceof MorphDisplayNameResolver.ResolvedName.Override(String displayName)) {
            cir.setReturnValue(Component.literal(displayName));
        }
    }
}

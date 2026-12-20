package dev.biosplice.mixin;

import dev.biosplice.identity.MorphDisplayNameResolver;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class PlayerNameMixin {
    @Inject(method = "getDisplayName", at = @At("RETURN"), cancellable = true)
    private void biosplice$overrideMorphDisplayName(CallbackInfoReturnable<Component> cir) {
        MorphDisplayNameResolver.ResolvedName resolved = MorphDisplayNameResolver.resolve((Player) (Object) this);
        if (resolved instanceof MorphDisplayNameResolver.ResolvedName.Override(String displayName)) {
            cir.setReturnValue(Component.literal(displayName));
        }
    }
}

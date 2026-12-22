package dev.biosplice.client.mixin;

import com.mojang.authlib.GameProfile;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.client.identity.ClientDisguiseCache;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerInfo.class)
public abstract class PlayerInfoMixin {
    @Shadow
    public abstract GameProfile getProfile();

    @Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
    private void biosplice$overrideDisguisedSkin(CallbackInfoReturnable<PlayerSkin> cir) {
        if (ClientDisguiseCache.isDisguiseSuppressed()) {
            return;
        }
        GameProfile profile = this.getProfile();
        if (!(profile instanceof GameProfile)) {
            return;
        }
        if (ClientDisguiseCache.getCustomSkin(profile.id(), cir.getReturnValue()) instanceof ClientDisguiseCache.CustomSkinResult.Custom(PlayerSkin custom)) {
            cir.setReturnValue(custom);
        }
    }

    @Inject(method = "getTabListDisplayName", at = @At("RETURN"), cancellable = true)
    private void biosplice$overrideDisguisedTabName(CallbackInfoReturnable<Component> cir) {
        if (ClientDisguiseCache.isDisguiseSuppressed()) {
            return;
        }
        GameProfile profile = this.getProfile();
        if (!(profile instanceof GameProfile)) {
            return;
        }
        if (ClientMorphState.hasCustomSubjectNameForEntity(-1, profile.id())) {
            ClientMorphState.activeOverheadNameForEntity(-1, profile.id())
                    .ifPresent(name -> cir.setReturnValue(Component.literal(name)));
            return;
        }
        if (ClientDisguiseCache.getOverrideName(profile.id()) instanceof ClientDisguiseCache.OverrideName.Named(String overrideName)) {
            cir.setReturnValue(Component.literal(overrideName));
            return;
        }
        ClientMorphState.activeOverheadNameForEntity(-1, profile.id())
                .ifPresent(name -> cir.setReturnValue(Component.literal(name)));
    }
}

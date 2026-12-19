package dev.biosplice.client.mixin;

import dev.biosplice.client.ClientMorphState;
import dev.biosplice.network.UseMobAbilityPayload;
import dev.tocraft.walkers.ability.AbilityRegistry;
import dev.tocraft.walkers.api.PlayerAbilities;
import dev.tocraft.walkers.api.PlayerShape;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftMixin {
    @Shadow
    public LocalPlayer player;

    @Inject(method = "startUseItem", at = @At("TAIL"))
    private void biosplice$triggerRightClickMobAbility(CallbackInfo ci) {
        if (this.player == null || this.player.isSpectator() || ClientMorphState.isInsideChamber()) {
            return;
        }
        if (!this.player.getMainHandItem().isEmpty() || !this.player.getOffhandItem().isEmpty()) {
            return;
        }
        LivingEntity shape = PlayerShape.getCurrentShape(this.player);
        if (shape != null && AbilityRegistry.has(shape) && PlayerAbilities.canUseAbility(this.player)) {
            ClientPlayNetworking.send(new UseMobAbilityPayload());
        }
    }
}

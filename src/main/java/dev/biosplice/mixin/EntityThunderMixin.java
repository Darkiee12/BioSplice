package dev.biosplice.mixin;

import dev.biosplice.morph.MorphConversionHandler;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntityThunderMixin {
    @Inject(method = "thunderHit", at = @At("TAIL"))
    private void biosplice$handleMorphedLightning(ServerLevel level, LightningBolt lightning, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player) {
            MorphConversionHandler.onLightningStrike(level, player, lightning);
        }
    }
}

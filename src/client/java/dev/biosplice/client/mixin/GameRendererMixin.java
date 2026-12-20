package dev.biosplice.client.mixin;

import dev.biosplice.client.ClientMorphState;
import dev.biosplice.morph.MorphPhase;
import dev.tocraft.walkers.api.PlayerShape;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @ModifyVariable(method = "checkEntityPostEffect", at = @At("HEAD"), argsOnly = true)
    private Entity biosplice$applyMorphedEyesight(Entity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (entity instanceof Player player
                && player == mc.player
                && ClientMorphState.phase() == MorphPhase.MORPHED
                && mc.options != null
                && mc.options.getCameraType().isFirstPerson()) {
            LivingEntity shape = PlayerShape.getCurrentShape(player);
            if (shape != null) {
                return shape;
            }
        }
        return entity;
    }
}

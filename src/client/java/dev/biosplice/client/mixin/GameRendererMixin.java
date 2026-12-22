package dev.biosplice.client.mixin;

import dev.biosplice.client.ClientMobTextureCache;
import dev.biosplice.client.ClientMorphState;
import dev.tocraft.walkers.api.PlayerShape;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;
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
                && ClientMorphState.shouldApplyTargetMobVision(mc)) {
            LivingEntity shape = PlayerShape.getCurrentShape(player);
            if (shape != null) {
                return shape;
            }
            String mobId = ClientMorphState.mobId();
            if (mobId != null && !mobId.isBlank()) {
                Identifier parsed = Identifier.tryParse(mobId);
                if (parsed != null) {
                    if (ClientMobTextureCache.getPreviewEntity(
                            parsed,
                            ClientMorphState.targetBaby(),
                            ClientMorphState.targetVariant()
                    ) instanceof ClientMobTextureCache.PreviewEntityResult.Ready(LivingEntity preview)) {
                        return preview;
                    }
                }
            }
        }
        return entity;
    }
}

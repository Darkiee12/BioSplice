package dev.biosplice.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.biosplice.client.compat.CobblemonDissolveRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    @Inject(method = "submit", at = @At("TAIL"))
    private void biosplice$submitCustomDissolveOverlay(
            EntityRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState,
            CallbackInfo ci
    ) {
        if ((Object) this instanceof LivingEntityRenderer<?, ?, ?>) {
            return;
        }
        if (state instanceof LivingEntityRenderState livingState) {
            CobblemonDissolveRenderer.trySubmitOverlay(
                    (EntityRenderer<?, ?>) (Object) this,
                    livingState,
                    poseStack,
                    collector
            );
        }
    }
}

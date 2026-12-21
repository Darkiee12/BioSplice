package dev.biosplice.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.client.compat.CobblemonDissolveRenderer;
import dev.biosplice.identity.MorphDisplayNameResolver;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    @ModifyVariable(
            method = "createRenderState(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0
    )
    private float biosplice$restoreShapePartialTicks(float partialTicks, Entity entity) {
        if (entity instanceof LivingEntity living) {
            Minecraft mc = Minecraft.getInstance();
            var ownerOpt = ClientMorphState.findShapeOwnerPlayer(living, mc);
            if (ownerOpt.isPresent()) {
                float effectivePt = partialTicks == 1.0f
                        ? mc.getDeltaTracker().getGameTimeDeltaPartialTick(false)
                        : partialTicks;
                ClientMorphState.ensureClientShapeSynced(mc, ownerOpt.get(), effectivePt);
                return effectivePt;
            }
        }
        return partialTicks;
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void biosplice$overrideMorphNameTag(Entity entity, EntityRenderState state, float partialTicks, CallbackInfo ci) {
        if (state.nameTag != null && entity instanceof Player player) {
            MorphDisplayNameResolver.ResolvedName resolved = MorphDisplayNameResolver.resolve(player);
            if (resolved instanceof MorphDisplayNameResolver.ResolvedName.Override(String displayName)) {
                state.nameTag = Component.literal(displayName);
            }
        }
    }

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

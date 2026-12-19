package dev.biosplice.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.compat.MobArchetype;
import dev.biosplice.compat.MobCompatRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import virtuoel.pehkui.api.ScaleTypes;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V", at = @At("TAIL"))
    private void biosplice$transitionMobSpinePosture(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float scale, CallbackInfo ci) {
        if (state instanceof AvatarRenderState) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }

        float growth = 0.0f;
        boolean sourceQuad = false;
        boolean targetQuad = false;
        boolean matched = false;

        LivingEntity shape = ClientMorphState.matchPlayerShapeForRenderState(state, mc);
        if (shape != null) {
            matched = true;
            if (mc.player != null) {
                float delta = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
                float playerW = Math.max(0.15f, ScaleTypes.WIDTH.getScaleData(mc.player).getScale(delta));
                float playerH = Math.max(0.15f, ScaleTypes.HEIGHT.getScaleData(mc.player).getScale(delta));
                float shapeW = Math.max(0.15f, ScaleTypes.WIDTH.getScaleData(shape).getScale(delta));
                float shapeH = Math.max(0.15f, ScaleTypes.HEIGHT.getScaleData(shape).getScale(delta));
                float relW = playerW / shapeW;
                float relH = playerH / shapeH;
                if (Math.abs(relW - 1.0f) > 0.005f || Math.abs(relH - 1.0f) > 0.005f) {
                    poseStack.scale(relW, relH, relW);
                }
            }
            growth = ClientMorphState.anatomyGrowthProgress();
            MobArchetype srcArch = MobCompatRegistry.inferArchetype(shape);
            sourceQuad = srcArch == MobArchetype.QUADRUPED
                    || srcArch == MobArchetype.AQUATIC
                    || ClientMorphState.isQuadrupedSource();
            targetQuad = ClientMorphState.isQuadrupedTarget();
        }

        if (!matched) {
            ClientMorphState.MobMorphMatch match = ClientMorphState.findMobMorphForRenderState(state, mc);
            if (match != null) {
                matched = true;
                growth = match.visual().anatomyGrowthProgress();
                MobArchetype srcArch = MobCompatRegistry.inferArchetype(match.entity());
                String srcId = BuiltInRegistries.ENTITY_TYPE.getKey(match.entity().getType()).toString();
                sourceQuad = srcArch == MobArchetype.QUADRUPED
                        || srcArch == MobArchetype.AQUATIC
                        || ClientMorphState.isQuadrupedMobId(srcId, false, "");
                targetQuad = ClientMorphState.isQuadrupedMobId(
                        match.visual().targetMobId(),
                        match.visual().targetBaby(),
                        match.visual().targetVariant()
                );
            }
        }

        if (!matched || growth <= 0.02f) {
            return;
        }

        if (sourceQuad && !targetQuad) {
            float pivotY = Math.max(0.28f, state.boundingBoxHeight * 0.55f);
            poseStack.translate(0.0, pivotY + 0.16 * growth, 0.0);
            poseStack.mulPose(new Matrix4f().rotate(Axis.XP.rotationDegrees(74.0f * growth)));
            poseStack.translate(0.0, -pivotY, 0.0);
        } else if (!sourceQuad && targetQuad) {
            float pivotY = Math.max(0.45f, state.boundingBoxHeight * 0.45f);
            poseStack.translate(0.0, pivotY, 0.0);
            poseStack.mulPose(new Matrix4f().rotate(Axis.XP.rotationDegrees(-74.0f * growth)));
            poseStack.translate(0.0, -pivotY * (1.0f - 0.20f * growth), 0.0);
        }
    }
}

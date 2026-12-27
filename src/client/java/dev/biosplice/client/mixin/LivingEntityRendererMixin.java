package dev.biosplice.client.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.biosplice.chimera.ChimeraAttachments;
import dev.biosplice.client.ChimeraRenderLayer;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.client.compat.figura.ClientAvatarMorphController;
import dev.biosplice.compat.MobArchetype;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.compat.cobblemon.CobblemonMotionPose;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import virtuoel.pehkui.api.ScaleTypes;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    @Unique
    private sealed interface AvatarUuidLookup permits AvatarUuidLookup.Missing, AvatarUuidLookup.Found {
        enum Missing implements AvatarUuidLookup { INSTANCE }

        record Found(UUID uuid) implements AvatarUuidLookup {}
    }

    @Unique
    private static AvatarUuidLookup biosplice$resolveAvatarUuid(Minecraft mc, int entityId) {
        if (mc.level instanceof ClientLevel && mc.level.getEntity(entityId) instanceof Entity entity) {
            return new AvatarUuidLookup.Found(entity.getUUID());
        }
        if (mc.player instanceof LocalPlayer && mc.player.getId() == entityId) {
            return new AvatarUuidLookup.Found(mc.player.getUUID());
        }
        return AvatarUuidLookup.Missing.INSTANCE;
    }

    @Inject(method = "getRenderType", at = @At("HEAD"), cancellable = true)
    private void biosplice$suppressVanillaBodyForActiveAvatar(
            LivingEntityRenderState state,
            boolean bodyVisible,
            boolean translucent,
            boolean glowing,
            CallbackInfoReturnable<@Nullable RenderType> cir
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (state instanceof AvatarRenderState avatarState && avatarState.id >= 0) {
            if (biosplice$resolveAvatarUuid(mc, avatarState.id) instanceof AvatarUuidLookup.Found(UUID playerUuid)) {
                if (ClientAvatarMorphController.shouldSuppressVanillaModelSubmit(avatarState.id, playerUuid)
                        || dev.biosplice.client.ClientEggState.shouldSuppressVanillaPlayerModel(playerUuid)
                        || dev.biosplice.client.ClientEggState.activePlayerAlpha(playerUuid) < 0.99f) {
                    cir.setReturnValue(null);
                }
            }
            return;
        }
        if (ClientMorphState.matchAnyPlayerShapeForRenderState(state, mc) instanceof ClientMorphState.PlayerShapeLookup.Found(var matchedOwner, var ignoredShape)) {
            if (dev.biosplice.client.ClientEggState.shouldSuppressVanillaPlayerModel(matchedOwner.getUUID())) {
                cir.setReturnValue(null);
            }
        }
    }

    @Inject(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void biosplice$suppressHiddenEggSubject(
            LivingEntityRenderState state,
            PoseStack poseStack,
            net.minecraft.client.renderer.SubmitNodeCollector collector,
            net.minecraft.client.renderer.state.level.CameraRenderState cameraState,
            CallbackInfo ci
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (state instanceof AvatarRenderState avatarState && avatarState.id >= 0) {
            if (biosplice$resolveAvatarUuid(mc, avatarState.id) instanceof AvatarUuidLookup.Found(UUID playerUuid)) {
                if (dev.biosplice.client.ClientEggState.shouldSuppressVanillaPlayerModel(playerUuid)) {
                    ci.cancel();
                }
            }
            return;
        }
        if (ClientMorphState.matchAnyPlayerShapeForRenderState(state, mc) instanceof ClientMorphState.PlayerShapeLookup.Found(var matchedOwner, var ignoredShape)) {
            if (dev.biosplice.client.ClientEggState.shouldSuppressVanillaPlayerModel(matchedOwner.getUUID())) {
                ci.cancel();
            }
        }
    }

    @Inject(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Ljava/lang/Object;)V", shift = At.Shift.BEFORE)
    )
    private void biosplice$beginLayerSetup(CallbackInfo ci) {
        ClientAvatarMorphController.beginLayerAndAvatarSetup();
    }

    @Inject(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Ljava/lang/Object;)V", shift = At.Shift.AFTER)
    )
    private void biosplice$endLayerSetup(CallbackInfo ci) {
        ClientAvatarMorphController.endLayerAndAvatarSetup();
    }
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V", at = @At("TAIL"))
    private void biosplice$captureChimeraState(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
        ChimeraRenderLayer.recordState(state, ChimeraAttachments.get(entity));
        Minecraft mc = Minecraft.getInstance();
        int ownerId = -1;
        if (!(state instanceof AvatarRenderState)) {
            Optional<Player> ownerOpt = ClientMorphState.findShapeOwnerPlayer(entity, mc);
            if (ownerOpt.isPresent()) {
                Player owner = ownerOpt.get();
                ownerId = owner.getId();
                float ownerSpeed = owner.walkAnimation.speed(partialTicks);
                float ownerPos = owner.walkAnimation.position(partialTicks);
                double dx = owner.getX() - owner.xo;
                double dz = owner.getZ() - owner.zo;
                double dispSq = dx * dx + dz * dz;
                double vx = owner.getDeltaMovement().x;
                double vz = owner.getDeltaMovement().z;
                double velSq = vx * vx + vz * vz;
                float effectiveSpeed = CobblemonMotionPose.resolveEffectiveWalkSpeed(ownerSpeed, Math.max(dispSq, velSq));
                state.walkAnimationSpeed = effectiveSpeed;
                if (ownerSpeed > 0.001f || effectiveSpeed <= 0.01f) {
                    state.walkAnimationPos = ownerPos;
                } else {
                    state.walkAnimationPos = (owner.tickCount + partialTicks) * 0.65f;
                }
            }
        }
        if (state instanceof dev.biosplice.client.ChimeraRenderStateAccess access) {
            access.biosplice$setShapeOwnerId(ownerId);
        }
    }

    @Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V", at = @At("TAIL"))
    private void biosplice$transitionMobSpinePosture(LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float scale, CallbackInfo ci) {
        if (state instanceof AvatarRenderState) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.level instanceof ClientLevel)) {
            return;
        }

        float growth = 0.0f;
        boolean sourceQuad = false;
        boolean targetQuad = false;
        boolean matched = false;

        if (ClientMorphState.matchAnyPlayerShapeForRenderState(state, mc) instanceof ClientMorphState.PlayerShapeLookup.Found(var matchedOwner, var shape)
                && ClientMorphState.pushRenderSubject(matchedOwner.getId())) {
            try {
                matched = true;
                float delta = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
                float playerW = Math.max(0.15f, ScaleTypes.WIDTH.getScaleData(matchedOwner).getScale(delta));
                float playerH = Math.max(0.15f, ScaleTypes.HEIGHT.getScaleData(matchedOwner).getScale(delta));
                float shapeW = Math.max(0.15f, ScaleTypes.WIDTH.getScaleData(shape).getScale(delta));
                float shapeH = Math.max(0.15f, ScaleTypes.HEIGHT.getScaleData(shape).getScale(delta));
                float relW = playerW / shapeW;
                float relH = playerH / shapeH;
                if (Math.abs(relW - 1.0f) > 0.005f || Math.abs(relH - 1.0f) > 0.005f) {
                    poseStack.scale(relW, relH, relW);
                }
                float sway = dev.biosplice.client.ClientEggState.activeBuoyancySwayDegrees(matchedOwner.getUUID(), delta);
                if (Math.abs(sway) > 0.05f) {
                    dev.biosplice.client.ClientRenderMath.rotateXDeg(poseStack, sway);
                    dev.biosplice.client.ClientRenderMath.rotateZDeg(poseStack, sway * 0.65f);
                }
                growth = ClientMorphState.spineTiltProgress();
                MobArchetype srcArch = MobCompatRegistry.inferArchetype(shape);
                sourceQuad = srcArch == MobArchetype.QUADRUPED
                        || srcArch == MobArchetype.AQUATIC
                        || ClientMorphState.isQuadrupedSource();
                targetQuad = ClientMorphState.isQuadrupedTarget();
            } finally {
                ClientMorphState.popRenderSubject();
            }
        }

        if (!matched
                && ClientMorphState.findMobMorphForRenderState(state, mc) instanceof ClientMorphState.MobMorphLookup.Found(var mobEntity, var mobVis)) {
            matched = true;
            growth = mobVis.spineTiltProgress();
            MobArchetype srcArch = MobCompatRegistry.inferArchetype(mobEntity);
            String srcId = BuiltInRegistries.ENTITY_TYPE.getKey(mobEntity.getType()).toString();
            sourceQuad = srcArch == MobArchetype.QUADRUPED
                    || srcArch == MobArchetype.AQUATIC
                    || ClientMorphState.isQuadrupedMobId(srcId, false, "");
            targetQuad = ClientMorphState.isQuadrupedMobId(
                    mobVis.targetMobId(),
                    mobVis.targetBaby(),
                    mobVis.targetVariant()
            );
        }

        if (!matched || growth <= 0.02f) {
            return;
        }

        if (sourceQuad && !targetQuad) {
            float pivotY = Math.max(0.28f, state.boundingBoxHeight * 0.55f);
            poseStack.translate(0.0, pivotY + 0.16 * growth, 0.0);
            dev.biosplice.client.ClientRenderMath.rotateXDeg(poseStack, 74.0f * growth);
            poseStack.translate(0.0, -pivotY, 0.0);
        } else if (!sourceQuad && targetQuad) {
            float pivotY = Math.max(0.45f, state.boundingBoxHeight * 0.45f);
            poseStack.translate(0.0, pivotY, 0.0);
            dev.biosplice.client.ClientRenderMath.rotateXDeg(poseStack, -74.0f * growth);
            poseStack.translate(0.0, -pivotY * (1.0f - 0.20f * growth), 0.0);
        }
    }
}

package dev.biosplice.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.biosplice.client.BioSpliceMorphLayer;
import dev.biosplice.client.ClientMobModelMorpher;
import dev.biosplice.client.ClientMobTextureCache;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.client.DirectionalMorphSkinCache;
import dev.biosplice.client.FirstPersonHandRenderPolicy;
import dev.biosplice.client.compat.figura.ClientAvatarMorphController;
import dev.biosplice.client.identity.ClientDisguiseCache;
import dev.biosplice.morph.DirectionalSkinMath;
import dev.biosplice.morph.FirstPersonHandPlan;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("HEAD"))
    private void biosplice$syncClientShapeBeforeRender(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
        if (entity.getId() <= -30000) {
            ClientDisguiseCache.setDisguiseSuppressed(true);
        }
        Minecraft mc = Minecraft.getInstance();
        if (entity instanceof net.minecraft.world.entity.player.Player player) {
            ClientMorphState.ensureClientShapeSynced(mc, player, partialTicks);
        }
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"))
    private void biosplice$applyDisguisedPlayerSkin(Avatar entity, AvatarRenderState state, float partialTicks, CallbackInfo ci) {
        boolean isOriginalPlayerPreview = entity.getId() <= -30000;
        if (isOriginalPlayerPreview) {
            ClientDisguiseCache.setDisguiseSuppressed(false);
        }
        UUID entityUuid = entity.getUUID();
        ClientDisguiseCache.OverrideName overrideName = ClientDisguiseCache.OverrideName.None.INSTANCE;
        if (!isOriginalPlayerPreview) {
            if (ClientDisguiseCache.getCustomSkin(entityUuid, state.skin) instanceof ClientDisguiseCache.CustomSkinResult.Custom(PlayerSkin customDisguiseSkin)) {
                state.skin = customDisguiseSkin;
            }
            overrideName = ClientDisguiseCache.getOverrideName(entityUuid);
            if (overrideName instanceof ClientDisguiseCache.OverrideName.Named(String name) && state.nameTag instanceof Component) {
                state.nameTag = Component.literal(name);
            } else if (state.nameTag instanceof Component && ClientAvatarMorphController.isCustomAvatarActive(state.id)) {
                ClientAvatarMorphController.activeDisplayLabel(state.id)
                        .ifPresent(label -> state.nameTag = Component.literal(label));
            }
        }

        Minecraft mc = Minecraft.getInstance();
        if (!(mc.player instanceof LocalPlayer) || state.id < 0 || !ClientMorphState.pushRenderSubject(state.id)) {
            return;
        }
        try {
            if (!isOriginalPlayerPreview && ClientMorphState.isBloodExtractorLocked()) {
                float lockedBodyYaw = ClientMorphState.bloodExtractorBodyYaw();
                state.bodyRot = lockedBodyYaw;
                state.yRot = net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(entity.getYHeadRot() - lockedBodyYaw), -55.0f, 55.0f);
            }
            if (!isOriginalPlayerPreview && state.nameTag instanceof Component
                    && (overrideName instanceof ClientDisguiseCache.OverrideName.None || ClientMorphState.subjectName().isCustom())) {
                ClientMorphState.activeOverheadName().ifPresent(name -> state.nameTag = Component.literal(name));
            }
            boolean activeFigura = !isOriginalPlayerPreview && ClientAvatarMorphController.isCustomAvatarActive(state.id);
            if (ClientMorphState.shouldStripClothes() || activeFigura) {
                state.showCape = false;
                state.showExtraEars = false;
                state.showHat = false;
                state.showJacket = false;
                state.showLeftSleeve = false;
                state.showRightSleeve = false;
                state.showLeftPants = false;
                state.showRightPants = false;
            }
            if (ClientMorphState.shouldStripClothes()) {
                state.arrowCount = 0;
                state.stingerCount = 0;
                state.parrotOnLeftShoulder = null;
                state.parrotOnRightShoulder = null;
                state.headEquipment = ItemStack.EMPTY;
                state.chestEquipment = ItemStack.EMPTY;
                state.legsEquipment = ItemStack.EMPTY;
                state.feetEquipment = ItemStack.EMPTY;
            }
            if (!ClientMorphState.hasTargetPlayerSkin() || !(mc.getConnection() instanceof ClientPacketListener conn)) {
                return;
            }
            try {
                UUID targetUuid = UUID.fromString(ClientMorphState.targetSkinUuid());
                if (conn.getPlayerInfo(targetUuid) instanceof PlayerInfo info
                        && ClientDisguiseCache.getOriginalSkin(info) instanceof PlayerSkin orig) {
                    state.skin = orig;
                }
            } catch (IllegalArgumentException ignored) {
            }
        } finally {
            ClientMorphState.popRenderSubject();
        }
    }

    @Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V", at = @At("TAIL"))
    private void biosplice$tiltQuadrupedSpine(AvatarRenderState state, PoseStack poseStack, float bodyRot, float scale, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.player instanceof LocalPlayer) || state.id < 0) {
            return;
        }
        boolean appliedMorphTilt = false;
        if (mc.level instanceof net.minecraft.client.multiplayer.ClientLevel eggLvl
                && eggLvl.getEntity(state.id) instanceof net.minecraft.world.entity.player.Player eggPlayer) {
            float eggMorph = dev.biosplice.client.ClientEggState.activeMorphFactor(eggPlayer.getUUID());
            if (eggMorph > 0.005f) {
                var profileOpt = dev.biosplice.client.ClientEggState.activeMorphProfile(eggPlayer.getUUID());
                if (profileOpt.isPresent()) {
                    var profile = profileOpt.orElseThrow();
                    float s = profile.babyScaleRange().sample(dev.biosplice.domain.eggchamber.NormalizedProgress.ofClamped(eggMorph));
                    poseStack.scale(s, s, s);
                    float pitchDeg = (float) Math.toDegrees(profile.pose().body().pitchRad()) * eggMorph * 1.4f;
                    if (Math.abs(pitchDeg) > 0.1f) {
                        poseStack.translate(0.0, 0.55 * eggMorph, 0.0);
                        dev.biosplice.client.ClientRenderMath.rotateXDeg(poseStack, -pitchDeg);
                        poseStack.translate(0.0, -0.42 * eggMorph, 0.0);
                        appliedMorphTilt = true;
                    }
                }
            }
        }
        if (ClientMorphState.pushRenderSubject(state.id)) {
            try {
                float babyP = ClientMorphState.babyScaleProgress();
                float spineP = ClientMorphState.spineTiltProgress();
                float babyScale = (ClientMorphState.targetBaby() && babyP > 0.02f) ? (1.0f - 0.50f * babyP) : 1.0f;
                float avatarScale = babyScale * ClientMorphState.visualHitboxFitScale();
                if (Math.abs(avatarScale - 1.0f) > 0.005f) {
                    poseStack.scale(avatarScale, avatarScale, avatarScale);
                }
                if (ClientMorphState.hasHorizontalSpineTarget() && spineP > 0.02f) {
                    poseStack.translate(0.0, 0.72 * spineP, 0.0);
                    dev.biosplice.client.ClientRenderMath.rotateXDeg(poseStack, -76.0f * spineP);
                    poseStack.translate(0.0, -0.58 * spineP, 0.0);
                    appliedMorphTilt = true;
                }
            } finally {
                ClientMorphState.popRenderSubject();
            }
        }
        if (!appliedMorphTilt
                && mc.level instanceof net.minecraft.client.multiplayer.ClientLevel level
                && level.getEntity(state.id) instanceof net.minecraft.world.entity.player.Player player
                && !player.isVisuallySwimming()
                && !player.isPassenger()
                && !player.isFallFlying()
                && !player.isSleeping()) {
            float traitSpineTilt = dev.biosplice.block.GeneSculptorBlockEntity.clientSpineTilt(level, player.getUUID());
            dev.biosplice.domain.trait.SpinePosture posture = dev.biosplice.trait.TraitAttachments.get(player).sculpt().posture();
            float effectiveTilt = traitSpineTilt >= 0.0f
                    ? traitSpineTilt
                    : (posture.isHorizontalLike() ? 1.0f : 0.0f);
            if (effectiveTilt > 0.005f) {
                poseStack.translate(0.0, 0.72 * effectiveTilt, 0.0);
                dev.biosplice.client.ClientRenderMath.rotateXDeg(poseStack, -84.0f * effectiveTilt);
                poseStack.translate(0.0, -1.056 * effectiveTilt, 0.0);
                if (posture == dev.biosplice.domain.trait.SpinePosture.LATERAL && !player.isInWater() && traitSpineTilt < 0.0f) {
                    float wiggle = (float) Math.sin((player.tickCount + state.ageInTicks) * 0.45) * 10.0f;
                    poseStack.translate(0.0, 0.18, 0.0);
                    dev.biosplice.client.ClientRenderMath.rotateZDeg(poseStack, 90.0f + wiggle);
                }
            }
        }
    }

    @ModifyVariable(method = "renderHand", at = @At("HEAD"), argsOnly = true)
    private boolean biosplice$stripFirstPersonSleeve(boolean sleeve) {
        if (!(((AvatarRenderer<?>) (Object) this).getModel() instanceof net.minecraft.client.model.player.PlayerModel playerModel)) {
            return sleeve;
        }
        FirstPersonHandRenderPolicy.FirstPersonHandDecision decision =
                FirstPersonHandRenderPolicy.resolve(Minecraft.getInstance(), playerModel, playerModel.rightArm);
        return switch (decision.sleevePolicy()) {
            case KEEP_VANILLA -> sleeve;
            case STRIP -> false;
        };
    }

    @Inject(method = "renderHand", at = @At("HEAD"), cancellable = true)
    private void biosplice$morphHandPose(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            int packedLight,
            Identifier texture,
            ModelPart arm,
            boolean sleeve,
            CallbackInfo ci
    ) {
        if (!(((AvatarRenderer<?>) (Object) this).getModel() instanceof net.minecraft.client.model.player.PlayerModel playerModel)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        FirstPersonHandRenderPolicy.FirstPersonHandDecision decision =
                FirstPersonHandRenderPolicy.resolve(mc, playerModel, arm);
        switch (decision) {
            case FirstPersonHandRenderPolicy.FirstPersonHandDecision.Hidden _ -> ci.cancel();
            case FirstPersonHandRenderPolicy.FirstPersonHandDecision.CustomAvatarHand(LocalPlayer lp, var model, var armRegion) -> {
                float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
                if (ClientAvatarMorphController.renderFirstPersonHand(lp, model, arm, poseStack, collector, packedLight, partialTick)) {
                    ci.cancel();
                }
            }
            case FirstPersonHandRenderPolicy.FirstPersonHandDecision.MorphedSolidHand(Identifier resolvedTex, float targetScale) -> {
                arm.resetPose();
                arm.visible = true;
                playerModel.leftSleeve.visible = false;
                playerModel.rightSleeve.visible = false;
                poseStack.pushPose();
                poseStack.scale(targetScale, targetScale, targetScale);
                collector.submitModelPart(
                        arm,
                        poseStack,
                        RenderTypes.entitySolid(resolvedTex),
                        packedLight,
                        OverlayTexture.NO_OVERLAY,
                        null
                );
                poseStack.popPose();
                ci.cancel();
            }
            case FirstPersonHandRenderPolicy.FirstPersonHandDecision.DissolveWipeHand(var handPlan, var overlayLookup) -> {
                arm.resetPose();
                arm.visible = true;
                poseStack.pushPose();
                poseStack.scale(handPlan.scaleX(), handPlan.scaleY(), handPlan.scaleZ());
                ClientMobModelMorpher.submitWipedPlayerLimb(
                        collector, poseStack, texture, overlayLookup, packedLight,
                        arm, ClientMobModelMorpher.OuterLayer.None.INSTANCE, handPlan.visibleFraction(), 0xFF22D3EE
                );
                poseStack.popPose();
                ci.cancel();
            }
            case FirstPersonHandRenderPolicy.FirstPersonHandDecision.TransformingSolidHand(var handPlan, Identifier fullArmTex, float jitter) -> {
                arm.resetPose();
                arm.visible = true;
                playerModel.leftSleeve.visible = false;
                playerModel.rightSleeve.visible = false;
                arm.zRot = arm == playerModel.leftArm ? -0.1f : 0.1f;
                poseStack.pushPose();
                poseStack.translate(jitter, -jitter * 0.45f, 0.0f);
                poseStack.scale(handPlan.scaleX(), handPlan.scaleY(), handPlan.scaleZ());
                if (Math.abs(handPlan.pitchDeg()) > 0.01f) {
                    dev.biosplice.client.ClientRenderMath.rotateXDeg(poseStack, handPlan.pitchDeg());
                }
                if (Math.abs(handPlan.rollDeg()) > 0.01f) {
                    dev.biosplice.client.ClientRenderMath.rotateZDeg(poseStack, handPlan.rollDeg());
                }
                collector.submitModelPart(
                        arm,
                        poseStack,
                        RenderTypes.entitySolid(fullArmTex),
                        packedLight,
                        OverlayTexture.NO_OVERLAY,
                        null
                );
                biosplice$submitFirstPersonFeatures(poseStack, collector, arm, handPlan);
                poseStack.popPose();
                ci.cancel();
            }
            case FirstPersonHandRenderPolicy.FirstPersonHandDecision.TransformingSpreadHand(var handPlan, float jitter, var ignoredSleeve) -> {
                poseStack.translate(jitter, -jitter * 0.45f, 0.0f);
                poseStack.scale(handPlan.scaleX(), handPlan.scaleY(), handPlan.scaleZ());
                if (Math.abs(handPlan.pitchDeg()) > 0.01f) {
                    dev.biosplice.client.ClientRenderMath.rotateXDeg(poseStack, handPlan.pitchDeg());
                }
                if (Math.abs(handPlan.rollDeg()) > 0.01f) {
                    dev.biosplice.client.ClientRenderMath.rotateZDeg(poseStack, handPlan.rollDeg());
                }
            }
            case FirstPersonHandRenderPolicy.FirstPersonHandDecision.VanillaPassthrough _ -> {}
        }
    }

    @Inject(method = "renderHand", at = @At("TAIL"))
    private void biosplice$dissolveHandOverlay(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            int packedLight,
            Identifier texture,
            ModelPart arm,
            boolean sleeve,
            CallbackInfo ci
    ) {
        if (!(((AvatarRenderer<?>) (Object) this).getModel() instanceof net.minecraft.client.model.player.PlayerModel playerModel)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        FirstPersonHandRenderPolicy.FirstPersonHandDecision decision =
                FirstPersonHandRenderPolicy.resolve(mc, playerModel, arm);
        if (!(decision instanceof FirstPersonHandRenderPolicy.FirstPersonHandDecision.TransformingSpreadHand(var handPlan, float ignoredJitter, var ignoredSleeve))) {
            return;
        }
        DirectionalMorphSkinCache.OverlayLookup overlayLookup = FirstPersonHandRenderPolicy.resolveOverlay(
                mc, handPlan.spreadProgress(), DirectionalSkinMath.TorsoSpreadOrigin.LIMB_SOCKETS
        );
        if (overlayLookup instanceof DirectionalMorphSkinCache.OverlayLookup.Ready(Identifier overlayTex)) {
            float cx = arm.x / 16.0f;
            float cy = arm.y / 16.0f;
            float cz = arm.z / 16.0f;
            poseStack.pushPose();
            poseStack.translate(cx, cy, cz);
            poseStack.scale(1.07f, 1.04f, 1.07f);
            poseStack.translate(-cx, -cy, -cz);
            collector.submitModelPart(
                    arm,
                    poseStack,
                    RenderTypes.entityTranslucent(overlayTex),
                    packedLight,
                    OverlayTexture.NO_OVERLAY,
                    null,
                    0xFFFFFFFF
            );
            poseStack.popPose();
        } else {
            float frac = ClientMorphState.limbDissolveAlpha(0.00f, 0.45f);
            if (ClientMorphState.resolveTargetSkinTexture() instanceof ClientMobTextureCache.TextureLookup.Resolved(Identifier liveTex) && frac > 0.02f) {
                boolean opaque = frac >= 0.90f;
                int alpha = opaque ? 255 : Math.max(28, Math.min(255, Math.round(frac * 255.0f)));
                int tint = (alpha << 24) | 0xFFFFFF;
                float cx = arm.x / 16.0f;
                float cy = arm.y / 16.0f;
                float cz = arm.z / 16.0f;
                poseStack.pushPose();
                poseStack.translate(cx, cy, cz);
                poseStack.scale(1.12f, 1.05f, 1.12f);
                poseStack.translate(-cx, -cy, -cz);
                collector.submitModelPart(
                        arm,
                        poseStack,
                        opaque ? RenderTypes.entitySolidZOffsetForward(liveTex) : RenderTypes.entityTranslucent(liveTex),
                        packedLight,
                        OverlayTexture.NO_OVERLAY,
                        null,
                        tint
                );
                poseStack.popPose();
            }
        }
        biosplice$submitFirstPersonFeatures(poseStack, collector, arm, handPlan);
    }

    private static void biosplice$submitFirstPersonFeatures(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            ModelPart arm,
            FirstPersonHandPlan.HandPreviewState handPlan
    ) {
        if (handPlan.featureGrowth() <= 0.03f) {
            return;
        }
        poseStack.pushPose();
        arm.translateAndRotate(poseStack);
        float armCenterX = arm.x < 0.0f ? -0.05f : (arm.x > 0.0f ? 0.05f : 0.0f);
        poseStack.translate(armCenterX, 0.0f, 0.0f);
        collector.submitCustomGeometry(
                poseStack,
                RenderTypes.entityTranslucent(BioSpliceRegistries.id("textures/entity/stasis_rig.png")),
                (pose, vc) -> BioSpliceMorphLayer.renderFirstPersonHandFeatures(pose, vc, handPlan, 0x38BDF8)
        );
        poseStack.popPose();
    }
}

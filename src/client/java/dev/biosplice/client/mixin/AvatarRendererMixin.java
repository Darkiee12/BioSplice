package dev.biosplice.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.biosplice.client.BioSpliceMorphLayer;
import dev.biosplice.client.ClientMobModelMorpher;
import dev.biosplice.client.ClientMobTextureCache;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.client.DirectionalMorphSkinCache;
import dev.biosplice.client.compat.figura.ClientAvatarMorphController;
import dev.biosplice.client.identity.ClientDisguiseCache;
import dev.biosplice.morph.DirectionalSkinMath;
import dev.biosplice.morph.FirstPersonHandPlan;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.MorphProportionMath;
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
        if (!(mc.player instanceof LocalPlayer) || state.id < 0 || !ClientMorphState.pushRenderSubject(state.id)) {
            return;
        }
        try {
            float babyP = ClientMorphState.babyScaleProgress();
            float spineP = ClientMorphState.spineTiltProgress();
            float babyScale = (ClientMorphState.targetBaby() && babyP > 0.02f) ? (1.0f - 0.50f * babyP) : 1.0f;
            float avatarScale = babyScale * ClientMorphState.visualHitboxFitScale();
            if (Math.abs(avatarScale - 1.0f) > 0.005f) {
                poseStack.scale(avatarScale, avatarScale, avatarScale);
            }
            if (!ClientMorphState.hasHorizontalSpineTarget() || spineP <= 0.02f) {
                return;
            }
            poseStack.translate(0.0, 0.72 * spineP, 0.0);
            dev.biosplice.client.ClientRenderMath.rotateXDeg(poseStack, -76.0f * spineP);
            poseStack.translate(0.0, -0.58 * spineP, 0.0);
        } finally {
            ClientMorphState.popRenderSubject();
        }
    }

    @ModifyVariable(method = "renderHand", at = @At("HEAD"), argsOnly = true)
    private boolean biosplice$stripFirstPersonSleeve(boolean sleeve) {
        if (ClientMorphState.isTransforming()
                && (ClientMorphState.shouldStripClothes() || ClientMorphState.limbsProgress() > 0.01f)) {
            return false;
        }
        return sleeve;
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
        if (ClientMorphState.isBloodExtractorLocked()) {
            ci.cancel();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player instanceof LocalPlayer lp) {
            if (ClientAvatarMorphController.isPendingProbeFor(lp.getId())) {
                return;
            }
            if (ClientAvatarMorphController.isCustomAvatarActive(lp.getId())) {
                if (((AvatarRenderer<?>) (Object) this).getModel() instanceof net.minecraft.client.model.player.PlayerModel playerModel) {
                    dev.biosplice.domain.avatar.BodyRegion armRegion = arm == playerModel.leftArm
                            ? dev.biosplice.domain.avatar.BodyRegion.LEFT_ARM
                            : dev.biosplice.domain.avatar.BodyRegion.RIGHT_ARM;
                    if (ClientAvatarMorphController.isVanillaRegionHidden(lp.getId(), lp.getUUID(), armRegion)) {
                        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
                        if (ClientAvatarMorphController.renderFirstPersonHand(lp, playerModel, arm, poseStack, collector, packedLight, partialTick)) {
                            ci.cancel();
                        }
                    }
                }
                return;
            }
        }
        if (ClientMorphState.phase() == MorphPhase.MORPHED
                && mc.player instanceof LocalPlayer lp
                && dev.tocraft.walkers.api.PlayerShape.getCurrentShape(lp) instanceof LivingEntity
                && !ClientMorphState.mobId().isEmpty()
                && !"human".equals(ClientMorphState.mobPath())
                && !ClientMorphState.hasTargetPlayerSkin()) {
            ClientMobTextureCache.TextureLookup liveTexLookup = ClientMobTextureCache.resolveFilledMobSkin(
                    ClientMorphState.mobId(),
                    ClientMorphState.targetBaby(),
                    ClientMorphState.targetVariant()
            );
            if (!(liveTexLookup instanceof ClientMobTextureCache.TextureLookup.Resolved)) {
                liveTexLookup = ClientMorphState.dissolveTexture();
            }
            if (liveTexLookup instanceof ClientMobTextureCache.TextureLookup.Resolved(Identifier resolvedTex)) {
                float targetScale = (Identifier.tryParse(ClientMorphState.mobId()) instanceof Identifier parsed
                        && ClientMobTextureCache.getPreviewEntity(parsed, ClientMorphState.targetBaby(), ClientMorphState.targetVariant()) instanceof ClientMobTextureCache.PreviewEntityResult.Ready(var preview))
                        ? Math.max(0.55f, Math.min(1.35f, preview.getBbHeight() / 1.8f))
                        : 0.85f;
                arm.resetPose();
                arm.visible = true;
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
                return;
            }
        }
        if (!ClientMorphState.isTransforming()) {
            return;
        }
        MorphProportionMath.TargetProportions props = ClientMobModelMorpher.getProportions(
                ClientMorphState.mobId(),
                ClientMorphState.targetBaby(),
                ClientMorphState.targetVariant()
        );
        FirstPersonHandPlan.HandPreviewState handPlan = FirstPersonHandPlan.evaluate(
                ClientMorphState.phase(),
                ClientMorphState.limbsProgress(),
                ClientMorphState.dissolveProgress(),
                ClientMorphState.anatomyGrowthProgress(),
                props,
                ClientMorphState.targetAnatomy(),
                ClientMorphState.mobPath(),
                ClientMorphState.targetBaby(),
                ClientMorphState.elapsedTicks()
        );
        if (handPlan.isCompletelyHidden()) {
            ci.cancel();
            return;
        }
        if (handPlan.style() instanceof FirstPersonHandPlan.HandMorphStyle.DissolveLimbless && handPlan.visibleFraction() < 0.98f) {
            DirectionalMorphSkinCache.OverlayLookup overlayLookup = DirectionalMorphSkinCache.OverlayLookup.Unavailable.INSTANCE;
            if (mc.player instanceof LocalPlayer lp
                    && ClientMobTextureCache.resolveFilledMobPixels(
                            ClientMorphState.mobId(),
                            ClientMorphState.targetBaby(),
                            ClientMorphState.targetVariant(),
                            ClientMorphState.targetSkinUuid()
                    ) instanceof ClientMobTextureCache.FilledPixelsResult.Ready(int[] targetPixels)) {
                String targetKey = ClientMorphState.mobId() + "|" + ClientMorphState.targetBaby() + "|" + ClientMorphState.targetVariant() + "|" + ClientMorphState.targetSkinUuid();
                overlayLookup = DirectionalMorphSkinCache.getOverlayTexture(
                        lp.getUUID(), targetKey, targetPixels, 0xFF22D3EE,
                        handPlan.spreadProgress(), 0.0f, 0.0f,
                        DirectionalSkinMath.TorsoSpreadOrigin.CENTER_SPINE,
                        DirectionalSkinMath.HeadSpreadOrigin.NECK_UP
                );
            }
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
            return;
        }
        int ticks = ClientMorphState.elapsedTicks();
        float t = Math.max(ClientMorphState.dissolveProgress(), ClientMorphState.anatomyGrowthProgress());
        float jitter = (float) Math.sin(ticks * 1.9) * 0.018f * t;
        if (handPlan.spreadProgress() >= 0.99f && mc.player instanceof LocalPlayer lp) {
            ClientMobTextureCache.TextureLookup fullArmLookup = ClientMobTextureCache.TextureLookup.Unavailable.INSTANCE;
            if (ClientMobTextureCache.resolveFilledMobPixels(
                    ClientMorphState.mobId(),
                    ClientMorphState.targetBaby(),
                    ClientMorphState.targetVariant(),
                    ClientMorphState.targetSkinUuid()
            ) instanceof ClientMobTextureCache.FilledPixelsResult.Ready(int[] targetPixels)) {
                String targetKey = ClientMorphState.mobId() + "|" + ClientMorphState.targetBaby() + "|" + ClientMorphState.targetVariant() + "|" + ClientMorphState.targetSkinUuid();
                if (DirectionalMorphSkinCache.getOverlayTexture(
                        lp.getUUID(), targetKey, targetPixels, 0xFF22D3EE,
                        1.0f, 0.0f, 0.0f,
                        DirectionalSkinMath.TorsoSpreadOrigin.LIMB_SOCKETS,
                        DirectionalSkinMath.HeadSpreadOrigin.NECK_UP
                ) instanceof DirectionalMorphSkinCache.OverlayLookup.Ready(Identifier overlayTex)) {
                    fullArmLookup = new ClientMobTextureCache.TextureLookup.Resolved(overlayTex);
                }
            }
            if (!(fullArmLookup instanceof ClientMobTextureCache.TextureLookup.Resolved)) {
                fullArmLookup = ClientMorphState.resolveTargetSkinTexture();
            }
            if (fullArmLookup instanceof ClientMobTextureCache.TextureLookup.Resolved(Identifier fullArmTex)) {
                arm.resetPose();
                arm.visible = true;
                if (((AvatarRenderer<?>) (Object) this).getModel() instanceof net.minecraft.client.model.player.PlayerModel playerModel) {
                    playerModel.leftSleeve.visible = false;
                    playerModel.rightSleeve.visible = false;
                    arm.zRot = arm == playerModel.leftArm ? -0.1f : 0.1f;
                }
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
                if (handPlan.featureGrowth() > 0.03f) {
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
                poseStack.popPose();
                ci.cancel();
                return;
            }
        }
        poseStack.translate(jitter, -jitter * 0.45f, 0.0f);
        poseStack.scale(handPlan.scaleX(), handPlan.scaleY(), handPlan.scaleZ());
        if (Math.abs(handPlan.pitchDeg()) > 0.01f) {
            dev.biosplice.client.ClientRenderMath.rotateXDeg(poseStack, handPlan.pitchDeg());
        }
        if (Math.abs(handPlan.rollDeg()) > 0.01f) {
            dev.biosplice.client.ClientRenderMath.rotateZDeg(poseStack, handPlan.rollDeg());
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
        if (!ClientMorphState.isTransforming()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player instanceof LocalPlayer lp && (ClientAvatarMorphController.isCustomAvatarActive(lp.getId())
                || ClientAvatarMorphController.isPendingProbeFor(lp.getId()))) {
            return;
        }
        MorphProportionMath.TargetProportions props = ClientMobModelMorpher.getProportions(
                ClientMorphState.mobId(),
                ClientMorphState.targetBaby(),
                ClientMorphState.targetVariant()
        );
        FirstPersonHandPlan.HandPreviewState handPlan = FirstPersonHandPlan.evaluate(
                ClientMorphState.phase(),
                ClientMorphState.limbsProgress(),
                ClientMorphState.dissolveProgress(),
                ClientMorphState.anatomyGrowthProgress(),
                props,
                ClientMorphState.targetAnatomy(),
                ClientMorphState.mobPath(),
                ClientMorphState.targetBaby(),
                ClientMorphState.elapsedTicks()
        );
        if (handPlan.isCompletelyHidden()) {
            return;
        }
        DirectionalMorphSkinCache.OverlayLookup overlayLookup = DirectionalMorphSkinCache.OverlayLookup.Unavailable.INSTANCE;
        if (mc.player instanceof LocalPlayer lp && handPlan.spreadProgress() > 0.01f) {
            if (ClientMobTextureCache.resolveFilledMobPixels(
                    ClientMorphState.mobId(),
                    ClientMorphState.targetBaby(),
                    ClientMorphState.targetVariant(),
                    ClientMorphState.targetSkinUuid()
            ) instanceof ClientMobTextureCache.FilledPixelsResult.Ready(int[] targetPixels)) {
                String targetKey = ClientMorphState.mobId() + "|" + ClientMorphState.targetBaby() + "|" + ClientMorphState.targetVariant() + "|" + ClientMorphState.targetSkinUuid();
                overlayLookup = DirectionalMorphSkinCache.getOverlayTexture(
                        lp.getUUID(), targetKey, targetPixels, 0xFF22D3EE,
                        handPlan.spreadProgress(), 0.0f, 0.0f,
                        DirectionalSkinMath.TorsoSpreadOrigin.LIMB_SOCKETS,
                        DirectionalSkinMath.HeadSpreadOrigin.NECK_UP
                );
            }
        }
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
        if (handPlan.featureGrowth() > 0.03f) {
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
}

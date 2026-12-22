package dev.biosplice.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.biosplice.client.BioSpliceMorphLayer;
import dev.biosplice.client.ClientMobModelMorpher;
import dev.biosplice.client.ClientMobTextureCache;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.client.DirectionalMorphSkinCache;
import dev.biosplice.client.compat.figura.ClientAvatarMorphController;
import dev.biosplice.client.identity.ClientDisguiseCache;
import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.morph.DirectionalSkinMath;
import dev.biosplice.morph.FirstPersonHandPlan;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.MorphProportionMath;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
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
            if (overrideName instanceof ClientDisguiseCache.OverrideName.Named(String name) && state.nameTag != null) {
                state.nameTag = Component.literal(name);
            } else if (state.nameTag != null && ClientAvatarMorphController.isCustomAvatarActive(state.id)) {
                ClientAvatarMorphController.activeDisplayLabel(state.id)
                        .ifPresent(label -> state.nameTag = Component.literal(label));
            }
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || state.id < 0 || !ClientMorphState.pushRenderSubject(state.id)) {
            return;
        }
        try {
            if (!isOriginalPlayerPreview && state.nameTag != null
                    && (overrideName instanceof ClientDisguiseCache.OverrideName.None || ClientMorphState.subjectName().isCustom())) {
                ClientMorphState.activeOverheadName().ifPresent(name -> state.nameTag = Component.literal(name));
            }
            if (ClientMorphState.shouldStripClothes()) {
                state.showCape = false;
                state.showExtraEars = false;
                state.arrowCount = 0;
                state.stingerCount = 0;
                state.parrotOnLeftShoulder = null;
                state.parrotOnRightShoulder = null;
                state.showHat = false;
                state.showJacket = false;
                state.showLeftSleeve = false;
                state.showRightSleeve = false;
                state.showLeftPants = false;
                state.showRightPants = false;
                state.headEquipment = ItemStack.EMPTY;
                state.chestEquipment = ItemStack.EMPTY;
                state.legsEquipment = ItemStack.EMPTY;
                state.feetEquipment = ItemStack.EMPTY;
            }
            if (!ClientMorphState.hasTargetPlayerSkin() || mc.getConnection() == null) {
                return;
            }
            try {
                UUID targetUuid = UUID.fromString(ClientMorphState.targetSkinUuid());
                PlayerInfo info = mc.getConnection().getPlayerInfo(targetUuid);
                if (info != null) {
                    PlayerSkin orig = ClientDisguiseCache.getOriginalSkin(info);
                    if (orig != null) {
                        state.skin = orig;
                    }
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
        if (mc.player == null || state.id < 0 || !ClientMorphState.pushRenderSubject(state.id)) {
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
        if (mc.player != null && (ClientAvatarMorphController.isCustomAvatarActive(mc.player.getId())
                || ClientAvatarMorphController.isPendingProbeFor(mc.player.getId()))) {
            return;
        }
        if (ClientMorphState.phase() == MorphPhase.MORPHED
                && mc.player != null
                && dev.tocraft.walkers.api.PlayerShape.getCurrentShape(mc.player) != null
                && !ClientMorphState.mobId().isEmpty()
                && !"human".equals(ClientMorphState.mobPath())
                && !ClientMorphState.hasTargetPlayerSkin()) {
            Identifier liveTex = switch (ClientMobTextureCache.resolveFilledMobSkin(
                    ClientMorphState.mobId(),
                    ClientMorphState.targetBaby(),
                    ClientMorphState.targetVariant()
            )) {
                case ClientMobTextureCache.TextureLookup.Resolved(Identifier tex) -> tex;
                case ClientMobTextureCache.TextureLookup.Unavailable _ -> ClientMorphState.dissolveTexture();
            };
            if (liveTex != null) {
                Identifier parsed = Identifier.tryParse(ClientMorphState.mobId());
                float targetScale = (parsed != null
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
                        RenderTypes.entitySolid(liveTex),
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
        Minecraft mcForAvatar = Minecraft.getInstance();
        if (mcForAvatar.player != null && (ClientAvatarMorphController.isCustomAvatarActive(mcForAvatar.player.getId())
                || ClientAvatarMorphController.isPendingProbeFor(mcForAvatar.player.getId()))) {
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
            Identifier overlayTex = null;
            if (mc.player != null) {
                if (ClientMobTextureCache.resolveFilledMobPixels(
                        ClientMorphState.mobId(),
                        ClientMorphState.targetBaby(),
                        ClientMorphState.targetVariant(),
                        ClientMorphState.targetSkinUuid()
                ) instanceof ClientMobTextureCache.FilledPixelsResult.Ready(int[] targetPixels)) {
                    String targetKey = ClientMorphState.mobId() + "|" + ClientMorphState.targetBaby() + "|" + ClientMorphState.targetVariant() + "|" + ClientMorphState.targetSkinUuid();
                    if (DirectionalMorphSkinCache.getOverlayTexture(
                            mc.player.getUUID(), targetKey, targetPixels, 0xFF22D3EE,
                            handPlan.spreadProgress(), 0.0f, 0.0f,
                            DirectionalSkinMath.TorsoSpreadOrigin.CENTER_SPINE,
                            DirectionalSkinMath.HeadSpreadOrigin.NECK_UP
                    ) instanceof DirectionalMorphSkinCache.OverlayLookup.Ready(Identifier readyTex)) {
                        overlayTex = readyTex;
                    }
                }
            }
            arm.resetPose();
            arm.visible = true;
            poseStack.pushPose();
            poseStack.scale(handPlan.scaleX(), handPlan.scaleY(), handPlan.scaleZ());
            ClientMobModelMorpher.submitWipedPlayerLimb(
                    collector, poseStack, texture, overlayTex, packedLight,
                    arm, null, false, handPlan.visibleFraction(), 0xFF22D3EE
            );
            poseStack.popPose();
            ci.cancel();
            return;
        }
        int ticks = ClientMorphState.elapsedTicks();
        float t = Math.max(ClientMorphState.dissolveProgress(), ClientMorphState.anatomyGrowthProgress());
        float jitter = (float) Math.sin(ticks * 1.9) * 0.018f * t;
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
        Minecraft mcForAvatar = Minecraft.getInstance();
        if (mcForAvatar.player != null && (ClientAvatarMorphController.isCustomAvatarActive(mcForAvatar.player.getId())
                || ClientAvatarMorphController.isPendingProbeFor(mcForAvatar.player.getId()))) {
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
        Minecraft mc = Minecraft.getInstance();
        DirectionalMorphSkinCache.OverlayLookup overlayLookup = DirectionalMorphSkinCache.OverlayLookup.Unavailable.INSTANCE;
        if (mc.player != null && handPlan.spreadProgress() > 0.01f) {
            if (ClientMobTextureCache.resolveFilledMobPixels(
                    ClientMorphState.mobId(),
                    ClientMorphState.targetBaby(),
                    ClientMorphState.targetVariant(),
                    ClientMorphState.targetSkinUuid()
            ) instanceof ClientMobTextureCache.FilledPixelsResult.Ready(int[] targetPixels)) {
                String targetKey = ClientMorphState.mobId() + "|" + ClientMorphState.targetBaby() + "|" + ClientMorphState.targetVariant() + "|" + ClientMorphState.targetSkinUuid();
                overlayLookup = DirectionalMorphSkinCache.getOverlayTexture(
                        mc.player.getUUID(), targetKey, targetPixels, 0xFF22D3EE,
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
            Identifier liveTex = ClientMorphState.resolveTargetSkinTexture();
            float frac = ClientMorphState.limbDissolveAlpha(0.00f, 0.45f);
            if (liveTex != null && frac > 0.02f) {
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

package dev.biosplice.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.biosplice.client.ClientMobTextureCache;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.client.identity.ClientDisguiseCache;
import dev.biosplice.morph.MorphPhase;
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
        String overrideName = null;
        if (!isOriginalPlayerPreview) {
            PlayerSkin customDisguiseSkin = ClientDisguiseCache.getCustomSkin(entityUuid, state.skin);
            if (customDisguiseSkin != null) {
                state.skin = customDisguiseSkin;
            }
            overrideName = ClientDisguiseCache.getOverrideName(entityUuid);
            if (overrideName != null && state.nameTag != null) {
                state.nameTag = Component.literal(overrideName);
            }
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || state.id < 0 || !ClientMorphState.pushRenderSubject(state.id)) {
            return;
        }
        try {
            if (!isOriginalPlayerPreview && state.nameTag != null
                    && (overrideName == null || ClientMorphState.subjectName().isCustom())) {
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
            if (ClientMorphState.targetBaby() && babyP > 0.02f) {
                float babyScale = 1.0f - 0.50f * babyP;
                poseStack.scale(babyScale, babyScale, babyScale);
            }
            if (!ClientMorphState.isQuadrupedTarget() || spineP <= 0.02f) {
                return;
            }
            poseStack.translate(0.0, 0.72 * spineP, 0.0);
            poseStack.mulPose(new Matrix4f().rotate(Axis.XP.rotationDegrees(-76.0f * spineP)));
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
        if (ClientMorphState.phase() == MorphPhase.MORPHED
                && mc.player != null
                && dev.tocraft.walkers.api.PlayerShape.getCurrentShape(mc.player) != null
                && !ClientMorphState.mobId().isEmpty()
                && !"human".equals(ClientMorphState.mobPath())
                && !ClientMorphState.hasTargetPlayerSkin()) {
            Identifier liveTex = ClientMobTextureCache.resolveFilledMobSkin(
                    ClientMorphState.mobId(),
                    ClientMorphState.targetBaby(),
                    ClientMorphState.targetVariant()
            );
            if (liveTex == null) {
                liveTex = ClientMorphState.dissolveTexture();
            }
            if (liveTex != null) {
                Identifier parsed = Identifier.tryParse(ClientMorphState.mobId());
                net.minecraft.world.entity.LivingEntity preview = parsed == null
                        ? null
                        : ClientMobTextureCache.getPreviewEntity(parsed, ClientMorphState.targetBaby(), ClientMorphState.targetVariant());
                float targetScale = preview != null ? Math.max(0.55f, Math.min(1.35f, preview.getBbHeight() / 1.8f)) : 0.85f;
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
        float t = Math.max(ClientMorphState.dissolveProgress(), ClientMorphState.anatomyGrowthProgress());
        int ticks = ClientMorphState.elapsedTicks();
        float jitter = (float) Math.sin(ticks * 1.9) * 0.025f * t;
        poseStack.translate(jitter, -jitter * 0.5f, 0.0f);

        String mob = ClientMorphState.mobPath();
        switch (mob) {
            case "allay" -> {
                float hover = (float) Math.sin(ticks * 0.35) * 0.04f * t;
                poseStack.translate(0.0f, hover, 0.0f);
                poseStack.scale(1.0f - 0.38f * t, 1.0f - 0.20f * t, 1.0f - 0.38f * t);
                float tilt = (float) Math.sin(ticks * 0.45) * 10.0f * t;
                poseStack.mulPose(new Matrix4f().rotate(Axis.ZP.rotationDegrees(tilt)));
            }
            case "parrot", "chicken", "bat" -> {
                poseStack.scale(1.0f + 0.45f * t, 1.0f - 0.55f * t, 1.0f + 0.35f * t);
                float flap = (float) Math.sin(ticks * 0.55) * 14.0f * t;
                poseStack.mulPose(new Matrix4f().rotate(Axis.ZP.rotationDegrees(flap)));
            }
            case "spider", "cave_spider" -> {
                poseStack.scale(1.0f - 0.52f * t, 1.0f + 0.48f * t, 1.0f - 0.52f * t);
                poseStack.mulPose(new Matrix4f().rotate(Axis.XP.rotationDegrees(-18.0f * t)));
            }
            case "dolphin", "salmon" -> {
                poseStack.scale(1.0f - 0.32f * t, 1.0f + 0.25f * t, 1.0f - 0.62f * t);
                poseStack.mulPose(new Matrix4f().rotate(Axis.YP.rotationDegrees(12.0f * t)));
            }
            case "enderman" -> {
                poseStack.scale(1.0f - 0.56f * t, 1.0f + 0.82f * t, 1.0f - 0.56f * t);
            }
            case "horse", "donkey", "camel", "cow" -> {
                boolean baby = ClientMorphState.targetBaby();
                float yScale = baby ? (1.0f - 0.22f * t) : (1.0f + 0.42f * t);
                poseStack.scale(1.0f - 0.15f * t, yScale, 1.0f - 0.15f * t);
                poseStack.mulPose(new Matrix4f().rotate(Axis.XP.rotationDegrees(-12.0f * t)));
            }
            case "frog" -> {
                poseStack.scale(1.0f + 0.22f * t, 1.0f - 0.38f * t, 1.0f + 0.18f * t);
            }
            case "slime", "magma_cube", "sulfur_cube" -> {
                float wobble = 1.0f + (float) Math.sin(ticks * 0.45) * 0.14f * t;
                float melt = Math.max(0.28f, 1.0f - 0.65f * t);
                poseStack.scale(wobble * (1.0f + 0.22f * t), melt / wobble, wobble * (1.0f + 0.22f * t));
            }
            default -> {
                Identifier parsed = Identifier.tryParse(ClientMorphState.mobId());
                net.minecraft.world.entity.LivingEntity preview = parsed == null
                        ? null
                        : ClientMobTextureCache.getPreviewEntity(parsed, ClientMorphState.targetBaby(), ClientMorphState.targetVariant());
                float targetScale = preview != null ? Math.max(0.45f, Math.min(1.65f, preview.getBbHeight() / 1.8f)) : 0.85f;
                float s = 1.0f + (targetScale - 1.0f) * t;
                poseStack.scale(s, s, s);
            }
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
        Identifier liveTex = ClientMorphState.resolveTargetSkinTexture();
        if (liveTex == null) {
            return;
        }
        float frac = ClientMorphState.limbDissolveAlpha(0.00f, 0.45f);
        if (frac <= 0.02f) {
            return;
        }
        boolean opaque = frac >= 0.90f;
        int alpha = opaque ? 255 : Math.max(28, Math.min(255, Math.round(frac * 255.0f)));
        int tint = (alpha << 24) | 0xFFFFFF;
        float cx = arm.x / 16.0f;
        float cy = arm.y / 16.0f;
        float cz = arm.z / 16.0f;
        poseStack.pushPose();
        poseStack.translate(cx, cy, cz);
        poseStack.scale(1.14f, 1.05f, 1.14f);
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

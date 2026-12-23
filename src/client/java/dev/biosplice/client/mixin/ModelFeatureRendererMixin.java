package dev.biosplice.client.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.client.compat.figura.ClientAvatarMorphController;
import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.domain.tx.AvatarProbeStateMachine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

@Mixin(value = ModelFeatureRenderer.class, priority = 1500)
public abstract class ModelFeatureRendererMixin {
    @Unique
    private sealed interface ActiveOverride permits ActiveOverride.None, ActiveOverride.Applied {
        enum None implements ActiveOverride { INSTANCE }

        record Applied(PlayerModel model, AvatarRenderState state) implements ActiveOverride {}
    }

    @Unique
    private sealed interface PlayerUuidLookup permits PlayerUuidLookup.Missing, PlayerUuidLookup.Found {
        enum Missing implements PlayerUuidLookup { INSTANCE }

        record Found(UUID uuid) implements PlayerUuidLookup {}
    }

    @Unique
    private ActiveOverride biosplice$activeOverride = ActiveOverride.None.INSTANCE;

    @Inject(
            method = "prepareModel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"
            )
    )
    private <S> void biosplice$applyAvatarVanillaVisibility(ModelFeatureRenderer.Submit<S> submit, CallbackInfo ci) {
        this.biosplice$activeOverride = ActiveOverride.None.INSTANCE;
        if (!(submit.model() instanceof PlayerModel playerModel)
                || !(submit.state() instanceof AvatarRenderState avatarState)
                || avatarState.id < 0) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!(biosplice$resolvePlayerUuid(mc, avatarState.id) instanceof PlayerUuidLookup.Found(UUID playerUuid))) {
            return;
        }
        boolean stripOuter = false;
        if (ClientMorphState.pushRenderSubject(avatarState.id)) {
            try {
                stripOuter = ClientMorphState.shouldStripClothes();
            } finally {
                ClientMorphState.popRenderSubject();
            }
        }
        AvatarProbeStateMachine.VanillaVisibilityPlan plan =
                ClientAvatarMorphController.resolveVanillaVisibilityPlan(avatarState.id, playerUuid, stripOuter);
        if (!(plan instanceof AvatarProbeStateMachine.VanillaVisibilityPlan.EnforceMask(
                PartRegionMask hiddenCoreMask,
                PartRegionMask hiddenOuterMask
        ))) {
            return;
        }
        boolean firstPersonWorldSelf = mc.options.getCameraType().isFirstPerson()
                && mc.gui.screen() == null
                && mc.player instanceof LocalPlayer
                && avatarState.id == mc.player.getId();
        this.biosplice$activeOverride = new ActiveOverride.Applied(playerModel, avatarState);
        if (firstPersonWorldSelf) {
            if (hiddenCoreMask.contains(BodyRegion.HEAD)) {
                playerModel.head.visible = false;
                playerModel.hat.visible = false;
            }
            if (hiddenCoreMask.contains(BodyRegion.TORSO)) {
                playerModel.body.visible = false;
                playerModel.jacket.visible = false;
            }
            if (hiddenCoreMask.contains(BodyRegion.LEFT_ARM)) {
                playerModel.leftArm.visible = false;
                playerModel.leftSleeve.visible = false;
            }
            if (hiddenCoreMask.contains(BodyRegion.RIGHT_ARM)) {
                playerModel.rightArm.visible = false;
                playerModel.rightSleeve.visible = false;
            }
            if (hiddenCoreMask.contains(BodyRegion.LEFT_LEG)) {
                playerModel.leftLeg.visible = false;
                playerModel.leftPants.visible = false;
            }
            if (hiddenCoreMask.contains(BodyRegion.RIGHT_LEG)) {
                playerModel.rightLeg.visible = false;
                playerModel.rightPants.visible = false;
            }
            return;
        }
        boolean headVisible = !hiddenCoreMask.contains(BodyRegion.HEAD);
        playerModel.head.visible &= headVisible;
        playerModel.hat.visible &= headVisible && !hiddenOuterMask.contains(BodyRegion.HEAD) && avatarState.showHat;

        boolean torsoVisible = !hiddenCoreMask.contains(BodyRegion.TORSO);
        playerModel.body.visible &= torsoVisible;
        playerModel.jacket.visible &= torsoVisible && !hiddenOuterMask.contains(BodyRegion.TORSO) && avatarState.showJacket;

        boolean leftArmVisible = !hiddenCoreMask.contains(BodyRegion.LEFT_ARM);
        playerModel.leftArm.visible &= leftArmVisible;
        playerModel.leftSleeve.visible &= leftArmVisible && !hiddenOuterMask.contains(BodyRegion.LEFT_ARM) && avatarState.showLeftSleeve;

        boolean rightArmVisible = !hiddenCoreMask.contains(BodyRegion.RIGHT_ARM);
        playerModel.rightArm.visible &= rightArmVisible;
        playerModel.rightSleeve.visible &= rightArmVisible && !hiddenOuterMask.contains(BodyRegion.RIGHT_ARM) && avatarState.showRightSleeve;

        boolean leftLegVisible = !hiddenCoreMask.contains(BodyRegion.LEFT_LEG);
        playerModel.leftLeg.visible &= leftLegVisible;
        playerModel.leftPants.visible &= leftLegVisible && !hiddenOuterMask.contains(BodyRegion.LEFT_LEG) && avatarState.showLeftPants;

        boolean rightLegVisible = !hiddenCoreMask.contains(BodyRegion.RIGHT_LEG);
        playerModel.rightLeg.visible &= rightLegVisible;
        playerModel.rightPants.visible &= rightLegVisible && !hiddenOuterMask.contains(BodyRegion.RIGHT_LEG) && avatarState.showRightPants;
    }

    @Inject(
            method = "prepareModel",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
                    shift = At.Shift.AFTER
            )
    )
    private <S> void biosplice$restoreAvatarVanillaVisibility(ModelFeatureRenderer.Submit<S> submit, CallbackInfo ci) {
        if (!(this.biosplice$activeOverride instanceof ActiveOverride.Applied(PlayerModel playerModel, AvatarRenderState avatarState))) {
            return;
        }
        this.biosplice$activeOverride = ActiveOverride.None.INSTANCE;
        playerModel.head.visible = true;
        playerModel.body.visible = true;
        playerModel.leftArm.visible = true;
        playerModel.rightArm.visible = true;
        playerModel.leftLeg.visible = true;
        playerModel.rightLeg.visible = true;
        playerModel.hat.visible = avatarState.showHat;
        playerModel.jacket.visible = avatarState.showJacket;
        playerModel.leftSleeve.visible = avatarState.showLeftSleeve;
        playerModel.rightSleeve.visible = avatarState.showRightSleeve;
        playerModel.leftPants.visible = avatarState.showLeftPants;
        playerModel.rightPants.visible = avatarState.showRightPants;
    }

    @Unique
    private static PlayerUuidLookup biosplice$resolvePlayerUuid(Minecraft mc, int entityId) {
        if (mc.level instanceof ClientLevel) {
            Entity entity = mc.level.getEntity(entityId);
            if (entity instanceof Entity) {
                return new PlayerUuidLookup.Found(entity.getUUID());
            }
        }
        if (mc.player instanceof LocalPlayer && mc.player.getId() == entityId) {
            return new PlayerUuidLookup.Found(mc.player.getUUID());
        }
        return PlayerUuidLookup.Missing.INSTANCE;
    }
}

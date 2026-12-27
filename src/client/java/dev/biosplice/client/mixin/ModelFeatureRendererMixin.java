package dev.biosplice.client.mixin;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.multiplayer.ClientLevel;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.client.PlayerModelVisibilityPolicy;
import dev.biosplice.client.compat.figura.ClientAvatarMorphController;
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
    private sealed interface ActiveOverride permits ActiveOverride.None, ActiveOverride.Applied, ActiveOverride.MobDissolve {
        enum None implements ActiveOverride { INSTANCE }

        record Applied(PlayerModel model, AvatarRenderState state) implements ActiveOverride {}

        record MobDissolve(java.util.List<PartSnapshot> snapshots) implements ActiveOverride {}
    }

    @Unique
    private record PartSnapshot(
            net.minecraft.client.model.geom.ModelPart part,
            boolean visible,
            float xScale,
            float yScale,
            float zScale
    ) {}

    @Unique
    private static volatile java.lang.reflect.@org.jspecify.annotations.Nullable Field biosplice$childrenField;

    @Unique
    private static boolean biosplice$childrenFieldResolved = false;

    @Unique
    @SuppressWarnings("unchecked")
    private static java.util.Map<String, net.minecraft.client.model.geom.ModelPart> biosplice$modelPartChildren(
            net.minecraft.client.model.geom.ModelPart part
    ) {
        if (!biosplice$childrenFieldResolved) {
            biosplice$childrenFieldResolved = true;
            try {
                java.lang.reflect.Field f = net.minecraft.client.model.geom.ModelPart.class.getDeclaredField("children");
                f.setAccessible(true);
                biosplice$childrenField = f;
            } catch (Throwable ignored) {
                biosplice$childrenField = null;
            }
        }
        java.lang.reflect.Field f = biosplice$childrenField;
        if (f == null) {
            return java.util.Map.of();
        }
        try {
            Object val = f.get(part);
            if (val instanceof java.util.Map<?, ?> map) {
                return (java.util.Map<String, net.minecraft.client.model.geom.ModelPart>) map;
            }
        } catch (Throwable ignored) {
        }
        return java.util.Map.of();
    }

    @Unique
    private static void biosplice$applyRecursivePartDissolve(
            net.minecraft.client.model.geom.ModelPart parent,
            UUID ownerUuid,
            java.util.List<PartSnapshot> snapshots
    ) {
        for (java.util.Map.Entry<String, net.minecraft.client.model.geom.ModelPart> entry : biosplice$modelPartChildren(parent).entrySet()) {
            String name = entry.getKey();
            net.minecraft.client.model.geom.ModelPart child = entry.getValue();
            if (child == null) {
                continue;
            }
            float vis = dev.biosplice.client.ClientEggState.activeDissolvePartVisibility(ownerUuid, name);
            if (vis < 0.995f) {
                snapshots.add(new PartSnapshot(child, child.visible, child.xScale, child.yScale, child.zScale));
                if (vis <= 0.03f) {
                    child.visible = false;
                } else {
                    float s = Math.max(0.05f, vis);
                    child.xScale *= s;
                    child.yScale *= s;
                    child.zScale *= s;
                }
            } else {
                biosplice$applyRecursivePartDissolve(child, ownerUuid, snapshots);
            }
        }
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
        Minecraft mc = Minecraft.getInstance();
        if (submit.model() instanceof net.minecraft.client.model.EntityModel<?> entityModel
                && submit.state() instanceof net.minecraft.client.renderer.entity.state.LivingEntityRenderState livingState
                && !(livingState instanceof AvatarRenderState)) {
            if (ClientMorphState.matchAnyPlayerShapeForRenderState(livingState, mc) instanceof ClientMorphState.PlayerShapeLookup.Found(var matchedOwner, var ignoredShape)) {
                UUID ownerUuid = matchedOwner.getUUID();
                if (dev.biosplice.client.ClientEggState.activeDissolveProgress(ownerUuid) > 0.005f
                        && entityModel.root() instanceof net.minecraft.client.model.geom.ModelPart rootPart) {
                    java.util.List<PartSnapshot> snapshots = new java.util.ArrayList<>();
                    biosplice$applyRecursivePartDissolve(rootPart, ownerUuid, snapshots);
                    if (!snapshots.isEmpty()) {
                        this.biosplice$activeOverride = new ActiveOverride.MobDissolve(snapshots);
                    }
                }
            }
            return;
        }
        if (!(submit.model() instanceof PlayerModel playerModel)
                || !(submit.state() instanceof AvatarRenderState avatarState)
                || avatarState.id < 0) {
            return;
        }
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
        if (!(plan instanceof AvatarProbeStateMachine.VanillaVisibilityPlan.EnforceMask enforceMask)) {
            return;
        }
        boolean firstPersonWorldSelf = mc.options.getCameraType().isFirstPerson()
                && mc.gui.screen() == null
                && mc.player instanceof LocalPlayer
                && avatarState.id == mc.player.getId();
        this.biosplice$activeOverride = new ActiveOverride.Applied(playerModel, avatarState);
        if (firstPersonWorldSelf) {
            PlayerModelVisibilityPolicy.apply(
                    playerModel,
                    enforceMask,
                    PlayerModelVisibilityPolicy.VisibilityPrecedence.RestrictExisting.INSTANCE,
                    PlayerModelVisibilityPolicy.OuterLayerPolicy.HideOnlyWhenCoreHidden.INSTANCE
            );
            return;
        }
        PlayerModelVisibilityPolicy.apply(
                playerModel,
                enforceMask,
                PlayerModelVisibilityPolicy.VisibilityPrecedence.AuthoritativeOverride.INSTANCE,
                new PlayerModelVisibilityPolicy.OuterLayerPolicy.RespectAvatarState(avatarState)
        );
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
        ActiveOverride active = this.biosplice$activeOverride;
        this.biosplice$activeOverride = ActiveOverride.None.INSTANCE;
        switch (active) {
            case ActiveOverride.None _ -> {}
            case ActiveOverride.Applied(PlayerModel playerModel, AvatarRenderState avatarState) ->
                    PlayerModelVisibilityPolicy.restore(playerModel, avatarState);
            case ActiveOverride.MobDissolve(var snapshots) -> {
                for (PartSnapshot snap : snapshots) {
                    snap.part().visible = snap.visible();
                    snap.part().xScale = snap.xScale();
                    snap.part().yScale = snap.yScale();
                    snap.part().zScale = snap.zScale();
                }
            }
        }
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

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
            float zScale,
            float x,
            float y,
            float z,
            float xRot,
            float yRot,
            float zRot
    ) {}

    @Unique
    private static volatile java.lang.reflect.@org.jspecify.annotations.Nullable Field biosplice$childrenField;

    @Unique
    private static boolean biosplice$childrenFieldResolved = false;

    @Unique
    private static volatile java.lang.reflect.@org.jspecify.annotations.Nullable Field biosplice$cubesField;

    @Unique
    private static boolean biosplice$cubesFieldResolved = false;

    @Unique
    private record LocalBounds(float minX, float minY, float minZ, float maxX, float maxY, float maxZ, boolean valid) {
        static final LocalBounds EMPTY = new LocalBounds(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, false);

        float midX() {
            return (minX + maxX) * 0.5f;
        }

        float midY() {
            return (minY + maxY) * 0.5f;
        }

        float midZ() {
            return (minZ + maxZ) * 0.5f;
        }

        float sizeX() {
            return maxX - minX;
        }

        float sizeY() {
            return maxY - minY;
        }

        float sizeZ() {
            return maxZ - minZ;
        }
    }

    @Unique
    private record DissolveAnchors(
            org.joml.Vector3f torsoCenter,
            org.joml.Vector3f headCenter,
            boolean hasTorso,
            boolean hasHead
    ) {}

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
    @SuppressWarnings("unchecked")
    private static java.util.List<net.minecraft.client.model.geom.ModelPart.Cube> biosplice$modelPartCubes(
            net.minecraft.client.model.geom.ModelPart part
    ) {
        if (!biosplice$cubesFieldResolved) {
            biosplice$cubesFieldResolved = true;
            try {
                java.lang.reflect.Field f = net.minecraft.client.model.geom.ModelPart.class.getDeclaredField("cubes");
                f.setAccessible(true);
                biosplice$cubesField = f;
            } catch (Throwable ignored) {
                biosplice$cubesField = null;
            }
        }
        java.lang.reflect.Field f = biosplice$cubesField;
        if (f == null) {
            return java.util.List.of();
        }
        try {
            Object val = f.get(part);
            if (val instanceof java.util.List<?> list) {
                return (java.util.List<net.minecraft.client.model.geom.ModelPart.Cube>) list;
            }
        } catch (Throwable ignored) {
        }
        return java.util.List.of();
    }

    @Unique
    private static LocalBounds biosplice$partLocalBounds(net.minecraft.client.model.geom.ModelPart part) {
        java.util.List<net.minecraft.client.model.geom.ModelPart.Cube> cubes = biosplice$modelPartCubes(part);
        if (cubes.isEmpty()) {
            return LocalBounds.EMPTY;
        }
        float minX = Float.POSITIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float minZ = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        float maxZ = Float.NEGATIVE_INFINITY;
        for (net.minecraft.client.model.geom.ModelPart.Cube cube : cubes) {
            if (cube == null) {
                continue;
            }
            minX = Math.min(minX, cube.minX);
            minY = Math.min(minY, cube.minY);
            minZ = Math.min(minZ, cube.minZ);
            maxX = Math.max(maxX, cube.maxX);
            maxY = Math.max(maxY, cube.maxY);
            maxZ = Math.max(maxZ, cube.maxZ);
        }
        if (!Float.isFinite(minX)) {
            return LocalBounds.EMPTY;
        }
        return new LocalBounds(minX, minY, minZ, maxX, maxY, maxZ, true);
    }

    @Unique
    private static org.joml.Vector3f biosplice$partParentCenter(
            net.minecraft.client.model.geom.ModelPart part,
            LocalBounds bounds
    ) {
        if (!bounds.valid()) {
            return new org.joml.Vector3f(part.x, part.y, part.z);
        }
        org.joml.Quaternionf rot = new org.joml.Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot);
        org.joml.Vector3f localMid = new org.joml.Vector3f(
                bounds.midX() * part.xScale,
                bounds.midY() * part.yScale,
                bounds.midZ() * part.zScale
        );
        rot.transform(localMid);
        return localMid.add(part.x, part.y, part.z);
    }

    @Unique
    private static DissolveAnchors biosplice$computeDissolveAnchors(net.minecraft.client.model.geom.ModelPart parent) {
        org.joml.Vector3f torsoSum = new org.joml.Vector3f();
        int torsoCount = 0;
        org.joml.Vector3f headSum = new org.joml.Vector3f();
        int headCount = 0;
        for (java.util.Map.Entry<String, net.minecraft.client.model.geom.ModelPart> entry : biosplice$modelPartChildren(parent).entrySet()) {
            net.minecraft.client.model.geom.ModelPart child = entry.getValue();
            if (child == null) {
                continue;
            }
            LocalBounds bounds = biosplice$partLocalBounds(child);
            org.joml.Vector3f center = biosplice$partParentCenter(child, bounds);
            switch (dev.biosplice.client.ClientEggState.classifyDissolvePart(entry.getKey())) {
                case TORSO -> {
                    torsoSum.add(center);
                    torsoCount++;
                }
                case HEAD -> {
                    headSum.add(center);
                    headCount++;
                }
                case LIMB -> {}
            }
        }
        org.joml.Vector3f torsoCenter = torsoCount > 0 ? torsoSum.div(torsoCount) : new org.joml.Vector3f(0.0f, 12.0f, 0.0f);
        org.joml.Vector3f headCenter = headCount > 0 ? headSum.div(headCount) : new org.joml.Vector3f(0.0f, 6.0f, -8.0f);
        return new DissolveAnchors(torsoCenter, headCenter, torsoCount > 0, headCount > 0);
    }

    @Unique
    private static void biosplice$applyDirectionalDissolve(
            net.minecraft.client.model.geom.ModelPart child,
            dev.biosplice.client.ClientEggState.DissolvePartRole role,
            DissolveAnchors anchors,
            float vis
    ) {
        LocalBounds bounds = biosplice$partLocalBounds(child);
        if (!bounds.valid() || (bounds.sizeX() < 0.001f && bounds.sizeY() < 0.001f && bounds.sizeZ() < 0.001f)) {
            float s = Math.max(0.05f, vis);
            child.xScale *= s;
            child.yScale *= s;
            child.zScale *= s;
            return;
        }
        org.joml.Vector3f partCenter = biosplice$partParentCenter(child, bounds);
        org.joml.Vector3f parentDir = switch (role) {
            case LIMB -> new org.joml.Vector3f(anchors.torsoCenter()).sub(partCenter);
            case TORSO -> new org.joml.Vector3f(anchors.headCenter()).sub(partCenter);
            case HEAD -> new org.joml.Vector3f(partCenter).sub(anchors.torsoCenter());
        };
        if (parentDir.lengthSquared() < 0.0004f) {
            parentDir.set(0.0f, 0.0f, -1.0f);
        }
        org.joml.Quaternionf rot = new org.joml.Quaternionf().rotationZYX(child.zRot, child.yRot, child.xRot);
        org.joml.Quaternionf invRot = new org.joml.Quaternionf(rot).conjugate();
        org.joml.Vector3f localDir = invRot.transform(new org.joml.Vector3f(parentDir));

        float wx = Math.abs(localDir.x) * (role == dev.biosplice.client.ClientEggState.DissolvePartRole.LIMB ? Math.max(1.0f, bounds.sizeX()) : 1.0f);
        float wy = Math.abs(localDir.y) * (role == dev.biosplice.client.ClientEggState.DissolvePartRole.LIMB ? Math.max(1.0f, bounds.sizeY()) : 1.0f);
        float wz = Math.abs(localDir.z) * (role == dev.biosplice.client.ClientEggState.DissolvePartRole.LIMB ? Math.max(1.0f, bounds.sizeZ()) : 1.0f);

        int axis;
        float dirSign;
        if (wx >= wy && wx >= wz) {
            axis = 0;
            dirSign = localDir.x >= 0.0f ? 1.0f : -1.0f;
        } else if (wy >= wx && wy >= wz) {
            axis = 1;
            dirSign = localDir.y >= 0.0f ? 1.0f : -1.0f;
        } else {
            axis = 2;
            dirSign = localDir.z >= 0.0f ? 1.0f : -1.0f;
        }

        float axisScale = Math.max(0.02f, vis);
        float crossScale = vis < 0.20f
                ? 0.55f + 0.45f * (vis / 0.20f)
                : 0.92f + 0.08f * vis;

        float sx = axis == 0 ? axisScale : crossScale;
        float sy = axis == 1 ? axisScale : crossScale;
        float sz = axis == 2 ? axisScale : crossScale;

        float ax = axis == 0 ? (dirSign > 0.0f ? bounds.maxX() : bounds.minX()) : bounds.midX();
        float ay = axis == 1 ? (dirSign > 0.0f ? bounds.maxY() : bounds.minY()) : bounds.midY();
        float az = axis == 2 ? (dirSign > 0.0f ? bounds.maxZ() : bounds.minZ()) : bounds.midZ();

        float origXScale = child.xScale;
        float origYScale = child.yScale;
        float origZScale = child.zScale;

        child.xScale = origXScale * sx;
        child.yScale = origYScale * sy;
        child.zScale = origZScale * sz;

        org.joml.Vector3f deltaLocal = new org.joml.Vector3f(
                origXScale * (1.0f - sx) * ax,
                origYScale * (1.0f - sy) * ay,
                origZScale * (1.0f - sz) * az
        );
        rot.transform(deltaLocal);
        child.x += deltaLocal.x;
        child.y += deltaLocal.y;
        child.z += deltaLocal.z;
    }

    @Unique
    private static void biosplice$applyRecursivePartDissolve(
            net.minecraft.client.model.geom.ModelPart parent,
            UUID ownerUuid,
            float timeTicks,
            float shakeScale,
            DissolveAnchors anchors,
            java.util.List<PartSnapshot> snapshots
    ) {
        for (java.util.Map.Entry<String, net.minecraft.client.model.geom.ModelPart> entry : biosplice$modelPartChildren(parent).entrySet()) {
            String name = entry.getKey();
            net.minecraft.client.model.geom.ModelPart child = entry.getValue();
            if (child == null) {
                continue;
            }
            java.util.List<net.minecraft.client.model.geom.ModelPart.Cube> childCubes = biosplice$modelPartCubes(child);
            java.util.Map<String, net.minecraft.client.model.geom.ModelPart> grandChildren = biosplice$modelPartChildren(child);
            if (childCubes.isEmpty() && !grandChildren.isEmpty()) {
                DissolveAnchors nestedAnchors = biosplice$computeDissolveAnchors(child);
                DissolveAnchors effectiveAnchors = (nestedAnchors.hasTorso() || nestedAnchors.hasHead()) ? nestedAnchors : anchors;
                biosplice$applyRecursivePartDissolve(child, ownerUuid, timeTicks, shakeScale, effectiveAnchors, snapshots);
                continue;
            }
            float vis = dev.biosplice.client.ClientEggState.activeDissolvePartVisibility(ownerUuid, name);
            if (vis < 0.995f) {
                snapshots.add(new PartSnapshot(
                        child,
                        child.visible,
                        child.xScale,
                        child.yScale,
                        child.zScale,
                        child.x,
                        child.y,
                        child.z,
                        child.xRot,
                        child.yRot,
                        child.zRot
                ));
                if (vis <= 0.03f) {
                    child.visible = false;
                } else {
                    dev.biosplice.client.ClientEggState.DissolvePartRole role =
                            dev.biosplice.client.ClientEggState.classifyDissolvePart(name);
                    biosplice$applyDirectionalDissolve(child, role, anchors, vis);
                    if (shakeScale > 0.005f) {
                        float envelope = (float) Math.sin(vis * Math.PI) * shakeScale;
                        float phase = (name.hashCode() & 0xFF) * 0.137f;
                        float posAmp = 0.42f * envelope;
                        float rotAmp = 0.16f * envelope;
                        child.x += (float) Math.sin(timeTicks * 2.35f + phase) * posAmp;
                        child.y += (float) Math.cos(timeTicks * 2.91f + phase * 1.3f) * posAmp * 0.7f;
                        child.z += (float) Math.sin(timeTicks * 2.63f + phase * 1.9f) * posAmp;
                        child.xRot += (float) Math.sin(timeTicks * 2.75f + phase * 0.8f) * rotAmp;
                        child.yRot += (float) Math.cos(timeTicks * 2.15f + phase * 1.5f) * rotAmp * 0.75f;
                        child.zRot += (float) Math.sin(timeTicks * 3.05f + phase * 2.1f) * rotAmp;
                    }
                }
            } else {
                biosplice$applyRecursivePartDissolve(child, ownerUuid, timeTicks, shakeScale, anchors, snapshots);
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
                    float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
                    float timeTicks = dev.biosplice.client.ClientEggState.timeTicks(partial);
                    float shakeScale = Math.max(0.0f, Math.min(1.5f, dev.biosplice.config.BioSpliceConfig.get().bodyShakeIntensity / 100.0f));
                    DissolveAnchors anchors = biosplice$computeDissolveAnchors(rootPart);
                    biosplice$applyRecursivePartDissolve(rootPart, ownerUuid, timeTicks, shakeScale, anchors, snapshots);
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
                    snap.part().x = snap.x();
                    snap.part().y = snap.y();
                    snap.part().z = snap.z();
                    snap.part().xRot = snap.xRot();
                    snap.part().yRot = snap.yRot();
                    snap.part().zRot = snap.zRot();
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

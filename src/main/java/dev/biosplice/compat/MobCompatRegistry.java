package dev.biosplice.compat;

import org.jspecify.annotations.Nullable;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.MobDnaProfile;
import dev.biosplice.mixin.CreeperSwellAccessor;
import dev.biosplice.morph.CreeperMorphLogic;
import dev.biosplice.morph.SquidSwimPhysics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.entity.animal.fish.WaterAnimal;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.squid.Squid;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.level.Level;

import dev.biosplice.util.WeakIdentityCache;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

public final class MobCompatRegistry {
    private static final List<MobCompatAdapter> ADAPTERS = new CopyOnWriteArrayList<>();
    private static final WeakIdentityCache<Squid, Float> SQUID_TENTACLE_SPEEDS = new WeakIdentityCache<>();

    private MobCompatRegistry() {}

    public static void register(MobCompatAdapter adapter) {
        if (!ADAPTERS.contains(adapter)) {
            ADAPTERS.add(adapter);
        }
    }

    public static String extractVariant(LivingEntity entity) {
        Identifier mobId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        for (MobCompatAdapter adapter : ADAPTERS) {
            if (adapter.supports(mobId)) {
                Optional<String> custom = adapter.extractVariant(entity);
                if (custom.isPresent()) {
                    return custom.get();
                }
            }
        }
        return VanillaEntityVariantCodec.extractVariant(entity);
    }

    public static CompoundTag extractExtraData(LivingEntity entity) {
        Identifier mobId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        for (MobCompatAdapter adapter : ADAPTERS) {
            if (adapter.supports(mobId)) {
                Optional<CompoundTag> data = adapter.extractExtraData(entity);
                if (data.isPresent()) {
                    return data.get().copy();
                }
            }
        }
        return VanillaEntityVariantCodec.extractExtraData(entity);
    }

    public static void syncUniversalEntityState(LivingEntity shape, LivingEntity sourcePlayer, float partialTicks) {
        boolean newTick = shape.tickCount != sourcePlayer.tickCount;
        float pt = Math.max(0.0f, Math.min(1.0f, partialTicks));
        float bodyRot = net.minecraft.util.Mth.rotLerp(pt, sourcePlayer.yBodyRotO, sourcePlayer.yBodyRot);
        float headRot = net.minecraft.util.Mth.rotLerp(pt, sourcePlayer.yHeadRotO, sourcePlayer.yHeadRot);
        float yRot = net.minecraft.util.Mth.rotLerp(pt, sourcePlayer.yRotO, sourcePlayer.getYRot());
        float xRot = net.minecraft.util.Mth.lerp(pt, sourcePlayer.xRotO, sourcePlayer.getXRot());

        shape.xo = sourcePlayer.xo;
        shape.yo = sourcePlayer.yo;
        shape.zo = sourcePlayer.zo;
        shape.xOld = sourcePlayer.xOld;
        shape.yOld = sourcePlayer.yOld;
        shape.zOld = sourcePlayer.zOld;
        shape.setPosRaw(sourcePlayer.getX(), sourcePlayer.getY(), sourcePlayer.getZ());
        shape.setDeltaMovement(sourcePlayer.getDeltaMovement());
        shape.setOnGround(sourcePlayer.onGround());

        shape.yBodyRot = bodyRot;
        shape.yBodyRotO = bodyRot;
        shape.setYHeadRot(headRot);
        shape.yHeadRotO = headRot;
        shape.setYRot(yRot);
        shape.yRotO = yRot;
        shape.setXRot(xRot);
        shape.xRotO = xRot;

        shape.hurtTime = sourcePlayer.hurtTime;
        shape.hurtDuration = sourcePlayer.hurtDuration;
        shape.deathTime = sourcePlayer.deathTime;

        shape.setPose(sourcePlayer.getPose());
        shape.setSprinting(sourcePlayer.isSprinting());
        shape.setShiftKeyDown(sourcePlayer.isShiftKeyDown());
        shape.setSwimming(sourcePlayer.isSwimming());
        shape.tickCount = sourcePlayer.tickCount;

        double dx = sourcePlayer.getX() - sourcePlayer.xo;
        double dz = sourcePlayer.getZ() - sourcePlayer.zo;
        double displacementHorizontalSq = dx * dx + dz * dz;
        double horizontalMotionSq = Math.max(displacementHorizontalSq, sourcePlayer.getDeltaMovement().horizontalDistanceSqr());
        if (sourcePlayer.walkAnimation instanceof dev.biosplice.mixin.WalkAnimationStateAccessor srcAccessor
                && shape.walkAnimation instanceof dev.biosplice.mixin.WalkAnimationStateAccessor dstAccessor) {
            WalkAnimationSync.RawState rawSource = new WalkAnimationSync.RawState(
                    srcAccessor.biosplice$getSpeedOld(),
                    srcAccessor.biosplice$getSpeed(),
                    srcAccessor.biosplice$getPosition(),
                    srcAccessor.biosplice$getPositionScale()
            );
            switch (WalkAnimationSync.plan(rawSource, horizontalMotionSq, newTick, shape.isBaby())) {
                case WalkAnimationSync.SyncAction.CopyRaw(WalkAnimationSync.RawState state) -> {
                    dstAccessor.biosplice$setSpeedOld(state.speedOld());
                    dstAccessor.biosplice$setSpeed(state.speed());
                    dstAccessor.biosplice$setPosition(state.position());
                    dstAccessor.biosplice$setPositionScale(state.positionScale());
                }
                case WalkAnimationSync.SyncAction.AdvanceFallback(float speed, float positionScale) ->
                        shape.walkAnimation.update(speed, 0.4f, positionScale);
                case WalkAnimationSync.SyncAction.KeepCurrent() -> {
                }
            }
        } else if (newTick) {
            float fallbackSpeed = dev.biosplice.compat.cobblemon.CobblemonMotionPose.resolveEffectiveWalkSpeed(
                    sourcePlayer.walkAnimation.speed(pt),
                    horizontalMotionSq
            );
            shape.walkAnimation.update(fallbackSpeed, 1.0f, shape.isBaby() ? 3.0f : 1.0f);
        }

        if (shape instanceof Squid squid && newTick) {
            squid.xBodyRotO = squid.xBodyRot;
            squid.zBodyRotO = squid.zBodyRot;
            squid.oldTentacleMovement = squid.tentacleMovement;
            squid.oldTentacleAngle = squid.tentacleAngle;
            float prevSpeed = SQUID_TENTACLE_SPEEDS.getOrDefault(squid, 0.16f);
            SquidSwimPhysics.AnimationState next = SquidSwimPhysics.stepAnimation(
                    new SquidSwimPhysics.AnimationState(
                            squid.tentacleMovement,
                            squid.tentacleAngle,
                            squid.xBodyRot,
                            squid.zBodyRot,
                            prevSpeed
                    ),
                    sourcePlayer.isInWater(),
                    sourcePlayer.getXRot(),
                    horizontalMotionSq,
                    sourcePlayer.getDeltaMovement().y,
                    sourcePlayer.isSprinting()
            );
            squid.tentacleMovement = next.tentacleMovement();
            squid.tentacleAngle = next.tentacleAngle();
            squid.xBodyRot = next.xBodyRot();
            squid.zBodyRot = next.zBodyRot();
            SQUID_TENTACLE_SPEEDS.put(squid, next.tentacleSpeed());
        }

        if (shape instanceof Creeper creeper && newTick && shape instanceof CreeperSwellAccessor swellAccess) {
            int cur = swellAccess.biosplice$getSwell();
            swellAccess.biosplice$setOldSwell(cur);
            int next = creeper.isIgnited()
                    ? Math.min(CreeperMorphLogic.FUSE_TICKS, cur + 1)
                    : Math.max(0, cur - 1);
            swellAccess.biosplice$setSwell(next);
        }
    }

    public static void syncClientShape(Level level, LivingEntity living, String variant, CompoundTag extraData) {
        syncClientShape(level, living, MobCompatAdapter.SyncSource.Standalone.INSTANCE, variant, extraData, 1.0f);
    }

    public static void syncClientShape(Level level, LivingEntity living, MobCompatAdapter.SyncSource source, String variant, CompoundTag extraData) {
        syncClientShape(level, living, source, variant, extraData, 1.0f);
    }

    public static void syncClientShape(Level level, LivingEntity living, MobCompatAdapter.SyncSource source, String variant, CompoundTag extraData, float partialTicks) {
        Identifier mobId = BuiltInRegistries.ENTITY_TYPE.getKey(living.getType());
        CompoundTag safeExtra = extraData;
        String safeVariant = variant;
        for (MobCompatAdapter adapter : ADAPTERS) {
            if (adapter.supports(mobId)) {
                adapter.syncClientShape(level, living, source, safeVariant, safeExtra, partialTicks);
            }
        }
    }

    public static boolean renderCustomDissolveOverlay(
            LivingEntity entity,
            Object renderer,
            Object renderState,
            Object poseStack,
            Object collector,
            int packedLight,
            Identifier dissolveTexture,
            float dissolveProgress
    ) {
        if (dissolveProgress <= 0.02f) {
            return false;
        }
        Identifier mobId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        for (MobCompatAdapter adapter : ADAPTERS) {
            if (adapter.supports(mobId)) {
                if (adapter.renderCustomDissolveOverlay(
                        entity, renderer, renderState, poseStack, collector, packedLight, dissolveTexture, dissolveProgress)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static void applyToEntity(Level level, LivingEntity living, String variant, CompoundTag extraData) {
        Identifier mobId = BuiltInRegistries.ENTITY_TYPE.getKey(living.getType());
        CompoundTag safeExtra = extraData;
        String safeVariant = variant;
        for (MobCompatAdapter adapter : ADAPTERS) {
            if (adapter.supports(mobId)) {
                adapter.applyToEntity(level, living, safeVariant, safeExtra);
            }
        }
        VanillaEntityVariantCodec.applyToEntity(level, living, safeVariant, safeExtra);
    }

    public static MobArchetype inferArchetype(LivingEntity entity) {
        Identifier mobId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        for (MobCompatAdapter adapter : ADAPTERS) {
            if (adapter.supports(mobId)) {
                Optional<MobArchetype> custom = adapter.inferArchetype(entity);
                if (custom.isPresent()) {
                    return custom.get();
                }
            }
        }
        if (entity instanceof Slime) {
            return MobArchetype.AMORPHOUS;
        }
        if (entity instanceof AbstractFish || entity instanceof WaterAnimal) {
            return MobArchetype.AQUATIC;
        }
        if (entity instanceof Bee || entity instanceof Bat
                || entity instanceof Parrot || entity instanceof Allay || entity instanceof Vex
                || (entity instanceof Mob mob && mob.getMoveControl() instanceof FlyingMoveControl)) {
            return MobArchetype.WINGED;
        }
        float w = entity.getBbWidth();
        float h = entity.getBbHeight();
        String path = mobId.getPath();
        boolean nonQuadAnimal = "chicken".equals(path) || "parrot".equals(path)
                || path.contains("bird") || path.contains("duck") || path.contains("goose")
                || path.contains("owl") || path.contains("penguin") || path.contains("ostrich")
                || path.contains("flamingo") || path.contains("peacock") || path.contains("toucan")
                || path.contains("pelican") || path.contains("vulture") || path.contains("kiwi");
        if (w > h * 1.05f || (entity instanceof Animal && !nonQuadAnimal && w >= h * 0.22f)) {
            return MobArchetype.QUADRUPED;
        }
        return MobArchetype.BIPED;
    }

    private sealed interface SampleEntity {
        enum Absent implements SampleEntity { INSTANCE }

        record Present(LivingEntity entity) implements SampleEntity {}
    }

    public static float resolveTargetScale(Identifier mobId) {
        return resolveTargetScale(mobId, SampleEntity.Absent.INSTANCE);
    }

    public static float resolveTargetScale(Identifier mobId, LivingEntity sampleEntity) {
        return resolveTargetScale(mobId, new SampleEntity.Present(sampleEntity));
    }

    private static float resolveTargetScale(Identifier mobId, SampleEntity sampleEntity) {
        if (DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return 1.0f;
        }
        Optional<MobDnaProfile> profile = MobDnaProfile.byId(mobId);
        if (profile.isPresent()) {
            return profile.get().targetScale();
        }
        if (sampleEntity instanceof SampleEntity.Present(LivingEntity entity)) {
            for (MobCompatAdapter adapter : ADAPTERS) {
                if (adapter.supports(mobId)) {
                    Optional<Float> custom = adapter.targetScale(entity);
                    if (custom.isPresent()) {
                        return custom.get();
                    }
                }
            }
            return Math.max(0.35f, Math.min(2.5f, entity.getBbHeight() / 1.8f));
        }
        Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(mobId);
        if (typeOpt.isPresent()) {
            EntityDimensions dims = typeOpt.get().getDimensions();
            return Math.max(0.35f, Math.min(2.5f, dims.height() / 1.8f));
        }
        return 1.0f;
    }

    public static int resolveAccentColor(Identifier mobId, String variant) {
        return resolveAccentColor(mobId, variant, new CompoundTag());
    }

    public static int resolveAccentColor(Identifier mobId, String variant, CompoundTag extraData) {
        if (DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return 0xFFEF4444;
        }
        CompoundTag safeExtra = extraData;
        String safeVariant = variant;
        for (MobCompatAdapter adapter : ADAPTERS) {
            if (adapter.supports(mobId)) {
                Optional<Integer> custom = adapter.accentColor(mobId, safeVariant, safeExtra);
                if (custom.isPresent()) {
                    return custom.get();
                }
            }
        }
        Optional<MobDnaProfile> profile = MobDnaProfile.byId(mobId);
        if (profile.isPresent()) {
            return profile.get().accentColor();
        }
        int hash = mobId.toString().hashCode();
        int r = 90 + (Math.abs(hash) % 140);
        int g = 90 + (Math.abs(hash >> 8) % 140);
        int b = 90 + (Math.abs(hash >> 16) % 140);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    public static String resolveDisplayName(Identifier mobId, String variant) {
        return resolveDisplayName(mobId, variant, new CompoundTag());
    }

    public static String resolveDisplayName(Identifier mobId, String variant, CompoundTag extraData) {
        CompoundTag safeExtra = extraData;
        String safeVariant = variant;
        for (MobCompatAdapter adapter : ADAPTERS) {
            if (adapter.supports(mobId)) {
                Optional<String> custom = adapter.displayName(mobId, safeVariant, safeExtra);
                if (custom.isPresent()) {
                    return custom.get();
                }
            }
        }
        Optional<MobDnaProfile> profile = MobDnaProfile.byId(mobId);
        if (profile.isPresent()) {
            return profile.get().displayName();
        }
        Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(mobId);
        if (typeOpt.isPresent()) {
            return typeOpt.get().getDescription().getString();
        }
        return prettifyPath(mobId.getPath());
    }

    public static double resolveTarget90(Identifier mobId) {
        if (DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return DnaVialComponent.PLAYER_TARGET_90;
        }
        Optional<MobDnaProfile> profile = MobDnaProfile.byId(mobId);
        if (profile.isPresent()) {
            return profile.get().target90();
        }
        for (MobCompatAdapter adapter : ADAPTERS) {
            if (adapter.supports(mobId)) {
                Optional<Double> custom = adapter.target90Units(mobId);
                if (custom.isPresent()) {
                    return custom.get();
                }
            }
        }
        return 48.0;
    }

    public static boolean resolveSupportsBaby(Identifier mobId, LivingEntity sampleEntity) {
        for (MobCompatAdapter adapter : ADAPTERS) {
            if (adapter.supports(mobId)) {
                Optional<Boolean> custom = adapter.supportsBabyForm(mobId);
                if (custom.isPresent()) {
                    return custom.get();
                }
            }
        }
        if (DnaVialComponent.supportsBabyForm(mobId)) {
            return true;
        }
        return sampleEntity instanceof AgeableMob;
    }

    private static String prettifyPath(String path) {
        if (path.isEmpty()) {
            return "Unknown";
        }
        String[] parts = path.split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                sb.append(part.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return sb.isEmpty() ? path : sb.toString();
    }
}

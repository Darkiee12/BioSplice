package dev.biosplice.compat;

import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.MobDnaProfile;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.entity.animal.fish.WaterAnimal;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

public final class MobCompatRegistry {
    private static final List<MobCompatAdapter> ADAPTERS = new CopyOnWriteArrayList<>();

    private MobCompatRegistry() {}

    public static void register(MobCompatAdapter adapter) {
        if (adapter != null && !ADAPTERS.contains(adapter)) {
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
        if (entity instanceof Parrot parrot) {
            return parrot.getVariant().getSerializedName();
        }
        if (entity instanceof Frog frog) {
            return frog.getVariant().unwrapKey().map(k -> k.identifier().getPath()).orElse("");
        }
        if (entity instanceof CopperGolem golem) {
            return MobDnaProfile.formatCopperVariant(golem.getWeatherState(), false);
        }
        if (entity instanceof Axolotl axolotl) {
            return axolotl.getVariant().getSerializedName();
        }
        if (entity instanceof Rabbit rabbit) {
            return rabbit.getVariant().getSerializedName();
        }
        if (entity instanceof Llama llama) {
            return llama.getVariant().getSerializedName();
        }
        return "";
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
        return new CompoundTag();
    }

    public static void syncUniversalEntityState(LivingEntity shape, LivingEntity sourcePlayer, float partialTicks) {
        if (shape == null || sourcePlayer == null) {
            return;
        }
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

        if (newTick) {
            shape.walkAnimation.update(sourcePlayer.walkAnimation.speed(), 1.0f, 1.0f);
        }
    }

    public static void syncClientShape(Level level, LivingEntity living, String variant, CompoundTag extraData) {
        syncClientShape(level, living, null, variant, extraData, 1.0f);
    }

    public static void syncClientShape(Level level, LivingEntity living, LivingEntity sourcePlayer, String variant, CompoundTag extraData) {
        syncClientShape(level, living, sourcePlayer, variant, extraData, 1.0f);
    }

    public static void syncClientShape(Level level, LivingEntity living, LivingEntity sourcePlayer, String variant, CompoundTag extraData, float partialTicks) {
        if (level == null || living == null) {
            return;
        }
        Identifier mobId = BuiltInRegistries.ENTITY_TYPE.getKey(living.getType());
        CompoundTag safeExtra = extraData == null ? new CompoundTag() : extraData;
        String safeVariant = variant == null ? "" : variant;
        for (MobCompatAdapter adapter : ADAPTERS) {
            if (adapter.supports(mobId)) {
                adapter.syncClientShape(level, living, sourcePlayer, safeVariant, safeExtra, partialTicks);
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
        if (entity == null || renderer == null || dissolveTexture == null || dissolveProgress <= 0.02f) {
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
        CompoundTag safeExtra = extraData == null ? new CompoundTag() : extraData;
        String safeVariant = variant == null ? "" : variant;
        for (MobCompatAdapter adapter : ADAPTERS) {
            if (adapter.supports(mobId)) {
                adapter.applyToEntity(level, living, safeVariant, safeExtra);
            }
        }
        if (!safeVariant.isEmpty()) {
            if (living instanceof Frog frog) {
                Identifier varId = safeVariant.contains(":") ? Identifier.tryParse(safeVariant) : Identifier.withDefaultNamespace(safeVariant);
                if (varId != null) {
                    level.registryAccess().lookup(Registries.FROG_VARIANT)
                            .flatMap(reg -> reg.get(ResourceKey.create(Registries.FROG_VARIANT, varId)))
                            .ifPresent(holder -> frog.setComponent(DataComponents.FROG_VARIANT, holder));
                }
            } else if (living instanceof Parrot parrot) {
                for (Parrot.Variant v : Parrot.Variant.values()) {
                    if (v.getSerializedName().equals(safeVariant)) {
                        parrot.setComponent(DataComponents.PARROT_VARIANT, v);
                        break;
                    }
                }
            } else if (living instanceof CopperGolem golem) {
                golem.setWeatherState(MobDnaProfile.parseCopperWeatherState(safeVariant));
            } else if (living instanceof Axolotl axolotl) {
                for (Axolotl.Variant v : Axolotl.Variant.values()) {
                    if (v.getSerializedName().equals(safeVariant)) {
                        axolotl.setComponent(DataComponents.AXOLOTL_VARIANT, v);
                        break;
                    }
                }
            } else if (living instanceof Rabbit rabbit) {
                for (Rabbit.Variant v : Rabbit.Variant.values()) {
                    if (v.getSerializedName().equals(safeVariant)) {
                        rabbit.setComponent(DataComponents.RABBIT_VARIANT, v);
                        break;
                    }
                }
            } else if (living instanceof Llama llama) {
                for (Llama.Variant v : Llama.Variant.values()) {
                    if (v.getSerializedName().equals(safeVariant)) {
                        llama.setComponent(DataComponents.LLAMA_VARIANT, v);
                        break;
                    }
                }
            }
        }
    }

    public static MobArchetype inferArchetype(LivingEntity entity) {
        if (entity == null) {
            return MobArchetype.BIPED;
        }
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
        boolean nonQuadAnimal = "chicken".equals(path) || "parrot".equals(path);
        if (w > h * 1.05f || (entity instanceof Animal && !nonQuadAnimal && w >= h * 0.50f)) {
            return MobArchetype.QUADRUPED;
        }
        return MobArchetype.BIPED;
    }

    public static float resolveTargetScale(Identifier mobId, LivingEntity sampleEntity) {
        if (mobId == null || DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return 1.0f;
        }
        Optional<MobDnaProfile> profile = MobDnaProfile.byId(mobId);
        if (profile.isPresent()) {
            return profile.get().targetScale();
        }
        if (sampleEntity != null) {
            for (MobCompatAdapter adapter : ADAPTERS) {
                if (adapter.supports(mobId)) {
                    Optional<Float> custom = adapter.targetScale(sampleEntity);
                    if (custom.isPresent()) {
                        return custom.get();
                    }
                }
            }
            return Math.max(0.35f, Math.min(2.5f, sampleEntity.getBbHeight() / 1.8f));
        }
        Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(mobId);
        if (typeOpt.isPresent()) {
            EntityDimensions dims = typeOpt.get().getDimensions();
            return Math.max(0.35f, Math.min(2.5f, dims.height() / 1.8f));
        }
        return 1.0f;
    }

    public static int resolveAccentColor(Identifier mobId, String variant, CompoundTag extraData) {
        if (mobId == null || DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
            return 0xFFEF4444;
        }
        CompoundTag safeExtra = extraData == null ? new CompoundTag() : extraData;
        String safeVariant = variant == null ? "" : variant;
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

    public static String resolveDisplayName(Identifier mobId, String variant, CompoundTag extraData) {
        if (mobId == null) {
            return "Unknown";
        }
        CompoundTag safeExtra = extraData == null ? new CompoundTag() : extraData;
        String safeVariant = variant == null ? "" : variant;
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
        if (mobId == null || DnaVialComponent.HUMAN_DNA_ID.equals(mobId)) {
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
        if (mobId == null) {
            return false;
        }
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
        if (path == null || path.isEmpty()) {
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

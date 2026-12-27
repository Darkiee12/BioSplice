package dev.biosplice.morph;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.MobDnaProfile;
import dev.tocraft.walkers.api.PlayerShape;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;
import net.minecraft.world.phys.Vec3;
import virtuoel.pehkui.api.ScaleData;
import virtuoel.pehkui.api.ScaleType;
import virtuoel.pehkui.api.ScaleTypes;

import java.util.Optional;

final class MorphShapeApplier {
    sealed interface CreatedEntity permits CreatedEntity.Created, CreatedEntity.Failed {
        record Created(LivingEntity entity) implements CreatedEntity {}
        enum Failed implements CreatedEntity { INSTANCE }
    }

    private MorphShapeApplier() {}

    static CreatedEntity createSampleEntity(ServerLevel level, DnaVialComponent dna) {
        if (dna.isHuman() || dna.isCustomAvatar()) {
            return CreatedEntity.Failed.INSTANCE;
        }
        Identifier targetId = (dna.isBaby() && "frog".equals(dna.mobId().getPath()))
                ? Identifier.withDefaultNamespace("tadpole")
                : dna.mobId();
        Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(targetId);
        if (typeOpt.isEmpty()) {
            return CreatedEntity.Failed.INSTANCE;
        }
        Entity created = typeOpt.get().create(level, EntitySpawnReason.COMMAND);
        if (created instanceof LivingEntity living) {
            if (dna.isBaby() && living instanceof AgeableMob ageable) {
                ageable.setBaby(true);
            }
            MobCompatRegistry.applyToEntity(level, living, dna.variant(), dna.extraData());
            living.refreshDimensions();
            return new CreatedEntity.Created(living);
        }
        return CreatedEntity.Failed.INSTANCE;
    }

    static CreatedEntity createTransformedMob(
            ServerLevel level,
            LivingEntity original,
            MobMorphSession session,
            Vec3 center,
            double lift
    ) {
        boolean asBaby = session.targetDna.isBaby();
        Identifier targetId = (asBaby && "frog".equals(session.targetDna.mobId().getPath()))
                ? Identifier.withDefaultNamespace("tadpole")
                : session.targetDna.mobId();
        Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(targetId);
        if (typeOpt.isEmpty()) {
            return CreatedEntity.Failed.INSTANCE;
        }
        Entity created = typeOpt.get().create(level, EntitySpawnReason.CONVERSION);
        if (!(created instanceof LivingEntity living)) {
            return CreatedEntity.Failed.INSTANCE;
        }
        living.setPos(center.x, center.y + lift, center.z);
        living.setYRot(original.getYRot());
        living.setXRot(original.getXRot());
        living.setYHeadRot(original.getYHeadRot());
        living.setYBodyRot(original.yBodyRot);
        if (original.hasCustomName()) {
            living.setCustomName(original.getCustomName());
            living.setCustomNameVisible(original.isCustomNameVisible());
        }
        if (asBaby && living instanceof AgeableMob ageable) {
            ageable.setBaby(true);
        }
        if (living instanceof AbstractCubeMob cubeMob) {
            cubeMob.setSize(asBaby ? 1 : 2, true);
        }
        MobCompatRegistry.applyToEntity(level, living, session.targetDna.variant(), session.targetDna.extraData());
        living.setNoGravity(true);
        if (living instanceof Mob mob) {
            mob.setPersistenceRequired();
            mob.setNoAi(true);
        }
        BioSpliceMod.LOGGER.info("BioSplice transformed mob {} into {} (baby={}, {}% purity)",
                EntityType.getKey(original.getType()), session.targetDna.mobId(), asBaby, session.purity.value());
        return new CreatedEntity.Created(living);
    }

    static void applyWoodwalkersShape(ServerLevel level, ServerPlayer player, MorphSession session, boolean asBaby) {
        if (session.targetDna.isCustomAvatar()) {
            MorphManager.updateShapeInternal(player, MorphManager.ShapeUpdate.ClearToHuman.INSTANCE);
            MorphInteractionManager.onPlayerUnmorphed(player);
            float scale = session.targetDna.avatarTarget()
                    .map(t -> t.requestedScale().value())
                    .orElse(1.0f);
            if (asBaby) {
                scale = Math.max(0.10f, Math.min(10.0f, scale * 0.52f));
            }
            if (Math.abs(scale - 1.0f) > 0.001f) {
                applyPehkuiScale(player, scale, 1);
            } else {
                resetPehkui(player);
            }
            BioSpliceMod.LOGGER.info("BioSplice applied custom avatar baseline for {} (scale={}, baby={})",
                    player.getName().getString(), scale, asBaby);
            return;
        }
        if (session.targetDna.isHuman()) {
            MorphManager.updateShapeInternal(player, MorphManager.ShapeUpdate.ClearToHuman.INSTANCE);
            MorphInteractionManager.onPlayerUnmorphed(player);
            if (asBaby) {
                applyPehkuiScale(player, 0.52f, 1);
            } else {
                resetPehkui(player);
            }
            BioSpliceMod.LOGGER.info("BioSplice restored {} to Human baseline (baby={})", player.getName().getString(), asBaby);
            return;
        }
        Identifier targetId = (asBaby && "frog".equals(session.targetDna.mobId().getPath()))
                ? Identifier.withDefaultNamespace("tadpole")
                : session.targetDna.mobId();
        Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(targetId);
        if (typeOpt.isEmpty()) {
            return;
        }
        Entity created = typeOpt.get().create(level, EntitySpawnReason.COMMAND);
        if (created instanceof LivingEntity living) {
            if (asBaby && living instanceof AgeableMob ageable) {
                ageable.setBaby(true);
            }
            if (living instanceof AbstractCubeMob cubeMob) {
                cubeMob.setSize(asBaby ? 1 : 2, true);
            }
            String variant = "copper_golem".equals(session.targetDna.mobId().getPath())
                    ? MobDnaProfile.formatCopperVariant(session.copperOxidation.weatherState(), session.copperOxidation.isWaxed())
                    : session.targetDna.variant();
            MobCompatRegistry.applyToEntity(level, living, variant, session.targetDna.extraData());
            MorphManager.updateShapeInternal(player, new MorphManager.ShapeUpdate.ApplyCreature(living));
            MorphInteractionManager.syncShapeEquipment(player);
            BioSpliceMod.LOGGER.info("BioSplice transformed {} into {} (baby={}, {}% purity)",
                    player.getName().getString(), session.targetDna.mobId(), asBaby, session.purity.value());
        }
    }

    static void applyPehkuiScale(Entity entity, float scale, int tickDelay) {
        for (ScaleType type : new ScaleType[]{ScaleTypes.HEIGHT, ScaleTypes.WIDTH, ScaleTypes.EYE_HEIGHT}) {
            ScaleData data = type.getScaleData(entity);
            data.setScaleTickDelay(tickDelay);
            data.setTargetScale(scale);
        }
    }

    static void applyBabyBaseScale(Entity entity, float baseScale, int tickDelay) {
        float clamped = Math.max(0.15f, Math.min(2.0f, baseScale));
        ScaleData base = ScaleTypes.BASE.getScaleData(entity);
        base.setScaleTickDelay(Math.max(1, tickDelay));
        base.setTargetScale(clamped);
        for (ScaleType type : new ScaleType[]{ScaleTypes.HEIGHT, ScaleTypes.WIDTH, ScaleTypes.EYE_HEIGHT}) {
            ScaleData data = type.getScaleData(entity);
            data.setScaleTickDelay(1);
            data.setTargetScale(1.0f);
        }
    }

    static void resetPehkui(Entity entity) {
        for (ScaleType type : new ScaleType[]{ScaleTypes.BASE, ScaleTypes.HEIGHT, ScaleTypes.WIDTH, ScaleTypes.EYE_HEIGHT}) {
            type.getScaleData(entity).resetScale(true);
        }
    }
}

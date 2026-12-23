package dev.biosplice.compat;

import org.jspecify.annotations.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

import java.util.Optional;

public interface MobCompatAdapter {
    boolean supports(Identifier mobId);

    default boolean supports(EntityType<?> type) {
        return supports(BuiltInRegistries.ENTITY_TYPE.getKey(type));
    }

    default Optional<String> extractVariant(LivingEntity entity) {
        return Optional.empty();
    }

    default Optional<CompoundTag> extractExtraData(LivingEntity entity) {
        return Optional.empty();
    }

    default void applyToEntity(Level level, LivingEntity entity, String variant, CompoundTag extraData) {
    }

    sealed interface SyncSource permits SyncSource.Standalone, SyncSource.FromPlayer {
        enum Standalone implements SyncSource { INSTANCE }

        record FromPlayer(LivingEntity player) implements SyncSource {}
    }

    default void syncClientShape(Level level, LivingEntity entity, String variant, CompoundTag extraData) {
    }

    default void syncClientShape(Level level, LivingEntity entity, SyncSource source, String variant, CompoundTag extraData) {
        syncClientShape(level, entity, variant, extraData);
    }

    default void syncClientShape(Level level, LivingEntity entity, SyncSource source, String variant, CompoundTag extraData, float partialTicks) {
        syncClientShape(level, entity, source, variant, extraData);
    }

    default boolean renderCustomDissolveOverlay(
            LivingEntity entity,
            Object renderer,
            Object renderState,
            Object poseStack,
            Object collector,
            int packedLight,
            Identifier dissolveTexture,
            float dissolveProgress
    ) {
        return false;
    }

    default Optional<MobArchetype> inferArchetype(LivingEntity entity) {
        return Optional.empty();
    }

    default Optional<Float> targetScale(LivingEntity entity) {
        return Optional.empty();
    }

    default Optional<Integer> accentColor(Identifier mobId, String variant, CompoundTag extraData) {
        return Optional.empty();
    }

    default Optional<String> displayName(Identifier mobId, String variant, CompoundTag extraData) {
        return Optional.empty();
    }

    default Optional<Boolean> supportsBabyForm(Identifier mobId) {
        return Optional.empty();
    }

    default Optional<Double> target90Units(Identifier mobId) {
        return Optional.empty();
    }
}

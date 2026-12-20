package dev.biosplice.morph;

import dev.biosplice.config.BioSpliceParticles;

import dev.tocraft.walkers.api.PlayerShape;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.WeatheringCopper;

final class CopperGolemMorphHandler {
    private CopperGolemMorphHandler() {}

    static void tickOxidation(ServerLevel level, ServerPlayer player, MorphSession session) {
        if (session.copperWaxed || session.nextWeatheringTick == MorphManager.COPPER_IGNORE_WEATHERING_TICK) {
            return;
        }
        long gameTime = level.getGameTime();
        if (session.nextWeatheringTick == MorphManager.COPPER_UNSET_WEATHERING_TICK) {
            if (session.copperWeatherState == WeatheringCopper.WeatherState.OXIDIZED) {
                session.nextWeatheringTick = 0L;
            } else {
                session.nextWeatheringTick = gameTime + level.getRandom().nextIntBetweenInclusive(
                        MorphManager.COPPER_WEATHERING_TICK_FROM, MorphManager.COPPER_WEATHERING_TICK_TO
                );
            }
            return;
        }
        boolean isOxidized = session.copperWeatherState == WeatheringCopper.WeatherState.OXIDIZED;
        if (!isOxidized && gameTime >= session.nextWeatheringTick) {
            WeatheringCopper.WeatherState nextState = session.copperWeatherState.next();
            session.copperWeatherState = nextState;
            session.nextWeatheringTick = (nextState == WeatheringCopper.WeatherState.OXIDIZED)
                    ? 0L
                    : session.nextWeatheringTick + level.getRandom().nextIntBetweenInclusive(
                            MorphManager.COPPER_WEATHERING_TICK_FROM, MorphManager.COPPER_WEATHERING_TICK_TO
                    );
            updateShapeWeather(player, nextState);
            SoundEvent stepSound = nextState == WeatheringCopper.WeatherState.OXIDIZED
                    ? SoundEvents.COPPER_GOLEM_OXIDIZED_STEP
                    : SoundEvents.COPPER_GOLEM_WEATHERED_STEP;
            level.playSound(null, player.blockPosition(), stepSound, SoundSource.PLAYERS, 0.9f, 0.9f);
            BioSpliceParticles.send(level, ParticleTypes.SCRAPE, player.getX(), player.getY() + 0.6, player.getZ(), 14, 0.35, 0.4, 0.35, 0.04);
            player.sendOverlayMessage(Component.literal("Your copper chassis oxidized to " + nextState.getSerializedName() + "!")
                    .withStyle(ChatFormatting.AQUA));
            MorphManager.saveMorphedState(level.getServer(), player.getUUID(), session);
            MorphNetworkSync.sync(player, session);
            isOxidized = nextState == WeatheringCopper.WeatherState.OXIDIZED;
        }
        if (isOxidized) {
            if (!session.copperStatueLocked
                    && player.onGround()
                    && player.getDeltaMovement().horizontalDistanceSqr() < 0.0005
                    && level.getRandom().nextFloat() < MorphManager.COPPER_TURN_TO_STATUE_CHANCE) {
                session.copperStatueLocked = true;
                level.playSound(null, player.blockPosition(), SoundEvents.COPPER_GOLEM_BECOME_STATUE, SoundSource.PLAYERS, 1.0f, 1.0f);
                BioSpliceParticles.send(level, ParticleTypes.SCRAPE, player.getX(), player.getY() + 0.5, player.getZ(), 20, 0.35, 0.45, 0.35, 0.05);
                player.sendOverlayMessage(Component.literal("Fully oxidized! You froze into a copper statue — scrape with an axe to move again.")
                        .withStyle(ChatFormatting.RED));
            }
            if (session.copperStatueLocked) {
                player.setDeltaMovement(0.0, Math.min(0.0, player.getDeltaMovement().y), 0.0);
                player.needsSync = true;
                if (session.morphedTicks % 10 == 0) {
                    player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 30, 6, false, false, false));
                    player.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, 30, 2, false, false, false));
                }
            } else if (session.morphedTicks % 40 == 0) {
                player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 0, false, false, false));
            }
        }
    }

    static void updateShapeWeather(ServerPlayer player, WeatheringCopper.WeatherState state) {
        LivingEntity shape = PlayerShape.getCurrentShape(player);
        if (shape instanceof CopperGolem golem) {
            golem.setWeatherState(state);
            MorphManager.updateShapeInternal(player, golem);
        }
    }

    static boolean tryWax(ServerLevel level, ServerPlayer actor, ServerPlayer target, ItemStack held, MorphSession session) {
        if (session == null || session.phase != MorphPhase.MORPHED
                || !"copper_golem".equals(session.targetDna.mobId().getPath())
                || session.copperWaxed) {
            return false;
        }
        session.copperWaxed = true;
        session.nextWeatheringTick = MorphManager.COPPER_IGNORE_WEATHERING_TICK;
        if (!actor.isCreative()) {
            held.shrink(1);
        }
        level.playSound(null, target.blockPosition(), SoundEvents.HONEYCOMB_WAX_ON, SoundSource.PLAYERS, 1.0f, 1.0f);
        BioSpliceParticles.send(level, ParticleTypes.WAX_ON, target.getX(), target.getY() + 0.6, target.getZ(), 14, 0.35, 0.4, 0.35, 0.04);
        target.sendOverlayMessage(Component.literal("Copper chassis waxed — oxidation halted").withStyle(ChatFormatting.GOLD));
        MorphManager.saveMorphedState(level.getServer(), target.getUUID(), session);
        MorphNetworkSync.sync(target, session);
        return true;
    }

    static boolean tryScrape(ServerLevel level, ServerPlayer actor, ServerPlayer target, ItemStack held, MorphSession session) {
        if (session == null || session.phase != MorphPhase.MORPHED
                || !"copper_golem".equals(session.targetDna.mobId().getPath())) {
            return false;
        }
        if (session.copperWaxed) {
            session.copperWaxed = false;
            session.nextWeatheringTick = MorphManager.COPPER_UNSET_WEATHERING_TICK;
            if (!actor.isCreative()) {
                held.hurtAndBreak(1, actor, EquipmentSlot.MAINHAND);
            }
            level.playSound(null, target.blockPosition(), SoundEvents.AXE_WAX_OFF.value(), SoundSource.PLAYERS, 1.0f, 1.0f);
            BioSpliceParticles.send(level, ParticleTypes.WAX_OFF, target.getX(), target.getY() + 0.6, target.getZ(), 14, 0.35, 0.4, 0.35, 0.04);
            target.sendOverlayMessage(Component.literal("Wax scraped off — oxidation resumed").withStyle(ChatFormatting.YELLOW));
            MorphManager.saveMorphedState(level.getServer(), target.getUUID(), session);
            MorphNetworkSync.sync(target, session);
            return true;
        }
        if (session.copperStatueLocked) {
            session.copperStatueLocked = false;
            target.removeEffect(MobEffects.SLOWNESS);
            target.removeEffect(MobEffects.MINING_FATIGUE);
        }
        if (session.copperWeatherState == WeatheringCopper.WeatherState.UNAFFECTED) {
            return false;
        }
        WeatheringCopper.WeatherState prev = session.copperWeatherState.previous();
        session.copperWeatherState = prev;
        session.nextWeatheringTick = MorphManager.COPPER_UNSET_WEATHERING_TICK;
        updateShapeWeather(target, prev);
        if (!actor.isCreative()) {
            held.hurtAndBreak(1, actor, EquipmentSlot.MAINHAND);
        }
        level.playSound(null, target.blockPosition(), SoundEvents.AXE_SCRAPE.value(), SoundSource.PLAYERS, 1.0f, 1.0f);
        BioSpliceParticles.send(level, ParticleTypes.SCRAPE, target.getX(), target.getY() + 0.6, target.getZ(), 14, 0.35, 0.4, 0.35, 0.04);
        target.sendOverlayMessage(Component.literal("Scraped copper chassis to " + prev.getSerializedName()).withStyle(ChatFormatting.AQUA));
        MorphManager.saveMorphedState(level.getServer(), target.getUUID(), session);
        MorphNetworkSync.sync(target, session);
        return true;
    }
}

package dev.biosplice.morph;

import dev.biosplice.util.WorldAudio;
import org.jspecify.annotations.Nullable;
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

import java.util.Optional;

final class CopperGolemMorphHandler {
    private CopperGolemMorphHandler() {}

    static void tickOxidation(ServerLevel level, ServerPlayer player, MorphSession session) {
        long gameTime = level.getGameTime();
        switch (session.copperOxidation) {
            case CopperOxidation.Waxed _ -> {}
            case CopperOxidation.Unscheduled unscheduled -> {
                long nextTick = gameTime + level.getRandom().nextIntBetweenInclusive(
                        MorphManager.COPPER_WEATHERING_TICK_FROM, MorphManager.COPPER_WEATHERING_TICK_TO
                );
                session.copperOxidation = unscheduled.schedule(nextTick);
            }
            case CopperOxidation.Scheduled scheduled -> {
                if (gameTime >= scheduled.nextWeatheringTick()) {
                    int delay = level.getRandom().nextIntBetweenInclusive(
                            MorphManager.COPPER_WEATHERING_TICK_FROM, MorphManager.COPPER_WEATHERING_TICK_TO
                    );
                    CopperOxidation next = scheduled.advance(delay);
                    session.copperOxidation = next;
                    WeatheringCopper.WeatherState nextState = next.weatherState();
                    updateShapeWeather(player, nextState);
                    SoundEvent stepSound = nextState == WeatheringCopper.WeatherState.OXIDIZED
                            ? SoundEvents.COPPER_GOLEM_OXIDIZED_STEP
                            : SoundEvents.COPPER_GOLEM_WEATHERED_STEP;
                    WorldAudio.play(level, player.blockPosition(), stepSound, SoundSource.PLAYERS, 0.9f, 0.9f);
                    BioSpliceParticles.send(level, ParticleTypes.SCRAPE, player.getX(), player.getY() + 0.6, player.getZ(), 14, 0.35, 0.4, 0.35, 0.04);
                    player.sendOverlayMessage(Component.literal("Your copper chassis oxidized to " + nextState.getSerializedName() + "!")
                            .withStyle(ChatFormatting.AQUA));
                    MorphManager.saveMorphedState(level.getServer(), player.getUUID(), session);
                    MorphNetworkSync.sync(player, session);
                    if (next instanceof CopperOxidation.Oxidized oxidized) {
                        tickOxidized(level, player, session, oxidized);
                    }
                }
            }
            case CopperOxidation.Oxidized oxidized -> tickOxidized(level, player, session, oxidized);
        }
    }

    private static void tickOxidized(
            ServerLevel level,
            ServerPlayer player,
            MorphSession session,
            CopperOxidation.Oxidized oxidized
    ) {
        CopperOxidation.Oxidized current = oxidized;
        if (!current.statueLocked()
                && player.onGround()
                && player.getDeltaMovement().horizontalDistanceSqr() < 0.0005
                && level.getRandom().nextFloat() < MorphManager.COPPER_TURN_TO_STATUE_CHANCE) {
            current = current.locked();
            session.copperOxidation = current;
            WorldAudio.play(level, player.blockPosition(), SoundEvents.COPPER_GOLEM_BECOME_STATUE, SoundSource.PLAYERS, 1.0f, 1.0f);
            BioSpliceParticles.send(level, ParticleTypes.SCRAPE, player.getX(), player.getY() + 0.5, player.getZ(), 20, 0.35, 0.45, 0.35, 0.05);
            player.sendOverlayMessage(Component.literal("Fully oxidized! You froze into a copper statue — scrape with an axe to move again.")
                    .withStyle(ChatFormatting.RED));
        }
        if (current.statueLocked()) {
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

    static void updateShapeWeather(ServerPlayer player, WeatheringCopper.WeatherState state) {
        LivingEntity shape = PlayerShape.getCurrentShape(player);
        if (shape instanceof CopperGolem golem) {
            golem.setWeatherState(state);
            MorphManager.updateShapeInternal(player, new MorphManager.ShapeUpdate.ApplyCreature(golem));
        }
    }

    static boolean tryWax(ServerLevel level, ServerPlayer actor, ServerPlayer target, ItemStack held, MorphSession session) {
        if (session.phase != MorphPhase.MORPHED
                || !"copper_golem".equals(session.targetDna.mobId().getPath())
                || session.copperOxidation.isWaxed()) {
            return false;
        }
        session.copperOxidation = session.copperOxidation.wax();
        if (!actor.isCreative()) {
            held.shrink(1);
        }
        WorldAudio.play(level, target.blockPosition(), SoundEvents.HONEYCOMB_WAX_ON, SoundSource.PLAYERS, 1.0f, 1.0f);
        BioSpliceParticles.send(level, ParticleTypes.WAX_ON, target.getX(), target.getY() + 0.6, target.getZ(), 14, 0.35, 0.4, 0.35, 0.04);
        target.sendOverlayMessage(Component.literal("Copper chassis waxed — oxidation halted").withStyle(ChatFormatting.GOLD));
        MorphManager.saveMorphedState(level.getServer(), target.getUUID(), session);
        MorphNetworkSync.sync(target, session);
        return true;
    }

    static boolean tryScrape(ServerLevel level, ServerPlayer actor, ServerPlayer target, ItemStack held, MorphSession session) {
        if (session.phase != MorphPhase.MORPHED
                || !"copper_golem".equals(session.targetDna.mobId().getPath())) {
            return false;
        }
        if (session.copperOxidation instanceof CopperOxidation.Waxed waxed) {
            session.copperOxidation = waxed.unwax();
            if (!actor.isCreative()) {
                held.hurtAndBreak(1, actor, EquipmentSlot.MAINHAND);
            }
            WorldAudio.play(level, target.blockPosition(), SoundEvents.AXE_WAX_OFF.value(), SoundSource.PLAYERS, 1.0f, 1.0f);
            BioSpliceParticles.send(level, ParticleTypes.WAX_OFF, target.getX(), target.getY() + 0.6, target.getZ(), 14, 0.35, 0.4, 0.35, 0.04);
            target.sendOverlayMessage(Component.literal("Wax scraped off — oxidation resumed").withStyle(ChatFormatting.YELLOW));
            MorphManager.saveMorphedState(level.getServer(), target.getUUID(), session);
            MorphNetworkSync.sync(target, session);
            return true;
        }
        if (session.copperOxidation.isStatueLocked()) {
            session.copperOxidation = session.copperOxidation.unlockStatue();
            target.removeEffect(MobEffects.SLOWNESS);
            target.removeEffect(MobEffects.MINING_FATIGUE);
        }
        Optional<CopperOxidation> scraped = session.copperOxidation.scrapePrevious();
        if (scraped.isEmpty()) {
            return false;
        }
        session.copperOxidation = scraped.get();
        WeatheringCopper.WeatherState prev = session.copperOxidation.weatherState();
        updateShapeWeather(target, prev);
        if (!actor.isCreative()) {
            held.hurtAndBreak(1, actor, EquipmentSlot.MAINHAND);
        }
        WorldAudio.play(level, target.blockPosition(), SoundEvents.AXE_SCRAPE.value(), SoundSource.PLAYERS, 1.0f, 1.0f);
        BioSpliceParticles.send(level, ParticleTypes.SCRAPE, target.getX(), target.getY() + 0.6, target.getZ(), 14, 0.35, 0.4, 0.35, 0.04);
        target.sendOverlayMessage(Component.literal("Scraped copper chassis to " + prev.getSerializedName()).withStyle(ChatFormatting.AQUA));
        MorphManager.saveMorphedState(level.getServer(), target.getUUID(), session);
        MorphNetworkSync.sync(target, session);
        return true;
    }

    static boolean tryCycleStatuePose(ServerLevel level, ServerPlayer actor, ServerPlayer target, MorphSession session) {
        if (session.phase != MorphPhase.MORPHED
                || !"copper_golem".equals(session.targetDna.mobId().getPath())
                || !session.copperOxidation.isStatueLocked()) {
            return false;
        }
        session.copperStatuePose = session.copperStatuePose.next();
        WorldAudio.play(level, target.blockPosition(), SoundEvents.COPPER_PLACE, SoundSource.PLAYERS, 0.85f, 1.15f);
        BioSpliceParticles.send(level, ParticleTypes.SCRAPE, target.getX(), target.getY() + 0.5, target.getZ(), 6, 0.25, 0.3, 0.25, 0.02);
        Component msg = Component.literal("Copper statue pose: " + session.copperStatuePose.name()).withStyle(ChatFormatting.AQUA);
        target.sendOverlayMessage(msg);
        if (!actor.getUUID().equals(target.getUUID())) {
            actor.sendOverlayMessage(msg);
        }
        return true;
    }

    static void cleanByLightning(ServerLevel level, ServerPlayer target, MorphSession session) {
        if (!(session instanceof MorphSession) || session.phase != MorphPhase.MORPHED
                || !"copper_golem".equals(session.targetDna.mobId().getPath())
                || session.copperOxidation.isWaxed()) {
            return;
        }
        if (session.copperOxidation.weatherState() == WeatheringCopper.WeatherState.UNAFFECTED
                && !session.copperOxidation.isStatueLocked()) {
            return;
        }
        session.copperOxidation = CopperOxidation.initial(WeatheringCopper.WeatherState.UNAFFECTED, false);
        target.removeEffect(MobEffects.SLOWNESS);
        target.removeEffect(MobEffects.MINING_FATIGUE);
        updateShapeWeather(target, WeatheringCopper.WeatherState.UNAFFECTED);
        BioSpliceParticles.send(level, ParticleTypes.ELECTRIC_SPARK, target.getX(), target.getY() + 0.6, target.getZ(), 18, 0.35, 0.4, 0.35, 0.05);
        target.sendOverlayMessage(Component.literal("Lightning cleaned all oxidation from your copper chassis!").withStyle(ChatFormatting.AQUA));
        MorphManager.saveMorphedState(level.getServer(), target.getUUID(), session);
        MorphNetworkSync.sync(target, session);
    }
}

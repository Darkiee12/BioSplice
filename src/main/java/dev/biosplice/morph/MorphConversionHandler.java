package dev.biosplice.morph;

import dev.biosplice.util.WorldAudio;
import org.jspecify.annotations.Nullable;
import dev.biosplice.config.BioSpliceParticles;
import dev.tocraft.walkers.api.PlayerShape;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class MorphConversionHandler {
    private static final Map<UUID, Integer> POWDER_SNOW_TICKS = new HashMap<>();
    private static final Map<UUID, Integer> ZOMBIFY_TICKS = new HashMap<>();
    private static final Map<UUID, Integer> UNDERWATER_TICKS = new HashMap<>();

    private MorphConversionHandler() {}

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(MorphConversionHandler::tickAll);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            POWDER_SNOW_TICKS.clear();
            ZOMBIFY_TICKS.clear();
            UNDERWATER_TICKS.clear();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            UUID id = handler.player.getUUID();
            POWDER_SNOW_TICKS.remove(id);
            ZOMBIFY_TICKS.remove(id);
            UNDERWATER_TICKS.remove(id);
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!(entity instanceof ServerPlayer victim) || !(victim.level() instanceof ServerLevel level)) {
                return;
            }
            if (!(MorphManager.activeMorph(victim.getUUID()) instanceof MorphManager.ActiveMorph.Morphed victimMorph)) {
                return;
            }
            String killerPath = resolveAttackerSpeciesPath(source.getEntity());
            if (killerPath.isEmpty()) {
                killerPath = resolveAttackerSpeciesPath(source.getDirectEntity());
            }
            MorphConversion.ConversionOutcome outcome = MorphConversion.resolveZombieInfection(victimMorph.mobPath(), killerPath);
            if (outcome instanceof MorphConversion.ConversionOutcome.MorphToSpecies convert) {
                MorphManager.convertMorphedSpecies(
                        level,
                        victim,
                        convert.targetMobId(),
                        "You were infected and turned into a Zombie Villager!"
                );
                WorldAudio.play(level, victim.blockPosition(), SoundEvents.ZOMBIE_INFECT, SoundSource.PLAYERS, 1.0f, 1.0f);
            }
        });
    }

    public static void onLightningStrike(ServerLevel level, ServerPlayer player, LightningBolt lightning) {
        if (!(player instanceof ServerPlayer) || !player.isAlive() || player.isSpectator()) {
            return;
        }
        if (!(MorphManager.activeMorph(player.getUUID()) instanceof MorphManager.ActiveMorph.Morphed morphed)) {
            return;
        }
        MorphConversion.ConversionOutcome outcome = MorphConversion.resolveLightning(morphed.mobPath());
        switch (outcome) {
            case MorphConversion.ConversionOutcome.None _ -> {}
            case MorphConversion.ConversionOutcome.ChargeCreeper _ -> {
                LivingEntity shape = PlayerShape.getCurrentShape(player);
                if (shape instanceof Creeper creeper && !creeper.isPowered()) {
                    creeper.thunderHit(level, lightning);
                    MorphManager.updateShapeInternal(player, new MorphManager.ShapeUpdate.ApplyCreature(creeper));
                    BioSpliceParticles.send(level, ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY() + 0.9, player.getZ(), 18, 0.4, 0.5, 0.4, 0.05);
                    player.sendOverlayMessage(Component.literal("Lightning supercharged you into a Charged Creeper!").withStyle(ChatFormatting.AQUA));
                }
            }
            case MorphConversion.ConversionOutcome.DeoxidizeCopperGolem _ ->
                    MorphManager.deoxidizeCopperGolemByLightning(level, player);
            case MorphConversion.ConversionOutcome.MorphToSpecies convert -> {
                String label = "witch".equals(convert.targetMobId().getPath())
                        ? "Lightning transformed you into a Witch!"
                        : "Lightning transformed you into a Zombified Piglin!";
                MorphManager.convertMorphedSpecies(level, player, convert.targetMobId(), label);
                BioSpliceParticles.send(level, ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY() + 0.9, player.getZ(), 20, 0.4, 0.5, 0.4, 0.06);
            }
        }
    }

    private static void tickAll(MinecraftServer server) {
        long gameTime = server.overworld().getGameTime();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID id = player.getUUID();
            if (!player.isAlive() || player.isSpectator() || MorphManager.isSubjectActive(id)) {
                clearCounters(id);
                continue;
            }
            if (!(MorphManager.activeMorph(id) instanceof MorphManager.ActiveMorph.Morphed morphed)
                    || !(player.level() instanceof ServerLevel level)) {
                clearCounters(id);
                continue;
            }
            String mobPath = morphed.mobPath();

            tickPowderSnow(level, player, id, mobPath, gameTime);
            tickDimensionZombification(level, player, id, mobPath, gameTime);
            tickUnderwaterConversion(level, player, id, mobPath, gameTime);
        }
    }

    private static void clearCounters(UUID id) {
        POWDER_SNOW_TICKS.remove(id);
        ZOMBIFY_TICKS.remove(id);
        UNDERWATER_TICKS.remove(id);
    }

    private static void tickPowderSnow(ServerLevel level, ServerPlayer player, UUID id, String mobPath, long gameTime) {
        if ("skeleton".equals(mobPath) && player.isInPowderSnow && player.isFullyFrozen()) {
            int ticks = POWDER_SNOW_TICKS.getOrDefault(id, 0) + 1;
            POWDER_SNOW_TICKS.put(id, ticks);
            if (gameTime % 20 == 0) {
                BioSpliceParticles.send(level, ParticleTypes.SNOWFLAKE, player.getX(), player.getY() + 0.9, player.getZ(), 6, 0.3, 0.4, 0.3, 0.02);
            }
            MorphConversion.ConversionOutcome freezeOutcome = MorphConversion.resolvePowderSnowFreeze(mobPath, ticks);
            if (freezeOutcome instanceof MorphConversion.ConversionOutcome.MorphToSpecies convert) {
                POWDER_SNOW_TICKS.remove(id);
                player.setTicksFrozen(0);
                MorphManager.convertMorphedSpecies(
                        level,
                        player,
                        convert.targetMobId(),
                        "The bitter cold froze you into a Stray!"
                );
                WorldAudio.play(level, player.blockPosition(), SoundEvents.SKELETON_CONVERTED_TO_STRAY, SoundSource.PLAYERS, 1.0f, 1.0f);
            }
        } else {
            POWDER_SNOW_TICKS.remove(id);
        }
    }

    private static void tickDimensionZombification(ServerLevel level, ServerPlayer player, UUID id, String mobPath, long gameTime) {
        boolean piglinSafe = !Boolean.TRUE.equals(
                level.environmentAttributes().getValue(EnvironmentAttributes.PIGLINS_ZOMBIFY, player.position())
        );
        boolean zombifiable = "piglin".equals(mobPath) || "piglin_brute".equals(mobPath) || "hoglin".equals(mobPath);
        if (zombifiable && !piglinSafe) {
            int ticks = ZOMBIFY_TICKS.getOrDefault(id, 0) + 1;
            ZOMBIFY_TICKS.put(id, ticks);
            if (gameTime % 20 == 0) {
                BioSpliceParticles.send(level, ParticleTypes.SMOKE, player.getX(), player.getY() + 0.9, player.getZ(), 5, 0.25, 0.35, 0.25, 0.02);
                int remainingSec = Math.max(1, (MorphConversion.PIGLIN_ZOMBIFY_TICKS - ticks + 19) / 20);
                if (ticks == 20 || ticks % 60 == 0) {
                    player.sendOverlayMessage(Component.literal("Zombifying in " + remainingSec + "s — return to the Nether!").withStyle(ChatFormatting.YELLOW));
                }
            }
            MorphConversion.ConversionOutcome zombifyOutcome = MorphConversion.resolveDimensionZombification(mobPath, false, ticks);
            if (zombifyOutcome instanceof MorphConversion.ConversionOutcome.MorphToSpecies convert) {
                ZOMBIFY_TICKS.remove(id);
                String msg = "zoglin".equals(convert.targetMobId().getPath())
                        ? "You zombified into a Zoglin!"
                        : "You zombified into a Zombified Piglin!";
                MorphManager.convertMorphedSpecies(level, player, convert.targetMobId(), msg);
                WorldAudio.play(level, player.blockPosition(), SoundEvents.PIGLIN_CONVERTED_TO_ZOMBIFIED, SoundSource.PLAYERS, 1.0f, 1.0f);
            }
        } else {
            ZOMBIFY_TICKS.remove(id);
        }
    }

    private static void tickUnderwaterConversion(ServerLevel level, ServerPlayer player, UUID id, String mobPath, long gameTime) {
        boolean underwaterEligible = "zombie".equals(mobPath) || "husk".equals(mobPath);
        if (underwaterEligible && player.isEyeInFluid(FluidTags.WATER)) {
            int ticks = UNDERWATER_TICKS.getOrDefault(id, 0) + 1;
            UNDERWATER_TICKS.put(id, ticks);
            if (gameTime % 20 == 0) {
                BioSpliceParticles.send(level, ParticleTypes.BUBBLE, player.getX(), player.getY() + 0.9, player.getZ(), 6, 0.3, 0.4, 0.3, 0.02);
                if (ticks == 20) {
                    player.sendOverlayMessage(Component.literal("You are waterlogging — surface or convert!").withStyle(ChatFormatting.AQUA));
                }
            }
            MorphConversion.ConversionOutcome outcome = MorphConversion.resolveUnderwaterConversion(mobPath, ticks);
            if (outcome instanceof MorphConversion.ConversionOutcome.MorphToSpecies convert) {
                UNDERWATER_TICKS.remove(id);
                boolean toDrowned = "drowned".equals(convert.targetMobId().getPath());
                String msg = toDrowned
                        ? "The deep water transformed you into a Drowned!"
                        : "Water soaked your desiccated husk into a Zombie!";
                SoundEvent sound = toDrowned
                        ? SoundEvents.ZOMBIE_CONVERTED_TO_DROWNED
                        : SoundEvents.HUSK_CONVERTED_TO_ZOMBIE;
                MorphManager.convertMorphedSpecies(level, player, convert.targetMobId(), msg);
                WorldAudio.play(level, player.blockPosition(), sound, SoundSource.PLAYERS, 1.0f, 1.0f);
            }
        } else {
            UNDERWATER_TICKS.remove(id);
        }
    }

    private static String resolveAttackerSpeciesPath(@Nullable Entity attacker) {
        if (!(attacker instanceof Entity)) {
            return "";
        }
        if (attacker instanceof ServerPlayer otherPlayer) {
            return MorphManager.activeMorph(otherPlayer.getUUID()).mobPathOrEmpty();
        }
        return BuiltInRegistries.ENTITY_TYPE.getKey(attacker.getType()).getPath();
    }
}

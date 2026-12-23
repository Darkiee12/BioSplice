package dev.biosplice.morph;

import dev.biosplice.util.WorldAudio;
import dev.biosplice.config.BioSpliceParticles;
import dev.biosplice.mixin.CreeperSwellAccessor;
import dev.tocraft.walkers.ability.impl.generic.ExplosionAbility;
import dev.tocraft.walkers.api.PlayerAbilities;
import dev.tocraft.walkers.api.PlayerShape;
import dev.tocraft.walkers.api.events.ShapeEvents;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

public final class CreeperMorphHandler {
    private static final class FuseSession {
        final UUID igniterId;
        final ResourceKey<Level> dimension;
        int elapsedTicks;
        boolean powered;

        FuseSession(UUID igniterId, ResourceKey<Level> dimension, boolean powered) {
            this.igniterId = igniterId;
            this.dimension = dimension;
            this.elapsedTicks = 0;
            this.powered = powered;
        }
    }

    private sealed interface ActiveBlast permits ActiveBlast.Idle, ActiveBlast.Charged {
        enum Idle implements ActiveBlast {
            INSTANCE
        }

        final class Charged implements ActiveBlast {
            private final UUID exploderId;
            private boolean skullDropped;

            Charged(UUID exploderId) {
                this.exploderId = exploderId;
                this.skullDropped = false;
            }

            UUID exploderId() {
                return exploderId;
            }

            boolean skullDropped() {
                return skullDropped;
            }

            void markSkullDropped() {
                this.skullDropped = true;
            }
        }
    }

    private static final Map<UUID, FuseSession> ACTIVE_FUSES = new HashMap<>();
    private static ActiveBlast activeBlast = ActiveBlast.Idle.INSTANCE;

    private CreeperMorphHandler() {}

    public static void init() {
        ShapeEvents.USE_SHAPE_ABILITY.register((player, ability) -> {
            if (!(player instanceof ServerPlayer sp)
                    || !(sp.level() instanceof ServerLevel level)
                    || !(ability instanceof ExplosionAbility<?>)) {
                return InteractionResult.PASS;
            }
            if (!(PlayerShape.getCurrentShape(sp) instanceof Creeper creeper) || !creeper.isPowered()) {
                return InteractionResult.PASS;
            }
            int cooldown = ability.getDefaultCooldown();
            PlayerAbilities.setCooldown(sp, cooldown);
            PlayerAbilities.sync(sp);
            detonateBlast(level, sp, CreeperMorphLogic.CHARGED_BLAST_RADIUS, true, Level.ExplosionInteraction.NONE, false);
            return InteractionResult.FAIL;
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!(activeBlast instanceof ActiveBlast.Charged charged)
                    || !(entity.level() instanceof ServerLevel level)
                    || entity.getUUID().equals(charged.exploderId())) {
                return;
            }
            String victimMobPath = resolveVictimMobPath(entity);
            CreeperMorphLogic.SkullDrop drop = CreeperMorphLogic.resolveSkullDrop(
                    victimMobPath,
                    true,
                    charged.skullDropped()
            );
            if (drop instanceof CreeperMorphLogic.SkullDrop.Head(CreeperMorphLogic.HeadKind kind)) {
                charged.markSkullDropped();
                entity.spawnAtLocation(level, new ItemStack(headItemFor(kind)));
            }
        });

        ServerTickEvents.END_SERVER_TICK.register(CreeperMorphHandler::tickFuses);

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                ACTIVE_FUSES.remove(handler.player.getUUID()));

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            ACTIVE_FUSES.clear();
            activeBlast = ActiveBlast.Idle.INSTANCE;
        });
    }

    public static InteractionResult tryIgnitePlayer(
            ServerLevel level,
            ServerPlayer actor,
            ServerPlayer target,
            ItemStack held
    ) {
        if (!(PlayerShape.getCurrentShape(target) instanceof Creeper creeper)) {
            return InteractionResult.PASS;
        }
        boolean alreadyIgnited = ACTIVE_FUSES.containsKey(target.getUUID()) || creeper.isIgnited();
        CreeperMorphLogic.IgnitionDecision decision = CreeperMorphLogic.evaluateIgnition(
                true,
                alreadyIgnited,
                held.is(ItemTags.CREEPER_IGNITERS)
        );
        if (decision instanceof CreeperMorphLogic.IgnitionDecision.Ignored) {
            return InteractionResult.PASS;
        }
        SoundEvent igniteSound = held.is(Items.FIRE_CHARGE)
                ? SoundEvents.FIRECHARGE_USE
                : SoundEvents.FLINTANDSTEEL_USE;
        WorldAudio.play(level, target.getX(), target.getY(), target.getZ(), igniteSound, SoundSource.PLAYERS, 1.0f, 0.8f + level.getRandom().nextFloat() * 0.4f);
        WorldAudio.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.CREEPER_PRIMED, SoundSource.PLAYERS, 1.0f, 0.5f);
        if (held.is(Items.FIRE_CHARGE)) {
            held.consume(1, actor);
        } else if (!actor.hasInfiniteMaterials()) {
            held.hurtAndBreak(1, actor, EquipmentSlot.MAINHAND);
        }
        creeper.ignite();
        creeper.setSwellDir(1);
        MorphManager.updateShapeInternal(target, new MorphManager.ShapeUpdate.ApplyCreature(creeper));
        ACTIVE_FUSES.put(target.getUUID(), new FuseSession(actor.getUUID(), level.dimension(), creeper.isPowered()));
        BioSpliceParticles.send(level, ParticleTypes.FLAME, target.getX(), target.getY() + 0.9, target.getZ(), 10, 0.25, 0.35, 0.25, 0.03);
        target.sendOverlayMessage(Component.literal("Your fuse was ignited!").withStyle(ChatFormatting.RED));
        actor.sendOverlayMessage(Component.literal("Ignited " + target.getName().getString() + "!").withStyle(ChatFormatting.GOLD));
        return InteractionResult.SUCCESS;
    }

    public static void clearFuse(UUID playerId) {
        ACTIVE_FUSES.remove(playerId);
    }

    private static void tickFuses(MinecraftServer server) {
        if (ACTIVE_FUSES.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, FuseSession> entry : List.copyOf(ACTIVE_FUSES.entrySet())) {
            UUID targetId = entry.getKey();
            FuseSession fuse = entry.getValue();
            if (!(server.getPlayerList().getPlayer(targetId) instanceof ServerPlayer target)
                    || !(target.level() instanceof ServerLevel level)
                    || !target.isAlive()
                    || target.isSpectator()
                    || !level.dimension().equals(fuse.dimension)
                    || !(PlayerShape.getCurrentShape(target) instanceof Creeper creeper)) {
                ACTIVE_FUSES.remove(targetId);
                continue;
            }
            fuse.powered = creeper.isPowered();
            CreeperMorphLogic.FuseStep step = CreeperMorphLogic.advanceFuse(fuse.elapsedTicks, fuse.powered);
            switch (step) {
                case CreeperMorphLogic.FuseStep.Swelling(int nextTicks) -> {
                    fuse.elapsedTicks = nextTicks;
                    if (nextTicks % 4 == 0) {
                        BioSpliceParticles.send(level, ParticleTypes.SMOKE, target.getX(), target.getY() + 1.0, target.getZ(), 5, 0.25, 0.35, 0.25, 0.02);
                    }
                    if (nextTicks % 6 == 0) {
                        BioSpliceParticles.send(level, ParticleTypes.FLAME, target.getX(), target.getY() + 0.9, target.getZ(), 3, 0.20, 0.30, 0.20, 0.02);
                    }
                }
                case CreeperMorphLogic.FuseStep.Detonate(float radius, boolean charged) -> {
                    ACTIVE_FUSES.remove(targetId);
                    resetCreeperFuseVisual(target, creeper);
                    detonateBlast(level, target, radius, charged, Level.ExplosionInteraction.MOB, true);
                }
            }
        }
    }

    private static void resetCreeperFuseVisual(ServerPlayer target, Creeper creeper) {
        creeper.getEntityData().set(CreeperSwellAccessor.biosplice$getDataIsIgnited(), false);
        creeper.setSwellDir(-1);
        if (creeper instanceof CreeperSwellAccessor accessor) {
            accessor.biosplice$setOldSwell(0);
            accessor.biosplice$setSwell(0);
        }
        MorphManager.updateShapeInternal(target, new MorphManager.ShapeUpdate.ApplyCreature(creeper));
    }

    private static void detonateBlast(
            ServerLevel level,
            ServerPlayer exploder,
            float radius,
            boolean charged,
            Level.ExplosionInteraction interaction,
            boolean lethalToExploder
    ) {
        ActiveBlast previous = activeBlast;
        if (charged) {
            activeBlast = new ActiveBlast.Charged(exploder.getUUID());
        }
        try {
            level.explode(
                    exploder,
                    exploder.getX(),
                    exploder.getY(),
                    exploder.getZ(),
                    radius,
                    interaction
            );
        } finally {
            activeBlast = previous;
        }
        if (lethalToExploder && exploder.isAlive() && !exploder.isCreative() && !exploder.isSpectator()) {
            DamageSource blastDamage = level.damageSources().explosion(exploder, exploder);
            exploder.hurtServer(level, blastDamage, Float.MAX_VALUE);
        }
    }

    private static String resolveVictimMobPath(LivingEntity victim) {
        if (victim instanceof ServerPlayer sp
                && MorphManager.activeMorph(sp.getUUID()) instanceof MorphManager.ActiveMorph.Morphed morphed) {
            return morphed.mobPath();
        }
        return BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()).getPath();
    }

    private static Item headItemFor(CreeperMorphLogic.HeadKind kind) {
        return switch (kind) {
            case ZOMBIE -> Items.ZOMBIE_HEAD;
            case SKELETON -> Items.SKELETON_SKULL;
            case WITHER_SKELETON -> Items.WITHER_SKELETON_SKULL;
            case CREEPER -> Items.CREEPER_HEAD;
            case PIGLIN -> Items.PIGLIN_HEAD;
        };
    }
}

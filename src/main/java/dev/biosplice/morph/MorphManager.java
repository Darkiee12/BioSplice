package dev.biosplice.morph;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.block.AirlockDoorBlock;
import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.MobDnaProfile;
import dev.biosplice.dna.PurityMath;
import dev.biosplice.network.MobMorphSyncPayload;
import dev.biosplice.network.MorphSyncPayload;
import dev.biosplice.registry.BioSpliceRegistries;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.chicken.ChickenSoundVariants;
import net.minecraft.world.entity.animal.cow.CowSoundVariants;
import net.minecraft.world.entity.animal.dolphin.Dolphin;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.animal.feline.CatSoundVariants;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.golem.CopperGolem;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.animal.wolf.WolfSoundVariants;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import dev.tocraft.walkers.api.PlayerShape;
import virtuoel.pehkui.api.ScaleData;
import virtuoel.pehkui.api.ScaleTypes;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class MorphManager {
    private static final int BABY_GROWTH_TICKS = 24000;
    public static final long COPPER_IGNORE_WEATHERING_TICK = -2L;
    public static final long COPPER_UNSET_WEATHERING_TICK = -1L;
    public static final int COPPER_WEATHERING_TICK_FROM = 504000;
    public static final int COPPER_WEATHERING_TICK_TO = 552000;
    public static final float COPPER_TURN_TO_STATUE_CHANCE = 0.0058f;
    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static final Map<BlockPos, MobSession> MOB_SESSIONS = new HashMap<>();

    private MorphManager() {}

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(MorphManager::tickAll);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            SESSIONS.clear();
            MOB_SESSIONS.clear();
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.player;
            MorphPersistenceData.SavedMorph saved = MorphPersistenceData.get(server).getMorph(player.getUUID());
            if (saved != null && saved.targetDna() != null && saved.targetDna().isValid()) {
                Session restored = Session.restored(saved);
                restored.pendingShapeRestore = true;
                SESSIONS.put(player.getUUID(), restored);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            Session removed = SESSIONS.remove(handler.player.getUUID());
            if (removed != null) {
                handler.player.setNoGravity(false);
                if (removed.phase == MorphPhase.MORPHED) {
                    saveMorphedState(server, handler.player.getUUID(), removed);
                } else {
                    MorphInteractionManager.onPlayerUnmorphed(handler.player);
                }
            }
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer player) {
                Session existing = SESSIONS.get(player.getUUID());
                if (existing != null) {
                    if (existing.phase == MorphPhase.MORPHED) {
                        existing.copperStatueLocked = false;
                        player.setNoGravity(false);
                        return;
                    }
                    SESSIONS.remove(player.getUUID());
                    player.setNoGravity(false);
                    resetPehkui(player);
                    PlayerShape.updateShapes(player, null);
                    MorphInteractionManager.onPlayerUnmorphed(player);
                    syncIdle(player);
                }
            }
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            Session session = SESSIONS.get(newPlayer.getUUID());
            if (session != null && session.phase == MorphPhase.MORPHED) {
                session.pendingShapeRestore = true;
            }
        });
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
            if (!(world instanceof ServerLevel serverLevel)) {
                return true;
            }
            Session breakerSession = SESSIONS.get(player.getUUID());
            if (breakerSession != null && breakerSession.phase != MorphPhase.MORPHED && breakerSession.phase != MorphPhase.IDLE) {
                if (breakerSession.chamber.structureBlocks().contains(pos) || breakerSession.podPos.equals(pos)) {
                    return false;
                }
            }
            for (var entry : SESSIONS.entrySet()) {
                Session active = entry.getValue();
                if (active.phase == MorphPhase.MORPHED || active.phase == MorphPhase.IDLE) {
                    continue;
                }
                if (active.chamber.structureBlocks().contains(pos) || active.podPos.equals(pos)) {
                    ServerPlayer victim = serverLevel.getServer().getPlayerList().getPlayer(entry.getKey());
                    if (victim != null && !victim.getUUID().equals(player.getUUID())) {
                        triggerContainmentBreach(serverLevel, victim, active);
                    }
                    break;
                }
            }
            for (var entry : new HashMap<>(MOB_SESSIONS).entrySet()) {
                MobSession active = entry.getValue();
                if (active.chamber.structureBlocks().contains(pos) || active.podPos.equals(pos)) {
                    ServerLevel mobLevel = serverLevel.getServer().getLevel(active.dimension);
                    if (mobLevel != null) {
                        triggerMobContainmentBreach(mobLevel, active);
                    }
                    break;
                }
            }
            return true;
        });
    }

    public static boolean isSubjectActive(UUID playerId) {
        Session session = SESSIONS.get(playerId);
        return session != null && session.phase != MorphPhase.IDLE && session.phase != MorphPhase.MORPHED;
    }

    public static boolean isMobSubjectActive(UUID entityId) {
        for (MobSession session : MOB_SESSIONS.values()) {
            if (session.entityId.equals(entityId)) {
                return true;
            }
        }
        return false;
    }

    public static Identifier activeMorphId(UUID playerId) {
        Session session = SESSIONS.get(playerId);
        if (session == null || session.phase != MorphPhase.MORPHED || session.targetDna.isHuman()) {
            return null;
        }
        return session.targetDna.mobId();
    }

    public static boolean startPodSequence(
            ServerPlayer player,
            BlockPos podPos,
            TransformationPodBlockEntity.ChamberLayout chamber,
            DnaVialComponent sourceDna,
            DnaVialComponent targetDna,
            int purity
    ) {
        if (isSubjectActive(player.getUUID())) {
            return false;
        }
        MorphInteractionManager.onPlayerUnmorphed(player);
        Session session = new Session(podPos, chamber, sourceDna, targetDna, purity);
        SESSIONS.put(player.getUUID(), session);

        ServerLevel level = (ServerLevel) player.level();
        openChamberDoors(level, chamber, false);
        Vec3 c = chamber.center();
        player.teleportTo(c.x, c.y + 0.05, c.z);
        player.setDeltaMovement(Vec3.ZERO);
        player.setNoGravity(true);
        level.playSound(null, podPos, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0f, 0.72f);
        level.playSound(null, podPos, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.9f, 0.65f);
        sync(player, session);
        return true;
    }

    public static boolean tryAbort(ServerPlayer player) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null || session.phase != MorphPhase.LOCKING) {
            return false;
        }
        SESSIONS.remove(player.getUUID());
        player.setNoGravity(false);
        ServerLevel level = (ServerLevel) player.level();
        openChamberDoors(level, session.chamber, true);
        updatePod(level, session.podPos, MorphPhase.IDLE, 0, session.totalTicks, false);
        syncIdle(player);
        return true;
    }

    public static boolean startMobPodSequence(
            ServerLevel level,
            LivingEntity subject,
            BlockPos podPos,
            TransformationPodBlockEntity.ChamberLayout chamber,
            DnaVialComponent sourceDna,
            DnaVialComponent targetDna,
            int purity
    ) {
        BlockPos key = podPos.immutable();
        if (MOB_SESSIONS.containsKey(key) || isMobSubjectActive(subject.getUUID())) {
            return false;
        }
        boolean wasNoAi = subject instanceof Mob mob && mob.isNoAi();
        boolean wasNoGravity = subject.isNoGravity();
        MobSession session = new MobSession(
                level.dimension(),
                subject.getUUID(),
                key,
                chamber,
                sourceDna,
                targetDna,
                purity,
                wasNoAi,
                wasNoGravity
        );
        MOB_SESSIONS.put(key, session);
        openChamberDoors(level, chamber, false);
        Vec3 c = chamber.center();
        subject.teleportTo(c.x, c.y + 0.05, c.z);
        subject.setDeltaMovement(Vec3.ZERO);
        subject.setNoGravity(true);
        if (subject instanceof Mob mob) {
            mob.setNoAi(true);
            mob.getNavigation().stop();
        }
        level.playSound(null, key, SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.0f, 0.72f);
        level.playSound(null, key, SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.9f, 0.65f);
        syncMob(level, subject, session);
        return true;
    }

    public static boolean tryAbortAtPod(ServerLevel level, BlockPos podPos) {
        BlockPos key = podPos.immutable();
        MobSession session = MOB_SESSIONS.get(key);
        if (session == null || session.phase != MorphPhase.LOCKING) {
            return false;
        }
        MOB_SESSIONS.remove(key);
        Entity raw = level.getEntity(session.entityId);
        if (raw instanceof LivingEntity subject) {
            restoreMobControls(subject, session);
            resetPehkui(subject);
        }
        openChamberDoors(level, session.chamber, true);
        updatePod(level, session.podPos, MorphPhase.IDLE, 0, session.totalTicks, false);
        syncMobIdle(level, session);
        return true;
    }

    private static void restoreMobControls(LivingEntity subject, MobSession session) {
        subject.setNoGravity(session.wasNoGravity);
        if (subject instanceof Mob mob) {
            mob.setNoAi(session.wasNoAi);
        }
    }

    private static void triggerMobContainmentBreach(ServerLevel level, MobSession session) {
        MOB_SESSIONS.remove(session.podPos);
        Entity raw = level.getEntity(session.entityId);
        openChamberDoors(level, session.chamber, true);
        updatePod(level, session.podPos, MorphPhase.IDLE, 0, session.totalTicks, true);
        syncMobIdle(level, session);

        Vec3 c = session.chamber.center();
        level.explode(null, c.x, c.y + 1.0, c.z, 3.0f, Level.ExplosionInteraction.NONE);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y + 1.0, c.z, 2, 0.4, 0.4, 0.4, 0.05);

        if (raw instanceof LivingEntity victim) {
            restoreMobControls(victim, session);
            resetPehkui(victim);
            Optional<Holder.Reference<DamageType>> holder = level.registryAccess()
                    .lookupOrThrow(Registries.DAMAGE_TYPE)
                    .get(BioSpliceRegistries.CONTAINMENT_BREACH_DAMAGE);
            DamageSource src = holder.map(DamageSource::new).orElse(level.damageSources().explosion(null, null));
            victim.hurtServer(level, src, Float.MAX_VALUE);
        }
    }

    private static void triggerContainmentBreach(ServerLevel level, ServerPlayer victim, Session session) {
        SESSIONS.remove(victim.getUUID());
        victim.setNoGravity(false);
        resetPehkui(victim);
        PlayerShape.updateShapes(victim, null);
        MorphInteractionManager.onPlayerUnmorphed(victim);
        updatePod(level, session.podPos, MorphPhase.IDLE, 0, session.totalTicks, true);
        syncIdle(victim);

        Vec3 c = session.chamber.center();
        level.explode(null, c.x, c.y + 1.0, c.z, 3.0f, Level.ExplosionInteraction.NONE);
        level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, c.x, c.y + 1.0, c.z, 2, 0.4, 0.4, 0.4, 0.05);

        Optional<Holder.Reference<DamageType>> holder = level.registryAccess()
                .lookupOrThrow(Registries.DAMAGE_TYPE)
                .get(BioSpliceRegistries.CONTAINMENT_BREACH_DAMAGE);
        DamageSource src = holder.map(DamageSource::new).orElse(level.damageSources().explosion(null, null));
        victim.hurtServer(level, src, Float.MAX_VALUE);
    }

    private static void openChamberDoors(ServerLevel level, TransformationPodBlockEntity.ChamberLayout chamber, boolean open) {
        for (BlockPos doorPos : chamber.doorBlocks()) {
            BlockState st = level.getBlockState(doorPos);
            if (st.getBlock() instanceof AirlockDoorBlock) {
                level.setBlock(doorPos, st.setValue(AirlockDoorBlock.OPEN, open).setValue(AirlockDoorBlock.SEALED, !open), 3);
            }
        }
    }

    private static void tickAll(MinecraftServer server) {
        for (ServerLevel world : server.getAllLevels()) {
            tickAmbientShedding(world);
        }
        Iterator<Map.Entry<UUID, Session>> it = SESSIONS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Session> entry = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                it.remove();
                continue;
            }
            Session session = entry.getValue();
            if (!tickSession(player, session)) {
                it.remove();
            }
        }
        Iterator<Map.Entry<BlockPos, MobSession>> mobIt = MOB_SESSIONS.entrySet().iterator();
        while (mobIt.hasNext()) {
            Map.Entry<BlockPos, MobSession> entry = mobIt.next();
            if (!tickMobSession(server, entry.getValue())) {
                mobIt.remove();
            }
        }
    }

    private static boolean tickMobSession(MinecraftServer server, MobSession session) {
        ServerLevel level = server.getLevel(session.dimension);
        if (level == null) {
            return false;
        }
        Entity raw = level.getEntity(session.entityId);
        if (!(raw instanceof LivingEntity subject) || !subject.isAlive()) {
            openChamberDoors(level, session.chamber, true);
            updatePod(level, session.podPos, MorphPhase.IDLE, 0, session.totalTicks, true);
            syncMobIdle(level, session);
            return false;
        }

        session.elapsedTicks++;
        int t = session.elapsedTicks;
        int total = session.totalTicks;
        int lockEnd = MorphPhase.lockingEnd(total);
        int injEnd = MorphPhase.injectingEnd(total);
        int partEnd = MorphPhase.partialEnd(total);
        int neuEnd = MorphPhase.neuralEnd(total);
        Vec3 c = session.chamber.center();
        double lift = t < neuEnd ? Math.min(0.42, (t / 35.0) * 0.42) : Math.max(0.0, 0.42 * (1.0 - (t - neuEnd) / 25.0));

        if (t < total) {
            subject.setNoGravity(t < neuEnd || lift > 0.01);
            subject.teleportTo(c.x, c.y + lift, c.z);
            subject.setDeltaMovement(Vec3.ZERO);
            subject.fallDistance = 0.0f;
        } else {
            subject.setNoGravity(session.wasNoGravity);
        }

        if (t == 18) {
            level.playSound(null, session.podPos, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 0.9f, 1.3f);
            level.playSound(null, session.podPos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.9f, 0.8f);
        }

        if (t == 38) {
            level.playSound(null, session.podPos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.7f, 1.4f);
        }

        if (t < lockEnd) {
            session.phase = MorphPhase.LOCKING;
            if (t % 5 == 0) {
                level.sendParticles(ParticleTypes.BUBBLE_POP, c.x, c.y + 0.5, c.z, 6, 0.45, 0.6, 0.45, 0.02);
            }
            if (t >= 26 && t % 4 == 0) {
                emitConduitFluidParticles(level, session.chamber, c, lift, t, false);
            }
        } else if (t < injEnd) {
            if (session.phase != MorphPhase.INJECTING) {
                session.phase = MorphPhase.INJECTING;
                level.playSound(null, session.podPos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 1.0f, 0.85f);
                level.playSound(null, session.podPos, SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.BLOCKS, 0.9f, 1.1f);
            }
            float injProg = (t - lockEnd) / (float) Math.max(1, injEnd - lockEnd);
            int hbInterval = Math.max(14, (int) Math.round(28 - injProg * 14));
            if (t % hbInterval == 0) {
                level.playSound(null, session.podPos, SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 0.7f, 0.95f + injProg * 0.4f);
            }
            if (t % 2 == 0) {
                emitConduitFluidParticles(level, session.chamber, c, lift, t, true);
                emitChamberMist(level, session.targetDna, c, lift);
            }
            if (t % 4 == 0) {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y + lift + 1.0, c.z, 8, 0.5, 0.8, 0.5, 0.03);
            }
        } else if (t < partEnd) {
            if (session.phase != MorphPhase.PARTIAL_MORPH) {
                session.phase = MorphPhase.PARTIAL_MORPH;
                float targetScale = 1.0f;
                LivingEntity sample = createSampleEntity(level, session.targetDna);
                if (sample != null) {
                    float targetH = Math.max(0.25f, sample.getBbHeight());
                    float curH = Math.max(0.25f, subject.getBbHeight());
                    targetScale = Math.max(0.35f, Math.min(2.5f, targetH / curH));
                } else {
                    Identifier targetId = (session.targetDna.isBaby() && "frog".equals(session.targetDna.mobId().getPath()))
                            ? Identifier.withDefaultNamespace("tadpole")
                            : session.targetDna.mobId();
                    Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(targetId);
                    if (typeOpt.isPresent()) {
                        float targetH = typeOpt.get().getDimensions().height() * (session.targetDna.isBaby() ? 0.5f : 1.0f);
                        float curH = Math.max(0.25f, subject.getBbHeight());
                        targetScale = Math.max(0.35f, Math.min(2.5f, targetH / curH));
                    }
                }
                applyPehkuiScale(subject, targetScale, Math.max(60, partEnd - injEnd - 20));
                level.playSound(null, session.podPos, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 1.0f, 0.7f);
            }
            int partSpan = Math.max(1, partEnd - injEnd);
            int partElapsed = t - injEnd;
            if (partElapsed == partSpan / 5 || partElapsed == partSpan / 2 || partElapsed == (partSpan * 4) / 5) {
                level.playSound(null, session.podPos, SoundEvents.SLIME_SQUISH_SMALL, SoundSource.BLOCKS, 0.65f, 0.75f);
                level.playSound(null, session.podPos, SoundEvents.BONE_MEAL_USE, SoundSource.BLOCKS, 0.7f, 0.65f);
            }
            if (partElapsed == (partSpan * 65) / 100) {
                SoundEvent voice = speciesAmbientSound(session.targetDna.mobId().getPath());
                if (voice != null) {
                    level.playSound(null, session.podPos, voice, SoundSource.NEUTRAL, 0.45f, 0.82f);
                }
            }
            if (t % 2 == 0) {
                emitConduitFluidParticles(level, session.chamber, c, lift, t, true);
                emitChamberMist(level, session.targetDna, c, lift);
            }
            if (t % 3 == 0) {
                emitSpeciesSwirlParticles(level, session.targetDna, c, lift, t, injEnd);
            }
            if (t % 45 == 0) {
                level.playSound(null, session.podPos, SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 0.8f, 1.15f);
            }
        } else if (t == partEnd) {
            if (level.getRandom().nextDouble() < PurityMath.failChance(session.purity)) {
                failMobRejection(level, subject, session);
                return false;
            }
            session.phase = MorphPhase.NEURAL_LOCK;
            LivingEntity transformed = createTransformedMob(level, subject, session, c, lift);
            if (transformed != null) {
                subject.discard();
                level.addFreshEntity(transformed);
                session.entityId = transformed.getUUID();
                subject = transformed;
            } else {
                resetPehkui(subject);
            }
            level.playSound(null, session.podPos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 1.0f, 1.4f);
            SoundEvent voice = speciesAmbientSound(session.targetDna.mobId().getPath());
            if (voice != null) {
                level.playSound(null, session.podPos, voice, SoundSource.NEUTRAL, 0.9f, 1.0f);
            }
            level.sendParticles(ParticleTypes.END_ROD, c.x, c.y + lift + 1.0, c.z, 24, 0.45, 0.55, 0.45, 0.08);
        } else if (t < neuEnd) {
            session.phase = MorphPhase.NEURAL_LOCK;
            if (t % 4 == 0) {
                emitConduitFluidParticles(level, session.chamber, c, lift, t, false);
            }
        } else if (t == neuEnd) {
            session.phase = MorphPhase.STABILIZING;
            subject.setNoGravity(false);
            level.playSound(null, session.podPos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8f, 1.15f);
            level.sendParticles(ParticleTypes.CLOUD, c.x, c.y + 0.8, c.z, 32, 0.7, 0.7, 0.7, 0.07);
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, c.x, c.y + 0.3, c.z, 14, 0.6, 0.25, 0.6, 0.03);
        } else if (t < total) {
            int stabSpan = Math.max(1, total - neuEnd);
            int stabElapsed = t - neuEnd;
            if (stabElapsed == stabSpan / 4 || stabElapsed == (stabSpan * 55) / 100) {
                level.playSound(null, session.podPos, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 0.65f, 1.45f);
                level.sendParticles(ParticleTypes.CLOUD, c.x, c.y + 0.9, c.z, 8, 0.45, 0.45, 0.45, 0.03);
            }
        } else if (t >= total) {
            restoreMobControls(subject, session);
            openChamberDoors(level, session.chamber, true);
            level.playSound(null, session.podPos, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.0f, 0.85f);
            updatePod(level, session.podPos, MorphPhase.IDLE, 0, session.totalTicks, true);
            syncMobIdle(level, session);
            return false;
        }

        if (t % 4 == 0 || t == 1 || t == lockEnd || t == injEnd || t == partEnd || t == neuEnd) {
            updatePod(level, session.podPos, session.phase, t, session.totalTicks, false);
            syncMob(level, subject, session);
        }
        return true;
    }

    private static LivingEntity createTransformedMob(
            ServerLevel level,
            LivingEntity original,
            MobSession session,
            Vec3 center,
            double lift
    ) {
        boolean asBaby = session.targetDna.isBaby();
        Identifier targetId = (asBaby && "frog".equals(session.targetDna.mobId().getPath()))
                ? Identifier.withDefaultNamespace("tadpole")
                : session.targetDna.mobId();
        Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(targetId);
        if (typeOpt.isEmpty()) {
            return null;
        }
        Entity created = typeOpt.get().create(level, EntitySpawnReason.CONVERSION);
        if (!(created instanceof LivingEntity living)) {
            return null;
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
        if (living instanceof net.minecraft.world.entity.monster.cubemob.Slime slime) {
            slime.setSize(asBaby ? 1 : 2, true);
        }
        MobCompatRegistry.applyToEntity(level, living, session.targetDna.variant(), session.targetDna.extraData());
        living.setNoGravity(true);
        if (living instanceof Mob mob) {
            mob.setPersistenceRequired();
            mob.setNoAi(true);
        }
        BioSpliceMod.LOGGER.info("BioSplice morphed mob {} into {} (baby={}, {}% purity)",
                EntityType.getKey(original.getType()), session.targetDna.mobId(), asBaby, session.purity);
        return living;
    }

    private static void failMobRejection(ServerLevel level, LivingEntity subject, MobSession session) {
        restoreMobControls(subject, session);
        resetPehkui(subject);
        openChamberDoors(level, session.chamber, true);
        updatePod(level, session.podPos, MorphPhase.IDLE, 0, session.totalTicks, true);
        syncMobIdle(level, session);

        level.sendParticles(ParticleTypes.EXPLOSION, subject.getX(), subject.getY() + 1.0, subject.getZ(), 4, 0.3, 0.4, 0.3, 0.05);
        level.playSound(null, session.podPos, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.0f, 0.8f);

        Optional<Holder.Reference<DamageType>> holder = level.registryAccess()
                .lookupOrThrow(Registries.DAMAGE_TYPE)
                .get(BioSpliceRegistries.DNA_REJECTION_DAMAGE);
        DamageSource src = holder.map(DamageSource::new).orElse(level.damageSources().magic());
        subject.hurtServer(level, src, Float.MAX_VALUE);
    }

    private static boolean tickSession(ServerPlayer player, Session session) {
        ServerLevel level = (ServerLevel) player.level();
        if (session.phase == MorphPhase.MORPHED) {
            return tickMorphedState(level, player, session);
        }

        session.elapsedTicks++;
        int t = session.elapsedTicks;
        int total = session.totalTicks;
        int lockEnd = MorphPhase.lockingEnd(total);
        int injEnd = MorphPhase.injectingEnd(total);
        int partEnd = MorphPhase.partialEnd(total);
        int neuEnd = MorphPhase.neuralEnd(total);
        Vec3 c = session.chamber.center();
        double lift = t < neuEnd ? Math.min(0.42, (t / 35.0) * 0.42) : Math.max(0.0, 0.42 * (1.0 - (t - neuEnd) / 25.0));

        if (t < total) {
            player.setNoGravity(t < neuEnd || lift > 0.01);
            player.teleportTo(c.x, c.y + lift, c.z);
            player.setDeltaMovement(Vec3.ZERO);
        } else {
            player.setNoGravity(false);
        }

        if (t == 18) {
            level.playSound(null, session.podPos, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 0.9f, 1.3f);
            level.playSound(null, session.podPos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.9f, 0.8f);
        }

        if (t == 38) {
            level.playSound(null, session.podPos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.7f, 1.4f);
        }

        if (t < lockEnd) {
            session.phase = MorphPhase.LOCKING;
            if (t % 5 == 0) {
                level.sendParticles(ParticleTypes.BUBBLE_POP, c.x, c.y + 0.5, c.z, 6, 0.45, 0.6, 0.45, 0.02);
            }
            if (t >= 26 && t % 4 == 0) {
                emitConduitFluidParticles(level, session, c, lift, t, false);
            }
        } else if (t < injEnd) {
            if (session.phase != MorphPhase.INJECTING) {
                session.phase = MorphPhase.INJECTING;
                level.playSound(null, session.podPos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 1.0f, 0.85f);
                level.playSound(null, session.podPos, SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.BLOCKS, 0.9f, 1.1f);
            }
            float injProg = (t - lockEnd) / (float) Math.max(1, injEnd - lockEnd);
            int hbInterval = Math.max(14, (int) Math.round(28 - injProg * 14));
            if (t % hbInterval == 0) {
                level.playSound(null, session.podPos, SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 0.7f, 0.95f + injProg * 0.4f);
            }
            if (t % 2 == 0) {
                emitConduitFluidParticles(level, session, c, lift, t, true);
                emitChamberMist(level, session, c, lift);
            }
            if (t % 4 == 0) {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y + lift + 1.0, c.z, 8, 0.5, 0.8, 0.5, 0.03);
            }
        } else if (t < partEnd) {
            if (session.phase != MorphPhase.PARTIAL_MORPH) {
                session.phase = MorphPhase.PARTIAL_MORPH;
                LivingEntity sample = createSampleEntity(level, session.targetDna);
                float targetScale = session.targetDna.isHuman()
                        ? 1.0f
                        : MobCompatRegistry.resolveTargetScale(session.targetDna.mobId(), sample);
                if (session.targetDna.isBaby()) {
                    targetScale *= 0.58f;
                }
                applyPehkuiScale(player, targetScale, Math.max(60, partEnd - injEnd - 20));
                player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, Math.max(80, partEnd - injEnd), 0, false, false, false));
                level.playSound(null, session.podPos, SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 1.0f, 0.7f);
            }
            int partSpan = Math.max(1, partEnd - injEnd);
            int partElapsed = t - injEnd;
            if (partElapsed == partSpan / 5 || partElapsed == partSpan / 2 || partElapsed == (partSpan * 4) / 5) {
                level.playSound(null, session.podPos, SoundEvents.SLIME_SQUISH_SMALL, SoundSource.BLOCKS, 0.65f, 0.75f);
                level.playSound(null, session.podPos, SoundEvents.BONE_MEAL_USE, SoundSource.BLOCKS, 0.7f, 0.65f);
            }
            if (partElapsed == (partSpan * 65) / 100) {
                SoundEvent voice = speciesAmbientSound(session.targetDna.mobId().getPath());
                if (voice != null) {
                    level.playSound(null, session.podPos, voice, SoundSource.PLAYERS, 0.45f, 0.82f);
                }
            }
            if (t % 2 == 0) {
                emitConduitFluidParticles(level, session, c, lift, t, true);
                emitChamberMist(level, session, c, lift);
            }
            if (t % 3 == 0) {
                emitSpeciesSwirlParticles(level, session, c, lift, t, injEnd);
            }
            if (t % 45 == 0) {
                player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 30, 0, false, false, false));
                level.playSound(null, session.podPos, SoundEvents.WARDEN_HEARTBEAT, SoundSource.BLOCKS, 0.8f, 1.15f);
            }
        } else if (t == partEnd) {
            if (level.getRandom().nextDouble() < PurityMath.failChance(session.purity)) {
                failRejection(level, player, session);
                return false;
            }
            session.phase = MorphPhase.NEURAL_LOCK;
            resetPehkui(player);
            applyWoodwalkersShape(level, player, session, session.targetDna.isBaby());
            player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 40, 0, false, false, false));
            level.playSound(null, session.podPos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 1.0f, 1.4f);
            SoundEvent voice = speciesAmbientSound(session.targetDna.mobId().getPath());
            if (voice != null) {
                level.playSound(null, session.podPos, voice, SoundSource.PLAYERS, 0.9f, 1.0f);
            }
            level.sendParticles(ParticleTypes.END_ROD, c.x, c.y + lift + 1.0, c.z, 24, 0.45, 0.55, 0.45, 0.08);
        } else if (t < neuEnd) {
            session.phase = MorphPhase.NEURAL_LOCK;
            if (t % 4 == 0) {
                emitConduitFluidParticles(level, session, c, lift, t, false);
            }
        } else if (t == neuEnd) {
            session.phase = MorphPhase.STABILIZING;
            player.setNoGravity(false);
            level.playSound(null, session.podPos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8f, 1.15f);
            level.sendParticles(ParticleTypes.CLOUD, c.x, c.y + 0.8, c.z, 32, 0.7, 0.7, 0.7, 0.07);
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, c.x, c.y + 0.3, c.z, 14, 0.6, 0.25, 0.6, 0.03);
        } else if (t < total) {
            int stabSpan = Math.max(1, total - neuEnd);
            int stabElapsed = t - neuEnd;
            if (stabElapsed == stabSpan / 4 || stabElapsed == (stabSpan * 55) / 100) {
                level.playSound(null, session.podPos, SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 0.65f, 1.45f);
                level.sendParticles(ParticleTypes.CLOUD, c.x, c.y + 0.9, c.z, 8, 0.45, 0.45, 0.45, 0.03);
            }
        } else if (t >= total) {
            openChamberDoors(level, session.chamber, true);
            level.playSound(null, session.podPos, SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1.0f, 0.85f);
            updatePod(level, session.podPos, MorphPhase.IDLE, 0, session.totalTicks, true);
            if (session.targetDna.isHuman()) {
                String targetUuid = session.targetDna.variant();
                if (!session.targetDna.isBaby() && (targetUuid.isEmpty() || targetUuid.equals(player.getStringUUID()))) {
                    clearSavedState(level.getServer(), player.getUUID());
                    syncIdle(player);
                    return false;
                }
                session.phase = MorphPhase.MORPHED;
                session.morphedTicks = 0;
                session.stability = 1.0f;
                saveMorphedState(level.getServer(), player.getUUID(), session);
                sync(player, session);
                return true;
            }
            session.phase = MorphPhase.MORPHED;
            session.morphedTicks = 0;
            session.stability = 1.0f;
            saveMorphedState(level.getServer(), player.getUUID(), session);
            sync(player, session);
            return true;
        }

        if (t % 4 == 0 || t == 1 || t == lockEnd || t == injEnd || t == partEnd || t == neuEnd) {
            updatePod(level, session.podPos, session.phase, t, session.totalTicks, false);
            sync(player, session);
        }
        return true;
    }

    private static void emitConduitFluidParticles(ServerLevel level, Session session, Vec3 c, double lift, int ticks, boolean intense) {
        emitConduitFluidParticles(level, session.chamber, c, lift, ticks, intense);
    }

    private static void emitConduitFluidParticles(ServerLevel level, TransformationPodBlockEntity.ChamberLayout chamber, Vec3 c, double lift, int ticks, boolean intense) {
        double phase = (ticks % 20) / 20.0;
        double baseY = c.y + lift;

        BlockPos helmetPos = chamber.helmetRigPos();
        double headTopX = helmetPos != null ? helmetPos.getX() + 0.5 : c.x;
        double headTopY = helmetPos != null ? helmetPos.getY() + 0.2 : baseY + 2.55;
        double headTopZ = helmetPos != null ? helmetPos.getZ() + 0.5 : c.z;
        double curHeadX = headTopX + (c.x - headTopX) * phase;
        double curHeadY = headTopY + ((baseY + 1.80) - headTopY) * phase;
        double curHeadZ = headTopZ + (c.z - headTopZ) * phase;
        level.sendParticles(ParticleTypes.END_ROD, curHeadX, curHeadY, curHeadZ, 1, 0.02, 0.02, 0.02, 0.0);
        if (intense) {
            level.sendParticles(ParticleTypes.DRIPPING_WATER, curHeadX, curHeadY - 0.1, curHeadZ, 1, 0.04, 0.04, 0.04, 0.0);
        }

        var arms = chamber.restraintArms();
        for (int i = 0; i < Math.min(4, arms.size()); i++) {
            BlockPos ap = arms.get(i);
            double ox = ap.getX() + 0.5;
            double oy = ap.getY() + 0.5;
            double oz = ap.getZ() + 0.5;
            double ty = oy > baseY + 1.0 ? baseY + 1.38 : baseY + 0.32;
            double px = ox + (c.x - ox) * phase;
            double py = oy + (ty - oy) * phase;
            double pz = oz + (c.z - oz) * phase;
            level.sendParticles(intense ? ParticleTypes.BUBBLE_POP : ParticleTypes.GLOW, px, py, pz, 1, 0.02, 0.02, 0.02, 0.0);
        }
    }

    private static int speciesParticleColor(Session session) {
        return speciesParticleColor(session.targetDna);
    }

    private static int speciesParticleColor(DnaVialComponent targetDna) {
        if (targetDna.isHuman()) {
            return 0xEF4444;
        }
        String mob = targetDna.mobId().getPath();
        String var = targetDna.variant();
        if ("frog".equals(mob)) {
            if ("cold".equals(var)) return 0x4D8B31;
            if ("warm".equals(var)) return 0xE7DFD3;
            return 0xD97706;
        }
        if ("parrot".equals(mob)) {
            return switch (var) {
                case "blue" -> 0x2563EB;
                case "green" -> 0x22C55E;
                case "yellow_blue" -> 0xFACC15;
                case "gray" -> 0x94A3B8;
                default -> 0xEF4444;
            };
        }
        if ("copper_golem".equals(mob)) {
            return switch (MobDnaProfile.parseCopperWeatherState(var)) {
                case EXPOSED -> 0xA87963;
                case WEATHERED -> 0x67A88C;
                case OXIDIZED -> 0x4EA38B;
                default -> 0xD97757;
            };
        }
        return MobCompatRegistry.resolveAccentColor(targetDna.mobId(), targetDna.variant(), targetDna.extraData()) & 0xFFFFFF;
    }

    private static void emitChamberMist(ServerLevel level, Session session, Vec3 c, double lift) {
        emitChamberMist(level, session.targetDna, c, lift);
    }

    private static void emitChamberMist(ServerLevel level, DnaVialComponent targetDna, Vec3 c, double lift) {
        int rgb = speciesParticleColor(targetDna);
        DustParticleOptions dust = new DustParticleOptions(rgb, 1.15f);
        level.sendParticles(dust, c.x, c.y + lift + 0.65, c.z, 3, 0.62, 0.72, 0.62, 0.01);
    }

    private static void emitSpeciesSwirlParticles(ServerLevel level, Session session, Vec3 c, double lift, int t, int injEnd) {
        emitSpeciesSwirlParticles(level, session.targetDna, c, lift, t, injEnd);
    }

    private static void emitSpeciesSwirlParticles(ServerLevel level, DnaVialComponent targetDna, Vec3 c, double lift, int t, int injEnd) {
        double angle = t * 0.32;
        double rx = Math.cos(angle) * 0.58;
        double rz = Math.sin(angle) * 0.58;
        double ry = ((t - injEnd) % 44) / 22.0;
        int rgb = speciesParticleColor(targetDna);
        DustParticleOptions dust = new DustParticleOptions(rgb, 1.35f);
        level.sendParticles(dust, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.06, 0.06, 0.06, 0.01);
        level.sendParticles(dust, c.x - rx, c.y + lift + (2.0 - ry), c.z - rz, 2, 0.06, 0.06, 0.06, 0.01);

        String mob = targetDna.mobId().getPath();
        switch (mob) {
            case "enderman", "endermite" -> level.sendParticles(ParticleTypes.PORTAL, c.x + rx, c.y + lift + ry, c.z + rz, 3, 0.12, 0.18, 0.12, 0.04);
            case "slime" -> level.sendParticles(ParticleTypes.ITEM_SLIME, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.08, 0.08, 0.08, 0.02);
            case "dolphin", "frog", "squid", "salmon", "pufferfish", "guardian", "elder_guardian", "axolotl" -> level.sendParticles(ParticleTypes.SPLASH, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.1, 0.1, 0.1, 0.02);
            case "blaze" -> level.sendParticles(ParticleTypes.FLAME, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.08, 0.08, 0.08, 0.02);
            case "snow_golem", "polar_bear" -> level.sendParticles(ParticleTypes.SNOWFLAKE, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.08, 0.08, 0.08, 0.01);
            case "copper_golem" -> level.sendParticles(ParticleTypes.ELECTRIC_SPARK, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.08, 0.08, 0.08, 0.02);
            case "chicken", "parrot", "allay", "vex" -> level.sendParticles(ParticleTypes.END_ROD, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.06, 0.06, 0.06, 0.01);
            default -> level.sendParticles(ParticleTypes.WHITE_ASH, c.x + rx, c.y + lift + ry, c.z + rz, 2, 0.08, 0.08, 0.08, 0.01);
        }
    }

    private static SoundEvent speciesAmbientSound(String mob) {
        return switch (mob) {
            case "horse" -> SoundEvents.HORSE_AMBIENT;
            case "donkey" -> SoundEvents.DONKEY_AMBIENT;
            case "camel" -> SoundEvents.CAMEL_AMBIENT;
            case "cow" -> SoundEvents.COW_SOUNDS.get(CowSoundVariants.SoundSet.CLASSIC).ambientSound().value();
            case "wolf" -> SoundEvents.WOLF_SOUNDS.get(WolfSoundVariants.SoundSet.CLASSIC).adultSounds().ambientSound().value();
            case "cat" -> SoundEvents.CAT_SOUNDS.get(CatSoundVariants.SoundSet.CLASSIC).adultSounds().ambientSound().value();
            case "frog" -> SoundEvents.FROG_AMBIENT;
            case "fox" -> SoundEvents.FOX_AMBIENT;
            case "chicken" -> SoundEvents.CHICKEN_SOUNDS.get(ChickenSoundVariants.SoundSet.CLASSIC).adultSounds().ambientSound().value();
            case "parrot" -> SoundEvents.PARROT_AMBIENT;
            case "dolphin" -> SoundEvents.DOLPHIN_AMBIENT;
            case "enderman" -> SoundEvents.ENDERMAN_AMBIENT;
            case "spider" -> SoundEvents.SPIDER_AMBIENT;
            case "bat" -> SoundEvents.BAT_AMBIENT;
            case "allay" -> SoundEvents.ALLAY_AMBIENT_WITHOUT_ITEM;
            case "slime" -> SoundEvents.SLIME_SQUISH;
            case "squid" -> SoundEvents.SQUID_AMBIENT;
            case "salmon" -> SoundEvents.SALMON_AMBIENT;
            case "pufferfish" -> SoundEvents.PUFFER_FISH_BLOW_UP;
            case "polar_bear" -> SoundEvents.POLAR_BEAR_AMBIENT;
            case "panda" -> SoundEvents.PANDA_AMBIENT;
            case "rabbit" -> SoundEvents.RABBIT_AMBIENT;
            case "llama" -> SoundEvents.LLAMA_AMBIENT;
            case "copper_golem" -> SoundEvents.COPPER_GOLEM_SPIN;
            case "snow_golem" -> SoundEvents.SNOW_GOLEM_AMBIENT;
            case "blaze" -> SoundEvents.BLAZE_AMBIENT;
            case "guardian" -> SoundEvents.GUARDIAN_AMBIENT;
            case "elder_guardian" -> SoundEvents.ELDER_GUARDIAN_AMBIENT;
            case "vex" -> SoundEvents.VEX_AMBIENT;
            case "endermite" -> SoundEvents.ENDERMITE_AMBIENT;
            case "silverfish" -> SoundEvents.SILVERFISH_AMBIENT;
            case "armadillo" -> SoundEvents.ARMADILLO_AMBIENT;
            case "axolotl" -> SoundEvents.AXOLOTL_IDLE_AIR;
            default -> null;
        };
    }

    private static boolean tickMorphedState(ServerLevel level, ServerPlayer player, Session session) {
        if (!player.isAlive()) {
            return true;
        }
        if (session.pendingShapeRestore) {
            if (player.tickCount < 2) {
                return true;
            }
            session.pendingShapeRestore = false;
            applyWoodwalkersShape(level, player, session, session.isCurrentlyBaby);
            sync(player, session);
        }
        session.morphedTicks++;

        if (session.morphedTicks == 35 && !session.targetDna.isHuman()) {
            SoundEvent voice = speciesAmbientSound(session.targetDna.mobId().getPath());
            if (voice != null) {
                level.playSound(null, player.blockPosition(), voice, SoundSource.PLAYERS, 0.85f, session.isCurrentlyBaby ? 1.35f : 1.0f);
            }
        }

        if (session.isCurrentlyBaby && !session.targetDna.isBabyLocked() && session.morphedTicks >= BABY_GROWTH_TICKS) {
            session.isCurrentlyBaby = false;
            applyWoodwalkersShape(level, player, session, false);
            level.playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.3f);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 0.8, player.getZ(), 16, 0.4, 0.4, 0.4, 0.05);
            if (session.targetDna.isHuman()) {
                String targetUuid = session.targetDna.variant();
                if (targetUuid.isEmpty() || targetUuid.equals(player.getStringUUID())) {
                    clearSavedState(level.getServer(), player.getUUID());
                    syncIdle(player);
                    return false;
                }
            }
            saveMorphedState(level.getServer(), player.getUUID(), session);
        }

        if (session.imperfect && session.morphedTicks % 240 == 0) {
            if (level.getRandom().nextFloat() < 0.25f) {
                player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 60, 0, false, false, false));
                level.sendParticles(ParticleTypes.PORTAL, player.getX(), player.getY() + 0.8, player.getZ(), 12, 0.3, 0.4, 0.3, 0.05);
            }
        }
        if ("copper_golem".equals(session.targetDna.mobId().getPath())) {
            tickCopperOxidation(level, player, session);
        }
        if (session.morphedTicks % 40 == 0) {
            sync(player, session);
        }
        return true;
    }

    private static void tickCopperOxidation(ServerLevel level, ServerPlayer player, Session session) {
        if (session.copperWaxed || session.nextWeatheringTick == COPPER_IGNORE_WEATHERING_TICK) {
            return;
        }
        long gameTime = level.getGameTime();
        if (session.nextWeatheringTick == COPPER_UNSET_WEATHERING_TICK) {
            if (session.copperWeatherState == WeatheringCopper.WeatherState.OXIDIZED) {
                session.nextWeatheringTick = 0L;
            } else {
                session.nextWeatheringTick = gameTime + level.getRandom().nextIntBetweenInclusive(
                        COPPER_WEATHERING_TICK_FROM, COPPER_WEATHERING_TICK_TO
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
                            COPPER_WEATHERING_TICK_FROM, COPPER_WEATHERING_TICK_TO
                    );
            updateCopperGolemShapeWeather(player, nextState);
            SoundEvent stepSound = nextState == WeatheringCopper.WeatherState.OXIDIZED
                    ? SoundEvents.COPPER_GOLEM_OXIDIZED_STEP
                    : SoundEvents.COPPER_GOLEM_WEATHERED_STEP;
            level.playSound(null, player.blockPosition(), stepSound, SoundSource.PLAYERS, 0.9f, 0.9f);
            level.sendParticles(ParticleTypes.SCRAPE, player.getX(), player.getY() + 0.6, player.getZ(), 14, 0.35, 0.4, 0.35, 0.04);
            player.sendOverlayMessage(Component.literal("Your copper chassis oxidized to " + nextState.getSerializedName() + "!")
                    .withStyle(ChatFormatting.AQUA));
            saveMorphedState(level.getServer(), player.getUUID(), session);
            sync(player, session);
            isOxidized = nextState == WeatheringCopper.WeatherState.OXIDIZED;
        }
        if (isOxidized) {
            if (!session.copperStatueLocked
                    && player.onGround()
                    && player.getDeltaMovement().horizontalDistanceSqr() < 0.0005
                    && level.getRandom().nextFloat() < COPPER_TURN_TO_STATUE_CHANCE) {
                session.copperStatueLocked = true;
                level.playSound(null, player.blockPosition(), SoundEvents.COPPER_GOLEM_BECOME_STATUE, SoundSource.PLAYERS, 1.0f, 1.0f);
                level.sendParticles(ParticleTypes.SCRAPE, player.getX(), player.getY() + 0.5, player.getZ(), 20, 0.35, 0.45, 0.35, 0.05);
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

    private static void updateCopperGolemShapeWeather(ServerPlayer player, WeatheringCopper.WeatherState state) {
        LivingEntity shape = PlayerShape.getCurrentShape(player);
        if (shape instanceof CopperGolem golem) {
            golem.setWeatherState(state);
            PlayerShape.updateShapes(player, golem);
        }
    }

    public static boolean tryWaxCopperGolem(ServerLevel level, ServerPlayer actor, ServerPlayer target, ItemStack held) {
        Session session = SESSIONS.get(target.getUUID());
        if (session == null || session.phase != MorphPhase.MORPHED
                || !"copper_golem".equals(session.targetDna.mobId().getPath())
                || session.copperWaxed) {
            return false;
        }
        session.copperWaxed = true;
        session.nextWeatheringTick = COPPER_IGNORE_WEATHERING_TICK;
        if (!actor.isCreative()) {
            held.shrink(1);
        }
        level.playSound(null, target.blockPosition(), SoundEvents.HONEYCOMB_WAX_ON, SoundSource.PLAYERS, 1.0f, 1.0f);
        level.sendParticles(ParticleTypes.WAX_ON, target.getX(), target.getY() + 0.6, target.getZ(), 14, 0.35, 0.4, 0.35, 0.04);
        target.sendOverlayMessage(Component.literal("Copper chassis waxed — oxidation halted").withStyle(ChatFormatting.GOLD));
        saveMorphedState(level.getServer(), target.getUUID(), session);
        sync(target, session);
        return true;
    }

    public static boolean tryScrapeCopperGolem(ServerLevel level, ServerPlayer actor, ServerPlayer target, ItemStack held) {
        Session session = SESSIONS.get(target.getUUID());
        if (session == null || session.phase != MorphPhase.MORPHED
                || !"copper_golem".equals(session.targetDna.mobId().getPath())) {
            return false;
        }
        if (session.copperWaxed) {
            session.copperWaxed = false;
            session.nextWeatheringTick = COPPER_UNSET_WEATHERING_TICK;
            if (!actor.isCreative()) {
                held.hurtAndBreak(1, actor, EquipmentSlot.MAINHAND);
            }
            level.playSound(null, target.blockPosition(), SoundEvents.AXE_WAX_OFF.value(), SoundSource.PLAYERS, 1.0f, 1.0f);
            level.sendParticles(ParticleTypes.WAX_OFF, target.getX(), target.getY() + 0.6, target.getZ(), 14, 0.35, 0.4, 0.35, 0.04);
            target.sendOverlayMessage(Component.literal("Wax scraped off — oxidation resumed").withStyle(ChatFormatting.YELLOW));
            saveMorphedState(level.getServer(), target.getUUID(), session);
            sync(target, session);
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
        session.nextWeatheringTick = COPPER_UNSET_WEATHERING_TICK;
        updateCopperGolemShapeWeather(target, prev);
        if (!actor.isCreative()) {
            held.hurtAndBreak(1, actor, EquipmentSlot.MAINHAND);
        }
        level.playSound(null, target.blockPosition(), SoundEvents.AXE_SCRAPE.value(), SoundSource.PLAYERS, 1.0f, 1.0f);
        level.sendParticles(ParticleTypes.SCRAPE, target.getX(), target.getY() + 0.6, target.getZ(), 14, 0.35, 0.4, 0.35, 0.04);
        target.sendOverlayMessage(Component.literal("Scraped copper chassis to " + prev.getSerializedName()).withStyle(ChatFormatting.AQUA));
        saveMorphedState(level.getServer(), target.getUUID(), session);
        sync(target, session);
        return true;
    }

    private static void failRejection(ServerLevel level, ServerPlayer player, Session session) {
        session.phase = MorphPhase.FAILED;
        player.setNoGravity(false);
        resetPehkui(player);
        PlayerShape.updateShapes(player, null);
        MorphInteractionManager.onPlayerUnmorphed(player);
        openChamberDoors(level, session.chamber, true);
        updatePod(level, session.podPos, MorphPhase.IDLE, 0, session.totalTicks, true);
        sync(player, session);

        level.sendParticles(ParticleTypes.EXPLOSION, player.getX(), player.getY() + 1.0, player.getZ(), 4, 0.3, 0.4, 0.3, 0.05);
        level.playSound(null, session.podPos, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.0f, 0.8f);

        Optional<Holder.Reference<DamageType>> holder = level.registryAccess()
                .lookupOrThrow(Registries.DAMAGE_TYPE)
                .get(BioSpliceRegistries.DNA_REJECTION_DAMAGE);
        DamageSource src = holder.map(DamageSource::new).orElse(level.damageSources().magic());
        player.hurtServer(level, src, Float.MAX_VALUE);
        syncIdle(player);
    }

    private static LivingEntity createSampleEntity(ServerLevel level, DnaVialComponent dna) {
        if (dna == null || dna.isHuman()) {
            return null;
        }
        Identifier targetId = (dna.isBaby() && "frog".equals(dna.mobId().getPath()))
                ? Identifier.withDefaultNamespace("tadpole")
                : dna.mobId();
        Optional<EntityType<?>> typeOpt = BuiltInRegistries.ENTITY_TYPE.getOptional(targetId);
        if (typeOpt.isEmpty()) {
            return null;
        }
        Entity created = typeOpt.get().create(level, EntitySpawnReason.COMMAND);
        if (created instanceof LivingEntity living) {
            if (dna.isBaby() && living instanceof AgeableMob ageable) {
                ageable.setBaby(true);
            }
            MobCompatRegistry.applyToEntity(level, living, dna.variant(), dna.extraData());
            living.refreshDimensions();
            return living;
        }
        return null;
    }

    private static void applyWoodwalkersShape(ServerLevel level, ServerPlayer player, Session session, boolean asBaby) {
        if (session.targetDna.isHuman()) {
            PlayerShape.updateShapes(player, null);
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
            if (living instanceof net.minecraft.world.entity.monster.cubemob.Slime slime) {
                slime.setSize(asBaby ? 1 : 2, true);
            }
            String variant = "copper_golem".equals(session.targetDna.mobId().getPath())
                    ? MobDnaProfile.formatCopperVariant(session.copperWeatherState, session.copperWaxed)
                    : session.targetDna.variant();
            MobCompatRegistry.applyToEntity(level, living, variant, session.targetDna.extraData());
            PlayerShape.updateShapes(player, living);
            BioSpliceMod.LOGGER.info("BioSplice morphed {} into {} (baby={}, {}% purity)",
                    player.getName().getString(), session.targetDna.mobId(), asBaby, session.purity);
        }
    }

    private static void applyPehkuiScale(Entity entity, float scale, int tickDelay) {
        for (var type : new virtuoel.pehkui.api.ScaleType[]{ScaleTypes.HEIGHT, ScaleTypes.WIDTH, ScaleTypes.EYE_HEIGHT}) {
            ScaleData data = type.getScaleData(entity);
            data.setScaleTickDelay(tickDelay);
            data.setTargetScale(scale);
        }
    }

    private static void resetPehkui(Entity entity) {
        for (var type : new virtuoel.pehkui.api.ScaleType[]{ScaleTypes.HEIGHT, ScaleTypes.WIDTH, ScaleTypes.EYE_HEIGHT}) {
            type.getScaleData(entity).resetScale(true);
        }
    }

    private static void updatePod(Level level, BlockPos pos, MorphPhase phase, int ticks, int totalTicks, boolean consume) {
        if (level.getBlockEntity(pos) instanceof TransformationPodBlockEntity pod) {
            if (consume) {
                pod.consumeVialsAndReset();
            } else {
                pod.updateRuntimeState(phase, ticks, totalTicks);
            }
        }
    }

    private static void saveMorphedState(MinecraftServer server, UUID playerId, Session session) {
        if (server == null || session == null || session.phase != MorphPhase.MORPHED) {
            return;
        }
        MorphPersistenceData.get(server).setMorph(playerId, new MorphPersistenceData.SavedMorph(
                session.targetDna,
                session.purity,
                session.isCurrentlyBaby,
                session.morphedTicks,
                session.copperWeatherState.getSerializedName(),
                session.copperWaxed,
                session.nextWeatheringTick
        ));
    }

    private static void clearSavedState(MinecraftServer server, UUID playerId) {
        if (server == null) {
            return;
        }
        MorphPersistenceData.get(server).clearMorph(playerId);
    }

    private static void sync(ServerPlayer player, Session session) {
        Vec3 c = session.chamber != null ? session.chamber.center() : player.position();
        String targetSkinUuid = session.targetDna.isHuman() ? session.targetDna.variant() : "";
        String targetVariant = session.targetDna.isHuman()
                ? ""
                : ("copper_golem".equals(session.targetDna.mobId().getPath())
                        ? MobDnaProfile.formatCopperVariant(session.copperWeatherState, session.copperWaxed)
                        : session.targetDna.variant());
        double helmetY = (session.chamber != null && session.chamber.helmetRigPos() != null)
                ? session.chamber.helmetRigPos().getY() + 0.2
                : c.y + 2.8;
        ServerPlayNetworking.send(player, new MorphSyncPayload(
                session.phase.name(),
                session.sourceDna.mobId().toString(),
                session.sourceDna.displayLabel(),
                session.targetDna.mobId().toString(),
                session.targetDna.displayLabel(),
                targetSkinUuid,
                targetVariant,
                session.targetDna.isBaby(),
                session.purity,
                session.elapsedTicks,
                session.totalTicks,
                session.stability,
                session.imperfect,
                c.x,
                c.y,
                c.z,
                helmetY
        ));
    }

    private static void syncIdle(ServerPlayer player) {
        ServerPlayNetworking.send(player, new MorphSyncPayload(
                MorphPhase.IDLE.name(), "", "", "", "", "", "", false, 0, 0, MorphPhase.TOTAL_DURATION_TICKS, 0.0f, false, 0.0, 0.0, 0.0, 0.0));
    }

    private static void syncMob(ServerLevel level, LivingEntity subject, MobSession session) {
        Vec3 c = session.chamber.center();
        double helmetY = session.chamber.helmetRigPos() != null
                ? session.chamber.helmetRigPos().getY() + 0.2
                : c.y + 2.8;
        MobMorphSyncPayload payload = new MobMorphSyncPayload(
                subject.getId(),
                session.podPos,
                session.phase.name(),
                session.targetDna.mobId().toString(),
                session.targetDna.variant(),
                session.targetDna.isBaby(),
                session.elapsedTicks,
                session.totalTicks,
                helmetY
        );
        for (ServerPlayer watcher : level.players()) {
            if (watcher.distanceToSqr(c.x, c.y, c.z) <= 64.0 * 64.0) {
                ServerPlayNetworking.send(watcher, payload);
            }
        }
    }

    private static void syncMobIdle(ServerLevel level, MobSession session) {
        Vec3 c = session.chamber.center();
        MobMorphSyncPayload payload = new MobMorphSyncPayload(
                -1,
                session.podPos,
                MorphPhase.IDLE.name(),
                "",
                "",
                false,
                0,
                session.totalTicks,
                0.0
        );
        for (ServerPlayer watcher : level.players()) {
            if (watcher.distanceToSqr(c.x, c.y, c.z) <= 96.0 * 96.0) {
                ServerPlayNetworking.send(watcher, payload);
            }
        }
    }

    private static void tickAmbientShedding(ServerLevel level) {
        if (level.getGameTime() % 600 != 0) {
            return;
        }
        for (ServerPlayer player : level.players()) {
            AABB box = player.getBoundingBox().inflate(32.0);
            for (LivingEntity mob : level.getEntitiesOfClass(LivingEntity.class, box)) {
                if (mob instanceof Player) continue;
                Identifier key = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
                net.minecraft.world.item.Item drop = switch (key.getPath()) {
                    case "parrot" -> BioSpliceRegistries.PARROT_FEATHER;
                    case "dolphin" -> BioSpliceRegistries.DOLPHIN_SCALE;
                    case "horse" -> net.minecraft.world.item.Items.LEATHER;
                    case "donkey" -> BioSpliceRegistries.DONKEY_HAIR;
                    case "camel" -> BioSpliceRegistries.CAMEL_TUFT;
                    case "cat" -> BioSpliceRegistries.CAT_WHISKER;
                    case "wolf" -> BioSpliceRegistries.WOLF_FUR;
                    case "bat" -> BioSpliceRegistries.BAT_WING;
                    case "allay" -> BioSpliceRegistries.ALLAY_DUST;
                    case "frog" -> BioSpliceRegistries.FROG_MUCUS;
                    case "polar_bear" -> BioSpliceRegistries.POLAR_BEAR_FUR;
                    case "panda" -> BioSpliceRegistries.PANDA_FUR;
                    case "llama", "trader_llama" -> BioSpliceRegistries.LLAMA_FUR;
                    case "guardian" -> BioSpliceRegistries.GUARDIAN_SPINE;
                    case "elder_guardian" -> BioSpliceRegistries.ELDER_GUARDIAN_EYE;
                    case "vex" -> BioSpliceRegistries.VEX_ESSENCE;
                    case "endermite" -> BioSpliceRegistries.ENDERMITE_SHELL;
                    case "axolotl" -> BioSpliceRegistries.AXOLOTL_GILL;
                    default -> null;
                };
                if (drop != null && level.getRandom().nextFloat() < 0.12f) {
                    mob.spawnAtLocation(level, new ItemStack(drop));
                }
            }
        }
    }

    private static final class Session {
        final BlockPos podPos;
        final TransformationPodBlockEntity.ChamberLayout chamber;
        final DnaVialComponent sourceDna;
        final DnaVialComponent targetDna;
        final int purity;
        final int totalTicks;
        final boolean imperfect;
        boolean isCurrentlyBaby;
        WeatheringCopper.WeatherState copperWeatherState;
        boolean copperWaxed;
        long nextWeatheringTick;
        boolean copperStatueLocked = false;
        boolean pendingShapeRestore = false;
        MorphPhase phase = MorphPhase.LOCKING;
        int elapsedTicks = 0;
        int morphedTicks = 0;
        float stability = 1.0f;

        Session(
                BlockPos podPos,
                TransformationPodBlockEntity.ChamberLayout chamber,
                DnaVialComponent sourceDna,
                DnaVialComponent targetDna,
                int purity
        ) {
            this.podPos = podPos;
            this.chamber = chamber;
            this.sourceDna = sourceDna;
            this.targetDna = targetDna;
            this.purity = purity;
            this.totalTicks = MorphPhase.totalTicksFor(targetDna.mobId());
            this.imperfect = purity < 90;
            this.isCurrentlyBaby = targetDna.isBaby();
            this.copperWeatherState = MobDnaProfile.parseCopperWeatherState(targetDna.variant());
            this.copperWaxed = MobDnaProfile.isCopperWaxed(targetDna.variant());
            this.nextWeatheringTick = this.copperWaxed ? COPPER_IGNORE_WEATHERING_TICK : COPPER_UNSET_WEATHERING_TICK;
        }

        static Session restored(MorphPersistenceData.SavedMorph saved) {
            Session s = new Session(null, null, saved.targetDna(), saved.targetDna(), saved.purity());
            s.phase = MorphPhase.MORPHED;
            s.isCurrentlyBaby = saved.isCurrentlyBaby();
            s.morphedTicks = saved.morphedTicks();
            s.copperWeatherState = MobDnaProfile.parseCopperWeatherState(saved.copperWeatherState());
            s.copperWaxed = saved.copperWaxed();
            s.nextWeatheringTick = saved.nextWeatheringTick();
            s.stability = 1.0f;
            return s;
        }
    }

    private static final class MobSession {
        final ResourceKey<Level> dimension;
        UUID entityId;
        final BlockPos podPos;
        final TransformationPodBlockEntity.ChamberLayout chamber;
        final DnaVialComponent sourceDna;
        final DnaVialComponent targetDna;
        final int purity;
        final int totalTicks;
        final boolean wasNoAi;
        final boolean wasNoGravity;
        MorphPhase phase = MorphPhase.LOCKING;
        int elapsedTicks = 0;

        MobSession(
                ResourceKey<Level> dimension,
                UUID entityId,
                BlockPos podPos,
                TransformationPodBlockEntity.ChamberLayout chamber,
                DnaVialComponent sourceDna,
                DnaVialComponent targetDna,
                int purity,
                boolean wasNoAi,
                boolean wasNoGravity
        ) {
            this.dimension = dimension;
            this.entityId = entityId;
            this.podPos = podPos;
            this.chamber = chamber;
            this.sourceDna = sourceDna;
            this.targetDna = targetDna;
            this.purity = purity;
            this.totalTicks = MorphPhase.totalTicksFor(targetDna.mobId());
            this.wasNoAi = wasNoAi;
            this.wasNoGravity = wasNoGravity;
        }
    }
}

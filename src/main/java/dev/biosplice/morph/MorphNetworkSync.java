package dev.biosplice.morph;

import dev.biosplice.dna.MobDnaProfile;
import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.domain.rig.RigExecutionPolicy;
import dev.biosplice.domain.target.MorphTarget;
import dev.biosplice.network.AvatarMorphSyncPayload;
import dev.biosplice.network.MobMorphSyncPayload;
import dev.biosplice.network.MorphSyncPayload;
import dev.biosplice.type.Purity;
import dev.biosplice.type.SubjectName;
import dev.biosplice.type.UnitInterval;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

final class MorphNetworkSync {
    private MorphNetworkSync() {}

    static void sync(ServerPlayer player, MorphSession session) {
        Vec3 c = session.podBinding.centerOr(player.position());
        broadcastPlayerMorph(player, c, buildPayload(player, session, c));
        if (session.target instanceof MorphTarget.CustomAvatar custom
                && session.avatarState instanceof MorphSession.AvatarSessionState.Active active) {
            broadcastAvatarSync(player, c, buildAvatarPayload(player, session, custom, active));
        }
    }

    static void syncToWatcher(ServerPlayer watcher, ServerPlayer subject, MorphSession session) {
        Vec3 c = session.podBinding.centerOr(subject.position());
        ServerPlayNetworking.send(watcher, buildPayload(subject, session, c));
        if (session.target instanceof MorphTarget.CustomAvatar custom
                && session.avatarState instanceof MorphSession.AvatarSessionState.Active active) {
            dev.biosplice.identity.AvatarBundleRegistry.syncToWatcherIfCached(
                    watcher,
                    subject.getUUID(),
                    custom.avatarRef().contentHash().toHex()
            );
            ServerPlayNetworking.send(watcher, buildAvatarPayload(subject, session, custom, active));
        }
    }

    static void syncAvatarIdle(ServerPlayer player) {
        dev.biosplice.identity.AvatarBundleRegistry.clearOwner(player.getUUID());
        AvatarMorphSyncPayload payload = AvatarMorphSyncPayload.idle(player.getId());
        broadcastAvatarSync(player, player.position(), payload);
    }

    static void syncAvatarIdleToWatchers(ServerPlayer player) {
        AvatarMorphSyncPayload payload = AvatarMorphSyncPayload.idle(player.getId());
        Vec3 center = player.position();
        if (player.level() instanceof ServerLevel sl) {
            for (ServerPlayer watcher : sl.players()) {
                if (watcher != player && watcher.distanceToSqr(center.x, center.y, center.z) <= 96.0 * 96.0) {
                    ServerPlayNetworking.send(watcher, payload);
                }
            }
        }
    }

    private static AvatarMorphSyncPayload buildAvatarPayload(
            ServerPlayer player,
            MorphSession session,
            MorphTarget.CustomAvatar custom,
            MorphSession.AvatarSessionState.Active active
    ) {
        RigExecutionPolicy policy = active.policy();
        RigExecutionPolicy.AvatarStageKind stageKind = resolveAvatarStageKind(session.phase, session.progress, policy);
        UnitInterval stageProgress = UnitInterval.ofClamped(session.progress.overallProgress());
        PartRegionMask hiddenMask = computeHiddenVanillaMask(session.progress, policy, stageKind);
        return AvatarMorphSyncPayload.active(
                player.getId(),
                active.transactionId(),
                custom.avatarRef(),
                session.phase,
                policy.handoffMode(),
                stageKind,
                stageProgress,
                hiddenMask,
                custom.requestedScale()
        );
    }

    static RigExecutionPolicy.AvatarStageKind resolveAvatarStageKind(
            MorphPhase phase,
            TransformProgressEngine progress,
            RigExecutionPolicy policy
    ) {
        if (phase == MorphPhase.MORPHED || progress.isCompleted()) {
            return RigExecutionPolicy.AvatarStageKind.COMPLETE;
        }
        TransformStage stage = progress.stage();
        return switch (policy.handoffMode()) {
            case PER_REGION_MIMIC_SWAP -> switch (stage) {
                case SCALE -> RigExecutionPolicy.AvatarStageKind.SCALE_ADJUST;
                case FINALIZE -> RigExecutionPolicy.AvatarStageKind.COMPLETE;
                default -> RigExecutionPolicy.AvatarStageKind.MAPPED_LIMB_SWAP;
            };
            case HYBRID_MAPPED_THEN_ATOMIC_CORE -> switch (stage) {
                case SCALE -> RigExecutionPolicy.AvatarStageKind.SCALE_ADJUST;
                case FINALIZE -> RigExecutionPolicy.AvatarStageKind.UNMAPPED_CORE_MERGE;
                default -> RigExecutionPolicy.AvatarStageKind.MAPPED_LIMB_SWAP;
            };
            case ATOMIC_WHOLE_BODY_DISSOLVE -> switch (stage) {
                case SCALE -> RigExecutionPolicy.AvatarStageKind.SCALE_ADJUST;
                case FINALIZE -> RigExecutionPolicy.AvatarStageKind.SHELL_DISSOLVE;
                default -> RigExecutionPolicy.AvatarStageKind.CORE_CONVERGENCE;
            };
            case VANILLA_ONLY_FALLBACK -> RigExecutionPolicy.AvatarStageKind.ROLLBACK_IMMEDIATE;
        };
    }

    static PartRegionMask computeHiddenVanillaMask(
            TransformProgressEngine progress,
            RigExecutionPolicy policy,
            RigExecutionPolicy.AvatarStageKind stageKind
    ) {
        if (stageKind == RigExecutionPolicy.AvatarStageKind.COMPLETE
                || stageKind == RigExecutionPolicy.AvatarStageKind.SHELL_DISSOLVE
                || stageKind == RigExecutionPolicy.AvatarStageKind.UNMAPPED_CORE_MERGE) {
            return PartRegionMask.ALL_CORE;
        }
        if (policy.handoffMode() == RigExecutionPolicy.RenderHandoffMode.ATOMIC_WHOLE_BODY_DISSOLVE
                || policy.handoffMode() == RigExecutionPolicy.RenderHandoffMode.VANILLA_ONLY_FALLBACK) {
            return PartRegionMask.EMPTY;
        }
        PartRegionMask revealed = PartRegionMask.EMPTY;
        if (progress.limbsProgress() >= 0.35f) {
            revealed = revealed.with(BodyRegion.LEFT_LEG)
                    .with(BodyRegion.RIGHT_LEG)
                    .with(BodyRegion.LEFT_ARM)
                    .with(BodyRegion.RIGHT_ARM);
        }
        if (progress.torsoProgress() >= 0.35f) {
            revealed = revealed.with(BodyRegion.TORSO)
                    .with(BodyRegion.CAPE)
                    .with(BodyRegion.ELYTRA);
        }
        if (progress.headProgress() >= 0.35f) {
            revealed = revealed.with(BodyRegion.HEAD);
        }
        return new PartRegionMask(revealed.bits() & policy.vanillaMaskAllowedToHideDuringMorph().bits());
    }

    private static MorphSyncPayload buildPayload(ServerPlayer player, MorphSession session, Vec3 c) {
        String targetSkinUuid = session.targetDna.isHuman() ? session.targetDna.variant() : "";
        String targetVariant = session.targetDna.isHuman()
                ? ""
                : ("copper_golem".equals(session.targetDna.mobId().getPath())
                        ? MobDnaProfile.formatCopperVariant(session.copperOxidation.weatherState(), session.copperOxidation.isWaxed())
                        : session.targetDna.variant());
        double helmetY = session.podBinding.helmetRigYOr(c.y + 2.8);
        return new MorphSyncPayload(
                player.getId(),
                session.phase,
                session.sourceDna.mobId().toString(),
                session.sourceDna.displayLabel(),
                session.targetDna.mobId().toString(),
                session.targetDna.displayLabel(),
                targetSkinUuid,
                targetVariant,
                session.isCurrentlyBaby,
                session.purity,
                session.elapsedTicks,
                session.totalTicks,
                session.stability,
                session.imperfect,
                c.x,
                c.y,
                c.z,
                helmetY,
                session.progress.stage(),
                StageProgresses.ofClamped(
                        session.progress.scaleProgress(),
                        session.progress.limbsProgress(),
                        session.progress.torsoProgress(),
                        session.progress.bodyFeaturesProgress(),
                        session.progress.headProgress(),
                        session.progress.headFeaturesProgress(),
                        session.progress.overallProgress()
                ),
                session.subjectName,
                session.podBinding.restraintArms()
        );
    }

    static void syncIdle(ServerPlayer player) {
        MorphSyncPayload payload = idlePayload(player.getId());
        broadcastPlayerMorph(player, player.position(), payload);
        syncAvatarIdle(player);
    }

    static void syncIdleToWatchers(ServerPlayer player) {
        MorphSyncPayload payload = idlePayload(player.getId());
        Vec3 center = player.position();
        if (player.level() instanceof ServerLevel sl) {
            for (ServerPlayer watcher : sl.players()) {
                if (watcher != player && watcher.distanceToSqr(center.x, center.y, center.z) <= 96.0 * 96.0) {
                    ServerPlayNetworking.send(watcher, payload);
                }
            }
        }
        syncAvatarIdleToWatchers(player);
    }

    private static MorphSyncPayload idlePayload(int entityId) {
        return new MorphSyncPayload(
                entityId,
                MorphPhase.IDLE, "", "", "", "", "", "", false,
                Purity.ZERO, 0, MorphPhase.TOTAL_DURATION_TICKS, UnitInterval.ZERO,
                false, 0.0, 0.0, 0.0, 0.0,
                TransformStage.IDLE, StageProgresses.ZERO, SubjectName.DEFAULT, java.util.List.of()
        );
    }

    private static void broadcastPlayerMorph(ServerPlayer subject, Vec3 center, MorphSyncPayload payload) {
        ServerPlayNetworking.send(subject, payload);
        if (subject.level() instanceof ServerLevel sl) {
            for (ServerPlayer watcher : sl.players()) {
                if (watcher != subject && watcher.distanceToSqr(center.x, center.y, center.z) <= 96.0 * 96.0) {
                    ServerPlayNetworking.send(watcher, payload);
                }
            }
        }
    }

    private static void broadcastAvatarSync(ServerPlayer subject, Vec3 center, AvatarMorphSyncPayload payload) {
        ServerPlayNetworking.send(subject, payload);
        if (subject.level() instanceof ServerLevel sl) {
            for (ServerPlayer watcher : sl.players()) {
                if (watcher != subject && watcher.distanceToSqr(center.x, center.y, center.z) <= 96.0 * 96.0) {
                    if (payload.state() instanceof AvatarMorphSyncPayload.SyncState.Active active) {
                        dev.biosplice.identity.AvatarBundleRegistry.syncToWatcherIfCached(
                                watcher,
                                subject.getUUID(),
                                active.avatarRef().contentHash().toHex()
                        );
                    }
                    ServerPlayNetworking.send(watcher, payload);
                }
            }
        }
    }

    static void syncMob(ServerLevel level, LivingEntity subject, MobMorphSession session) {
        Vec3 c = session.chamber.center();
        double helmetY = session.chamber.helmetRigPos().getY() + 0.2;
        MobMorphSyncPayload payload = new MobMorphSyncPayload(
                subject.getId(),
                session.podPos,
                session.phase,
                session.targetDna.mobId().toString(),
                session.targetDna.variant(),
                session.targetDna.isBaby(),
                session.elapsedTicks,
                session.totalTicks,
                helmetY,
                session.chamber.restraintArms()
        );
        for (ServerPlayer watcher : level.players()) {
            if (watcher.distanceToSqr(c.x, c.y, c.z) <= 64.0 * 64.0) {
                ServerPlayNetworking.send(watcher, payload);
            }
        }
    }

    static void syncMobIdle(ServerLevel level, MobMorphSession session) {
        Vec3 c = session.chamber.center();
        MobMorphSyncPayload payload = new MobMorphSyncPayload(
                -1,
                session.podPos,
                MorphPhase.IDLE,
                "",
                "",
                false,
                0,
                session.totalTicks,
                0.0,
                java.util.List.of()
        );
        for (ServerPlayer watcher : level.players()) {
            if (watcher.distanceToSqr(c.x, c.y, c.z) <= 96.0 * 96.0) {
                ServerPlayNetworking.send(watcher, payload);
            }
        }
    }
}

package dev.biosplice.morph;

import dev.biosplice.dna.MobDnaProfile;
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
        Vec3 c = session.chamber != null ? session.chamber.center() : player.position();
        broadcastPlayerMorph(player, c, buildPayload(player, session, c));
    }

    static void syncToWatcher(ServerPlayer watcher, ServerPlayer subject, MorphSession session) {
        Vec3 c = session.chamber != null ? session.chamber.center() : subject.position();
        ServerPlayNetworking.send(watcher, buildPayload(subject, session, c));
    }

    private static MorphSyncPayload buildPayload(ServerPlayer player, MorphSession session, Vec3 c) {
        String targetSkinUuid = session.targetDna.isHuman() ? session.targetDna.variant() : "";
        String targetVariant = session.targetDna.isHuman()
                ? ""
                : ("copper_golem".equals(session.targetDna.mobId().getPath())
                        ? MobDnaProfile.formatCopperVariant(session.copperOxidation.weatherState(), session.copperOxidation.isWaxed())
                        : session.targetDna.variant());
        double helmetY = (session.chamber != null && session.chamber.helmetRigPos() != null)
                ? session.chamber.helmetRigPos().getY() + 0.2
                : c.y + 2.8;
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
                session.chamber != null ? session.chamber.restraintArms() : java.util.List.of()
        );
    }

    static void syncIdle(ServerPlayer player) {
        MorphSyncPayload payload = idlePayload(player.getId());
        broadcastPlayerMorph(player, player.position(), payload);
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

    static void syncMob(ServerLevel level, LivingEntity subject, MobMorphSession session) {
        Vec3 c = session.chamber.center();
        double helmetY = session.chamber.helmetRigPos() != null
                ? session.chamber.helmetRigPos().getY() + 0.2
                : c.y + 2.8;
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

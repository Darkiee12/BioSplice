package dev.biosplice.morph;

import dev.biosplice.dna.MobDnaProfile;
import dev.biosplice.network.MobMorphSyncPayload;
import dev.biosplice.network.MorphSyncPayload;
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
                        ? MobDnaProfile.formatCopperVariant(session.copperWeatherState, session.copperWaxed)
                        : session.targetDna.variant());
        double helmetY = (session.chamber != null && session.chamber.helmetRigPos() != null)
                ? session.chamber.helmetRigPos().getY() + 0.2
                : c.y + 2.8;
        return new MorphSyncPayload(
                player.getId(),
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
                helmetY,
                session.progress.stage().name(),
                session.progress.scaleProgress(),
                session.progress.limbsProgress(),
                session.progress.torsoProgress(),
                session.progress.headProgress(),
                session.progress.overallProgress()
        );
    }

    static void syncIdle(ServerPlayer player) {
        MorphSyncPayload payload = new MorphSyncPayload(
                player.getId(),
                MorphPhase.IDLE.name(), "", "", "", "", "", "", false, 0, 0, MorphPhase.TOTAL_DURATION_TICKS, 0.0f, false, 0.0, 0.0, 0.0, 0.0,
                TransformStage.IDLE.name(), 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
        broadcastPlayerMorph(player, player.position(), payload);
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

    static void syncMobIdle(ServerLevel level, MobMorphSession session) {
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
}

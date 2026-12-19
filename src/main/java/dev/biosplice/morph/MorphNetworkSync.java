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

    static void syncIdle(ServerPlayer player) {
        ServerPlayNetworking.send(player, new MorphSyncPayload(
                MorphPhase.IDLE.name(), "", "", "", "", "", "", false, 0, 0, MorphPhase.TOTAL_DURATION_TICKS, 0.0f, false, 0.0, 0.0, 0.0, 0.0));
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

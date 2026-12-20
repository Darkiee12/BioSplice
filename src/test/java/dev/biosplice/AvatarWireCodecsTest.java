package dev.biosplice;

import dev.biosplice.domain.avatar.AvatarContentHash;
import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.domain.avatar.AvatarSourceKind;
import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.domain.avatar.ScaleRatio;
import dev.biosplice.domain.rig.AvatarRigTopology;
import dev.biosplice.domain.rig.RigExecutionPolicy;
import dev.biosplice.domain.target.MorphTarget;
import dev.biosplice.domain.tx.MorphTransactionCoordinator;
import dev.biosplice.morph.MorphPhase;
import dev.biosplice.network.AvatarMorphSyncPayload;
import dev.biosplice.network.AvatarRigProbeRequestPayload;
import dev.biosplice.network.AvatarRigReportPayload;
import dev.biosplice.type.UnitInterval;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AvatarWireCodecsTest {
    private static AvatarContentHash sampleHash(byte fill) {
        byte[] bytes = new byte[AvatarContentHash.SHA256_BYTES];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = fill;
        }
        return new AvatarContentHash(bytes);
    }

    private static AvatarRef sampleRef(byte fill) {
        return new AvatarRef(
                "local:fox_mech",
                AvatarSourceKind.HOST_LOCAL_FOLDER,
                sampleHash(fill),
                "Fox Mech"
        );
    }

    private static RegistryFriendlyByteBuf newBuf() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), null);
    }

    @Test
    void probeRequestRoundTrip() {
        UUID txId = UUID.randomUUID();
        AvatarRigProbeRequestPayload original = new AvatarRigProbeRequestPayload(txId, sampleRef((byte) 0x2A));
        RegistryFriendlyByteBuf buf = newBuf();
        AvatarRigProbeRequestPayload.STREAM_CODEC.encode(buf, original);
        AvatarRigProbeRequestPayload decoded = AvatarRigProbeRequestPayload.STREAM_CODEC.decode(buf);
        assertEquals(original, decoded);
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void rigReportRoundTripsAllFourTopologies() {
        UUID txId = UUID.randomUUID();
        AvatarContentHash digest = sampleHash((byte) 0x4F);

        AvatarRigReportPayload[] samples = new AvatarRigReportPayload[]{
                new AvatarRigReportPayload(
                        txId,
                        Optional.of(digest),
                        new AvatarRigTopology.VanillaMimicRig(digest, PartRegionMask.ALL_CORE, 4)
                ),
                new AvatarRigReportPayload(
                        txId,
                        Optional.of(digest),
                        new AvatarRigTopology.PartialMimicRig(
                                digest,
                                PartRegionMask.of(BodyRegion.HEAD, BodyRegion.TORSO),
                                PartRegionMask.of(BodyRegion.LEFT_ARM, BodyRegion.RIGHT_ARM, BodyRegion.LEFT_LEG, BodyRegion.RIGHT_LEG),
                                true
                        )
                ),
                new AvatarRigReportPayload(
                        txId,
                        Optional.of(digest),
                        new AvatarRigTopology.CustomLuaRootRig(digest, 3, true, false)
                ),
                new AvatarRigReportPayload(
                        txId,
                        Optional.empty(),
                        new AvatarRigTopology.UnavailableAvatar(
                                AvatarRigTopology.AvatarFailureReason.MOD_NOT_INSTALLED,
                                "figura-missing"
                        )
                )
        };

        for (AvatarRigReportPayload original : samples) {
            RegistryFriendlyByteBuf buf = newBuf();
            AvatarRigReportPayload.STREAM_CODEC.encode(buf, original);
            AvatarRigReportPayload decoded = AvatarRigReportPayload.STREAM_CODEC.decode(buf);
            assertEquals(original, decoded);
            assertEquals(0, buf.readableBytes());
        }
    }

    @Test
    void morphSyncRoundTripsActiveAndIdle() {
        UUID txId = UUID.randomUUID();
        AvatarMorphSyncPayload active = new AvatarMorphSyncPayload(
                42,
                true,
                Optional.of(txId),
                Optional.of(sampleRef((byte) 0x7E)),
                MorphPhase.PARTIAL_MORPH,
                RigExecutionPolicy.RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                RigExecutionPolicy.AvatarStageKind.MAPPED_LIMB_SWAP,
                new UnitInterval(0.65f),
                PartRegionMask.of(BodyRegion.LEFT_ARM, BodyRegion.RIGHT_ARM),
                new ScaleRatio(1.25f)
        );
        RegistryFriendlyByteBuf activeBuf = newBuf();
        AvatarMorphSyncPayload.STREAM_CODEC.encode(activeBuf, active);
        assertEquals(active, AvatarMorphSyncPayload.STREAM_CODEC.decode(activeBuf));
        assertEquals(0, activeBuf.readableBytes());

        AvatarMorphSyncPayload idle = AvatarMorphSyncPayload.idle(42);
        RegistryFriendlyByteBuf idleBuf = newBuf();
        AvatarMorphSyncPayload.STREAM_CODEC.encode(idleBuf, idle);
        assertEquals(idle, AvatarMorphSyncPayload.STREAM_CODEC.decode(idleBuf));
        assertEquals(0, idleBuf.readableBytes());
    }

    @Test
    void rigReportRejectsInvalidTopologyTag() {
        RegistryFriendlyByteBuf buf = newBuf();
        buf.writeUUID(UUID.randomUUID());
        buf.writeBoolean(false);
        buf.writeVarInt(99);
        assertThrows(IllegalArgumentException.class, () -> AvatarRigReportPayload.STREAM_CODEC.decode(buf));
    }

    @Test
    void transactionCoordinatorLifecycleAndIdempotentRollback() {
        MorphTransactionCoordinator coordinator = new MorphTransactionCoordinator(
                new MorphTransactionCoordinator.NoOpAvatarRuntimePort()
        );
        UUID txId = UUID.randomUUID();
        MorphTarget target = new MorphTarget.CustomAvatar(
                sampleRef((byte) 0x11),
                ScaleRatio.IDENTITY,
                MorphTarget.AvatarPresentationPolicy.STRICT_HASH_MATCH
        );
        MorphTransactionCoordinator.MorphTransactionSnapshot snap = new MorphTransactionCoordinator.MorphTransactionSnapshot(
                txId,
                MorphPhase.IDLE,
                Optional.empty(),
                ScaleRatio.IDENTITY,
                false
        );
        coordinator.begin(snap, target);
        assertEquals(Optional.of(txId), coordinator.activeTransactionId());

        Optional<MorphTransactionCoordinator.RollbackResult> first = coordinator.rollback(
                txId, MorphTransactionCoordinator.RollbackTrigger.TIMEOUT
        );
        assertTrue(first.isPresent());
        assertTrue(coordinator.activeTransactionId().isEmpty());
        assertEquals(first, coordinator.lastRollback());

        Optional<MorphTransactionCoordinator.RollbackResult> second = coordinator.rollback(
                txId, MorphTransactionCoordinator.RollbackTrigger.CLIENT_DISCONNECT
        );
        assertEquals(first, second);
        assertEquals(1, coordinator.rollbackExecutions());

        UUID tx2 = UUID.randomUUID();
        MorphTransactionCoordinator.MorphTransactionSnapshot snap2 = new MorphTransactionCoordinator.MorphTransactionSnapshot(
                tx2,
                MorphPhase.IDLE,
                Optional.empty(),
                ScaleRatio.IDENTITY,
                false
        );
        coordinator.begin(snap2, target);
        coordinator.commit(tx2);
        assertTrue(coordinator.activeTransactionId().isEmpty());
    }
}

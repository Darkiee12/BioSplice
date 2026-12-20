package dev.biosplice.network;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.domain.avatar.AvatarContentHash;
import dev.biosplice.domain.rig.AvatarRigTopology;
import dev.biosplice.domain.tx.MorphTransactionCoordinator;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public record AvatarRigReportPayload(
        UUID transactionId,
        Optional<AvatarContentHash> observedDigest,
        AvatarRigTopology topology
) implements CustomPacketPayload {
    public AvatarRigReportPayload {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(observedDigest, "observedDigest");
        Objects.requireNonNull(topology, "topology");
    }

    public MorphTransactionCoordinator.ClientRigReport toClientRigReport() {
        return new MorphTransactionCoordinator.ClientRigReport(transactionId, observedDigest, topology);
    }

    public static final Type<AvatarRigReportPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "avatar_rig_report"));

    public static final StreamCodec<RegistryFriendlyByteBuf, AvatarRigReportPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, val) -> {
                        buf.writeUUID(val.transactionId);
                        buf.writeBoolean(val.observedDigest.isPresent());
                        val.observedDigest.ifPresent(hash -> AvatarWireCodecs.CONTENT_HASH.encode(buf, hash));
                        AvatarWireCodecs.RIG_TOPOLOGY.encode(buf, val.topology);
                    },
                    buf -> {
                        UUID txId = buf.readUUID();
                        Optional<AvatarContentHash> digest = buf.readBoolean()
                                ? Optional.of(AvatarWireCodecs.CONTENT_HASH.decode(buf))
                                : Optional.empty();
                        AvatarRigTopology topology = AvatarWireCodecs.RIG_TOPOLOGY.decode(buf);
                        return new AvatarRigReportPayload(txId, digest, topology);
                    }
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

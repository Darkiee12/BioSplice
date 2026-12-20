package dev.biosplice.network;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.domain.avatar.AvatarRef;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Objects;
import java.util.UUID;

public record AvatarRigProbeRequestPayload(
        UUID transactionId,
        AvatarRef avatarRef
) implements CustomPacketPayload {
    public AvatarRigProbeRequestPayload {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(avatarRef, "avatarRef");
    }

    public static final Type<AvatarRigProbeRequestPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "avatar_rig_probe_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, AvatarRigProbeRequestPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, val) -> {
                        buf.writeUUID(val.transactionId);
                        AvatarWireCodecs.AVATAR_REF.encode(buf, val.avatarRef);
                    },
                    buf -> new AvatarRigProbeRequestPayload(
                            buf.readUUID(),
                            AvatarWireCodecs.AVATAR_REF.decode(buf)
                    )
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

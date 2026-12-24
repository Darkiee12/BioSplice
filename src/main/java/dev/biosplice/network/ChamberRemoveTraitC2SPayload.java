package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.UUID;

public record ChamberRemoveTraitC2SPayload(
        BlockPos pos,
        UUID subjectUuid,
        Identifier traitId
) implements CustomPacketPayload {
    public static final Type<ChamberRemoveTraitC2SPayload> TYPE =
            new Type<>(BioSpliceRegistries.id("chamber_remove_trait"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ChamberRemoveTraitC2SPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, val) -> {
                        buf.writeBlockPos(val.pos);
                        buf.writeUUID(val.subjectUuid);
                        Identifier.STREAM_CODEC.encode(buf, val.traitId);
                    },
                    buf -> new ChamberRemoveTraitC2SPayload(
                            buf.readBlockPos(),
                            buf.readUUID(),
                            Identifier.STREAM_CODEC.decode(buf)
                    )
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.UUID;

public record ChamberStartTrainC2SPayload(
        BlockPos pos,
        UUID subjectUuid,
        Identifier traitId,
        List<Identifier> confirmedReplaceIds
) implements CustomPacketPayload {
    public static final Type<ChamberStartTrainC2SPayload> TYPE =
            new Type<>(BioSpliceRegistries.id("chamber_start_train"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ChamberStartTrainC2SPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, val) -> {
                        buf.writeBlockPos(val.pos);
                        buf.writeUUID(val.subjectUuid);
                        Identifier.STREAM_CODEC.encode(buf, val.traitId);
                        Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, val.confirmedReplaceIds);
                    },
                    buf -> new ChamberStartTrainC2SPayload(
                            buf.readBlockPos(),
                            buf.readUUID(),
                            Identifier.STREAM_CODEC.decode(buf),
                            Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf)
                    )
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

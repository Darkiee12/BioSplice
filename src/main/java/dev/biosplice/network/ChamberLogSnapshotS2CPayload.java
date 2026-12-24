package dev.biosplice.network;

import dev.biosplice.domain.trait.ChamberLogBuffer;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

public record ChamberLogSnapshotS2CPayload(
        BlockPos pos,
        List<ChamberLogBuffer.LogEntry> entries
) implements CustomPacketPayload {
    public static final Type<ChamberLogSnapshotS2CPayload> TYPE =
            new Type<>(BioSpliceRegistries.id("chamber_log_snapshot"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ChamberLogSnapshotS2CPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, val) -> {
                        buf.writeBlockPos(val.pos);
                        ChamberLogBuffer.LogEntry.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, val.entries);
                    },
                    buf -> new ChamberLogSnapshotS2CPayload(
                            buf.readBlockPos(),
                            ChamberLogBuffer.LogEntry.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf)
                    )
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

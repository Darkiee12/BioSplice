package dev.biosplice.network;

import dev.biosplice.domain.trait.ChamberLogBuffer;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record ChamberLogAppendS2CPayload(
        BlockPos pos,
        ChamberLogBuffer.LogEntry entry
) implements CustomPacketPayload {
    public static final Type<ChamberLogAppendS2CPayload> TYPE =
            new Type<>(BioSpliceRegistries.id("chamber_log_append"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ChamberLogAppendS2CPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, val) -> {
                        buf.writeBlockPos(val.pos);
                        ChamberLogBuffer.LogEntry.STREAM_CODEC.encode(buf, val.entry);
                    },
                    buf -> new ChamberLogAppendS2CPayload(
                            buf.readBlockPos(),
                            ChamberLogBuffer.LogEntry.STREAM_CODEC.decode(buf)
                    )
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

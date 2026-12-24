package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record ChamberAbortC2SPayload(BlockPos pos, boolean purgeAll) implements CustomPacketPayload {
    public static final Type<ChamberAbortC2SPayload> TYPE =
            new Type<>(BioSpliceRegistries.id("chamber_abort"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ChamberAbortC2SPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, val) -> {
                        buf.writeBlockPos(val.pos);
                        buf.writeBoolean(val.purgeAll);
                    },
                    buf -> new ChamberAbortC2SPayload(buf.readBlockPos(), buf.readBoolean())
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

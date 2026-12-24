package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record ChamberStartAnalyzeC2SPayload(BlockPos pos) implements CustomPacketPayload {
    public static final Type<ChamberStartAnalyzeC2SPayload> TYPE =
            new Type<>(BioSpliceRegistries.id("chamber_start_analyze"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ChamberStartAnalyzeC2SPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, val) -> buf.writeBlockPos(val.pos),
                    buf -> new ChamberStartAnalyzeC2SPayload(buf.readBlockPos())
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

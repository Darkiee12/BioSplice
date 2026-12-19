package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record PodStartPayload(BlockPos pos) implements CustomPacketPayload {
    public static final Type<PodStartPayload> TYPE = new Type<>(BioSpliceRegistries.id("pod_start"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PodStartPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> buf.writeBlockPos(val.pos),
            buf -> new PodStartPayload(buf.readBlockPos())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

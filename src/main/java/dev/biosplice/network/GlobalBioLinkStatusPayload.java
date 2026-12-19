package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record GlobalBioLinkStatusPayload(
        BlockPos pos,
        boolean success,
        String message,
        String resolvedName,
        String resolvedSkinSource,
        boolean resolvedSlim
) implements CustomPacketPayload {
    public static final Type<GlobalBioLinkStatusPayload> TYPE =
            new Type<>(BioSpliceRegistries.id("global_biolink_status"));

    public static final StreamCodec<RegistryFriendlyByteBuf, GlobalBioLinkStatusPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeBlockPos(val.pos);
                buf.writeBoolean(val.success);
                buf.writeUtf(val.message == null ? "" : val.message, 256);
                buf.writeUtf(val.resolvedName == null ? "" : val.resolvedName, 64);
                buf.writeUtf(val.resolvedSkinSource == null ? "" : val.resolvedSkinSource, 1024);
                buf.writeBoolean(val.resolvedSlim);
            },
            buf -> new GlobalBioLinkStatusPayload(
                    buf.readBlockPos(),
                    buf.readBoolean(),
                    buf.readUtf(256),
                    buf.readUtf(64),
                    buf.readUtf(1024),
                    buf.readBoolean()
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

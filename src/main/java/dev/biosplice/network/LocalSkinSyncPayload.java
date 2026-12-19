package dev.biosplice.network;

import dev.biosplice.identity.SkinPngSanitizer;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record LocalSkinSyncPayload(
        String localKey,
        byte[] pngBytes
) implements CustomPacketPayload {
    public static final Type<LocalSkinSyncPayload> TYPE =
            new Type<>(BioSpliceRegistries.id("local_skin_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LocalSkinSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeUtf(val.localKey, 64);
                buf.writeByteArray(val.pngBytes == null ? new byte[0] : val.pngBytes);
            },
            buf -> new LocalSkinSyncPayload(
                    buf.readUtf(64),
                    buf.readByteArray(SkinPngSanitizer.MAX_OUTPUT_BYTES)
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

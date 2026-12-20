package dev.biosplice.network;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.identity.SkinPngSanitizer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Objects;

public record LocalSkinSyncPayload(
        String localKey,
        byte[] pngBytes
) implements CustomPacketPayload {
    public static final Type<LocalSkinSyncPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "local_skin_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LocalSkinSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeUtf(val.localKey, 64);
                buf.writeByteArray(val.pngBytes);
            },
            buf -> new LocalSkinSyncPayload(
                    buf.readUtf(64),
                    buf.readByteArray(SkinPngSanitizer.MAX_OUTPUT_BYTES)
            )
    );

    public LocalSkinSyncPayload {
        Objects.requireNonNull(localKey, "localKey");
        if (pngBytes == null) {
            pngBytes = new byte[0];
        } else {
            if (pngBytes.length > SkinPngSanitizer.MAX_OUTPUT_BYTES) {
                throw new IllegalArgumentException("Local skin payload exceeds maximum size: " + pngBytes.length);
            }
            pngBytes = pngBytes.clone();
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

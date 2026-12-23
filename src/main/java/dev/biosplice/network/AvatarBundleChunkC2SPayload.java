package dev.biosplice.network;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.domain.avatar.AvatarBundleArchive;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Objects;

public record AvatarBundleChunkC2SPayload(
        String contentHash,
        int chunkIndex,
        int totalChunks,
        byte[] data
) implements CustomPacketPayload {
    public static final Type<AvatarBundleChunkC2SPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "avatar_bundle_chunk_c2s"));

    public static final StreamCodec<RegistryFriendlyByteBuf, AvatarBundleChunkC2SPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, val) -> {
                        buf.writeUtf(val.contentHash, 64);
                        buf.writeVarInt(val.chunkIndex);
                        buf.writeVarInt(val.totalChunks);
                        buf.writeByteArray(val.data);
                    },
                    buf -> new AvatarBundleChunkC2SPayload(
                            buf.readUtf(64),
                            buf.readVarInt(),
                            buf.readVarInt(),
                            buf.readByteArray(AvatarBundleArchive.CHUNK_SIZE_BYTES)
                    )
            );

    public AvatarBundleChunkC2SPayload {
        Objects.requireNonNull(contentHash, "contentHash");
        Objects.requireNonNull(data, "data");
        if (!AvatarBundleArchive.isValidHashHex(contentHash)) {
            throw new IllegalArgumentException("Invalid contentHash");
        }
        if (totalChunks < 1 || totalChunks > AvatarBundleArchive.MAX_CHUNKS) {
            throw new IllegalArgumentException("Invalid totalChunks: " + totalChunks);
        }
        if (chunkIndex < 0 || chunkIndex >= totalChunks) {
            throw new IllegalArgumentException("Invalid chunkIndex: " + chunkIndex);
        }
        if (data.length == 0 || data.length > AvatarBundleArchive.CHUNK_SIZE_BYTES) {
            throw new IllegalArgumentException("Invalid chunk length: " + data.length);
        }
        data = data.clone();
    }

    @Override
    public byte[] data() {
        return data.clone();
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

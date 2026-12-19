package dev.biosplice.network;

import dev.biosplice.identity.SkinPngSanitizer;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record GlobalBioLinkSynthesizePayload(
        BlockPos pos,
        String mode,
        String input,
        String subjectName,
        boolean slim,
        byte[] pngBytes
) implements CustomPacketPayload {
    public static final Type<GlobalBioLinkSynthesizePayload> TYPE =
            new Type<>(BioSpliceRegistries.id("global_biolink_synthesize"));

    public static final StreamCodec<RegistryFriendlyByteBuf, GlobalBioLinkSynthesizePayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeBlockPos(val.pos);
                buf.writeUtf(val.mode, 16);
                buf.writeUtf(val.input, 1024);
                buf.writeUtf(val.subjectName, 64);
                buf.writeBoolean(val.slim);
                byte[] bytes = val.pngBytes == null ? new byte[0] : val.pngBytes;
                buf.writeByteArray(bytes);
            },
            buf -> new GlobalBioLinkSynthesizePayload(
                    buf.readBlockPos(),
                    buf.readUtf(16),
                    buf.readUtf(1024),
                    buf.readUtf(64),
                    buf.readBoolean(),
                    buf.readByteArray(SkinPngSanitizer.MAX_OUTPUT_BYTES)
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

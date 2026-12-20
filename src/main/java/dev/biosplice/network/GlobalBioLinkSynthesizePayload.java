package dev.biosplice.network;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.identity.SkinPngSanitizer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Objects;

public record GlobalBioLinkSynthesizePayload(
        BlockPos pos,
        SynthesizeMode mode,
        String input,
        String subjectName,
        boolean slim,
        byte[] pngBytes
) implements CustomPacketPayload {
    public static final Type<GlobalBioLinkSynthesizePayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "global_biolink_synthesize"));

    public static final StreamCodec<RegistryFriendlyByteBuf, GlobalBioLinkSynthesizePayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeBlockPos(val.pos);
                SynthesizeMode.STREAM_CODEC.encode(buf, val.mode);
                buf.writeUtf(val.input, 1024);
                buf.writeUtf(val.subjectName, 64);
                buf.writeBoolean(val.slim);
                buf.writeByteArray(val.pngBytes);
            },
            buf -> new GlobalBioLinkSynthesizePayload(
                    buf.readBlockPos(),
                    SynthesizeMode.STREAM_CODEC.decode(buf),
                    buf.readUtf(1024),
                    buf.readUtf(64),
                    buf.readBoolean(),
                    buf.readByteArray(SkinPngSanitizer.MAX_OUTPUT_BYTES)
            )
    );

    public GlobalBioLinkSynthesizePayload {
        Objects.requireNonNull(pos, "pos");
        Objects.requireNonNull(mode, "mode");
        input = input == null ? "" : input;
        subjectName = subjectName == null ? "" : subjectName;
        if (pngBytes == null) {
            pngBytes = new byte[0];
        } else {
            if (pngBytes.length > SkinPngSanitizer.MAX_OUTPUT_BYTES) {
                throw new IllegalArgumentException("PNG payload exceeds maximum size: " + pngBytes.length);
            }
            pngBytes = pngBytes.clone();
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package dev.biosplice.network;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.dna.AvatarTarget;
import dev.biosplice.dna.AvatarTargetCodec;
import dev.biosplice.identity.SkinPngSanitizer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Objects;
import java.util.Optional;

public record CloneVatSynthesizePayload(
        BlockPos pos,
        SynthesizeMode mode,
        String input,
        String subjectName,
        boolean slim,
        boolean babyMode,
        byte[] pngBytes,
        Optional<AvatarTarget> avatarTarget
) implements CustomPacketPayload {
    public CloneVatSynthesizePayload(
            BlockPos pos,
            SynthesizeMode mode,
            String input,
            String subjectName,
            boolean slim,
            boolean babyMode,
            byte[] pngBytes
    ) {
        this(pos, mode, input, subjectName, slim, babyMode, pngBytes, Optional.empty());
    }

    public static final Type<CloneVatSynthesizePayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "clone_vat_synthesize"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CloneVatSynthesizePayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeBlockPos(val.pos);
                SynthesizeMode.STREAM_CODEC.encode(buf, val.mode);
                buf.writeUtf(val.input, 1024);
                buf.writeUtf(val.subjectName, 64);
                buf.writeBoolean(val.slim);
                buf.writeBoolean(val.babyMode);
                buf.writeByteArray(val.pngBytes);
                buf.writeBoolean(val.avatarTarget.isPresent());
                val.avatarTarget.ifPresent(target -> AvatarTargetCodec.STREAM_CODEC.encode(buf, target));
            },
            buf -> {
                BlockPos pos = buf.readBlockPos();
                SynthesizeMode mode = SynthesizeMode.STREAM_CODEC.decode(buf);
                String input = buf.readUtf(1024);
                String subjectName = buf.readUtf(64);
                boolean slim = buf.readBoolean();
                boolean babyMode = buf.readBoolean();
                byte[] pngBytes = buf.readByteArray(SkinPngSanitizer.MAX_OUTPUT_BYTES);
                Optional<AvatarTarget> avatar = buf.readBoolean()
                        ? Optional.of(AvatarTargetCodec.STREAM_CODEC.decode(buf))
                        : Optional.empty();
                return new CloneVatSynthesizePayload(pos, mode, input, subjectName, slim, babyMode, pngBytes, avatar);
            }
    );

    public CloneVatSynthesizePayload {
        Objects.requireNonNull(pos, "pos");
        Objects.requireNonNull(mode, "mode");
        input = input == null ? "" : input;
        subjectName = subjectName == null ? "" : subjectName;
        avatarTarget = avatarTarget == null ? Optional.empty() : avatarTarget;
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

package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record BloodExtractorStatePayload(
        boolean locked,
        int purity,
        double anchorX,
        double anchorY,
        double anchorZ,
        float bodyYaw
) implements CustomPacketPayload {
    public static final Type<BloodExtractorStatePayload> TYPE = new Type<>(BioSpliceRegistries.id("blood_extractor_state"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BloodExtractorStatePayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeBoolean(val.locked);
                buf.writeVarInt(val.purity);
                buf.writeDouble(val.anchorX);
                buf.writeDouble(val.anchorY);
                buf.writeDouble(val.anchorZ);
                buf.writeFloat(val.bodyYaw);
            },
            buf -> new BloodExtractorStatePayload(
                    buf.readBoolean(),
                    buf.readVarInt(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readFloat()
            )
    );

    public static BloodExtractorStatePayload unlocked(int purity) {
        return new BloodExtractorStatePayload(false, purity, 0.0, 0.0, 0.0, 0.0f);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

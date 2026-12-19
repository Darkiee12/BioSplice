package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record BloodExtractorStatePayload(boolean locked, int purity) implements CustomPacketPayload {
    public static final Type<BloodExtractorStatePayload> TYPE = new Type<>(BioSpliceRegistries.id("blood_extractor_state"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BloodExtractorStatePayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeBoolean(val.locked);
                buf.writeVarInt(val.purity);
            },
            buf -> new BloodExtractorStatePayload(buf.readBoolean(), buf.readVarInt())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record BloodExtractorTogglePayload() implements CustomPacketPayload {
    public static final Type<BloodExtractorTogglePayload> TYPE = new Type<>(BioSpliceRegistries.id("blood_extractor_toggle"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BloodExtractorTogglePayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {},
            buf -> new BloodExtractorTogglePayload()
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record PlayerDisguiseFeedbackPayload(
        boolean success,
        String message
) implements CustomPacketPayload {
    public static final Type<PlayerDisguiseFeedbackPayload> TYPE = new Type<>(BioSpliceRegistries.id("player_disguise_feedback"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PlayerDisguiseFeedbackPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeBoolean(val.success);
                buf.writeUtf(val.message, 512);
            },
            buf -> new PlayerDisguiseFeedbackPayload(
                    buf.readBoolean(),
                    buf.readUtf(512)
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

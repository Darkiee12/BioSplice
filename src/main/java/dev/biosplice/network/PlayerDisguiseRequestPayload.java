package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record PlayerDisguiseRequestPayload(
        String mode,
        String input,
        boolean slim
) implements CustomPacketPayload {
    public static final Type<PlayerDisguiseRequestPayload> TYPE = new Type<>(BioSpliceRegistries.id("player_disguise_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PlayerDisguiseRequestPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeUtf(val.mode, 32);
                buf.writeUtf(val.input, 1024);
                buf.writeBoolean(val.slim);
            },
            buf -> new PlayerDisguiseRequestPayload(
                    buf.readUtf(32),
                    buf.readUtf(1024),
                    buf.readBoolean()
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

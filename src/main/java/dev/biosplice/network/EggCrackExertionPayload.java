package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record EggCrackExertionPayload(int actionKind) implements CustomPacketPayload {
    public static final int ACTION_MOVE = 0;
    public static final int ACTION_HIT = 1;

    public static final Type<EggCrackExertionPayload> TYPE = new Type<>(BioSpliceRegistries.id("egg_crack_exertion"));

    public static final StreamCodec<RegistryFriendlyByteBuf, EggCrackExertionPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> buf.writeVarInt(val.actionKind),
            buf -> new EggCrackExertionPayload(buf.readVarInt())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record UseMobAbilityPayload() implements CustomPacketPayload {
    public static final Type<UseMobAbilityPayload> TYPE = new Type<>(BioSpliceRegistries.id("use_mob_ability"));

    public static final StreamCodec<RegistryFriendlyByteBuf, UseMobAbilityPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {},
            buf -> new UseMobAbilityPayload()
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

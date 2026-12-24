package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record TriggerTraitActiveC2SPayload(Identifier traitId) implements CustomPacketPayload {
    public static final Type<TriggerTraitActiveC2SPayload> TYPE = new Type<>(BioSpliceRegistries.id("trigger_trait_active"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TriggerTraitActiveC2SPayload> STREAM_CODEC = StreamCodec.composite(
            Identifier.STREAM_CODEC, TriggerTraitActiveC2SPayload::traitId,
            TriggerTraitActiveC2SPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

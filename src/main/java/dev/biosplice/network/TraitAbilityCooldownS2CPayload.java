package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record TraitAbilityCooldownS2CPayload(Identifier traitId, int cooldownTicks) implements CustomPacketPayload {
    public static final Type<TraitAbilityCooldownS2CPayload> TYPE = new Type<>(BioSpliceRegistries.id("trait_ability_cooldown"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TraitAbilityCooldownS2CPayload> STREAM_CODEC = StreamCodec.composite(
            Identifier.STREAM_CODEC, TraitAbilityCooldownS2CPayload::traitId,
            ByteBufCodecs.VAR_INT, TraitAbilityCooldownS2CPayload::cooldownTicks,
            TraitAbilityCooldownS2CPayload::new
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

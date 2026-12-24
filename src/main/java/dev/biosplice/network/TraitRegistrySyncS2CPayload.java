package dev.biosplice.network;

import dev.biosplice.domain.trait.MobTraitProfile;
import dev.biosplice.domain.trait.TraitDefinition;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

public record TraitRegistrySyncS2CPayload(
        List<TraitDefinition> traits,
        List<MobTraitProfile> profiles
) implements CustomPacketPayload {
    public static final Type<TraitRegistrySyncS2CPayload> TYPE =
            new Type<>(BioSpliceRegistries.id("trait_registry_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TraitRegistrySyncS2CPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, val) -> {
                        TraitDefinition.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, val.traits);
                        MobTraitProfile.STREAM_CODEC.apply(ByteBufCodecs.list()).encode(buf, val.profiles);
                    },
                    buf -> new TraitRegistrySyncS2CPayload(
                            TraitDefinition.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf),
                            MobTraitProfile.STREAM_CODEC.apply(ByteBufCodecs.list()).decode(buf)
                    )
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record MobMorphSyncPayload(
        int entityId,
        BlockPos podPos,
        String phaseName,
        String targetMobId,
        String targetVariant,
        boolean targetBaby,
        int elapsedTicks,
        int totalTicks,
        double helmetY
) implements CustomPacketPayload {
    public static final Type<MobMorphSyncPayload> TYPE = new Type<>(BioSpliceRegistries.id("mob_morph_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MobMorphSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeVarInt(val.entityId);
                buf.writeBlockPos(val.podPos);
                buf.writeUtf(val.phaseName);
                buf.writeUtf(val.targetMobId);
                buf.writeUtf(val.targetVariant);
                buf.writeBoolean(val.targetBaby);
                buf.writeVarInt(val.elapsedTicks);
                buf.writeVarInt(val.totalTicks);
                buf.writeDouble(val.helmetY);
            },
            buf -> new MobMorphSyncPayload(
                    buf.readVarInt(),
                    buf.readBlockPos(),
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readBoolean(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readDouble()
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

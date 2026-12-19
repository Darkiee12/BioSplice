package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record MorphSyncPayload(
        String phaseName,
        String sourceMobId,
        String sourceName,
        String mobId,
        String targetName,
        String targetSkinUuid,
        String targetVariant,
        boolean targetBaby,
        int purity,
        int elapsedTicks,
        int totalTicks,
        float stability,
        boolean imperfect,
        double chamberX,
        double chamberY,
        double chamberZ,
        double helmetY
) implements CustomPacketPayload {
    public static final Type<MorphSyncPayload> TYPE = new Type<>(BioSpliceRegistries.id("morph_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MorphSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeUtf(val.phaseName);
                buf.writeUtf(val.sourceMobId);
                buf.writeUtf(val.sourceName);
                buf.writeUtf(val.mobId);
                buf.writeUtf(val.targetName);
                buf.writeUtf(val.targetSkinUuid);
                buf.writeUtf(val.targetVariant);
                buf.writeBoolean(val.targetBaby);
                buf.writeVarInt(val.purity);
                buf.writeVarInt(val.elapsedTicks);
                buf.writeVarInt(val.totalTicks);
                buf.writeFloat(val.stability);
                buf.writeBoolean(val.imperfect);
                buf.writeDouble(val.chamberX);
                buf.writeDouble(val.chamberY);
                buf.writeDouble(val.chamberZ);
                buf.writeDouble(val.helmetY);
            },
            buf -> new MorphSyncPayload(
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readBoolean(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readFloat(),
                    buf.readBoolean(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble()
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

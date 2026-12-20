package dev.biosplice.network;

import dev.biosplice.morph.MorphPhase;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record MobMorphSyncPayload(
        int entityId,
        BlockPos podPos,
        MorphPhase phase,
        String targetMobId,
        String targetVariant,
        boolean targetBaby,
        int elapsedTicks,
        int totalTicks,
        double helmetY
) implements CustomPacketPayload {
    public MobMorphSyncPayload {
        phase = phase == null ? MorphPhase.IDLE : phase;
        targetMobId = targetMobId == null ? "" : targetMobId;
        targetVariant = targetVariant == null ? "" : targetVariant;
    }

    public static final Type<MobMorphSyncPayload> TYPE = new Type<>(BioSpliceRegistries.id("mob_morph_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MobMorphSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeVarInt(val.entityId);
                buf.writeBlockPos(val.podPos);
                MorphPhase.STREAM_CODEC.encode(buf, val.phase);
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
                    MorphPhase.STREAM_CODEC.decode(buf),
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

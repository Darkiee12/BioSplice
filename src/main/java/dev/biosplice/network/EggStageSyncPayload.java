package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jspecify.annotations.NullMarked;

@NullMarked
public record EggStageSyncPayload(
        boolean active,
        int phaseOrdinal,
        String speciesId,
        BlockPos eggPos,
        int phaseTicks,
        int phaseDuration,
        int crackPercent,
        int crackStage,
        int strainPercent,
        boolean overheated,
        int exertionPulse
) implements CustomPacketPayload {
    public static final Type<EggStageSyncPayload> TYPE = new Type<>(BioSpliceRegistries.id("egg_stage_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, EggStageSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeBoolean(val.active);
                buf.writeVarInt(val.phaseOrdinal);
                buf.writeUtf(val.speciesId, 128);
                buf.writeBlockPos(val.eggPos);
                buf.writeVarInt(val.phaseTicks);
                buf.writeVarInt(val.phaseDuration);
                buf.writeVarInt(val.crackPercent);
                buf.writeVarInt(val.crackStage);
                buf.writeVarInt(val.strainPercent);
                buf.writeBoolean(val.overheated);
                buf.writeVarInt(val.exertionPulse);
            },
            buf -> new EggStageSyncPayload(
                    buf.readBoolean(),
                    buf.readVarInt(),
                    buf.readUtf(128),
                    buf.readBlockPos(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readBoolean(),
                    buf.readVarInt()
            )
    );

    public static EggStageSyncPayload inactive() {
        return new EggStageSyncPayload(false, 0, "", BlockPos.ZERO, 0, 1, 0, 0, 0, false, 0);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package dev.biosplice.network;

import dev.biosplice.morph.MorphPhase;
import dev.biosplice.morph.StageProgresses;
import dev.biosplice.morph.TransformStage;
import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.type.Purity;
import dev.biosplice.type.UnitInterval;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record MorphSyncPayload(
        int entityId,
        MorphPhase phase,
        String sourceMobId,
        String sourceName,
        String mobId,
        String targetName,
        String targetSkinUuid,
        String targetVariant,
        boolean targetBaby,
        Purity purity,
        int elapsedTicks,
        int totalTicks,
        UnitInterval stability,
        boolean imperfect,
        double chamberX,
        double chamberY,
        double chamberZ,
        double helmetY,
        TransformStage stage,
        StageProgresses progresses
) implements CustomPacketPayload {
    public MorphSyncPayload {
        phase = phase == null ? MorphPhase.IDLE : phase;
        sourceMobId = sourceMobId == null ? "" : sourceMobId;
        sourceName = sourceName == null ? "" : sourceName;
        mobId = mobId == null ? "" : mobId;
        targetName = targetName == null ? "" : targetName;
        targetSkinUuid = targetSkinUuid == null ? "" : targetSkinUuid;
        targetVariant = targetVariant == null ? "" : targetVariant;
        purity = purity == null ? Purity.ZERO : purity;
        stability = stability == null ? UnitInterval.ZERO : stability;
        stage = stage == null ? TransformStage.IDLE : stage;
        progresses = progresses == null ? StageProgresses.ZERO : progresses;
    }

    public static final Type<MorphSyncPayload> TYPE = new Type<>(BioSpliceRegistries.id("morph_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MorphSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeVarInt(val.entityId);
                MorphPhase.STREAM_CODEC.encode(buf, val.phase);
                buf.writeUtf(val.sourceMobId);
                buf.writeUtf(val.sourceName);
                buf.writeUtf(val.mobId);
                buf.writeUtf(val.targetName);
                buf.writeUtf(val.targetSkinUuid);
                buf.writeUtf(val.targetVariant);
                buf.writeBoolean(val.targetBaby);
                Purity.STREAM_CODEC.encode(buf, val.purity);
                buf.writeVarInt(val.elapsedTicks);
                buf.writeVarInt(val.totalTicks);
                UnitInterval.STREAM_CODEC.encode(buf, val.stability);
                buf.writeBoolean(val.imperfect);
                buf.writeDouble(val.chamberX);
                buf.writeDouble(val.chamberY);
                buf.writeDouble(val.chamberZ);
                buf.writeDouble(val.helmetY);
                TransformStage.STREAM_CODEC.encode(buf, val.stage);
                StageProgresses.STREAM_CODEC.encode(buf, val.progresses);
            },
            buf -> new MorphSyncPayload(
                    buf.readVarInt(),
                    MorphPhase.STREAM_CODEC.decode(buf),
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readUtf(),
                    buf.readBoolean(),
                    Purity.STREAM_CODEC.decode(buf),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    UnitInterval.STREAM_CODEC.decode(buf),
                    buf.readBoolean(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    buf.readDouble(),
                    TransformStage.STREAM_CODEC.decode(buf),
                    StageProgresses.STREAM_CODEC.decode(buf)
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

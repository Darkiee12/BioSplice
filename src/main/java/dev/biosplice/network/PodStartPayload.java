package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.type.SubjectName;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record PodStartPayload(BlockPos pos, SubjectName subjectName, boolean eggStageMode) implements CustomPacketPayload {
    public PodStartPayload(BlockPos pos) {
        this(pos, SubjectName.DEFAULT, false);
    }

    public PodStartPayload(BlockPos pos, SubjectName subjectName) {
        this(pos, subjectName, false);
    }

    public static final Type<PodStartPayload> TYPE = new Type<>(BioSpliceRegistries.id("pod_start"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PodStartPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeBlockPos(val.pos);
                SubjectName.STREAM_CODEC.encode(buf, val.subjectName);
                buf.writeBoolean(val.eggStageMode);
            },
            buf -> new PodStartPayload(buf.readBlockPos(), SubjectName.STREAM_CODEC.decode(buf), buf.readBoolean())
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

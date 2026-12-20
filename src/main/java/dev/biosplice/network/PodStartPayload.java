package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import dev.biosplice.type.SubjectName;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record PodStartPayload(BlockPos pos, SubjectName subjectName) implements CustomPacketPayload {
    public PodStartPayload {
        subjectName = subjectName == null ? SubjectName.DEFAULT : subjectName;
    }

    public PodStartPayload(BlockPos pos) {
        this(pos, SubjectName.DEFAULT);
    }

    public static final Type<PodStartPayload> TYPE = new Type<>(BioSpliceRegistries.id("pod_start"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PodStartPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeBlockPos(val.pos);
                SubjectName.STREAM_CODEC.encode(buf, val.subjectName);
            },
            buf -> new PodStartPayload(buf.readBlockPos(), SubjectName.STREAM_CODEC.decode(buf))
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

package dev.biosplice.network;

import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Optional;

public record CreativePodSelectPayload(
        BlockPos pos,
        Optional<DnaVialComponent> source,
        Optional<DnaVialComponent> target
) implements CustomPacketPayload {
    public CreativePodSelectPayload {
        source = source == null ? Optional.empty() : source;
        target = target == null ? Optional.empty() : target;
    }

    public static final Type<CreativePodSelectPayload> TYPE = new Type<>(BioSpliceRegistries.id("creative_pod_select"));

    public static final StreamCodec<RegistryFriendlyByteBuf, CreativePodSelectPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeBlockPos(val.pos);
                buf.writeBoolean(val.source.isPresent());
                val.source.ifPresent(s -> DnaVialComponent.STREAM_CODEC.encode(buf, s));
                buf.writeBoolean(val.target.isPresent());
                val.target.ifPresent(t -> DnaVialComponent.STREAM_CODEC.encode(buf, t));
            },
            buf -> {
                BlockPos p = buf.readBlockPos();
                Optional<DnaVialComponent> src = buf.readBoolean()
                        ? Optional.of(DnaVialComponent.STREAM_CODEC.decode(buf))
                        : Optional.empty();
                Optional<DnaVialComponent> dst = buf.readBoolean()
                        ? Optional.of(DnaVialComponent.STREAM_CODEC.decode(buf))
                        : Optional.empty();
                return new CreativePodSelectPayload(p, src, dst);
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

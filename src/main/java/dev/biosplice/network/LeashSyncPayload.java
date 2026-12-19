package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

public record LeashSyncPayload(List<LeashLink> links) implements CustomPacketPayload {
    public record LeashLink(
            int leashedEntityId,
            int holderEntityId,
            boolean fenceAnchored,
            double anchorX,
            double anchorY,
            double anchorZ
    ) {}

    public static final Type<LeashSyncPayload> TYPE = new Type<>(BioSpliceRegistries.id("leash_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LeashSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeVarInt(val.links.size());
                for (LeashLink link : val.links) {
                    buf.writeVarInt(link.leashedEntityId());
                    buf.writeVarInt(link.holderEntityId());
                    buf.writeBoolean(link.fenceAnchored());
                    buf.writeDouble(link.anchorX());
                    buf.writeDouble(link.anchorY());
                    buf.writeDouble(link.anchorZ());
                }
            },
            buf -> {
                int count = buf.readVarInt();
                List<LeashLink> list = new ArrayList<>(Math.max(0, Math.min(count, 256)));
                for (int i = 0; i < count; i++) {
                    list.add(new LeashLink(
                            buf.readVarInt(),
                            buf.readVarInt(),
                            buf.readBoolean(),
                            buf.readDouble(),
                            buf.readDouble(),
                            buf.readDouble()
                    ));
                }
                return new LeashSyncPayload(list);
            }
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

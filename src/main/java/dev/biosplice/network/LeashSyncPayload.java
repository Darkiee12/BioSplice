package dev.biosplice.network;

import dev.biosplice.BioSpliceMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public record LeashSyncPayload(List<LeashLink> links) implements CustomPacketPayload {
    public static final int MAX_LINKS = 256;

    public record LeashLink(
            int leashedEntityId,
            int holderEntityId,
            boolean fenceAnchored,
            double anchorX,
            double anchorY,
            double anchorZ
    ) {
        public LeashLink {
            anchorX = Double.isFinite(anchorX) ? anchorX : 0.0;
            anchorY = Double.isFinite(anchorY) ? anchorY : 0.0;
            anchorZ = Double.isFinite(anchorZ) ? anchorZ : 0.0;
        }
    }

    public static final Type<LeashSyncPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "leash_sync"));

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
                if (count < 0 || count > MAX_LINKS) {
                    throw new IllegalArgumentException("Invalid LeashSyncPayload link count: " + count);
                }
                List<LeashLink> list = new ArrayList<>(count);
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

    public LeashSyncPayload {
        Objects.requireNonNull(links, "links");
        if (links.size() > MAX_LINKS) {
            throw new IllegalArgumentException("LeashSyncPayload exceeds MAX_LINKS: " + links.size());
        }
        links = List.copyOf(links);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

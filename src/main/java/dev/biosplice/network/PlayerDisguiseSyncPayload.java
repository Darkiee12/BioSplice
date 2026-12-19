package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

public record PlayerDisguiseSyncPayload(
        UUID playerUuid,
        boolean active,
        String displayName,
        String skinUrl,
        boolean slim,
        boolean overrideName
) implements CustomPacketPayload {
    public static final Type<PlayerDisguiseSyncPayload> TYPE = new Type<>(BioSpliceRegistries.id("player_disguise_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PlayerDisguiseSyncPayload> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                buf.writeUUID(val.playerUuid);
                buf.writeBoolean(val.active);
                buf.writeUtf(val.displayName);
                buf.writeUtf(val.skinUrl, 1024);
                buf.writeBoolean(val.slim);
                buf.writeBoolean(val.overrideName);
            },
            buf -> new PlayerDisguiseSyncPayload(
                    buf.readUUID(),
                    buf.readBoolean(),
                    buf.readUtf(),
                    buf.readUtf(1024),
                    buf.readBoolean(),
                    buf.readBoolean()
            )
    );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

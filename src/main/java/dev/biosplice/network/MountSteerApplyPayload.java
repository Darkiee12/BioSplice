package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record MountSteerApplyPayload(
        float forward,
        float strafe,
        float yaw,
        boolean jumping,
        boolean active
) implements CustomPacketPayload {
    public static final Type<MountSteerApplyPayload> TYPE =
            new Type<>(BioSpliceRegistries.id("mount_steer_apply"));

    public static final StreamCodec<FriendlyByteBuf, MountSteerApplyPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, p) -> {
                        buf.writeFloat(p.forward);
                        buf.writeFloat(p.strafe);
                        buf.writeFloat(p.yaw);
                        buf.writeBoolean(p.jumping);
                        buf.writeBoolean(p.active);
                    },
                    buf -> new MountSteerApplyPayload(
                            buf.readFloat(),
                            buf.readFloat(),
                            buf.readFloat(),
                            buf.readBoolean(),
                            buf.readBoolean()
                    )
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

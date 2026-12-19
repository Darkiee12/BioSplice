package dev.biosplice.network;

import dev.biosplice.registry.BioSpliceRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record MountSteerInputPayload(
        float forward,
        float strafe,
        float yaw,
        boolean jumping
) implements CustomPacketPayload {
    public static final Type<MountSteerInputPayload> TYPE =
            new Type<>(BioSpliceRegistries.id("mount_steer_input"));

    public static final StreamCodec<FriendlyByteBuf, MountSteerInputPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, p) -> {
                        buf.writeFloat(p.forward);
                        buf.writeFloat(p.strafe);
                        buf.writeFloat(p.yaw);
                        buf.writeBoolean(p.jumping);
                    },
                    buf -> new MountSteerInputPayload(
                            buf.readFloat(),
                            buf.readFloat(),
                            buf.readFloat(),
                            buf.readBoolean()
                    )
            );

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

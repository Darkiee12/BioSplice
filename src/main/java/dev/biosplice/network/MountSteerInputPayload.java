package dev.biosplice.network;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.type.SignedUnit;
import dev.biosplice.type.YawDegrees;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Objects;

public record MountSteerInputPayload(
        SignedUnit forward,
        SignedUnit strafe,
        YawDegrees yaw,
        boolean jumping
) implements CustomPacketPayload {
    public static final Type<MountSteerInputPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "mount_steer_input"));

    public static final StreamCodec<FriendlyByteBuf, MountSteerInputPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, p) -> {
                        SignedUnit.STREAM_CODEC.encode(buf, p.forward);
                        SignedUnit.STREAM_CODEC.encode(buf, p.strafe);
                        YawDegrees.STREAM_CODEC.encode(buf, p.yaw);
                        buf.writeBoolean(p.jumping);
                    },
                    buf -> new MountSteerInputPayload(
                            SignedUnit.STREAM_CODEC.decode(buf),
                            SignedUnit.STREAM_CODEC.decode(buf),
                            YawDegrees.STREAM_CODEC.decode(buf),
                            buf.readBoolean()
                    )
            );

    public MountSteerInputPayload {
        Objects.requireNonNull(forward, "forward");
        Objects.requireNonNull(strafe, "strafe");
        Objects.requireNonNull(yaw, "yaw");
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

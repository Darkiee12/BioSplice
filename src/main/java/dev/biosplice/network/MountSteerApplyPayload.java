package dev.biosplice.network;

import dev.biosplice.BioSpliceMod;
import dev.biosplice.type.SignedUnit;
import dev.biosplice.type.YawDegrees;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Objects;

public record MountSteerApplyPayload(
        SignedUnit forward,
        SignedUnit strafe,
        YawDegrees yaw,
        boolean jumping,
        boolean active
) implements CustomPacketPayload {
    public static final MountSteerApplyPayload INACTIVE = new MountSteerApplyPayload(
            SignedUnit.ZERO, SignedUnit.ZERO, YawDegrees.ZERO, false, false
    );

    public static final Type<MountSteerApplyPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(BioSpliceMod.MOD_ID, "mount_steer_apply"));

    public static final StreamCodec<FriendlyByteBuf, MountSteerApplyPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buf, p) -> {
                        SignedUnit.STREAM_CODEC.encode(buf, p.forward);
                        SignedUnit.STREAM_CODEC.encode(buf, p.strafe);
                        YawDegrees.STREAM_CODEC.encode(buf, p.yaw);
                        buf.writeBoolean(p.jumping);
                        buf.writeBoolean(p.active);
                    },
                    buf -> new MountSteerApplyPayload(
                            SignedUnit.STREAM_CODEC.decode(buf),
                            SignedUnit.STREAM_CODEC.decode(buf),
                            YawDegrees.STREAM_CODEC.decode(buf),
                            buf.readBoolean(),
                            buf.readBoolean()
                    )
            );

    public MountSteerApplyPayload {
        Objects.requireNonNull(forward, "forward");
        Objects.requireNonNull(strafe, "strafe");
        Objects.requireNonNull(yaw, "yaw");
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}

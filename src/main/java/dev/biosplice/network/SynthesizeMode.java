package dev.biosplice.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public enum SynthesizeMode {
    MOJANG(0),
    URL(1),
    LOCAL(2),
    AVATAR(3);

    public static final StreamCodec<ByteBuf, SynthesizeMode> STREAM_CODEC = ByteBufCodecs.VAR_INT.map(
            SynthesizeMode::fromWireId,
            SynthesizeMode::wireId
    );

    private final int wireId;

    SynthesizeMode(int wireId) {
        this.wireId = wireId;
    }

    public int wireId() {
        return wireId;
    }

    public static SynthesizeMode fromWireId(int id) {
        for (SynthesizeMode mode : values()) {
            if (mode.wireId == id) {
                return mode;
            }
        }
        throw new IllegalArgumentException("Invalid SynthesizeMode wireId: " + id);
    }
}

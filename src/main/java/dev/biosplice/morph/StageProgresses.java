package dev.biosplice.morph;

import dev.biosplice.type.UnitInterval;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;

public record StageProgresses(
        UnitInterval scale,
        UnitInterval limbs,
        UnitInterval torso,
        UnitInterval bodyFeatures,
        UnitInterval head,
        UnitInterval headFeatures,
        UnitInterval overall
) {
    public StageProgresses(
            UnitInterval scale,
            UnitInterval limbs,
            UnitInterval torso,
            UnitInterval head,
            UnitInterval overall
    ) {
        this(scale, limbs, torso, torso, head, head, overall);
    }

    public static final StageProgresses ZERO = new StageProgresses(
            UnitInterval.ZERO,
            UnitInterval.ZERO,
            UnitInterval.ZERO,
            UnitInterval.ZERO,
            UnitInterval.ZERO,
            UnitInterval.ZERO,
            UnitInterval.ZERO
    );

    public static final StreamCodec<ByteBuf, StageProgresses> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> {
                UnitInterval.STREAM_CODEC.encode(buf, val.scale);
                UnitInterval.STREAM_CODEC.encode(buf, val.limbs);
                UnitInterval.STREAM_CODEC.encode(buf, val.torso);
                UnitInterval.STREAM_CODEC.encode(buf, val.bodyFeatures);
                UnitInterval.STREAM_CODEC.encode(buf, val.head);
                UnitInterval.STREAM_CODEC.encode(buf, val.headFeatures);
                UnitInterval.STREAM_CODEC.encode(buf, val.overall);
            },
            buf -> new StageProgresses(
                    UnitInterval.STREAM_CODEC.decode(buf),
                    UnitInterval.STREAM_CODEC.decode(buf),
                    UnitInterval.STREAM_CODEC.decode(buf),
                    UnitInterval.STREAM_CODEC.decode(buf),
                    UnitInterval.STREAM_CODEC.decode(buf),
                    UnitInterval.STREAM_CODEC.decode(buf),
                    UnitInterval.STREAM_CODEC.decode(buf)
            )
    );

    public static StageProgresses ofClamped(float scale, float limbs, float torso, float head, float overall) {
        return ofClamped(scale, limbs, torso, torso, head, head, overall);
    }

    public static StageProgresses ofClamped(
            float scale,
            float limbs,
            float torso,
            float bodyFeatures,
            float head,
            float headFeatures,
            float overall
    ) {
        return new StageProgresses(
                UnitInterval.ofClamped(scale),
                UnitInterval.ofClamped(limbs),
                UnitInterval.ofClamped(torso),
                UnitInterval.ofClamped(bodyFeatures),
                UnitInterval.ofClamped(head),
                UnitInterval.ofClamped(headFeatures),
                UnitInterval.ofClamped(overall)
        );
    }
}

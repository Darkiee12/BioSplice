package dev.biosplice.morph;

import dev.biosplice.type.UnitInterval;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;

public record StageProgresses(
        UnitInterval scale,
        UnitInterval limbs,
        UnitInterval torso,
        UnitInterval head,
        UnitInterval overall
) {
    public static final StageProgresses ZERO = new StageProgresses(
            UnitInterval.ZERO,
            UnitInterval.ZERO,
            UnitInterval.ZERO,
            UnitInterval.ZERO,
            UnitInterval.ZERO
    );

    public static final StreamCodec<ByteBuf, StageProgresses> STREAM_CODEC = StreamCodec.composite(
            UnitInterval.STREAM_CODEC, StageProgresses::scale,
            UnitInterval.STREAM_CODEC, StageProgresses::limbs,
            UnitInterval.STREAM_CODEC, StageProgresses::torso,
            UnitInterval.STREAM_CODEC, StageProgresses::head,
            UnitInterval.STREAM_CODEC, StageProgresses::overall,
            StageProgresses::new
    );

    public static StageProgresses ofClamped(float scale, float limbs, float torso, float head, float overall) {
        return new StageProgresses(
                UnitInterval.ofClamped(scale),
                UnitInterval.ofClamped(limbs),
                UnitInterval.ofClamped(torso),
                UnitInterval.ofClamped(head),
                UnitInterval.ofClamped(overall)
        );
    }
}

package dev.biosplice.domain.trait;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.Objects;

public record AnatomySculpt(
        float headScale,
        float torsoScale,
        float armScale,
        float legScale,
        float spineScale,
        SpinePosture posture
) {
    public static final AnatomySculpt DEFAULT = new AnatomySculpt(1.0f, 1.0f, 1.0f, 1.0f, 1.0f, SpinePosture.UPRIGHT);

    public static final Codec<AnatomySculpt> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.FLOAT.optionalFieldOf("head_scale", 1.0f).forGetter(AnatomySculpt::headScale),
            Codec.FLOAT.optionalFieldOf("torso_scale", 1.0f).forGetter(AnatomySculpt::torsoScale),
            Codec.FLOAT.optionalFieldOf("arm_scale", 1.0f).forGetter(AnatomySculpt::armScale),
            Codec.FLOAT.optionalFieldOf("leg_scale", 1.0f).forGetter(AnatomySculpt::legScale),
            Codec.FLOAT.optionalFieldOf("spine_scale", 1.0f).forGetter(AnatomySculpt::spineScale),
            SpinePosture.CODEC.optionalFieldOf("posture", SpinePosture.UPRIGHT).forGetter(AnatomySculpt::posture)
    ).apply(instance, AnatomySculpt::new));

    public static final StreamCodec<ByteBuf, AnatomySculpt> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, AnatomySculpt::headScale,
            ByteBufCodecs.FLOAT, AnatomySculpt::torsoScale,
            ByteBufCodecs.FLOAT, AnatomySculpt::armScale,
            ByteBufCodecs.FLOAT, AnatomySculpt::legScale,
            ByteBufCodecs.FLOAT, AnatomySculpt::spineScale,
            SpinePosture.STREAM_CODEC, AnatomySculpt::posture,
            AnatomySculpt::new
    );

    public AnatomySculpt {
        headScale = clamp(headScale, 0.65f, 1.45f);
        torsoScale = clamp(torsoScale, 0.75f, 1.35f);
        armScale = clamp(armScale, 0.70f, 1.35f);
        legScale = clamp(legScale, 0.70f, 1.35f);
        spineScale = clamp(spineScale, 0.80f, 1.25f);
        posture = Objects.requireNonNull(posture, "posture");
    }

    private static float clamp(float value, float min, float max) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            return 1.0f;
        }
        return Math.max(min, Math.min(max, value));
    }
}

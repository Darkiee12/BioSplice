package dev.biosplice.morph;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import org.jspecify.annotations.NullMarked;

@NullMarked
public enum TransformStage {
    IDLE(0, "Idle"),
    LOCKING(1, "Engaging Restraints"),
    SCALE(2, "Resizing Subject"),
    LIMBS(3, "Infusing Limbs"),
    TORSO(4, "Infusing Torso"),
    BODY_FEATURES(5, "Developing Body Features"),
    HEAD(6, "Remapping Head"),
    HEAD_FEATURES(7, "Developing Head Features"),
    FINALIZE(8, "Stabilizing");

    public static final StreamCodec<ByteBuf, TransformStage> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(TransformStage::fromWireId, TransformStage::wireId);

    private final int wireId;
    private final String displayLabel;

    TransformStage(int wireId, String displayLabel) {
        this.wireId = wireId;
        this.displayLabel = displayLabel;
    }

    public int wireId() {
        return wireId;
    }

    public String displayLabel() {
        return displayLabel;
    }

    public String formatDisplayLabel(String subjectName, float targetScaleRatio) {
        if (this == SCALE) {
            return LabMonitorTelemetry.formatScaleStatus(subjectName, targetScaleRatio);
        }
        return displayLabel;
    }

    public static TransformStage fromWireId(int id) {
        return switch (id) {
            case 0 -> IDLE;
            case 1 -> LOCKING;
            case 2 -> SCALE;
            case 3 -> LIMBS;
            case 4 -> TORSO;
            case 5 -> BODY_FEATURES;
            case 6 -> HEAD;
            case 7 -> HEAD_FEATURES;
            case 8 -> FINALIZE;
            default -> IDLE;
        };
    }

    public static TransformStage parseOrIdle(String name) {
        if (name.isEmpty()) {
            return IDLE;
        }
        try {
            return TransformStage.valueOf(name);
        } catch (IllegalArgumentException ignored) {
            return IDLE;
        }
    }
}

package dev.biosplice.client.trait;

import dev.biosplice.block.GeneSculptorBlockEntity;
import dev.biosplice.config.BioSpliceConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.NullMarked;

import java.util.UUID;

@NullMarked
public final class HeadShakeController {
    public record ShakeOffsets(float yaw, float pitch, float roll) {
        public static final ShakeOffsets ZERO = new ShakeOffsets(0.0f, 0.0f, 0.0f);

        public boolean isZero() {
            return yaw == 0.0f && pitch == 0.0f && roll == 0.0f;
        }
    }

    private HeadShakeController() {}

    public static float bellCurveEnvelope(float s) {
        float clamped = Math.max(0.0f, Math.min(1.0f, s));
        double sin = Math.sin(Math.PI * clamped);
        return (float) (sin * sin);
    }

    public static ShakeOffsets sampleThirdPersonRadians(Level level, UUID subjectId, float partialTick) {
        float intensity = (float) BioSpliceConfig.get().headShakeIntensity;
        if (intensity <= 0.001f) {
            return ShakeOffsets.ZERO;
        }
        GeneSculptorBlockEntity bay = findTrainingBayForSubject(level, subjectId);
        if (bay == null) {
            return ShakeOffsets.ZERO;
        }
        float s = bay.injectionShakeProgress01();
        if (s <= 0.001f) {
            return ShakeOffsets.ZERO;
        }
        float env = bellCurveEnvelope(s) * intensity;
        double t = bay.elapsedTicks() + partialTick;
        float yawDeg = (float) (Math.sin(t * 2.15) * 0.65 + Math.sin(t * 4.70) * 0.35) * 18.0f * env;
        float pitchDeg = (float) (Math.cos(t * 2.85) * 0.60 + Math.sin(t * 5.30) * 0.40) * 11.0f * env;
        float rollDeg = (float) (Math.sin(t * 3.40) * 0.70 + Math.cos(t * 6.10) * 0.30) * 14.0f * env;
        return new ShakeOffsets(
                (float) Math.toRadians(yawDeg),
                (float) Math.toRadians(pitchDeg),
                (float) Math.toRadians(rollDeg)
        );
    }

    public static ShakeOffsets sampleFirstPersonDegrees(Level level, UUID subjectId, float partialTick) {
        float intensity = (float) BioSpliceConfig.get().headShakeIntensity;
        if (intensity <= 0.001f) {
            return ShakeOffsets.ZERO;
        }
        GeneSculptorBlockEntity bay = findTrainingBayForSubject(level, subjectId);
        if (bay == null) {
            return ShakeOffsets.ZERO;
        }
        float s = bay.injectionShakeProgress01();
        if (s <= 0.001f) {
            return ShakeOffsets.ZERO;
        }
        float env = bellCurveEnvelope(s) * intensity;
        double t = bay.elapsedTicks() + partialTick;
        float yawDeg = (float) (Math.sin(t * 2.15) * 0.65 + Math.sin(t * 4.70) * 0.35) * 4.5f * env;
        float pitchDeg = (float) (Math.cos(t * 2.85) * 0.60 + Math.sin(t * 5.30) * 0.40) * 3.0f * env;
        float rollDeg = (float) (Math.sin(t * 3.40) * 0.70 + Math.cos(t * 6.10) * 0.30) * 5.5f * env;
        return new ShakeOffsets(yawDeg, pitchDeg, rollDeg);
    }

    private static @org.jspecify.annotations.Nullable GeneSculptorBlockEntity findTrainingBayForSubject(Level level, UUID subjectId) {
        for (BlockPos pos : GeneSculptorBlockEntity.activeTraitBays()) {
            if (!level.isLoaded(pos)) continue;
            if (level.getBlockEntity(pos) instanceof GeneSculptorBlockEntity bay
                    && subjectId.equals(bay.activeSubjectId())
                    && bay.injectionShakeProgress01() > 0.001f) {
                return bay;
            }
        }
        return null;
    }
}

package dev.biosplice.domain.trait;

import dev.biosplice.morph.RestraintRigKinematics;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class SubjectAnchorMath {
    private static final float MODEL_SCALE = 0.9375f;
    private static final float MODEL_ORIGIN_Y = 1.501f;
    private static final float NECK_WORLD_Y = MODEL_ORIGIN_Y * MODEL_SCALE;
    private static final float HEAD_HALF_HEIGHT = 0.25f * MODEL_SCALE;
    private static final float HORIZONTAL_TILT_DEG = -84.0f;
    private static final float HEAD_COUNTER_TILT_DEG = 80.0f;
    private static final float PIVOT_OFFSET_Y = 0.72f;
    private static final float LOWER_OFFSET_Y = 1.056f;

    public record HeadAnchor(float x, float y, float z) {}

    public record LimbPoseAngles(
            float rightArmX,
            float rightArmZ,
            float leftArmX,
            float leftArmZ,
            float rightLegX,
            float rightLegZ,
            float leftLegX,
            float leftLegZ
    ) {}

    public record LimbAnchors(
            float upperX,
            float upperY,
            float upperZ,
            float lowerX,
            float lowerY,
            float lowerZ,
            RestraintRigKinematics.CuffOrientation rightUpperOrientation,
            RestraintRigKinematics.CuffOrientation leftUpperOrientation,
            RestraintRigKinematics.CuffOrientation rightLowerOrientation,
            RestraintRigKinematics.CuffOrientation leftLowerOrientation
    ) {}

    private SubjectAnchorMath() {}

    public static HeadAnchor resolveHeadAnchor(float spineTilt, float entityScale) {
        float q = clamp01(spineTilt);
        float scale = clampScale(entityScale);
        if (q <= 0.005f) {
            float worldY = (NECK_WORLD_Y + HEAD_HALF_HEIGHT) * scale;
            return new HeadAnchor(0.0f, MODEL_ORIGIN_Y - worldY / MODEL_SCALE, 0.0f);
        }
        float bodyRad = (float) Math.toRadians(HORIZONTAL_TILT_DEG * q);
        float neckLocalY = (NECK_WORLD_Y - LOWER_OFFSET_Y * q) * scale;
        float neckWorldY = neckLocalY * (float) Math.cos(bodyRad) + PIVOT_OFFSET_Y * q * scale;
        float neckWorldZ = neckLocalY * (float) Math.sin(bodyRad);
        float netHeadRad = (float) Math.toRadians((HORIZONTAL_TILT_DEG + HEAD_COUNTER_TILT_DEG) * q);
        float headWorldY = neckWorldY + HEAD_HALF_HEIGHT * scale * (float) Math.cos(netHeadRad);
        float headWorldZ = neckWorldZ + HEAD_HALF_HEIGHT * scale * (float) Math.sin(netHeadRad);
        return new HeadAnchor(0.0f, MODEL_ORIGIN_Y - headWorldY / MODEL_SCALE, headWorldZ / MODEL_SCALE);
    }

    public static HeadAnchor resolveFirstPersonHeadAnchor(float eyeHeight) {
        float safeEye = Math.max(0.25f, eyeHeight);
        return new HeadAnchor(0.0f, MODEL_ORIGIN_Y - safeEye / MODEL_SCALE, 0.0f);
    }

    public static LimbPoseAngles resolveLimbPoseAngles(float spineTilt, float armProgress) {
        float q = clamp01(spineTilt);
        float p = clamp01(armProgress);
        float upright = 1.0f - q;
        float armX = (-0.22f * p) * upright + (-1.45f) * q;
        float rightArmZ = 1.48f * p * upright;
        float leftArmZ = -1.48f * p * upright;
        float legX = (0.12f * p) * upright + (-1.45f) * q;
        float rightLegZ = 0.18f * p * upright;
        float leftLegZ = -0.18f * p * upright;
        return new LimbPoseAngles(armX, rightArmZ, armX, leftArmZ, legX, rightLegZ, legX, leftLegZ);
    }

    public static LimbAnchors resolveLimbAnchors(float spineTilt) {
        return resolveLimbAnchors(spineTilt, 1.0f);
    }

    public static LimbAnchors resolveLimbAnchors(float spineTilt, float armProgress) {
        float q = clamp01(spineTilt);
        float uX = 0.80f * (1.0f - q) + 0.36f * q;
        float uY = 0.12f * (1.0f - q) + 0.19f * q;
        float uZ = -0.11f * (1.0f - q) + (-0.52f) * q;
        float lX = 0.22f * (1.0f - q) + 0.24f * q;
        float lY = 1.30f * (1.0f - q) + 0.81f * q;
        float lZ = 0.07f * (1.0f - q) + (-0.52f) * q;
        LimbPoseAngles angles = resolveLimbPoseAngles(q, armProgress);
        return new LimbAnchors(
                uX, uY, uZ, lX, lY, lZ,
                RestraintRigKinematics.CuffOrientation.fromModelPart(angles.rightArmX(), 0.0f, angles.rightArmZ()),
                RestraintRigKinematics.CuffOrientation.fromModelPart(angles.leftArmX(), 0.0f, angles.leftArmZ()),
                RestraintRigKinematics.CuffOrientation.fromModelPart(angles.rightLegX(), 0.0f, angles.rightLegZ()),
                RestraintRigKinematics.CuffOrientation.fromModelPart(angles.leftLegX(), 0.0f, angles.leftLegZ())
        );
    }

    public static float resolveCeilingModelY(double helmetWorldY, double subjectY) {
        float relHelmet = (float) (helmetWorldY - subjectY);
        float clamped = Math.max(1.2f, Math.min(9.5f, relHelmet));
        return Math.min(-0.95f, MODEL_ORIGIN_Y - (clamped + 0.35f) / MODEL_SCALE);
    }

    public static float clampHorizontalEyeHeight(float baseEyeHeight, float entityScale) {
        return Math.max(0.25f, baseEyeHeight * clampScale(entityScale));
    }

    public static float clamp01(float value) {
        if (Float.isNaN(value)) {
            return 0.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, value));
    }

    private static float clampScale(float scale) {
        if (Float.isNaN(scale) || Float.isInfinite(scale)) {
            return 1.0f;
        }
        return Math.max(0.25f, Math.min(4.0f, scale));
    }
}

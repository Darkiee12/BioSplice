package dev.biosplice.morph;

import java.util.Map;

public sealed interface ArmPoseArchetype permits
        ArmPoseArchetype.HangingVertical,
        ArmPoseArchetype.OutstretchedForward,
        ArmPoseArchetype.CrossedChest,
        ArmPoseArchetype.SplayedOutward {

    HangingVertical HANGING_VERTICAL = new HangingVertical();
    OutstretchedForward OUTSTRETCHED_FORWARD = new OutstretchedForward();
    CrossedChest CROSSED_CHEST = new CrossedChest();

    record HangingVertical() implements ArmPoseArchetype {}

    record OutstretchedForward() implements ArmPoseArchetype {}

    record CrossedChest() implements ArmPoseArchetype {}

    record SplayedOutward(float splayAngleRad) implements ArmPoseArchetype {
        public SplayedOutward {
            if (!Float.isFinite(splayAngleRad) || splayAngleRad <= 0.0f || splayAngleRad > (float) Math.PI) {
                throw new IllegalArgumentException("splayAngleRad must be finite and in (0, PI]: " + splayAngleRad);
            }
        }
    }

    record ArmEulerPose(
            float rightXRot,
            float rightYRot,
            float rightZRot,
            float leftXRot,
            float leftYRot,
            float leftZRot
    ) {
        public ArmEulerPose {
            if (!Float.isFinite(rightXRot) || !Float.isFinite(rightYRot) || !Float.isFinite(rightZRot)
                    || !Float.isFinite(leftXRot) || !Float.isFinite(leftYRot) || !Float.isFinite(leftZRot)) {
                throw new IllegalArgumentException("ArmEulerPose angles must all be finite");
            }
        }
    }

    default ArmEulerPose targetArmPose() {
        return switch (this) {
            case HangingVertical _ -> new ArmEulerPose(0.0f, 0.0f, 0.08f, 0.0f, 0.0f, -0.08f);
            case OutstretchedForward _ -> new ArmEulerPose(-1.52f, 0.0f, 0.06f, -1.52f, 0.0f, -0.06f);
            case CrossedChest _ -> new ArmEulerPose(-0.82f, -0.35f, -0.42f, -0.82f, 0.35f, 0.42f);
            case SplayedOutward(float splay) -> new ArmEulerPose(-0.15f, 0.0f, splay, -0.15f, 0.0f, -splay);
        };
    }

    static ArmPoseArchetype classify(Map<String, MorphProportionMath.PartBounds> armParts) {
        if (armParts.isEmpty()) {
            return HANGING_VERTICAL;
        }
        java.util.List<MorphProportionMath.PartBounds> valid = new java.util.ArrayList<>(armParts.size());
        float sumX = 0.0f;
        float sumY = 0.0f;
        float sumZ = 0.0f;
        for (MorphProportionMath.PartBounds b : armParts.values()) {
            if (!b.isValid()) {
                continue;
            }
            valid.add(b);
            sumX += b.sizeX();
            sumY += b.sizeY();
            sumZ += b.sizeZ();
        }
        int validCount = valid.size();
        if (validCount == 0) {
            return HANGING_VERTICAL;
        }
        if (validCount == 1) {
            MorphProportionMath.PartBounds single = valid.getFirst();
            if (single.minX() < -0.10f
                    && single.maxX() > 0.10f
                    && Math.abs(single.centerX()) < single.sizeX() * 0.20f) {
                return CROSSED_CHEST;
            }
        }
        float avgX = sumX / validCount;
        float avgY = sumY / validCount;
        float avgZ = sumZ / validCount;
        if (avgZ > avgY * 1.15f && avgZ > avgX * 1.15f) {
            return OUTSTRETCHED_FORWARD;
        }
        if (avgX > avgY * 1.10f && avgX >= avgZ) {
            float angle = Math.max(0.25f, Math.min(1.48f, (float) Math.atan2(avgX, Math.max(0.05f, avgY))));
            return new SplayedOutward(angle);
        }
        return HANGING_VERTICAL;
    }
}

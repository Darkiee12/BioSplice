package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;

public final class ClientRenderMath {
    private static final float DEG_TO_RAD = (float) (Math.PI / 180.0);
    private static final Matrix4f SCRATCH_ROT = new Matrix4f();

    private ClientRenderMath() {
    }

    public static void rotateXDeg(PoseStack poseStack, float degrees) {
        poseStack.mulPose(SCRATCH_ROT.rotationX(degrees * DEG_TO_RAD));
    }

    public static void rotateYDeg(PoseStack poseStack, float degrees) {
        poseStack.mulPose(SCRATCH_ROT.rotationY(degrees * DEG_TO_RAD));
    }

    public static void rotateZDeg(PoseStack poseStack, float degrees) {
        poseStack.mulPose(SCRATCH_ROT.rotationZ(degrees * DEG_TO_RAD));
    }

    public static void rotateZYXRad(PoseStack poseStack, float rollRad, float yawRad, float pitchRad) {
        poseStack.mulPose(SCRATCH_ROT.rotationZYX(rollRad, yawRad, pitchRad));
    }
}

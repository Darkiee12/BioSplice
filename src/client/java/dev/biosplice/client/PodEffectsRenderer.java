package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.morph.PodTransformationFxPlan;

public final class PodEffectsRenderer {
    private PodEffectsRenderer() {
    }

    public static void renderPulseArrivalFlash(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float tipX,
            float tipY,
            float tipZ,
            float arrivalFlash,
            int speciesArgb
    ) {
        if (arrivalFlash <= 0.05f) {
            return;
        }
        float r = 0.032f + 0.055f * arrivalFlash;
        int alpha = Math.clamp(Math.round(arrivalFlash * 220.0f), 0, 255);
        int coreCol = (alpha << 24) | (speciesArgb & 0x00FFFFFF);
        int brightCol = (Math.min(255, alpha + 30) << 24) | 0x00E0F2FE;
        BioSpliceMorphLayer.drawBox(pose, vc, tipX - r, tipY - r, tipZ - r, tipX + r, tipY + r, tipZ + r, coreCol);
        float inner = r * 0.55f;
        BioSpliceMorphLayer.drawBox(pose, vc, tipX - inner, tipY - inner, tipZ - inner, tipX + inner, tipY + inner, tipZ + inner, brightCol);
    }

    public static void renderSubdermalCreep(
            PoseStack.Pose pose,
            VertexConsumer vc,
            PodTransformationFxPlan.SubdermalCreepSample sample,
            float ticks
    ) {
        if (sample == null || !sample.active()) {
            return;
        }
        float yFront = 1.45f - sample.leadFront() * 1.40f;
        int col = sample.colorArgb();
        switch (sample.pattern()) {
            case PodTransformationFxPlan.SubdermalPattern.OrganicVeins(int branches) -> {
                for (int i = 0; i < branches; i++) {
                    float baseAngle = (float) (i * (Math.PI * 2.0 / branches) + ticks * 0.03f);
                    float r0 = 0.24f;
                    float x0 = (float) Math.cos(baseAngle) * r0;
                    float z0 = (float) Math.sin(baseAngle) * r0;
                    float y0 = yFront + 0.14f;
                    float midAngle = baseAngle + (float) Math.sin(ticks * 0.14f + i * 1.7f) * 0.35f;
                    float x1 = (float) Math.cos(midAngle) * (r0 + 0.03f);
                    float z1 = (float) Math.sin(midAngle) * (r0 + 0.03f);
                    float y1 = yFront;
                    float forkL = midAngle - 0.38f;
                    float forkR = midAngle + 0.38f;
                    float y2 = yFront - 0.16f;
                    BioSpliceMorphLayer.drawBeam(pose, vc, x0, y0, z0, x1, y1, z1, 0.011f, col);
                    BioSpliceMorphLayer.drawBeam(pose, vc, x1, y1, z1, (float) Math.cos(forkL) * (r0 + 0.02f), y2, (float) Math.sin(forkL) * (r0 + 0.02f), 0.008f, col);
                    BioSpliceMorphLayer.drawBeam(pose, vc, x1, y1, z1, (float) Math.cos(forkR) * (r0 + 0.02f), y2, (float) Math.sin(forkR) * (r0 + 0.02f), 0.008f, col);
                }
            }
            case PodTransformationFxPlan.SubdermalPattern.SyntheticHexGrid(int density) -> {
                int sides = Math.max(6, density);
                float r = 0.27f;
                for (int ring = 0; ring < 2; ring++) {
                    float ry = yFront + (ring == 0 ? 0.06f : -0.10f);
                    for (int i = 0; i < sides; i++) {
                        float a0 = (float) (i * (Math.PI * 2.0 / sides));
                        float a1 = (float) ((i + 1) * (Math.PI * 2.0 / sides));
                        float x0 = (float) Math.cos(a0) * r;
                        float z0 = (float) Math.sin(a0) * r;
                        float x1 = (float) Math.cos(a1) * r;
                        float z1 = (float) Math.sin(a1) * r;
                        BioSpliceMorphLayer.drawBeam(pose, vc, x0, ry, z0, x1, ry, z1, 0.009f, col);
                        if (ring == 0) {
                            BioSpliceMorphLayer.drawBeam(pose, vc, x0, ry, z0, x0, ry - 0.16f, z0, 0.008f, col);
                        }
                    }
                }
            }
        }
    }

    public static void renderElementalReaction(
            PoseStack.Pose pose,
            VertexConsumer vc,
            PodTransformationFxPlan.ElementalReaction reaction,
            float ticks
    ) {
        if (reaction == null || reaction instanceof PodTransformationFxPlan.ElementalReaction.None) {
            return;
        }
        switch (reaction) {
            case PodTransformationFxPlan.ElementalReaction.None() -> {
            }
            case PodTransformationFxPlan.ElementalReaction.FrostCreep(float intensity, int frostArgb) -> {
                float reach = 0.86f;
                float h = 1.60f * intensity;
                int alpha = Math.clamp(Math.round(intensity * 145.0f), 25, 165);
                int col = (alpha << 24) | (frostArgb & 0x00FFFFFF);
                BioSpliceMorphLayer.drawBox(pose, vc, -reach, 1.50f - h, -reach, reach, 1.50f, -reach + 0.025f, col);
                BioSpliceMorphLayer.drawBox(pose, vc, -reach, 1.50f - h, reach - 0.025f, reach, 1.50f, reach, col);
                BioSpliceMorphLayer.drawBox(pose, vc, -reach, 1.50f - h, -reach, -reach + 0.025f, 1.50f, reach, col);
                BioSpliceMorphLayer.drawBox(pose, vc, reach - 0.025f, 1.50f - h, -reach, reach, 1.50f, reach, col);
            }
            case PodTransformationFxPlan.ElementalReaction.HeatEmbers(float intensity, int emberArgb) -> {
                int count = 8;
                for (int i = 0; i < count; i++) {
                    float p = (ticks * 0.045f + i * 0.137f) % 1.0f;
                    float y = 1.45f - p * 1.95f;
                    float a = i * 1.85f + ticks * 0.11f;
                    float r = 0.36f + 0.25f * (float) Math.sin(p * Math.PI);
                    float x = (float) Math.cos(a) * r;
                    float z = (float) Math.sin(a) * r;
                    float s = 0.022f * intensity;
                    BioSpliceMorphLayer.drawBox(pose, vc, x - s, y - s, z - s, x + s, y + s, z + s, emberArgb);
                }
            }
            case PodTransformationFxPlan.ElementalReaction.StaticArcs(float intensity, int arcArgb) -> {
                int bolts = 4;
                for (int i = 0; i < bolts; i++) {
                    float seed = ticks * 0.7f + i * 3.1f;
                    float y0 = 0.20f + (i % 2) * 0.75f;
                    float y1 = y0 + (float) Math.sin(seed) * 0.22f;
                    float x0 = -0.45f;
                    float x1 = 0.45f;
                    float xm = (float) Math.cos(seed * 1.9f) * 0.15f;
                    float ym = (y0 + y1) * 0.5f + (float) Math.sin(seed * 2.7f) * 0.18f;
                    float zm = (float) Math.cos(seed * 2.3f) * 0.24f;
                    float thick = 0.011f + 0.008f * intensity;
                    BioSpliceMorphLayer.drawBeam(pose, vc, x0, y0, 0.0f, xm, ym, zm, thick, arcArgb);
                    BioSpliceMorphLayer.drawBeam(pose, vc, xm, ym, zm, x1, y1, 0.0f, thick, arcArgb);
                }
            }
            case PodTransformationFxPlan.ElementalReaction.EndPortalMotes(float intensity, int moteArgb) -> {
                for (int i = 0; i < 10; i++) {
                    float p = (ticks * 0.03f + i * 0.11f) % 1.0f;
                    float a = i * 2.1f - ticks * 0.16f;
                    float r = (1.0f - p) * 0.78f + 0.12f;
                    float x = (float) Math.cos(a) * r;
                    float z = (float) Math.sin(a) * r;
                    float y = -0.25f + (i % 5) * 0.34f;
                    float s = 0.020f * intensity;
                    BioSpliceMorphLayer.drawBox(pose, vc, x - s, y - s, z - s, x + s, y + s, z + s, moteArgb);
                }
            }
        }
    }

    public static void renderAcousticCalibrationRing(
            PoseStack.Pose pose,
            VertexConsumer vc,
            PodTransformationFxPlan.AcousticCalibrationSample sample,
            float headY,
            int speciesArgb
    ) {
        if (sample == null || !sample.active()) {
            return;
        }
        int alpha = Math.clamp(Math.round(sample.alpha() * 220.0f), 0, 255);
        int primaryCol = (alpha << 24) | (speciesArgb & 0x00FFFFFF);
        int secondaryCol = (Math.max(18, alpha / 2) << 24) | 0x0067E8F9;
        drawHorizontalRing(pose, vc, headY, sample.ringRadius(), 0.016f, primaryCol);
        drawHorizontalRing(pose, vc, headY, sample.secondaryRadius(), 0.011f, secondaryCol);
    }

    public static void renderEmergencyAbortPurge(
            PoseStack.Pose pose,
            VertexConsumer vc,
            PodTransformationFxPlan.EmergencyAbortSample sample,
            float ticks
    ) {
        if (sample == null || !sample.active()) {
            return;
        }
        int redAlpha = Math.clamp(Math.round(sample.alarmFlash() * 115.0f), 16, 130);
        int redCol = (redAlpha << 24) | 0x00EF4444;
        BioSpliceMorphLayer.drawBox(pose, vc, -0.84f, -0.55f, -0.84f, 0.84f, 1.50f, 0.84f, redCol);

        int sparkCol = (Math.clamp(Math.round(sample.cuffSparkIntensity() * 240.0f), 40, 255) << 24) | 0x00FACC15;
        for (int i = 0; i < 6; i++) {
            float a = i * 1.047f + ticks * 0.9f;
            float r0 = 0.28f;
            float r1 = 0.56f + 0.25f * sample.progress();
            float y = 0.25f + (i % 3) * 0.35f;
            BioSpliceMorphLayer.drawBeam(
                    pose, vc,
                    (float) Math.cos(a) * r0, y, (float) Math.sin(a) * r0,
                    (float) Math.cos(a + 0.25f) * r1, y + 0.14f, (float) Math.sin(a + 0.25f) * r1,
                    0.014f,
                    sparkCol
            );
        }
    }

    private static void drawHorizontalRing(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float y,
            float radius,
            float thickness,
            int argb
    ) {
        int segs = 18;
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (i * (Math.PI * 2.0 / segs));
            float a1 = (float) ((i + 1) * (Math.PI * 2.0 / segs));
            BioSpliceMorphLayer.drawBeam(
                    pose, vc,
                    (float) Math.cos(a0) * radius, y, (float) Math.sin(a0) * radius,
                    (float) Math.cos(a1) * radius, y, (float) Math.sin(a1) * radius,
                    thickness,
                    argb
            );
        }
    }
}

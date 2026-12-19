package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.biosplice.morph.RestraintRigKinematics;

public final class RestraintBoxRenderer {
    private RestraintBoxRenderer() {}

    public static void renderFullRoomBlueScan(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float cx,
            float minY,
            float maxY,
            float cz,
            float halfX,
            float halfZ,
            float scanProgress,
            float upSign
    ) {
        if (scanProgress <= 0.005f || scanProgress >= 0.995f) {
            return;
        }
        float sweep = upSign > 0.0f
                ? (maxY - (maxY - minY) * scanProgress)
                : (minY + (maxY - minY) * scanProgress);
        float edgeFade = Math.min(1.0f, Math.min(scanProgress * 6.0f, (1.0f - scanProgress) * 6.0f));
        int sheetAlpha = Math.max(18, Math.min(96, Math.round(72 * edgeFade)));
        int railAlpha = Math.max(40, Math.min(235, Math.round(215 * edgeFade)));
        int gridAlpha = Math.max(24, Math.min(145, Math.round(125 * edgeFade)));
        int sheetCol = (sheetAlpha << 24) | 0x22D3EE;
        int railCol = (railAlpha << 24) | 0x67E8F9;
        int gridCol = (gridAlpha << 24) | 0x38BDF8;

        float x0 = cx - halfX;
        float x1 = cx + halfX;
        float z0 = cz - halfZ;
        float z1 = cz + halfZ;
        float th = 0.014f;
        float rail = 0.042f;

        BioSpliceMorphLayer.drawBox(pose, vc, x0, sweep - th, z0, x1, sweep + th, z1, sheetCol);
        BioSpliceMorphLayer.drawBox(pose, vc, x0, sweep - rail, z0, x1, sweep + rail, z0 + rail, railCol);
        BioSpliceMorphLayer.drawBox(pose, vc, x0, sweep - rail, z1 - rail, x1, sweep + rail, z1, railCol);
        BioSpliceMorphLayer.drawBox(pose, vc, x0, sweep - rail, z0 + rail, x0 + rail, sweep + rail, z1 - rail, railCol);
        BioSpliceMorphLayer.drawBox(pose, vc, x1 - rail, sweep - rail, z0 + rail, x1, sweep + rail, z1 - rail, railCol);

        int lines = 4;
        for (int i = 1; i < lines; i++) {
            float f = i / (float) lines;
            float gx = x0 + (x1 - x0) * f;
            float gz = z0 + (z1 - z0) * f;
            BioSpliceMorphLayer.drawBox(pose, vc, gx - 0.01f, sweep - 0.018f, z0 + rail, gx + 0.01f, sweep + 0.018f, z1 - rail, gridCol);
            BioSpliceMorphLayer.drawBox(pose, vc, x0 + rail, sweep - 0.018f, gz - 0.01f, x1 - rail, sweep + 0.018f, gz + 0.01f, gridCol);
        }
    }

    public static void renderOpenRectangularBox(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float tx,
            float ty,
            float tz,
            RestraintRigKinematics.BoxDimensions dims,
            float latch,
            float upSign,
            int glowArgb,
            boolean glowing
    ) {
        float hx = dims.halfX();
        float hy = dims.halfY();
        float hz = dims.halfZ();
        float wall = Math.max(0.014f, Math.min(0.030f, Math.min(hx, hy) * 0.22f));
        float ox = hx + wall;
        float oz = hz + wall;
        int steel = 0xEE1E293B;
        int darkSteel = 0xEE0F172A;
        int rail = glowing ? ((glowArgb & 0x00FFFFFF) | 0xDD000000) : 0xDD22D3EE;

        float botY = upSign > 0.0f ? ty - hy - wall : ty + hy;
        float botTopY = upSign > 0.0f ? ty - hy : ty + hy + wall;
        BioSpliceMorphLayer.drawBox(pose, vc, tx - ox, botY, tz - oz, tx + ox, botTopY, tz + oz, darkSteel);

        BioSpliceMorphLayer.drawBox(pose, vc, tx - ox, ty - hy, tz - oz, tx - hx, ty + hy, tz + oz, steel);
        BioSpliceMorphLayer.drawBox(pose, vc, tx + hx, ty - hy, tz - oz, tx + ox, ty + hy, tz + oz, steel);

        BioSpliceMorphLayer.drawBox(pose, vc, tx - hx, ty - hy, tz - oz, tx + hx, ty + hy, tz - hz, darkSteel);
        BioSpliceMorphLayer.drawBox(pose, vc, tx - hx, ty - hy, tz + hz, tx + hx, ty + hy, tz + oz, darkSteel);

        float latchSlide = (1.0f - Math.max(0.0f, Math.min(1.0f, latch))) * (hy * 0.85f);
        float topBase = upSign > 0.0f ? (ty + hy + latchSlide) : (ty - hy - wall - latchSlide);
        float topEnd = upSign > 0.0f ? (ty + hy + wall + latchSlide) : (ty - hy - latchSlide);
        float slotGap = Math.max(0.024f, hx * 0.32f);
        BioSpliceMorphLayer.drawBox(pose, vc, tx - ox, topBase, tz - oz, tx - slotGap, topEnd, tz + oz, steel);
        BioSpliceMorphLayer.drawBox(pose, vc, tx + slotGap, topBase, tz - oz, tx + ox, topEnd, tz + oz, steel);

        float trim = Math.max(0.006f, Math.min(0.011f, wall * 0.42f));
        BioSpliceMorphLayer.drawBox(pose, vc, tx - ox - trim, ty - trim, tz - oz - trim, tx - hx + trim, ty + trim, tz + oz + trim, rail);
        BioSpliceMorphLayer.drawBox(pose, vc, tx + hx - trim, ty - trim, tz - oz - trim, tx + ox + trim, ty + trim, tz + oz + trim, rail);
    }

    public static void renderParallelInjectorTubeAndPin(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float ax,
            float ay,
            float az,
            float j1x,
            float j1y,
            float j1z,
            float j2x,
            float j2y,
            float j2z,
            float tx,
            float ty,
            float tz,
            float tubeSlide,
            float pinDepth,
            float boxHalfY,
            float upSign,
            int fluidArgb,
            boolean injecting
    ) {
        renderParallelInjectorTubeAndPin(
                pose, vc, ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz,
                tubeSlide, pinDepth, boxHalfY, upSign, fluidArgb, injecting, 0.0f, null, 0
        );
    }

    public static void renderParallelInjectorTubeAndPin(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float ax,
            float ay,
            float az,
            float j1x,
            float j1y,
            float j1z,
            float j2x,
            float j2y,
            float j2z,
            float tx,
            float ty,
            float tz,
            float tubeSlide,
            float pinDepth,
            float boxHalfY,
            float upSign,
            int fluidArgb,
            boolean injecting,
            float pulsePos,
            int[] liquidPalette,
            int pulseCycle
    ) {
        float dx = tx - ax;
        float inferredInwardX = Math.abs(dx) > 1e-3f ? Math.signum(dx) : 0.0f;
        renderParallelInjectorTubeAndPin(
                pose, vc, ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz,
                tubeSlide, pinDepth, boxHalfY * 0.85f, boxHalfY, upSign, fluidArgb, injecting,
                pulsePos, liquidPalette, pulseCycle, inferredInwardX, true
        );
    }

    public static void renderParallelInjectorTubeAndPin(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float ax,
            float ay,
            float az,
            float j1x,
            float j1y,
            float j1z,
            float j2x,
            float j2y,
            float j2z,
            float tx,
            float ty,
            float tz,
            float tubeSlide,
            float pinDepth,
            float boxHalfX,
            float boxHalfY,
            float upSign,
            int fluidArgb,
            boolean injecting,
            float pulsePos,
            int[] liquidPalette,
            int pulseCycle,
            float inwardX,
            boolean horizontalLimb
    ) {
        if (tubeSlide <= 0.01f && pinDepth <= 0.01f) {
            return;
        }
        float slide = Math.max(0.0f, Math.min(1.0f, tubeSlide));
        float railOffY = upSign * (boxHalfY + (horizontalLimb ? 0.068f : 0.056f));
        float railOffX = (!horizontalLimb && Math.abs(inwardX) > 0.1f) ? (-inwardX * (boxHalfX + 0.065f)) : 0.0f;

        float headFrac = 0.20f + 0.80f * slide;
        int housing = 0xCC1E293B;
        int idleCore = 0xAA0E7490;
        int fluidCore = injecting ? ((fluidArgb & 0x00FFFFFF) | 0xCC000000) : idleCore;

        int segs = 6;
        float[] prev = evalArmSegment(ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz, 0.0f);
        float prevF = 0.0f;
        for (int i = 1; i <= segs; i++) {
            float f = headFrac * (i / (float) segs);
            float[] cur = evalArmSegment(ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz, f);
            float px0 = prev[0] + railOffX * prevF;
            float px1 = cur[0] + railOffX * f;
            BioSpliceMorphLayer.drawBeam(pose, vc, px0, prev[1] + railOffY, prev[2], px1, cur[1] + railOffY, cur[2], 0.026f, housing);
            BioSpliceMorphLayer.drawBeam(pose, vc, px0, prev[1] + railOffY, prev[2], px1, cur[1] + railOffY, cur[2], 0.015f, fluidCore);
            prev = cur;
            prevF = f;
        }

        float t1x = prev[0] + railOffX * headFrac;
        float t1y = prev[1] + railOffY;
        float t1z = prev[2];
        BioSpliceMorphLayer.drawBox(pose, vc, t1x - 0.034f, t1y - 0.034f, t1z - 0.034f, t1x + 0.034f, t1y + 0.034f, t1z + 0.034f, 0xFF64748B);

        if (injecting && headFrac > 0.45f) {
            for (int k = 0; k < 3; k++) {
                float p = ((pulsePos + k / 3.0f) % 1.0f) * headFrac;
                float pNext = Math.min(headFrac, p + 0.12f * headFrac);
                float[] s0 = evalArmSegment(ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz, p);
                float[] s1 = evalArmSegment(ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz, pNext);
                int pulseArgb = (liquidPalette != null && liquidPalette.length > 0)
                        ? dev.biosplice.morph.TargetPaletteExtractor.colorAt(liquidPalette, pulseCycle + k)
                        : ((fluidArgb & 0x00FFFFFF) | 0xFF000000);
                BioSpliceMorphLayer.drawBeam(
                        pose, vc,
                        s0[0] + railOffX * p, s0[1] + railOffY, s0[2],
                        s1[0] + railOffX * pNext, s1[1] + railOffY, s1[2],
                        0.036f, pulseArgb
                );
            }
        }

        if (pinDepth > 0.01f) {
            float depth = Math.max(0.0f, Math.min(1.0f, pinDepth));
            float nx;
            float ny;
            float nz = t1z;
            float vx;
            float vy;
            float vz = tz;
            if (horizontalLimb) {
                nx = t1x + inwardX * 0.024f;
                ny = t1y - upSign * 0.026f;
                vx = tx + inwardX * (boxHalfX + 0.115f);
                vy = ty;
            } else {
                nx = t1x + inwardX * 0.028f;
                ny = t1y - upSign * 0.014f;
                vx = tx + inwardX * 0.045f;
                vy = ty + upSign * (boxHalfY + 0.024f);
            }
            float tipX = nx + (vx - nx) * depth;
            float tipY = ny + (vy - ny) * depth;
            float tipZ = nz + (vz - nz) * depth;
            float collarFrac = Math.min(0.24f, depth * 0.35f);
            float colX = nx + (vx - nx) * collarFrac;
            float colY = ny + (vy - ny) * collarFrac;
            float colZ = nz + (vz - nz) * collarFrac;
            BioSpliceMorphLayer.drawBeam(pose, vc, nx, ny, nz, colX, colY, colZ, 0.020f, 0xFF334155);
            BioSpliceMorphLayer.drawBeam(pose, vc, nx, ny, nz, tipX, tipY, tipZ, 0.010f, 0xFFE2E8F0);
            if (injecting) {
                float pf0 = pulsePos;
                float pf1 = Math.min(1.0f, pulsePos + 0.35f);
                float p0x = nx + (tipX - nx) * pf0;
                float p0y = ny + (tipY - ny) * pf0;
                float p0z = nz + (tipZ - nz) * pf0;
                float p1x = nx + (tipX - nx) * pf1;
                float p1y = ny + (tipY - ny) * pf1;
                float p1z = nz + (tipZ - nz) * pf1;
                int pinPulse = (liquidPalette != null && liquidPalette.length > 0)
                        ? dev.biosplice.morph.TargetPaletteExtractor.colorAt(liquidPalette, pulseCycle)
                        : ((fluidArgb & 0x00FFFFFF) | 0xFF000000);
                BioSpliceMorphLayer.drawBeam(pose, vc, p0x, p0y, p0z, p1x, p1y, p1z, 0.018f, pinPulse);
            }
            int tipGlow = injecting ? ((fluidArgb & 0x00FFFFFF) | 0xFF000000) : 0xFF67E8F9;
            BioSpliceMorphLayer.drawBox(pose, vc, tipX - 0.014f, tipY - 0.014f, tipZ - 0.014f, tipX + 0.014f, tipY + 0.014f, tipZ + 0.014f, tipGlow);
        }
    }

    public static float[] evalArmSegment(
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float t
    ) {
        if (t < 0.35f) {
            float u = t / 0.35f;
            return new float[]{x0 + (x1 - x0) * u, y0 + (y1 - y0) * u, z0 + (z1 - z0) * u};
        }
        if (t < 0.70f) {
            float u = (t - 0.35f) / 0.35f;
            return new float[]{x1 + (x2 - x1) * u, y1 + (y2 - y1) * u, z1 + (z2 - z1) * u};
        }
        float u = (t - 0.70f) / 0.30f;
        return new float[]{x2 + (x3 - x2) * u, y2 + (y3 - y2) * u, z2 + (z3 - z2) * u};
    }
}

package dev.biosplice.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import org.joml.Matrix4f;
import dev.biosplice.morph.RestraintRigKinematics;
import dev.biosplice.morph.TargetPaletteExtractor;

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

    public static void renderWallAperture(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float ax,
            float ay,
            float az,
            float tx,
            float ty,
            float tz,
            float openFrac,
            int glowArgb,
            boolean active
    ) {
        float dx = tx - ax;
        float dy = ty - ay;
        float dz = tz - az;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float ux = len > 1e-4f ? dx / len : 1.0f;
        float uy = len > 1e-4f ? dy / len : 0.0f;
        float uz = len > 1e-4f ? dz / len : 0.0f;
        renderWallAperture(pose, vc, ax, ay, az, ux, uy, uz, openFrac, glowArgb, active, -1.0f);
    }

    public static void renderWallAperture(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float ax,
            float ay,
            float az,
            float fx,
            float fy,
            float fz,
            float openFrac,
            int glowArgb,
            boolean active,
            float upSign
    ) {
        float open = Math.max(0.0f, Math.min(1.0f, openFrac));
        float fLen = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
        float ux = fLen > 1e-4f ? fx / fLen : 0.0f;
        float uy = fLen > 1e-4f ? fy / fLen : 0.0f;
        float uz = fLen > 1e-4f ? fz / fLen : 1.0f;

        float vx = 0.0f;
        float vy = upSign >= 0.0f ? 1.0f : -1.0f;
        float vz = 0.0f;
        float rx = uy * vz - uz * vy;
        float ry = uz * vx - ux * vz;
        float rz = ux * vy - uy * vx;
        float rLen = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
        if (rLen > 1e-4f) {
            rx /= rLen;
            ry /= rLen;
            rz /= rLen;
        } else {
            rx = 1.0f;
            ry = 0.0f;
            rz = 0.0f;
        }
        vx = uy * rz - uz * ry;
        vy = uz * rx - ux * rz;
        vz = ux * ry - uy * rx;
        float vLen = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
        if (vLen > 1e-4f) {
            vx /= vLen;
            vy /= vLen;
            vz /= vLen;
        }
        if (Math.abs(vy) > 1e-4f && (vy > 0.0f) != (upSign >= 0.0f)) {
            vx = -vx;
            vy = -vy;
            vz = -vz;
        }

        int frameCol = 0xFF0B111C;
        int trackCol = 0xFF1E293B;
        int slatCol = 0xFF334155;
        int slatSeam = 0xFF0F172A;
        int bayDark = 0xFF040812;
        int bayGlow = active ? ((glowArgb & 0x00FFFFFF) | 0xDD000000) : (open > 0.05f ? 0xCC22D3EE : 0xCC22C55E);

        float halfW = 0.30f;
        float halfH = 0.30f;
        float frameTh = 0.042f;
        float faceOut = 0.012f;

        drawOrientedStrip(pose, vc, ax, ay, az, ux, uy, uz, rx, ry, rz, vx, vy, vz, -halfW, halfW, halfH - frameTh, halfH + 0.04f, faceOut, 0.045f, frameCol);
        drawOrientedStrip(pose, vc, ax, ay, az, ux, uy, uz, rx, ry, rz, vx, vy, vz, -halfW, halfW, -halfH, -halfH + frameTh, faceOut, 0.030f, frameCol);
        drawOrientedStrip(pose, vc, ax, ay, az, ux, uy, uz, rx, ry, rz, vx, vy, vz, -halfW, -halfW + frameTh, -halfH, halfH, faceOut, 0.032f, trackCol);
        drawOrientedStrip(pose, vc, ax, ay, az, ux, uy, uz, rx, ry, rz, vx, vy, vz, halfW - frameTh, halfW, -halfH, halfH, faceOut, 0.032f, trackCol);

        int ledCol = active ? 0xFFEE4444 : (open > 0.05f ? 0xFFFACC15 : 0xFF22C55E);
        drawOrientedStrip(pose, vc, ax, ay, az, ux, uy, uz, rx, ry, rz, vx, vy, vz, -halfW * 0.55f, halfW * 0.55f, halfH + 0.005f, halfH + 0.030f, faceOut + 0.022f, 0.014f, ledCol);

        float innerW = halfW - frameTh;
        float innerH = halfH - frameTh;
        drawOrientedStrip(pose, vc, ax, ay, az, ux, uy, uz, rx, ry, rz, vx, vy, vz, -innerW, innerW, -innerH, innerH, -0.010f, 0.014f, bayDark);

        if (open > 0.03f) {
            float glowH = innerH * Math.min(1.0f, open);
            drawOrientedStrip(pose, vc, ax, ay, az, ux, uy, uz, rx, ry, rz, vx, vy, vz, -innerW * 0.78f, innerW * 0.78f, -innerH, -innerH + glowH * 1.75f - innerH * 0.1f, 0.004f, 0.016f, bayGlow);
        }

        int slats = 4;
        float baySpan = innerH * 2.0f;
        float slatH = baySpan / slats;
        float curtainBottom = -innerH + baySpan * open;
        for (int i = 0; i < slats; i++) {
            float sMin = curtainBottom + i * slatH;
            float sMax = Math.min(innerH, sMin + slatH - 0.012f);
            if (sMin >= innerH - 0.008f || sMax <= sMin + 0.005f) {
                continue;
            }
            int col = (i == 0) ? 0xFF475569 : slatCol;
            drawOrientedStrip(pose, vc, ax, ay, az, ux, uy, uz, rx, ry, rz, vx, vy, vz, -innerW, innerW, sMin, sMax, faceOut + 0.006f, 0.020f, col);
            if (sMax < innerH - 0.006f) {
                drawOrientedStrip(pose, vc, ax, ay, az, ux, uy, uz, rx, ry, rz, vx, vy, vz, -innerW, innerW, sMax, Math.min(innerH, sMax + 0.012f), faceOut + 0.004f, 0.016f, slatSeam);
            }
        }
        if (curtainBottom < innerH - 0.01f) {
            drawOrientedStrip(pose, vc, ax, ay, az, ux, uy, uz, rx, ry, rz, vx, vy, vz, -innerW * 0.85f, innerW * 0.85f, curtainBottom - 0.010f, curtainBottom + 0.012f, faceOut + 0.014f, 0.016f, bayGlow);
        }
    }

    private static void drawOrientedStrip(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float ax, float ay, float az,
            float ux, float uy, float uz,
            float rx, float ry, float rz,
            float vx, float vy, float vz,
            float r0, float r1,
            float v0, float v1,
            float fwdOffset,
            float thickness,
            int argb
    ) {
        float rc = (r0 + r1) * 0.5f;
        float vcMid = (v0 + v1) * 0.5f;
        float rHalf = Math.abs(r1 - r0) * 0.5f;
        float vHalf = Math.abs(v1 - v0) * 0.5f;
        if (rHalf < 1e-4f || vHalf < 1e-4f) {
            return;
        }
        float cx = ax + ux * fwdOffset + rx * rc + vx * vcMid;
        float cy = ay + uy * fwdOffset + ry * rc + vy * vcMid;
        float cz = az + uz * fwdOffset + rz * rc + vz * vcMid;
        float p0x = cx - rx * rHalf;
        float p0y = cy - ry * rHalf;
        float p0z = cz - rz * rHalf;
        float p1x = cx + rx * rHalf;
        float p1y = cy + ry * rHalf;
        float p1z = cz + rz * rHalf;
        float rad = Math.max(0.006f, Math.min(vHalf, thickness));
        if (vHalf > thickness * 1.4f) {
            int steps = Math.max(1, Math.min(4, Math.round(vHalf / Math.max(0.012f, thickness))));
            for (int s = 0; s < steps; s++) {
                float f = steps == 1 ? 0.0f : (-1.0f + 2.0f * (s + 0.5f) / steps);
                float off = f * (vHalf - rad * 0.6f);
                BioSpliceMorphLayer.drawBeam(
                        pose, vc,
                        p0x + vx * off, p0y + vy * off, p0z + vz * off,
                        p1x + vx * off, p1y + vy * off, p1z + vz * off,
                        rad, argb
                );
            }
        } else {
            BioSpliceMorphLayer.drawBeam(pose, vc, p0x, p0y, p0z, p1x, p1y, p1z, rad, argb);
        }
    }

    public static void renderStasisHelmetAssembly(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float ceilingY,
            float hx,
            float topY,
            float botY,
            float hz,
            float halfW,
            float halfD,
            float helmetP,
            boolean injecting,
            boolean pulsesEnabled,
            float pulsePos,
            int[] liquidPalette,
            int pulseCycle,
            float pinDepth,
            boolean retracting
    ) {
        renderStasisHelmetAssembly(
                pose,
                vc,
                ceilingY,
                hx,
                topY,
                botY,
                hz,
                halfW,
                halfD,
                helmetP,
                injecting,
                pulsesEnabled,
                pulsePos,
                liquidPalette,
                pulseCycle,
                pinDepth,
                retracting,
                0.0f,
                0.02f,
                0.0f
        );
    }

    public static void renderStasisHelmetAssembly(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float ceilingY,
            float hx,
            float topY,
            float botY,
            float hz,
            float halfW,
            float halfD,
            float helmetP,
            boolean injecting,
            boolean pulsesEnabled,
            float pulsePos,
            int[] liquidPalette,
            int pulseCycle,
            float pinDepth,
            boolean retracting,
            float shroudExtend,
            float floorY,
            float rigResetProgress
    ) {
        float effectiveHelmetP = Math.max(0.0f, Math.min(1.0f, helmetP * (1.0f - Math.max(0.0f, Math.min(1.0f, rigResetProgress)))));
        if (effectiveHelmetP <= 0.01f) {
            return;
        }
        int primaryFluid = TargetPaletteExtractor.colorAt(liquidPalette, pulseCycle);
        int blackFrame = 0xEE0B111C;
        int blueGlass = 0x6622D3EE;
        int accent = injecting ? ((primaryFluid & 0x00FFFFFF) | 0xDD000000) : 0xCC22D3EE;

        float hatchOpen = Math.max(0.0f, Math.min(1.0f, effectiveHelmetP * 1.6f));
        float hatchHalf = 0.34f;
        float frameTh = 0.045f;
        BioSpliceMorphLayer.drawBox(pose, vc, -hatchHalf, ceilingY - 0.05f, -hatchHalf, hatchHalf, ceilingY + 0.02f, -hatchHalf + frameTh, blackFrame);
        BioSpliceMorphLayer.drawBox(pose, vc, -hatchHalf, ceilingY - 0.05f, hatchHalf - frameTh, hatchHalf, ceilingY + 0.02f, hatchHalf, blackFrame);
        BioSpliceMorphLayer.drawBox(pose, vc, -hatchHalf, ceilingY - 0.05f, -hatchHalf + frameTh, -hatchHalf + frameTh, ceilingY + 0.02f, hatchHalf - frameTh, 0xFF1E293B);
        BioSpliceMorphLayer.drawBox(pose, vc, hatchHalf - frameTh, ceilingY - 0.05f, -hatchHalf + frameTh, hatchHalf, ceilingY + 0.02f, hatchHalf - frameTh, 0xFF1E293B);
        BioSpliceMorphLayer.drawBox(pose, vc, -hatchHalf + frameTh, ceilingY - 0.04f, -hatchHalf + frameTh, hatchHalf - frameTh, ceilingY + 0.01f, hatchHalf - frameTh, 0xFF040812);
        if (hatchOpen > 0.04f) {
            float gSpan = (hatchHalf - frameTh) * 0.85f * hatchOpen;
            BioSpliceMorphLayer.drawBox(pose, vc, -gSpan, ceilingY - 0.02f, -gSpan, gSpan, ceilingY + 0.02f, gSpan, accent);
        }
        float leafSpan = (hatchHalf - frameTh) * (1.0f - hatchOpen * 0.92f);
        if (leafSpan > 0.015f) {
            BioSpliceMorphLayer.drawBox(pose, vc, -(hatchHalf - frameTh), ceilingY - 0.01f, -(hatchHalf - frameTh), -(hatchHalf - frameTh) + leafSpan, ceilingY + 0.03f, hatchHalf - frameTh, 0xFF334155);
            BioSpliceMorphLayer.drawBox(pose, vc, (hatchHalf - frameTh) - leafSpan, ceilingY - 0.01f, -(hatchHalf - frameTh), hatchHalf - frameTh, ceilingY + 0.03f, hatchHalf - frameTh, 0xFF334155);
        }

        float rim = Math.max(0.022f, Math.min(0.095f, (botY - topY) * 0.16f));
        float corner = Math.max(0.014f, Math.min(0.044f, Math.min(halfW, halfD) * 0.16f));
        BioSpliceMorphLayer.drawBox(pose, vc, hx - halfW, topY, hz - halfD, hx + halfW, topY + rim, hz + halfD, blackFrame);
        BioSpliceMorphLayer.drawBox(pose, vc, hx - halfW, botY - rim, hz - halfD, hx + halfW, botY, hz + halfD, blackFrame);

        float vMinY = topY + rim;
        float vMaxY = botY - rim;
        if (vMaxY > vMinY + 0.01f) {
            BioSpliceMorphLayer.drawBox(pose, vc, hx - halfW, vMinY, hz - halfD, hx - halfW + corner, vMaxY, hz - halfD + corner, blackFrame);
            BioSpliceMorphLayer.drawBox(pose, vc, hx + halfW - corner, vMinY, hz - halfD, hx + halfW, vMaxY, hz - halfD + corner, blackFrame);
            BioSpliceMorphLayer.drawBox(pose, vc, hx - halfW, vMinY, hz + halfD - corner, hx - halfW + corner, vMaxY, hz + halfD, blackFrame);
            BioSpliceMorphLayer.drawBox(pose, vc, hx + halfW - corner, vMinY, hz + halfD - corner, hx + halfW, vMaxY, hz + halfD, blackFrame);

            float gThin = 0.012f;
            float gx0 = hx - halfW + corner;
            float gx1 = hx + halfW - corner;
            float gz0 = hz - halfD + corner;
            float gz1 = hz + halfD - corner;
            if (gz1 > gz0 + 0.004f) {
                BioSpliceMorphLayer.drawBox(pose, vc, hx - halfW, vMinY, gz0, hx - halfW + gThin, vMaxY, gz1, blueGlass);
                BioSpliceMorphLayer.drawBox(pose, vc, hx + halfW - gThin, vMinY, gz0, hx + halfW, vMaxY, gz1, blueGlass);
            }
            if (gx1 > gx0 + 0.004f) {
                BioSpliceMorphLayer.drawBox(pose, vc, gx0, vMinY, hz - halfD, gx1, vMaxY, hz - halfD + gThin, blueGlass);
                BioSpliceMorphLayer.drawBox(pose, vc, gx0, vMinY, hz + halfD - gThin, gx1, vMaxY, hz + halfD, blueGlass);
            }
            float midVisY = (vMinY + vMaxY) * 0.5f;
            BioSpliceMorphLayer.drawBox(pose, vc, hx - halfW - 0.008f, midVisY - 0.009f, hz - halfD - 0.008f, hx - halfW + corner, midVisY + 0.009f, hz + halfD + 0.008f, accent);
            BioSpliceMorphLayer.drawBox(pose, vc, hx + halfW - corner, midVisY - 0.009f, hz - halfD - 0.008f, hx + halfW + 0.008f, midVisY + 0.009f, hz + halfD + 0.008f, accent);
        }

        float effectiveShroud = Math.max(0.0f, Math.min(1.0f, shroudExtend * (1.0f - Math.max(0.0f, Math.min(1.0f, rigResetProgress)))));
        if (effectiveShroud > 0.01f) {
            float shroudTopY = botY;
            float shroudBotY = shroudTopY + (floorY - shroudTopY) * effectiveShroud;
            float minY = Math.min(shroudTopY, shroudBotY);
            float maxY = Math.max(shroudTopY, shroudBotY);
            if (maxY - minY > 0.02f) {
                float rail = Math.max(0.024f, corner * 0.95f);
                int railCol = 0xEE1E293B;
                int sealGlass = 0x3822D3EE;
                BioSpliceMorphLayer.drawBox(pose, vc, hx - halfW, minY, hz - halfD, hx - halfW + rail, maxY, hz - halfD + rail, railCol);
                BioSpliceMorphLayer.drawBox(pose, vc, hx + halfW - rail, minY, hz - halfD, hx + halfW, maxY, hz - halfD + rail, railCol);
                BioSpliceMorphLayer.drawBox(pose, vc, hx - halfW, minY, hz + halfD - rail, hx - halfW + rail, maxY, hz + halfD, railCol);
                BioSpliceMorphLayer.drawBox(pose, vc, hx + halfW - rail, minY, hz + halfD - rail, hx + halfW, maxY, hz + halfD, railCol);

                float wt = 0.014f;
                BioSpliceMorphLayer.drawBox(pose, vc, hx - halfW + rail, minY, hz - halfD, hx + halfW - rail, maxY, hz - halfD + wt, sealGlass);
                BioSpliceMorphLayer.drawBox(pose, vc, hx - halfW + rail, minY, hz + halfD - wt, hx + halfW - rail, maxY, hz + halfD, sealGlass);
                BioSpliceMorphLayer.drawBox(pose, vc, hx - halfW, minY, hz - halfD + rail, hx - halfW + wt, maxY, hz + halfD - rail, sealGlass);
                BioSpliceMorphLayer.drawBox(pose, vc, hx + halfW - wt, minY, hz - halfD + rail, hx + halfW, maxY, hz + halfD - rail, sealGlass);

                float collarH = 0.068f;
                BioSpliceMorphLayer.drawBox(pose, vc, hx - halfW - 0.018f, minY, hz - halfD - 0.018f, hx + halfW + 0.018f, minY + collarH, hz - halfD + 0.036f, blackFrame);
                BioSpliceMorphLayer.drawBox(pose, vc, hx - halfW - 0.018f, minY, hz + halfD - 0.036f, hx + halfW + 0.018f, minY + collarH, hz + halfD + 0.018f, blackFrame);
                BioSpliceMorphLayer.drawBox(pose, vc, hx - halfW - 0.018f, minY, hz - halfD + 0.036f, hx - halfW + 0.036f, minY + collarH, hz + halfD - 0.036f, blackFrame);
                BioSpliceMorphLayer.drawBox(pose, vc, hx + halfW - 0.036f, minY, hz - halfD + 0.036f, hx + halfW + 0.018f, minY + collarH, hz + halfD - 0.036f, blackFrame);

                float nozzleY = topY + rim + 0.015f;
                float nozOff = Math.min(halfW, halfD) * 0.56f;
                float[][] nozzles = {{nozOff, nozOff}, {-nozOff, nozOff}, {nozOff, -nozOff}, {-nozOff, -nozOff}};
                for (float[] n : nozzles) {
                    BioSpliceMorphLayer.drawBox(pose, vc, hx + n[0] - 0.026f, nozzleY - 0.04f, hz + n[1] - 0.026f, hx + n[0] + 0.026f, nozzleY + 0.015f, hz + n[1] + 0.026f, 0xFF334155);
                    BioSpliceMorphLayer.drawBox(pose, vc, hx + n[0] - 0.016f, nozzleY - 0.052f, hz + n[1] - 0.016f, hx + n[0] + 0.016f, nozzleY - 0.038f, hz + n[1] + 0.016f, accent);
                }
            }
        }

        float crownY = topY - 0.02f;
        float tetherTop = Math.min(ceilingY, topY - 0.18f);
        float j1x = hx * 0.35f;
        float j1y = tetherTop + (crownY - tetherTop) * 0.36f;
        float j1z = hz * 0.35f;
        float j2x = hx * 0.72f;
        float j2y = tetherTop + (crownY - tetherTop) * 0.72f;
        float j2z = hz * 0.72f;
        BioSpliceMorphLayer.drawBeam(pose, vc, 0.0f, tetherTop, 0.0f, j1x, j1y, j1z, 0.056f, 0xFF334155);
        BioSpliceMorphLayer.drawBeam(pose, vc, j1x, j1y, j1z, j2x, j2y, j2z, 0.044f, 0xFF283548);
        BioSpliceMorphLayer.drawBeam(pose, vc, j2x, j2y, j2z, hx, crownY + 0.03f, hz, 0.034f, 0xFF1E293B);
        BioSpliceMorphLayer.drawBox(pose, vc, j1x - 0.065f, j1y - 0.055f, j1z - 0.065f, j1x + 0.065f, j1y + 0.055f, j1z + 0.065f, 0xFF475569);
        BioSpliceMorphLayer.drawBox(pose, vc, j2x - 0.055f, j2y - 0.045f, j2z - 0.055f, j2x + 0.055f, j2y + 0.045f, j2z + 0.055f, 0xFF475569);

        float crownR = Math.max(0.06f, Math.min(0.11f, halfW * 0.35f));
        BioSpliceMorphLayer.drawBox(pose, vc, hx - crownR, topY - 0.055f, hz - crownR, hx + crownR, topY + 0.01f, hz + crownR, 0xFF1E293B);
        BioSpliceMorphLayer.drawBox(pose, vc, hx - crownR * 0.65f, topY - 0.062f, hz - crownR * 0.65f, hx + crownR * 0.65f, topY - 0.03f, hz + crownR * 0.65f, accent);

        int helixSteps = 14;
        float helixRadius = 0.078f;
        float[] startSpine = evalArmSegment(0.0f, tetherTop, 0.0f, j1x, j1y, j1z, j2x, j2y, j2z, hx, crownY, hz, 0.0f);
        float[] prevPt = new float[]{startSpine[0] + helixRadius, startSpine[1], startSpine[2]};
        for (int i = 1; i <= helixSteps; i++) {
            float t = i / (float) helixSteps;
            float[] spine = evalArmSegment(0.0f, tetherTop, 0.0f, j1x, j1y, j1z, j2x, j2y, j2z, hx, crownY, hz, t);
            float angle = t * (float) (Math.PI * 5.0);
            float ox = (float) Math.cos(angle) * helixRadius;
            float oz = (float) Math.sin(angle) * helixRadius;
            float[] curPt = new float[]{spine[0] + ox, spine[1], spine[2] + oz};
            BioSpliceMorphLayer.drawBeam(pose, vc, prevPt[0], prevPt[1], prevPt[2], curPt[0], curPt[1], curPt[2], 0.018f, 0x99CBD5E1);
            if (injecting && pulsesEnabled) {
                float dist0 = Math.abs(t - pulsePos);
                float dist1 = Math.abs(t - ((pulsePos + 0.5f) % 1.0f));
                if (dist0 < 0.13f || dist1 < 0.13f) {
                    int pCol = TargetPaletteExtractor.colorAt(liquidPalette, pulseCycle + (dist1 < dist0 ? 1 : 0));
                    BioSpliceMorphLayer.drawBeam(pose, vc, prevPt[0], prevPt[1], prevPt[2], curPt[0], curPt[1], curPt[2], 0.030f, pCol);
                }
            }
            prevPt = curPt;
        }

        if (effectiveHelmetP > 0.90f && pinDepth > 0.02f) {
            float pinLen = (0.065f + 0.065f * Math.min(1.0f, pinDepth)) * (retracting ? 0.7f : 1.0f);
            float pinY = topY + rim * 0.5f;
            float[][] dirs = {{1.0f, 0.0f}, {-1.0f, 0.0f}, {0.0f, 1.0f}, {0.0f, -1.0f}};
            for (float[] d : dirs) {
                float outX = hx + d[0] * (halfW + 0.055f);
                float outZ = hz + d[1] * (halfD + 0.055f);
                float inX = hx + d[0] * Math.max(0.03f, halfW - pinLen);
                float inZ = hz + d[1] * Math.max(0.03f, halfD - pinLen);
                BioSpliceMorphLayer.drawBeam(pose, vc, outX, pinY, outZ, inX, pinY, inZ, 0.018f, 0xFFE2E8F0);
                BioSpliceMorphLayer.drawBox(pose, vc, outX - 0.024f, pinY - 0.024f, outZ - 0.024f, outX + 0.024f, pinY + 0.024f, outZ + 0.024f, accent);
            }
        }
    }

    public static void renderWorldStasisPodAssembly(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float ceilingY,
            float helmetTopY,
            float helmetBotY,
            float floorY,
            float halfW,
            float halfD,
            float helmetP,
            float shroudExtend,
            float rigResetProgress,
            boolean injecting,
            boolean suctionMode,
            float fluidLevel,
            float pulsePos,
            int[] liquidPalette,
            int pulseCycle
    ) {
        float resetInv = 1.0f - Math.max(0.0f, Math.min(1.0f, rigResetProgress));
        float effectiveHelmetP = Math.max(0.0f, Math.min(1.0f, helmetP * resetInv));
        if (effectiveHelmetP <= 0.01f) {
            return;
        }
        int primaryFluid = TargetPaletteExtractor.colorAt(liquidPalette, pulseCycle);
        int secondaryFluid = TargetPaletteExtractor.colorAt(liquidPalette, pulseCycle + 1);
        int blackFrame = 0xEE0B111C;
        int blueGlass = 0x5222D3EE;
        int accent = (injecting || suctionMode) ? ((primaryFluid & 0x00FFFFFF) | 0xDD000000) : 0xCC22D3EE;

        float hatchOpen = Math.max(0.0f, Math.min(1.0f, effectiveHelmetP * 1.6f));
        float hatchHalf = 0.42f;
        float frameTh = 0.052f;
        BioSpliceMorphLayer.drawBox(pose, vc, -hatchHalf, ceilingY - 0.04f, -hatchHalf, hatchHalf, ceilingY + 0.04f, -hatchHalf + frameTh, blackFrame);
        BioSpliceMorphLayer.drawBox(pose, vc, -hatchHalf, ceilingY - 0.04f, hatchHalf - frameTh, hatchHalf, ceilingY + 0.04f, hatchHalf, blackFrame);
        BioSpliceMorphLayer.drawBox(pose, vc, -hatchHalf, ceilingY - 0.04f, -hatchHalf + frameTh, -hatchHalf + frameTh, ceilingY + 0.04f, hatchHalf - frameTh, 0xFF1E293B);
        BioSpliceMorphLayer.drawBox(pose, vc, hatchHalf - frameTh, ceilingY - 0.04f, -hatchHalf + frameTh, hatchHalf, ceilingY + 0.04f, hatchHalf - frameTh, 0xFF1E293B);
        BioSpliceMorphLayer.drawBox(pose, vc, -hatchHalf + frameTh, ceilingY - 0.02f, -hatchHalf + frameTh, hatchHalf - frameTh, ceilingY + 0.03f, hatchHalf - frameTh, 0xFF040812);
        if (hatchOpen > 0.04f) {
            float gSpan = (hatchHalf - frameTh) * 0.85f * hatchOpen;
            BioSpliceMorphLayer.drawBox(pose, vc, -gSpan, ceilingY - 0.03f, -gSpan, gSpan, ceilingY + 0.01f, gSpan, accent);
        }

        float helmetH = Math.max(0.24f, helmetTopY - helmetBotY);
        float rim = Math.max(0.04f, Math.min(0.10f, helmetH * 0.16f));
        float corner = Math.max(0.035f, Math.min(0.06f, Math.min(halfW, halfD) * 0.10f));
        BioSpliceMorphLayer.drawBox(pose, vc, -halfW, helmetTopY - rim, -halfD, halfW, helmetTopY, halfD, blackFrame);
        BioSpliceMorphLayer.drawBox(pose, vc, -halfW, helmetBotY, -halfD, halfW, helmetBotY + rim, halfD, blackFrame);

        float vMinY = helmetBotY + rim;
        float vMaxY = helmetTopY - rim;
        if (vMaxY > vMinY + 0.02f) {
            BioSpliceMorphLayer.drawBox(pose, vc, -halfW, vMinY, -halfD, -halfW + corner, vMaxY, -halfD + corner, blackFrame);
            BioSpliceMorphLayer.drawBox(pose, vc, halfW - corner, vMinY, -halfD, halfW, vMaxY, -halfD + corner, blackFrame);
            BioSpliceMorphLayer.drawBox(pose, vc, -halfW, vMinY, halfD - corner, -halfW + corner, vMaxY, halfD, blackFrame);
            BioSpliceMorphLayer.drawBox(pose, vc, halfW - corner, vMinY, halfD - corner, halfW, vMaxY, halfD, blackFrame);

            float gThin = 0.014f;
            float gx0 = -halfW + corner;
            float gx1 = halfW - corner;
            float gz0 = -halfD + corner;
            float gz1 = halfD - corner;
            BioSpliceMorphLayer.drawBox(pose, vc, -halfW, vMinY, gz0, -halfW + gThin, vMaxY, gz1, blueGlass);
            BioSpliceMorphLayer.drawBox(pose, vc, halfW - gThin, vMinY, gz0, halfW, vMaxY, gz1, blueGlass);
            BioSpliceMorphLayer.drawBox(pose, vc, gx0, vMinY, -halfD, gx1, vMaxY, -halfD + gThin, blueGlass);
            BioSpliceMorphLayer.drawBox(pose, vc, gx0, vMinY, halfD - gThin, gx1, vMaxY, halfD, blueGlass);

            float midVisY = (vMinY + vMaxY) * 0.5f;
            BioSpliceMorphLayer.drawBox(pose, vc, -halfW - 0.010f, midVisY - 0.012f, -halfD - 0.010f, -halfW + corner, midVisY + 0.012f, halfD + 0.010f, accent);
            BioSpliceMorphLayer.drawBox(pose, vc, halfW - corner, midVisY - 0.012f, -halfD - 0.010f, halfW + 0.010f, midVisY + 0.012f, halfD + 0.010f, accent);
        }

        float effectiveShroud = Math.max(0.0f, Math.min(1.0f, shroudExtend * resetInv));
        if (effectiveShroud > 0.01f) {
            float shroudBotY = helmetBotY - (helmetBotY - floorY) * effectiveShroud;
            if (helmetBotY - shroudBotY > 0.02f) {
                float rail = Math.max(0.036f, corner * 0.92f);
                int railCol = 0xEE1E293B;
                int sealGlass = 0x3422D3EE;
                BioSpliceMorphLayer.drawBox(pose, vc, -halfW, shroudBotY, -halfD, -halfW + rail, helmetBotY, -halfD + rail, railCol);
                BioSpliceMorphLayer.drawBox(pose, vc, halfW - rail, shroudBotY, -halfD, halfW, helmetBotY, -halfD + rail, railCol);
                BioSpliceMorphLayer.drawBox(pose, vc, -halfW, shroudBotY, halfD - rail, -halfW + rail, helmetBotY, halfD, railCol);
                BioSpliceMorphLayer.drawBox(pose, vc, halfW - rail, shroudBotY, halfD - rail, halfW, helmetBotY, halfD, railCol);

                float wt = 0.014f;
                BioSpliceMorphLayer.drawBox(pose, vc, -halfW + rail, shroudBotY, -halfD, halfW - rail, helmetBotY, -halfD + wt, sealGlass);
                BioSpliceMorphLayer.drawBox(pose, vc, -halfW + rail, shroudBotY, halfD - wt, halfW - rail, helmetBotY, halfD, sealGlass);
                BioSpliceMorphLayer.drawBox(pose, vc, -halfW, shroudBotY, -halfD + rail, -halfW + wt, helmetBotY, halfD - rail, sealGlass);
                BioSpliceMorphLayer.drawBox(pose, vc, halfW - wt, shroudBotY, -halfD + rail, halfW, helmetBotY, halfD - rail, sealGlass);

                float collarH = 0.078f;
                BioSpliceMorphLayer.drawBox(pose, vc, -halfW - 0.024f, shroudBotY, -halfD - 0.024f, halfW + 0.024f, shroudBotY + collarH, -halfD + 0.044f, blackFrame);
                BioSpliceMorphLayer.drawBox(pose, vc, -halfW - 0.024f, shroudBotY, halfD - 0.044f, halfW + 0.024f, shroudBotY + collarH, halfD + 0.024f, blackFrame);
                BioSpliceMorphLayer.drawBox(pose, vc, -halfW - 0.024f, shroudBotY, -halfD + 0.044f, -halfW + 0.044f, shroudBotY + collarH, halfD - 0.044f, blackFrame);
                BioSpliceMorphLayer.drawBox(pose, vc, halfW - 0.044f, shroudBotY, -halfD + 0.044f, halfW + 0.024f, shroudBotY + collarH, halfD - 0.044f, blackFrame);
            }
        }

        float nozzleY = helmetTopY - rim;
        float nozOff = Math.min(halfW, halfD) * 0.54f;
        float[][] nozzles = {{nozOff, nozOff}, {-nozOff, nozOff}, {nozOff, -nozOff}, {-nozOff, -nozOff}};
        for (float[] n : nozzles) {
            BioSpliceMorphLayer.drawBox(pose, vc, n[0] - 0.030f, nozzleY - 0.065f, n[1] - 0.030f, n[0] + 0.030f, nozzleY + 0.010f, n[1] + 0.030f, 0xFF334155);
            BioSpliceMorphLayer.drawBox(pose, vc, n[0] - 0.018f, nozzleY - 0.080f, n[1] - 0.018f, n[0] + 0.018f, nozzleY - 0.060f, n[1] + 0.018f, accent);
        }

        float crownY = helmetTopY + 0.02f;
        float tetherTop = Math.max(ceilingY, helmetTopY + 0.40f);
        float j1y = tetherTop - (tetherTop - crownY) * 0.36f;
        float j2y = tetherTop - (tetherTop - crownY) * 0.72f;
        BioSpliceMorphLayer.drawBeam(pose, vc, 0.0f, tetherTop, 0.0f, 0.0f, j1y, 0.0f, 0.062f, 0xFF334155);
        BioSpliceMorphLayer.drawBeam(pose, vc, 0.0f, j1y, 0.0f, 0.0f, j2y, 0.0f, 0.050f, 0xFF283548);
        BioSpliceMorphLayer.drawBeam(pose, vc, 0.0f, j2y, 0.0f, 0.0f, crownY - 0.02f, 0.0f, 0.040f, 0xFF1E293B);
        BioSpliceMorphLayer.drawBox(pose, vc, -0.075f, j1y - 0.055f, -0.075f, 0.075f, j1y + 0.055f, 0.075f, 0xFF475569);
        BioSpliceMorphLayer.drawBox(pose, vc, -0.065f, j2y - 0.048f, -0.065f, 0.065f, j2y + 0.048f, 0.065f, 0xFF475569);

        float crownR = 0.14f;
        BioSpliceMorphLayer.drawBox(pose, vc, -crownR, helmetTopY - 0.01f, -crownR, crownR, helmetTopY + 0.075f, crownR, 0xFF1E293B);
        BioSpliceMorphLayer.drawBox(pose, vc, -crownR * 0.68f, helmetTopY + 0.055f, -crownR * 0.68f, crownR * 0.68f, helmetTopY + 0.095f, crownR * 0.68f, accent);

        int helixSteps = 22;
        float helixRadius = 0.105f;
        float[] prevPt = new float[]{helixRadius, tetherTop, 0.0f};
        for (int i = 1; i <= helixSteps; i++) {
            float t = i / (float) helixSteps;
            float y = tetherTop + (crownY - tetherTop) * t;
            float angle = t * (float) (Math.PI * 6.5);
            float ox = (float) Math.cos(angle) * helixRadius;
            float oz = (float) Math.sin(angle) * helixRadius;
            float[] curPt = new float[]{ox, y, oz};
            BioSpliceMorphLayer.drawBeam(pose, vc, prevPt[0], prevPt[1], prevPt[2], curPt[0], curPt[1], curPt[2], 0.022f, 0x99CBD5E1);
            if (suctionMode) {
                float upHead0 = 1.0f - pulsePos;
                float upHead1 = 1.0f - ((pulsePos + 0.33f) % 1.0f);
                float upHead2 = 1.0f - ((pulsePos + 0.66f) % 1.0f);
                float d0 = Math.abs(t - upHead0);
                float d1 = Math.abs(t - upHead1);
                float d2 = Math.abs(t - upHead2);
                if (d0 < 0.12f || d1 < 0.12f || d2 < 0.12f) {
                    int col = d0 <= d1 && d0 <= d2
                            ? primaryFluid
                            : (d1 <= d2 ? secondaryFluid : TargetPaletteExtractor.colorAt(liquidPalette, pulseCycle + 2));
                    BioSpliceMorphLayer.drawBeam(pose, vc, prevPt[0], prevPt[1], prevPt[2], curPt[0], curPt[1], curPt[2], 0.038f, (col & 0x00FFFFFF) | 0xF0000000);
                }
            } else if (injecting) {
                float d0 = Math.abs(t - pulsePos);
                float d1 = Math.abs(t - ((pulsePos + 0.5f) % 1.0f));
                if (d0 < 0.13f || d1 < 0.13f) {
                    int col = TargetPaletteExtractor.colorAt(liquidPalette, pulseCycle + (d1 < d0 ? 1 : 0));
                    BioSpliceMorphLayer.drawBeam(pose, vc, prevPt[0], prevPt[1], prevPt[2], curPt[0], curPt[1], curPt[2], 0.034f, (col & 0x00FFFFFF) | 0xEE000000);
                }
            }
            prevPt = curPt;
        }

        if (suctionMode && fluidLevel > 0.005f) {
            float strawTop = helmetTopY - 0.04f;
            float strawBot = floorY + 0.015f;
            BioSpliceMorphLayer.drawBeam(pose, vc, 0.0f, strawBot, 0.0f, 0.0f, strawTop, 0.0f, 0.044f, 0x77CBD5E1);
            BioSpliceMorphLayer.drawBeam(pose, vc, 0.0f, strawBot, 0.0f, 0.0f, strawTop, 0.0f, 0.024f, (primaryFluid & 0x00FFFFFF) | 0xBB000000);
            BioSpliceMorphLayer.drawBox(pose, vc, -0.075f, floorY + 0.005f, -0.075f, 0.075f, floorY + 0.065f, 0.075f, 0xFF1E293B);
            BioSpliceMorphLayer.drawBox(pose, vc, -0.052f, floorY + 0.002f, -0.052f, 0.052f, floorY + 0.035f, 0.052f, accent);
            for (int k = 0; k < 4; k++) {
                float u = (pulsePos + k * 0.25f) % 1.0f;
                float slugY0 = strawBot + (strawTop - strawBot) * Math.max(0.0f, u - 0.07f);
                float slugY1 = strawBot + (strawTop - strawBot) * Math.min(1.0f, u + 0.07f);
                int slugCol = (TargetPaletteExtractor.colorAt(liquidPalette, pulseCycle + k) & 0x00FFFFFF) | 0xF5000000;
                BioSpliceMorphLayer.drawBeam(pose, vc, 0.0f, slugY0, 0.0f, 0.0f, slugY1, 0.0f, 0.036f, slugCol);
            }
        }
    }

    public static void renderGrapplingHookAndCuff(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float ax,
            float ay,
            float az,
            float tx,
            float ty,
            float tz,
            RestraintRigKinematics.BoxDimensions dims,
            float extend,
            float latch,
            float hookSpread,
            float upSign,
            int glowArgb,
            boolean glowing
    ) {
        renderGrapplingHookAndCuff(pose, vc, ax, ay, az, tx, ty, tz, dims, extend, latch, hookSpread, upSign, glowArgb, glowing, RestraintRigKinematics.CuffAxis.VERTICAL_Y);
    }

    public static void renderGrapplingHookAndCuff(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float ax,
            float ay,
            float az,
            float tx,
            float ty,
            float tz,
            RestraintRigKinematics.BoxDimensions dims,
            float extend,
            float latch,
            float hookSpread,
            float upSign,
            int glowArgb,
            boolean glowing,
            RestraintRigKinematics.CuffAxis cuffAxis
    ) {
        renderGrapplingHookAndCuff(pose, vc, ax, ay, az, tx, ty, tz, dims, extend, latch, hookSpread, upSign, glowArgb, glowing, RestraintRigKinematics.CuffOrientation.ofAxis(cuffAxis));
    }

    public static void renderGrapplingHookAndCuff(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float ax,
            float ay,
            float az,
            float tx,
            float ty,
            float tz,
            RestraintRigKinematics.BoxDimensions dims,
            float extend,
            float latch,
            float hookSpread,
            float upSign,
            int glowArgb,
            boolean glowing,
            RestraintRigKinematics.CuffOrientation orientation
    ) {
        if (extend <= 0.02f) {
            return;
        }
        float clampedLatch = Math.max(0.0f, Math.min(1.0f, latch));
        float spread = Math.max(0.0f, Math.min(1.0f, hookSpread));
        float dx = tx - ax;
        float dy = ty - ay;
        float dz = tz - az;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float ux = len > 1e-4f ? dx / len : 1.0f;
        float uy = len > 1e-4f ? dy / len : 0.0f;
        float uz = len > 1e-4f ? dz / len : 0.0f;

        float refX = Math.abs(uy) < 0.85f ? 0.0f : 1.0f;
        float refY = Math.abs(uy) < 0.85f ? 1.0f : 0.0f;
        float refZ = 0.0f;
        float nx = uy * refZ - uz * refY;
        float ny = uz * refX - ux * refZ;
        float nz = ux * refY - uy * refX;
        float nLen = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nLen > 1e-4f) {
            nx /= nLen;
            ny /= nLen;
            nz /= nLen;
        } else {
            nx = 0.0f;
            ny = 1.0f;
            nz = 0.0f;
        }
        float bx = uy * nz - uz * ny;
        float by = uz * nx - ux * nz;
        float bz = ux * ny - uy * nx;

        int clawMetal = 0xFF334155;
        int clawTip = 0xFFE2E8F0;
        int accent = glowing ? ((glowArgb & 0x00FFFFFF) | 0xEE000000) : 0xEE38BDF8;

        if (clampedLatch < 0.92f) {
            float clawScale = Math.max(0.28f, Math.min(1.0f, Math.max(dims.halfX(), Math.max(dims.halfY(), dims.halfZ())) / 0.15f));
            float hubOffset = 0.09f * clawScale;
            float hubX = tx - ux * hubOffset;
            float hubY = ty - uy * hubOffset;
            float hubZ = tz - uz * hubOffset;
            float hubOuter = 0.052f * clawScale;
            float hubInner = 0.028f * clawScale;
            BioSpliceMorphLayer.drawBox(pose, vc, hubX - hubOuter, hubY - hubOuter, hubZ - hubOuter, hubX + hubOuter, hubY + hubOuter, hubZ + hubOuter, 0xFF1E293B);
            BioSpliceMorphLayer.drawBox(pose, vc, hubX - hubInner, hubY - hubInner, hubZ - hubInner, hubX + hubInner, hubY + hubInner, hubZ + hubInner, accent);

            float radius = Math.max(dims.halfX(), dims.halfY()) * (0.75f + 0.85f * spread) * (1.0f - 0.25f * clampedLatch);
            float prongFwd = (0.14f + 0.08f * spread) * clawScale;
            float hookIn = (0.06f + 0.08f * clampedLatch) * clawScale;
            float minTipRadius = 0.035f * clawScale;
            float kneeHalf = 0.022f * clawScale;
            for (int i = 0; i < 4; i++) {
                float angle = (float) (i * Math.PI * 0.5 + Math.PI * 0.25);
                float c = (float) Math.cos(angle);
                float s = (float) Math.sin(angle);
                float rx = nx * c + bx * s;
                float ry = ny * c + by * s;
                float rz = nz * c + bz * s;

                float kneeX = hubX + ux * (prongFwd * 0.55f) + rx * radius;
                float kneeY = hubY + uy * (prongFwd * 0.55f) + ry * radius;
                float kneeZ = hubZ + uz * (prongFwd * 0.55f) + rz * radius;

                float tipX = hubX + ux * prongFwd + rx * Math.max(minTipRadius, radius - hookIn);
                float tipY = hubY + uy * prongFwd + ry * Math.max(minTipRadius, radius - hookIn);
                float tipZ = hubZ + uz * prongFwd + rz * Math.max(minTipRadius, radius - hookIn);

                BioSpliceMorphLayer.drawBeam(pose, vc, hubX, hubY, hubZ, kneeX, kneeY, kneeZ, 0.024f * clawScale, clawMetal);
                BioSpliceMorphLayer.drawBeam(pose, vc, kneeX, kneeY, kneeZ, tipX, tipY, tipZ, 0.017f * clawScale, clawTip);
                BioSpliceMorphLayer.drawBox(pose, vc, kneeX - kneeHalf, kneeY - kneeHalf, kneeZ - kneeHalf, kneeX + kneeHalf, kneeY + kneeHalf, kneeZ + kneeHalf, accent);
            }
        }

        if (clampedLatch > 0.35f) {
            float cuffScale = Math.min(1.0f, (clampedLatch - 0.35f) / 0.65f);
            RestraintRigKinematics.BoxDimensions scaledDims = new RestraintRigKinematics.BoxDimensions(
                    dims.halfX() * (0.75f + 0.25f * cuffScale),
                    dims.halfY() * (0.75f + 0.25f * cuffScale),
                    dims.halfZ() * (0.75f + 0.25f * cuffScale)
            );
            renderOpenRectangularBox(pose, vc, tx, ty, tz, scaledDims, clampedLatch, upSign, glowArgb, glowing, orientation);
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
            boolean glowing,
            RestraintRigKinematics.CuffOrientation orientation
    ) {
        RestraintRigKinematics.CuffOrientation resolved = orientation;
        if (Math.abs(resolved.pitchRad()) > 0.005f
                || Math.abs(resolved.yawRad()) > 0.005f
                || Math.abs(resolved.rollRad()) > 0.005f) {
            PoseStack rotated = new PoseStack();
            rotated.last().pose().set(pose.pose());
            rotated.last().normal().set(pose.normal());
            rotated.translate(tx, ty, tz);
            ClientRenderMath.rotateZYXRad(rotated, resolved.rollRad(), resolved.yawRad(), resolved.pitchRad());
            renderOpenRectangularBox(rotated.last(), vc, 0.0f, 0.0f, 0.0f, dims, latch, upSign, glowArgb, glowing);
            return;
        }
        renderOpenRectangularBox(pose, vc, tx, ty, tz, dims, latch, upSign, glowArgb, glowing);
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
            boolean glowing,
            RestraintRigKinematics.CuffAxis cuffAxis
    ) {
        if (cuffAxis == RestraintRigKinematics.CuffAxis.HORIZONTAL_Z) {
            PoseStack rotated = new PoseStack();
            rotated.last().pose().set(pose.pose());
            rotated.last().normal().set(pose.normal());
            rotated.translate(tx, ty, tz);
            ClientRenderMath.rotateXDeg(rotated, 90.0f);
            renderOpenRectangularBox(
                    rotated.last(),
                    vc,
                    0.0f, 0.0f, 0.0f,
                    new RestraintRigKinematics.BoxDimensions(dims.halfX(), dims.halfZ(), dims.halfY()),
                    latch,
                    upSign,
                    glowArgb,
                    glowing
            );
            return;
        }
        renderOpenRectangularBox(pose, vc, tx, ty, tz, dims, latch, upSign, glowArgb, glowing);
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
        float wall = Math.max(0.006f, Math.min(0.026f, Math.min(hx, hy) * 0.22f));
        float corner = Math.max(0.009f, Math.min(0.034f, Math.min(hx, hz) * 0.28f));
        float ox = hx + wall;
        float oz = hz + wall;
        int blackFrame = 0xEE0B111C;
        int blueGlass = 0x6622D3EE;
        int rail = glowing ? ((glowArgb & 0x00FFFFFF) | 0xCC000000) : 0xBB22D3EE;

        float minY = ty - hy;
        float maxY = ty + hy;
        float botY = upSign > 0.0f ? minY - wall : maxY;
        float botTopY = upSign > 0.0f ? minY : maxY + wall;

        BioSpliceMorphLayer.drawBox(pose, vc, tx - ox, botY, tz - oz, tx + ox, botTopY, tz - oz + corner, blackFrame);
        BioSpliceMorphLayer.drawBox(pose, vc, tx - ox, botY, tz + oz - corner, tx + ox, botTopY, tz + oz, blackFrame);
        BioSpliceMorphLayer.drawBox(pose, vc, tx - ox, botY, tz - oz + corner, tx - ox + corner, botTopY, tz + oz - corner, blackFrame);
        BioSpliceMorphLayer.drawBox(pose, vc, tx + ox - corner, botY, tz - oz + corner, tx + ox, botTopY, tz + oz - corner, blackFrame);

        BioSpliceMorphLayer.drawBox(pose, vc, tx - ox, minY, tz - oz, tx - ox + corner, maxY, tz - oz + corner, blackFrame);
        BioSpliceMorphLayer.drawBox(pose, vc, tx + ox - corner, minY, tz - oz, tx + ox, maxY, tz - oz + corner, blackFrame);
        BioSpliceMorphLayer.drawBox(pose, vc, tx - ox, minY, tz + oz - corner, tx - ox + corner, maxY, tz + oz, blackFrame);
        BioSpliceMorphLayer.drawBox(pose, vc, tx + ox - corner, minY, tz + oz - corner, tx + ox, maxY, tz + oz, blackFrame);

        float latchSlide = (1.0f - Math.max(0.0f, Math.min(1.0f, latch))) * (hy * 0.85f);
        float topBase = upSign > 0.0f ? (maxY + latchSlide) : (minY - wall - latchSlide);
        float topEnd = upSign > 0.0f ? (maxY + wall + latchSlide) : (minY - latchSlide);
        float slotGap = Math.max(0.010f, hx * 0.32f);
        BioSpliceMorphLayer.drawBox(pose, vc, tx - ox, topBase, tz - oz, tx - slotGap, topEnd, tz - oz + corner, blackFrame);
        BioSpliceMorphLayer.drawBox(pose, vc, tx + slotGap, topBase, tz - oz, tx + ox, topEnd, tz - oz + corner, blackFrame);
        BioSpliceMorphLayer.drawBox(pose, vc, tx - ox, topBase, tz + oz - corner, tx - slotGap, topEnd, tz + oz, blackFrame);
        BioSpliceMorphLayer.drawBox(pose, vc, tx + slotGap, topBase, tz + oz - corner, tx + ox, topEnd, tz + oz, blackFrame);
        BioSpliceMorphLayer.drawBox(pose, vc, tx - ox, topBase, tz - oz + corner, tx - ox + corner, topEnd, tz + oz - corner, blackFrame);
        BioSpliceMorphLayer.drawBox(pose, vc, tx + ox - corner, topBase, tz - oz + corner, tx + ox, topEnd, tz + oz - corner, blackFrame);

        float gMinX = tx - ox + corner;
        float gMaxX = tx + ox - corner;
        float gMinZ = tz - oz + corner;
        float gMaxZ = tz + oz - corner;
        float glassThin = Math.max(0.008f, wall * 0.55f);
        if (gMaxZ > gMinZ + 0.004f) {
            BioSpliceMorphLayer.drawBox(pose, vc, tx - hx - glassThin, minY, gMinZ, tx - hx, maxY, gMaxZ, blueGlass);
            BioSpliceMorphLayer.drawBox(pose, vc, tx + hx, minY, gMinZ, tx + hx + glassThin, maxY, gMaxZ, blueGlass);
        }
        if (gMaxX > gMinX + 0.004f) {
            BioSpliceMorphLayer.drawBox(pose, vc, gMinX, minY, tz - hz - glassThin, gMaxX, maxY, tz - hz, blueGlass);
            BioSpliceMorphLayer.drawBox(pose, vc, gMinX, minY, tz + hz, gMaxX, maxY, tz + hz + glassThin, blueGlass);
        }

        float trim = Math.max(0.005f, Math.min(0.010f, wall * 0.38f));
        BioSpliceMorphLayer.drawBox(pose, vc, tx - ox - trim, ty - trim, tz - oz - trim, tx - ox + corner, ty + trim, tz + oz + trim, rail);
        BioSpliceMorphLayer.drawBox(pose, vc, tx + ox - corner, ty - trim, tz - oz - trim, tx + ox + trim, ty + trim, tz + oz + trim, rail);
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
                tubeSlide, pinDepth, boxHalfY, upSign, fluidArgb, injecting, 0.0f, new int[0], 0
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
            int[] liquidPalette, int pulseCycle) {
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
        renderParallelInjectorTubeAndPin(
                pose, vc, ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz,
                tubeSlide, pinDepth, boxHalfX, boxHalfY, upSign, fluidArgb, injecting,
                pulsePos, liquidPalette, pulseCycle, inwardX, horizontalLimb, false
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
            boolean horizontalLimb,
            boolean retracting
    ) {
        renderParallelInjectorTubeAndPin(
                pose, vc,
                ax, ay, az,
                j1x, j1y, j1z,
                j2x, j2y, j2z,
                tx, ty, tz,
                tubeSlide, pinDepth, boxHalfX, boxHalfY, upSign, fluidArgb,
                injecting, pulsePos, liquidPalette, pulseCycle,
                inwardX, horizontalLimb, retracting, false
        );
    }

    public static void renderParallelInjectorTubeAndPin(
            PoseStack.Pose pose,
            VertexConsumer vc,
            float ax, float ay, float az,
            float j1x, float j1y, float j1z,
            float j2x, float j2y, float j2z,
            float tx, float ty, float tz,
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
            boolean horizontalLimb,
            boolean retracting,
            boolean centerCoreTarget
    ) {
        if (tubeSlide <= 0.01f && pinDepth <= 0.01f) {
            return;
        }
        float slide = Math.max(0.0f, Math.min(1.0f, tubeSlide));
        float headFrac = 0.14f + 0.86f * slide;
        int housing = 0xCC1E293B;
        int idleCore = 0xAA0E7490;
        int fluidCore = injecting ? ((fluidArgb & 0x00FFFFFF) | 0xCC000000) : idleCore;
        float turns = 2.75f;
        float tubeScale = Math.max(0.30f, Math.min(1.0f, Math.max(boxHalfX, boxHalfY) / 0.15f));
        float helixRadius = centerCoreTarget
                ? Math.max(0.028f, Math.min(0.092f, Math.min(boxHalfX, boxHalfY) * 0.78f))
                : 0.092f * tubeScale;
        float handedness = inwardX < 0.0f ? -1.0f : 1.0f;

        int segs = 24;
        float[] prev = evalHelixPoint(ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz, 0.0f, turns, helixRadius, handedness, upSign, boxHalfY);
        for (int i = 1; i <= segs; i++) {
            float f = headFrac * (i / (float) segs);
            float[] cur = evalHelixPoint(ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz, f, turns, helixRadius, handedness, upSign, boxHalfY);
            BioSpliceMorphLayer.drawBeam(pose, vc, prev[0], prev[1], prev[2], cur[0], cur[1], cur[2], 0.025f * tubeScale, housing);
            BioSpliceMorphLayer.drawBeam(pose, vc, prev[0], prev[1], prev[2], cur[0], cur[1], cur[2], 0.014f * tubeScale, fluidCore);
            prev = cur;
        }

        if (injecting && headFrac > 0.40f) {
            for (int k = 0; k < 3; k++) {
                float p = ((pulsePos + k / 3.0f) % 1.0f) * headFrac;
                float pNext = Math.min(headFrac, p + 0.08f * headFrac);
                float[] s0 = evalHelixPoint(ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz, p, turns, helixRadius, handedness, upSign, boxHalfY);
                float[] s1 = evalHelixPoint(ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz, pNext, turns, helixRadius, handedness, upSign, boxHalfY);
                int pulseArgb = (liquidPalette.length > 0)
                        ? dev.biosplice.morph.TargetPaletteExtractor.colorAt(liquidPalette, pulseCycle + k)
                        : ((fluidArgb & 0x00FFFFFF) | 0xFF000000);
                BioSpliceMorphLayer.drawBeam(pose, vc, s0[0], s0[1], s0[2], s1[0], s1[1], s1[2], 0.035f * tubeScale, pulseArgb);
            }
        }

        RestraintRigKinematics.InjectorStrikePose strike = RestraintRigKinematics.computeStrikePose(tubeSlide, pinDepth, retracting);
        float baseHeadX = prev[0];
        float baseHeadY = prev[1];
        float baseHeadZ = prev[2];

        RestraintRigKinematics.InjectionTargetMode targetMode = centerCoreTarget
                ? RestraintRigKinematics.InjectionTargetMode.CENTER_CORE
                : RestraintRigKinematics.InjectionTargetMode.LIMB_SHAFT;
        float pinScale = RestraintRigKinematics.computeInjectorPinScale(boxHalfX, boxHalfY, targetMode);
        float vx = RestraintRigKinematics.computePinTargetX(tx, boxHalfX, inwardX, horizontalLimb, targetMode);
        float vy = RestraintRigKinematics.computePinTargetY(ty, boxHalfY, upSign, horizontalLimb, targetMode);
        float vz = tz;
        float outX;
        float outZ = 0.0f;
        if (targetMode == RestraintRigKinematics.InjectionTargetMode.CENTER_CORE) {
            float armDx = ax - tx;
            float armDz = az - tz;
            float armHorizLen = (float) Math.sqrt(armDx * armDx + armDz * armDz);
            if (armHorizLen > 1e-4f) {
                outX = armDx / armHorizLen;
                outZ = armDz / armHorizLen;
            } else {
                outX = -inwardX;
            }
        } else {
            outX = -inwardX;
        }

        float liftY = upSign * (0.20f * strike.rearBack() + 0.06f * strike.recoil()) * pinScale;
        float pullBackMag = (0.14f * strike.rearBack() + 0.09f * strike.recoil()) * pinScale;
        float pullBackX = outX * pullBackMag;
        float pullBackZ = outZ * pullBackMag;
        float lungeFrac = strike.lunge() * 0.34f;
        float headX = baseHeadX + pullBackX + (vx - baseHeadX) * lungeFrac;
        float headY = baseHeadY + liftY + (vy - baseHeadY) * lungeFrac;
        float headZ = baseHeadZ + pullBackZ + (vz - baseHeadZ) * lungeFrac;

        if (strike.rearBack() > 0.01f || strike.lunge() > 0.01f || strike.recoil() > 0.01f) {
            float midX = (baseHeadX + headX) * 0.5f + outX * 0.04f * strike.rearBack() * pinScale;
            float midY = (baseHeadY + headY) * 0.5f + upSign * 0.08f * strike.rearBack() * pinScale;
            float midZ = (baseHeadZ + headZ) * 0.5f + outZ * 0.04f * strike.rearBack() * pinScale;
            BioSpliceMorphLayer.drawBeam(pose, vc, baseHeadX, baseHeadY, baseHeadZ, midX, midY, midZ, 0.027f * pinScale, 0xFF334155);
            BioSpliceMorphLayer.drawBeam(pose, vc, midX, midY, midZ, headX, headY, headZ, 0.029f * pinScale, 0xFF475569);
        }

        float headHalf = 0.038f * pinScale;
        int headCol = strike.motion() == RestraintRigKinematics.InjectorMotion.STRIKING ? 0xFF94A3B8 : 0xFF64748B;
        BioSpliceMorphLayer.drawBox(pose, vc, headX - headHalf, headY - headHalf, headZ - headHalf, headX + headHalf, headY + headHalf, headZ + headHalf, headCol);

        float jawOpen = (0.024f + 0.042f * Math.max(strike.rearBack(), strike.pinExpose() * 0.5f)) * pinScale;
        float aimDx = vx - headX;
        float aimDy = vy - headY;
        float aimDz = vz - headZ;
        float aimLen = (float) Math.sqrt(aimDx * aimDx + aimDy * aimDy + aimDz * aimDz);
        float ux = aimLen > 1e-4f ? aimDx / aimLen : (centerCoreTarget ? -outX : inwardX);
        float uy = aimLen > 1e-4f ? aimDy / aimLen : -upSign;
        float uz = aimLen > 1e-4f ? aimDz / aimLen : (centerCoreTarget ? -outZ : 0.0f);
        float jawFwd = targetMode == RestraintRigKinematics.InjectionTargetMode.CENTER_CORE
                ? Math.min(0.068f * pinScale, Math.max(0.016f, aimLen * 0.45f))
                : 0.068f * pinScale;
        for (float sign : new float[]{-1.0f, 1.0f}) {
            float jx = headX + ux * jawFwd;
            float jy = headY + uy * jawFwd;
            float jz = headZ + uz * jawFwd + sign * jawOpen;
            BioSpliceMorphLayer.drawBeam(pose, vc, headX, headY, headZ + sign * 0.022f * pinScale, jx, jy, jz, 0.014f * pinScale, 0xFF1E293B);
        }

        if (strike.pinExpose() > 0.01f || strike.lunge() > 0.01f) {
            float pinReach = Math.max(strike.pinExpose() * 0.32f, strike.lunge());
            float tipX = headX + (vx - headX) * pinReach;
            float tipY = headY + (vy - headY) * pinReach;
            float tipZ = headZ + (vz - headZ) * pinReach;
            float collarFrac = Math.min(0.28f, pinReach * 0.35f);
            float colX = headX + (vx - headX) * collarFrac;
            float colY = headY + (vy - headY) * collarFrac;
            float colZ = headZ + (vz - headZ) * collarFrac;
            BioSpliceMorphLayer.drawBeam(pose, vc, headX, headY, headZ, colX, colY, colZ, 0.021f * pinScale, 0xFF334155);
            BioSpliceMorphLayer.drawBeam(pose, vc, headX, headY, headZ, tipX, tipY, tipZ, 0.011f * pinScale, 0xFFE2E8F0);
            if (injecting && strike.lunge() > 0.5f) {
                float pf0 = pulsePos;
                float pf1 = Math.min(1.0f, pulsePos + 0.35f);
                float px0 = headX + (tipX - headX) * pf0;
                float py0 = headY + (tipY - headY) * pf0;
                float pz0 = headZ + (tipZ - headZ) * pf0;
                float px1 = headX + (tipX - headX) * pf1;
                float py1 = headY + (tipY - headY) * pf1;
                float pz1 = headZ + (tipZ - headZ) * pf1;
                int tipPulseCol = (liquidPalette.length > 0)
                        ? dev.biosplice.morph.TargetPaletteExtractor.colorAt(liquidPalette, pulseCycle)
                        : ((fluidArgb & 0x00FFFFFF) | 0xFF000000);
                BioSpliceMorphLayer.drawBeam(pose, vc, px0, py0, pz0, px1, py1, pz1, 0.019f * pinScale, tipPulseCol);
                dev.biosplice.morph.PodTransformationFxPlan.PulseArrivalSample arrival =
                        dev.biosplice.morph.PodTransformationFxPlan.evaluatePulseArrival(pulsePos, headFrac, true);
                PodEffectsRenderer.renderPulseArrivalFlash(pose, vc, tipX, tipY, tipZ, arrival.arrivalFlash(), tipPulseCol);
            }
            int tipGlow = injecting ? ((fluidArgb & 0x00FFFFFF) | 0xFF000000) : 0xFF67E8F9;
            float tipHalf = RestraintRigKinematics.computeSafePinTipHalf(boxHalfX, boxHalfY, pinScale, targetMode);
            BioSpliceMorphLayer.drawBox(pose, vc, tipX - tipHalf, tipY - tipHalf, tipZ - tipHalf, tipX + tipHalf, tipY + tipHalf, tipZ + tipHalf, tipGlow);
        }
    }

    private static float[] evalHelixPoint(
            float ax, float ay, float az,
            float j1x, float j1y, float j1z,
            float j2x, float j2y, float j2z,
            float tx, float ty, float tz,
            float f,
            float turns,
            float radius,
            float handedness,
            float upSign,
            float boxHalfY
    ) {
        float[] p = evalArmSegment(ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz, f);
        float fNext = Math.min(1.0f, f + 0.02f);
        float fPrev = Math.max(0.0f, f - 0.02f);
        float[] p0 = evalArmSegment(ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz, fPrev);
        float[] p1 = evalArmSegment(ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz, fNext);
        float dx = p1[0] - p0[0];
        float dy = p1[1] - p0[1];
        float dz = p1[2] - p0[2];
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float ux = len > 1e-4f ? dx / len : 1.0f;
        float uy = len > 1e-4f ? dy / len : 0.0f;
        float uz = len > 1e-4f ? dz / len : 0.0f;

        float refX = Math.abs(uy) < 0.85f ? 0.0f : 1.0f;
        float refY = Math.abs(uy) < 0.85f ? 1.0f : 0.0f;
        float refZ = 0.0f;

        float nx = uy * refZ - uz * refY;
        float ny = uz * refX - ux * refZ;
        float nz = ux * refY - uy * refX;
        float nLen = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nLen > 1e-4f) {
            nx /= nLen;
            ny /= nLen;
            nz /= nLen;
        } else {
            nx = 0.0f;
            ny = 1.0f;
            nz = 0.0f;
        }
        float bx = uy * nz - uz * ny;
        float by = uz * nx - ux * nz;
        float bz = ux * ny - uy * nx;

        float startEnv = Math.min(1.0f, f / 0.12f);
        float endRadius = Math.max(radius, boxHalfY + 0.055f);
        float r = (radius + (endRadius - radius) * (f * f)) * startEnv;
        float theta = (float) (f * turns * Math.PI * 2.0 * handedness);
        float cos = (float) Math.cos(theta);
        float sin = (float) Math.sin(theta);
        float tipLift = f > 0.85f ? ((f - 0.85f) / 0.15f) * upSign * (boxHalfY + 0.055f) : 0.0f;
        float helixBlend = f > 0.85f ? 1.0f - ((f - 0.85f) / 0.15f) * 0.65f : 1.0f;
        return new float[]{
                p[0] + (nx * cos + bx * sin) * r * helixBlend,
                p[1] + (ny * cos + by * sin) * r * helixBlend + tipLift,
                p[2] + (nz * cos + bz * sin) * r * helixBlend
        };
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

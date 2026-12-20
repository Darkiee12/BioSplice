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
        float open = Math.max(0.0f, Math.min(1.15f, openFrac));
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

        int bezel = 0xFF0F172A;
        int petalCol = 0xFF334155;
        int bayGlow = active ? ((glowArgb & 0x00FFFFFF) | 0xDD000000) : 0xCC22D3EE;
        BioSpliceMorphLayer.drawBox(pose, vc, ax - 0.145f, ay - 0.145f, az - 0.145f, ax + 0.145f, ay + 0.145f, az + 0.145f, bezel);

        if (open > 0.04f) {
            float glowR = 0.055f + 0.060f * Math.min(1.0f, open);
            float gx = ax + ux * 0.05f;
            float gy = ay + uy * 0.05f;
            float gz = az + uz * 0.05f;
            BioSpliceMorphLayer.drawBox(pose, vc, gx - glowR, gy - glowR, gz - glowR, gx + glowR, gy + glowR, gz + glowR, bayGlow);
        }

        float slide = 0.055f + 0.115f * open;
        float fwd = 0.075f + 0.035f * open;
        float[][] dirs = {{1.0f, 0.0f}, {-1.0f, 0.0f}, {0.0f, 1.0f}, {0.0f, -1.0f}};
        for (float[] d : dirs) {
            float px = ax + ux * fwd + (nx * d[0] + bx * d[1]) * slide;
            float py = ay + uy * fwd + (ny * d[0] + by * d[1]) * slide;
            float pz = az + uz * fwd + (nz * d[0] + bz * d[1]) * slide;
            float tipX = px + ux * 0.045f + (nx * d[0] + bx * d[1]) * 0.035f;
            float tipY = py + uy * 0.045f + (ny * d[0] + by * d[1]) * 0.035f;
            float tipZ = pz + uz * 0.045f + (nz * d[0] + bz * d[1]) * 0.035f;
            BioSpliceMorphLayer.drawBeam(pose, vc, px, py, pz, tipX, tipY, tipZ, 0.038f, petalCol);
            if (open > 0.08f) {
                BioSpliceMorphLayer.drawBox(pose, vc, tipX - 0.016f, tipY - 0.016f, tipZ - 0.016f, tipX + 0.016f, tipY + 0.016f, tipZ + 0.016f, bayGlow);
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
            float hubX = tx - ux * 0.09f;
            float hubY = ty - uy * 0.09f;
            float hubZ = tz - uz * 0.09f;
            BioSpliceMorphLayer.drawBox(pose, vc, hubX - 0.052f, hubY - 0.052f, hubZ - 0.052f, hubX + 0.052f, hubY + 0.052f, hubZ + 0.052f, 0xFF1E293B);
            BioSpliceMorphLayer.drawBox(pose, vc, hubX - 0.028f, hubY - 0.028f, hubZ - 0.028f, hubX + 0.028f, hubY + 0.028f, hubZ + 0.028f, accent);

            float radius = Math.max(dims.halfX(), dims.halfY()) * (0.75f + 0.85f * spread) * (1.0f - 0.25f * clampedLatch);
            float prongFwd = 0.14f + 0.08f * spread;
            float hookIn = 0.06f + 0.08f * clampedLatch;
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

                float tipX = hubX + ux * prongFwd + rx * Math.max(0.035f, radius - hookIn);
                float tipY = hubY + uy * prongFwd + ry * Math.max(0.035f, radius - hookIn);
                float tipZ = hubZ + uz * prongFwd + rz * Math.max(0.035f, radius - hookIn);

                BioSpliceMorphLayer.drawBeam(pose, vc, hubX, hubY, hubZ, kneeX, kneeY, kneeZ, 0.024f, clawMetal);
                BioSpliceMorphLayer.drawBeam(pose, vc, kneeX, kneeY, kneeZ, tipX, tipY, tipZ, 0.017f, clawTip);
                BioSpliceMorphLayer.drawBox(pose, vc, kneeX - 0.022f, kneeY - 0.022f, kneeZ - 0.022f, kneeX + 0.022f, kneeY + 0.022f, kneeZ + 0.022f, accent);
            }
        }

        if (clampedLatch > 0.35f) {
            float cuffScale = Math.min(1.0f, (clampedLatch - 0.35f) / 0.65f);
            RestraintRigKinematics.BoxDimensions scaledDims = new RestraintRigKinematics.BoxDimensions(
                    dims.halfX() * (0.75f + 0.25f * cuffScale),
                    dims.halfY() * (0.75f + 0.25f * cuffScale),
                    dims.halfZ() * (0.75f + 0.25f * cuffScale)
            );
            renderOpenRectangularBox(pose, vc, tx, ty, tz, scaledDims, clampedLatch, upSign, glowArgb, glowing);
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
        if (tubeSlide <= 0.01f && pinDepth <= 0.01f) {
            return;
        }
        float slide = Math.max(0.0f, Math.min(1.0f, tubeSlide));
        float headFrac = 0.14f + 0.86f * slide;
        int housing = 0xCC1E293B;
        int idleCore = 0xAA0E7490;
        int fluidCore = injecting ? ((fluidArgb & 0x00FFFFFF) | 0xCC000000) : idleCore;
        float turns = 2.75f;
        float helixRadius = 0.092f;
        float handedness = inwardX < 0.0f ? -1.0f : 1.0f;

        int segs = 24;
        float[] prev = evalHelixPoint(ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz, 0.0f, turns, helixRadius, handedness, upSign, boxHalfY);
        for (int i = 1; i <= segs; i++) {
            float f = headFrac * (i / (float) segs);
            float[] cur = evalHelixPoint(ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz, f, turns, helixRadius, handedness, upSign, boxHalfY);
            BioSpliceMorphLayer.drawBeam(pose, vc, prev[0], prev[1], prev[2], cur[0], cur[1], cur[2], 0.025f, housing);
            BioSpliceMorphLayer.drawBeam(pose, vc, prev[0], prev[1], prev[2], cur[0], cur[1], cur[2], 0.014f, fluidCore);
            prev = cur;
        }

        if (injecting && headFrac > 0.40f) {
            for (int k = 0; k < 3; k++) {
                float p = ((pulsePos + k / 3.0f) % 1.0f) * headFrac;
                float pNext = Math.min(headFrac, p + 0.08f * headFrac);
                float[] s0 = evalHelixPoint(ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz, p, turns, helixRadius, handedness, upSign, boxHalfY);
                float[] s1 = evalHelixPoint(ax, ay, az, j1x, j1y, j1z, j2x, j2y, j2z, tx, ty, tz, pNext, turns, helixRadius, handedness, upSign, boxHalfY);
                int pulseArgb = (liquidPalette != null && liquidPalette.length > 0)
                        ? dev.biosplice.morph.TargetPaletteExtractor.colorAt(liquidPalette, pulseCycle + k)
                        : ((fluidArgb & 0x00FFFFFF) | 0xFF000000);
                BioSpliceMorphLayer.drawBeam(pose, vc, s0[0], s0[1], s0[2], s1[0], s1[1], s1[2], 0.035f, pulseArgb);
            }
        }

        RestraintRigKinematics.InjectorStrikePose strike = RestraintRigKinematics.computeStrikePose(tubeSlide, pinDepth, retracting);
        float baseHeadX = prev[0];
        float baseHeadY = prev[1];
        float baseHeadZ = prev[2];

        float vx;
        float vy;
        float vz = tz;
        if (horizontalLimb) {
            vx = tx + inwardX * (boxHalfX + 0.115f);
            vy = ty;
        } else {
            vx = tx + inwardX * 0.045f;
            vy = ty + upSign * (boxHalfY + 0.024f);
        }

        float outX = -inwardX;
        float liftY = upSign * (0.20f * strike.rearBack() + 0.06f * strike.recoil());
        float pullBackX = outX * (0.14f * strike.rearBack() + 0.09f * strike.recoil());
        float lungeFrac = strike.lunge() * 0.34f;
        float headX = baseHeadX + pullBackX + (vx - baseHeadX) * lungeFrac;
        float headY = baseHeadY + liftY + (vy - baseHeadY) * lungeFrac;
        float headZ = baseHeadZ + (vz - baseHeadZ) * lungeFrac;

        if (strike.rearBack() > 0.01f || strike.lunge() > 0.01f || strike.recoil() > 0.01f) {
            float midX = (baseHeadX + headX) * 0.5f + outX * 0.04f * strike.rearBack();
            float midY = (baseHeadY + headY) * 0.5f + upSign * 0.08f * strike.rearBack();
            float midZ = (baseHeadZ + headZ) * 0.5f;
            BioSpliceMorphLayer.drawBeam(pose, vc, baseHeadX, baseHeadY, baseHeadZ, midX, midY, midZ, 0.027f, 0xFF334155);
            BioSpliceMorphLayer.drawBeam(pose, vc, midX, midY, midZ, headX, headY, headZ, 0.029f, 0xFF475569);
        }

        int headCol = strike.motion() == RestraintRigKinematics.InjectorMotion.STRIKING ? 0xFF94A3B8 : 0xFF64748B;
        BioSpliceMorphLayer.drawBox(pose, vc, headX - 0.038f, headY - 0.038f, headZ - 0.038f, headX + 0.038f, headY + 0.038f, headZ + 0.038f, headCol);

        float jawOpen = 0.024f + 0.042f * Math.max(strike.rearBack(), strike.pinExpose() * 0.5f);
        float aimDx = vx - headX;
        float aimDy = vy - headY;
        float aimDz = vz - headZ;
        float aimLen = (float) Math.sqrt(aimDx * aimDx + aimDy * aimDy + aimDz * aimDz);
        float ux = aimLen > 1e-4f ? aimDx / aimLen : inwardX;
        float uy = aimLen > 1e-4f ? aimDy / aimLen : -upSign;
        float uz = aimLen > 1e-4f ? aimDz / aimLen : 0.0f;
        float jawFwd = 0.068f;
        for (float sign : new float[]{-1.0f, 1.0f}) {
            float jx = headX + ux * jawFwd;
            float jy = headY + uy * jawFwd;
            float jz = headZ + uz * jawFwd + sign * jawOpen;
            BioSpliceMorphLayer.drawBeam(pose, vc, headX, headY, headZ + sign * 0.022f, jx, jy, jz, 0.014f, 0xFF1E293B);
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
            BioSpliceMorphLayer.drawBeam(pose, vc, headX, headY, headZ, colX, colY, colZ, 0.021f, 0xFF334155);
            BioSpliceMorphLayer.drawBeam(pose, vc, headX, headY, headZ, tipX, tipY, tipZ, 0.011f, 0xFFE2E8F0);
            if (injecting && strike.lunge() > 0.5f) {
                float pf0 = pulsePos;
                float pf1 = Math.min(1.0f, pulsePos + 0.35f);
                float p0x = headX + (tipX - headX) * pf0;
                float p0y = headY + (tipY - headY) * pf0;
                float p0z = headZ + (tipZ - headZ) * pf0;
                float p1x = headX + (tipX - headX) * pf1;
                float p1y = headY + (tipY - headY) * pf1;
                float p1z = headZ + (tipZ - headZ) * pf1;
                int pinPulse = (liquidPalette != null && liquidPalette.length > 0)
                        ? dev.biosplice.morph.TargetPaletteExtractor.colorAt(liquidPalette, pulseCycle)
                        : ((fluidArgb & 0x00FFFFFF) | 0xFF000000);
                BioSpliceMorphLayer.drawBeam(pose, vc, p0x, p0y, p0z, p1x, p1y, p1z, 0.019f, pinPulse);
            }
            int tipGlow = injecting ? ((fluidArgb & 0x00FFFFFF) | 0xFF000000) : 0xFF67E8F9;
            BioSpliceMorphLayer.drawBox(pose, vc, tipX - 0.015f, tipY - 0.015f, tipZ - 0.015f, tipX + 0.015f, tipY + 0.015f, tipZ + 0.015f, tipGlow);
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

    public static void renderLimblessCoreArm(
            net.minecraft.world.entity.LivingEntity subject,
            String targetMobId,
            RestraintRigKinematics.ArmRigState coreRig,
            boolean injecting,
            float pulsePos,
            int[] liquidPalette,
            int pulseCycle,
            PoseStack.Pose pose,
            VertexConsumer vc
    ) {
        float extend = Math.max(0.0f, coreRig.boxExtend());
        float targetW = 0.6f;
        float targetH = 0.6f;
        net.minecraft.resources.Identifier parsedId = targetMobId != null && !targetMobId.isBlank()
                ? net.minecraft.resources.Identifier.tryParse(targetMobId)
                : null;
        var entityTypeOpt = parsedId != null
                ? net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(parsedId)
                : java.util.Optional.<net.minecraft.world.entity.EntityType<?>>empty();
        if (entityTypeOpt.isPresent()) {
            net.minecraft.world.entity.EntityDimensions dims = entityTypeOpt.get().getDimensions();
            targetW = dims.width();
            targetH = dims.height();
        } else if (subject != null) {
            float pehkuiW = Math.max(0.15f, virtuoel.pehkui.api.ScaleTypes.WIDTH.getScaleData(subject).getScale());
            float pehkuiH = Math.max(0.15f, virtuoel.pehkui.api.ScaleTypes.HEIGHT.getScaleData(subject).getScale());
            targetW = subject.getBbWidth() / pehkuiW;
            targetH = subject.getBbHeight() / pehkuiH;
        }
        RestraintRigKinematics.BoxDimensions coreDims = RestraintRigKinematics.computeLimblessCoreDimensions(targetW, targetH);

        float ax = 0.0f;
        float ay = 0.35f;
        float az = 1.42f;
        float goalX = 0.0f;
        float goalY = 0.38f;
        float goalZ = Math.max(0.10f, coreDims.halfZ() * 1.15f);

        float tx = ax + (goalX - ax) * extend;
        float ty = ay + (goalY - ay) * extend;
        float tz = az + (goalZ - az) * extend;
        float bendY = -0.14f * (0.35f + 0.65f * extend);
        float j1x = ax + (tx - ax) * 0.35f;
        float j1y = ay + (ty - ay) * 0.35f + bendY;
        float j1z = az + (tz - az) * 0.35f;
        float j2x = ax + (tx - ax) * 0.70f;
        float j2y = ay + (ty - ay) * 0.70f + bendY * 0.55f;
        float j2z = az + (tz - az) * 0.70f;

        int primaryFluid = dev.biosplice.morph.TargetPaletteExtractor.colorAt(liquidPalette, pulseCycle + 3);
        renderWallAperture(
                pose, vc, ax, ay, az, goalX, goalY, goalZ,
                coreRig.apertureOpen(), primaryFluid, injecting && extend > 0.45f
        );
        if (extend > 0.02f) {
            float radiusScale = Math.max(0.55f, Math.min(1.15f, coreDims.halfX() / 0.135f));
            BioSpliceMorphLayer.drawBeam(pose, vc, ax, ay, az, j1x, j1y, j1z, 0.056f * radiusScale, 0xFF334155);
            BioSpliceMorphLayer.drawBeam(pose, vc, j1x, j1y, j1z, j2x, j2y, j2z, 0.044f * radiusScale, 0xFF283548);
            BioSpliceMorphLayer.drawBeam(pose, vc, j2x, j2y, j2z, tx, ty, tz, 0.032f * radiusScale, 0xFF1E293B);
            float j1Half = 0.064f * radiusScale;
            float j2Half = 0.054f * radiusScale;
            BioSpliceMorphLayer.drawBox(pose, vc, j1x - j1Half, j1y - j1Half, j1z - j1Half, j1x + j1Half, j1y + j1Half, j1z + j1Half, 0xFF475569);
            BioSpliceMorphLayer.drawBox(pose, vc, j2x - j2Half, j2y - j2Half, j2z - j2Half, j2x + j2Half, j2y + j2Half, j2z + j2Half, 0xFF475569);
        }

        renderGrapplingHookAndCuff(
                pose, vc, ax, ay, az, tx, ty, tz, coreDims, extend, coreRig.boxLatch(),
                coreRig.hookSpread(), -1.0f, primaryFluid, injecting && extend > 0.65f
        );

        float tubeSlide = coreRig.tubeSlide();
        float pinDepth = coreRig.pinDepth();
        if (extend > 0.85f && (tubeSlide > 0.01f || pinDepth > 0.01f)) {
            renderParallelInjectorTubeAndPin(
                    pose, vc,
                    ax, ay, az,
                    j1x, j1y, j1z,
                    j2x, j2y, j2z,
                    tx, ty, tz,
                    tubeSlide, pinDepth, coreDims.halfX(), coreDims.halfY(), -1.0f, primaryFluid,
                    injecting && extend > 0.65f, pulsePos, liquidPalette, pulseCycle + 3,
                    0.0f, coreRig.retracting()
            );
        }
    }
}

package dev.biosplice.domain.rig;

import dev.biosplice.morph.MorphProportionMath;

public final class OrientedHeadVolume {
    public static final float PITCH_THRESHOLD_RAD = 0.08f;
    public static final float MAX_HEAD_PITCH_RAD = 1.35f;
    private static final float EPSILON = 1.0e-5f;

    private OrientedHeadVolume() {}

    public sealed interface HeadOrientation permits
            HeadOrientation.Neutral,
            HeadOrientation.Pitched {
        enum Neutral implements HeadOrientation { INSTANCE }

        record Pitched(
                float pitchRad,
                float yawRad,
                float rollRad,
                float m00,
                float m01,
                float m02,
                float m10,
                float m11,
                float m12,
                float m20,
                float m21,
                float m22
        ) implements HeadOrientation {}

        static HeadOrientation fromRotationColumns(
                float m00, float m01, float m02,
                float m10, float m11, float m12,
                float m20, float m21, float m22
        ) {
            float sx = (float) Math.sqrt(m00 * m00 + m01 * m01 + m02 * m02);
            float sy = (float) Math.sqrt(m10 * m10 + m11 * m11 + m12 * m12);
            float sz = (float) Math.sqrt(m20 * m20 + m21 * m21 + m22 * m22);
            if (sx <= EPSILON || sy <= EPSILON || sz <= EPSILON) {
                return Neutral.INSTANCE;
            }
            float r00 = m00 / sx;
            float r01 = m01 / sx;
            float r02 = m02 / sx;
            float r10 = m10 / sy;
            float r11 = m11 / sy;
            float r12 = m12 / sy;
            float r20 = m20 / sz;
            float r21 = m21 / sz;
            float r22 = m22 / sz;
            float rawPitch = (float) Math.atan2(r12, r11);
            float rawYaw = (float) Math.atan2(-r02, Math.hypot(r00, r01));
            float rawRoll = (float) Math.atan2(r01, r00);
            if (!Float.isFinite(rawPitch) || !Float.isFinite(rawYaw) || !Float.isFinite(rawRoll)) {
                return Neutral.INSTANCE;
            }
            if (Math.abs(rawPitch) < PITCH_THRESHOLD_RAD && Math.abs(rawRoll) < PITCH_THRESHOLD_RAD) {
                return Neutral.INSTANCE;
            }
            float clampedPitch = Math.max(-MAX_HEAD_PITCH_RAD, Math.min(MAX_HEAD_PITCH_RAD, rawPitch));
            return new Pitched(
                    clampedPitch,
                    rawYaw,
                    rawRoll,
                    r00, r01, r02,
                    r10, r11, r12,
                    r20, r21, r22
            );
        }

        default float pitchRad() {
            return switch (this) {
                case Neutral _ -> 0.0f;
                case Pitched p -> p.pitchRad();
            };
        }

        default float blendedPitchRad(float headProgress) {
            return pitchRad() * MorphProportionMath.smoothRange(headProgress, 0.12f, 0.62f);
        }
    }

    public record OrientedHeadBox(
            float centerX,
            float centerY,
            float centerZ,
            float halfX,
            float halfY,
            float halfZ,
            float pivotX,
            float pivotY,
            float pivotZ,
            HeadOrientation orientation
    ) {
        public OrientedHeadBox {
            halfX = Math.max(0.0f, Float.isFinite(halfX) ? halfX : 0.0f);
            halfY = Math.max(0.0f, Float.isFinite(halfY) ? halfY : 0.0f);
            halfZ = Math.max(0.0f, Float.isFinite(halfZ) ? halfZ : 0.0f);
        }

        public float localWidth() {
            return halfX * 2.0f;
        }

        public float localHeight() {
            return halfY * 2.0f;
        }

        public float localDepth() {
            return halfZ * 2.0f;
        }

        public void transformCorner(float sx, float sy, float sz, float[] out) {
            float lx = sx * halfX;
            float ly = sy * halfY;
            float lz = sz * halfZ;
            switch (orientation) {
                case HeadOrientation.Neutral _ -> {
                    out[0] = centerX + lx;
                    out[1] = centerY + ly;
                    out[2] = centerZ + lz;
                }
                case HeadOrientation.Pitched p -> {
                    out[0] = centerX + p.m00() * lx + p.m10() * ly + p.m20() * lz;
                    out[1] = centerY + p.m01() * lx + p.m11() * ly + p.m21() * lz;
                    out[2] = centerZ + p.m02() * lx + p.m12() * ly + p.m22() * lz;
                }
            }
        }

        public MorphProportionMath.PartBounds toAxisAlignedBounds() {
            MorphProportionMath.PartBounds bounds = MorphProportionMath.PartBounds.EMPTY;
            float[] corner = new float[3];
            for (int ix = -1; ix <= 1; ix += 2) {
                for (int iy = -1; iy <= 1; iy += 2) {
                    for (int iz = -1; iz <= 1; iz += 2) {
                        transformCorner(ix, iy, iz, corner);
                        bounds = bounds.includePoint(corner[0], corner[1], corner[2]);
                    }
                }
            }
            return bounds;
        }
    }

    public sealed interface HeadProfile permits
            HeadProfile.Neutral,
            HeadProfile.Oriented {
        enum Neutral implements HeadProfile { INSTANCE }

        record Oriented(
                OrientedHeadBox box,
                RegionVoxelCarveGrid.RegionCarveVolume carveVolume
        ) implements HeadProfile {}

        default float blendedPitchRad(float headProgress) {
            return switch (this) {
                case Neutral _ -> 0.0f;
                case Oriented o -> o.box().orientation().blendedPitchRad(headProgress);
            };
        }

        default float pitchRad() {
            return switch (this) {
                case Neutral _ -> 0.0f;
                case Oriented o -> o.box().orientation().pitchRad();
            };
        }
    }

    public sealed interface OrientedClipResult permits
            OrientedClipResult.Culled,
            OrientedClipResult.Polygon {
        enum Culled implements OrientedClipResult { INSTANCE }

        record Polygon(
                int vertexCount,
                float[] xs,
                float[] ys,
                float[] zs,
                float[] us,
                float[] vs
        ) implements OrientedClipResult {}
    }

    public static OrientedClipResult clipQuadAgainstOrientedPlane(
            float[] qx,
            float[] qy,
            float[] qz,
            float[] qu,
            float[] qv,
            float originX,
            float originY,
            float originZ,
            float normalX,
            float normalY,
            float normalZ,
            float planeOffset
    ) {
        float nLen = (float) Math.sqrt(normalX * normalX + normalY * normalY + normalZ * normalZ);
        if (nLen <= EPSILON) {
            return new OrientedClipResult.Polygon(
                    4,
                    new float[]{qx[0], qx[1], qx[2], qx[3]},
                    new float[]{qy[0], qy[1], qy[2], qy[3]},
                    new float[]{qz[0], qz[1], qz[2], qz[3]},
                    new float[]{qu[0], qu[1], qu[2], qu[3]},
                    new float[]{qv[0], qv[1], qv[2], qv[3]}
            );
        }
        float nx = normalX / nLen;
        float ny = normalY / nLen;
        float nz = normalZ / nLen;

        float[] dist = new float[4];
        int insideCount = 0;
        for (int i = 0; i < 4; i++) {
            float d = (qx[i] - originX) * nx
                    + (qy[i] - originY) * ny
                    + (qz[i] - originZ) * nz
                    - planeOffset;
            dist[i] = d;
            if (d <= 0.0f) {
                insideCount++;
            }
        }
        if (insideCount == 0) {
            return OrientedClipResult.Culled.INSTANCE;
        }
        if (insideCount == 4) {
            return new OrientedClipResult.Polygon(
                    4,
                    new float[]{qx[0], qx[1], qx[2], qx[3]},
                    new float[]{qy[0], qy[1], qy[2], qy[3]},
                    new float[]{qz[0], qz[1], qz[2], qz[3]},
                    new float[]{qu[0], qu[1], qu[2], qu[3]},
                    new float[]{qv[0], qv[1], qv[2], qv[3]}
            );
        }

        float[] outX = new float[5];
        float[] outY = new float[5];
        float[] outZ = new float[5];
        float[] outU = new float[5];
        float[] outV = new float[5];
        int outCount = 0;

        for (int i = 0; i < 4; i++) {
            int j = (i + 1) & 3;
            float da = dist[i];
            float db = dist[j];
            boolean aIn = da <= 0.0f;
            boolean bIn = db <= 0.0f;
            if (aIn) {
                outX[outCount] = qx[i];
                outY[outCount] = qy[i];
                outZ[outCount] = qz[i];
                outU[outCount] = qu[i];
                outV[outCount] = qv[i];
                outCount++;
            }
            if (aIn != bIn) {
                float denom = da - db;
                float t = Math.abs(denom) > EPSILON ? Math.max(0.0f, Math.min(1.0f, da / denom)) : 0.5f;
                outX[outCount] = qx[i] + (qx[j] - qx[i]) * t;
                outY[outCount] = qy[i] + (qy[j] - qy[i]) * t;
                outZ[outCount] = qz[i] + (qz[j] - qz[i]) * t;
                outU[outCount] = qu[i] + (qu[j] - qu[i]) * t;
                outV[outCount] = qv[i] + (qv[j] - qv[i]) * t;
                outCount++;
            }
        }
        if (outCount < 3) {
            return OrientedClipResult.Culled.INSTANCE;
        }
        return new OrientedClipResult.Polygon(outCount, outX, outY, outZ, outU, outV);
    }
}

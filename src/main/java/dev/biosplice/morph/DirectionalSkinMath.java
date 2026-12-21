package dev.biosplice.morph;

public final class DirectionalSkinMath {
    public enum BodyRegion {
        ARM,
        LEG,
        TORSO,
        HEAD,
        NONE
    }

    public enum TorsoSpreadOrigin {
        LIMB_SOCKETS,
        CENTER_SPINE
    }

    public enum HeadSpreadOrigin {
        NECK_UP,
        CROWN_DOWN,
        FACE_TO_BACK,
        BACK_TO_FACE
    }

    public record PixelMapping(BodyRegion region, float spreadCoord) {}

    private static final int HEAD_ROWS = 16;
    private static final PixelMapping[][] LUT = new PixelMapping[64][64];
    private static final PixelMapping[][] CENTER_LUT = new PixelMapping[64][64];
    private static final PixelMapping[][] CROWN_DOWN_HEAD_LUT = new PixelMapping[HEAD_ROWS][64];
    private static final PixelMapping[][] FACE_TO_BACK_HEAD_LUT = new PixelMapping[HEAD_ROWS][64];
    private static final PixelMapping[][] BACK_TO_FACE_HEAD_LUT = new PixelMapping[HEAD_ROWS][64];

    static {
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                LUT[y][x] = computeMapping(x, y, TorsoSpreadOrigin.LIMB_SOCKETS);
                CENTER_LUT[y][x] = computeMapping(x, y, TorsoSpreadOrigin.CENTER_SPINE);
            }
        }
        for (int y = 0; y < HEAD_ROWS; y++) {
            for (int x = 0; x < 64; x++) {
                int ox = x < 32 ? 0 : 32;
                CROWN_DOWN_HEAD_LUT[y][x] = mapHeadBoxCrownDown(x - ox, y);
                FACE_TO_BACK_HEAD_LUT[y][x] = mapHeadBoxFaceToBack(x - ox, y);
                BACK_TO_FACE_HEAD_LUT[y][x] = mapHeadBoxBackToFace(x - ox, y);
            }
        }
    }

    private DirectionalSkinMath() {}

    public static PixelMapping lookup(int x, int y) {
        return lookup(x, y, TorsoSpreadOrigin.LIMB_SOCKETS);
    }

    public static PixelMapping lookup(int x, int y, TorsoSpreadOrigin torsoOrigin) {
        return lookup(x, y, torsoOrigin, HeadSpreadOrigin.NECK_UP);
    }

    public static PixelMapping lookup(int x, int y, TorsoSpreadOrigin torsoOrigin, HeadSpreadOrigin headOrigin) {
        if (x < 0 || x >= 64 || y < 0 || y >= 64) {
            return new PixelMapping(BodyRegion.NONE, 1.0f);
        }
        if (y < HEAD_ROWS) {
            return switch (headOrigin) {
                case NECK_UP -> torsoOrigin == TorsoSpreadOrigin.CENTER_SPINE ? CENTER_LUT[y][x] : LUT[y][x];
                case CROWN_DOWN -> CROWN_DOWN_HEAD_LUT[y][x];
                case FACE_TO_BACK -> FACE_TO_BACK_HEAD_LUT[y][x];
                case BACK_TO_FACE -> BACK_TO_FACE_HEAD_LUT[y][x];
            };
        }
        return torsoOrigin == TorsoSpreadOrigin.CENTER_SPINE ? CENTER_LUT[y][x] : LUT[y][x];
    }

    public static boolean isPixelConverted(int x, int y, float limbsProgress, float torsoProgress, float headProgress) {
        return isPixelConverted(x, y, limbsProgress, torsoProgress, headProgress, TorsoSpreadOrigin.LIMB_SOCKETS);
    }

    public static boolean isPixelConverted(
            int x,
            int y,
            float limbsProgress,
            float torsoProgress,
            float headProgress,
            TorsoSpreadOrigin torsoOrigin
    ) {
        return isPixelConverted(x, y, limbsProgress, torsoProgress, headProgress, torsoOrigin, HeadSpreadOrigin.NECK_UP);
    }

    public static boolean isPixelConverted(
            int x,
            int y,
            float limbsProgress,
            float torsoProgress,
            float headProgress,
            TorsoSpreadOrigin torsoOrigin,
            HeadSpreadOrigin headOrigin
    ) {
        PixelMapping m = lookup(x, y, torsoOrigin, headOrigin);
        if (m.region() == BodyRegion.NONE) {
            return false;
        }
        float stageP = switch (m.region()) {
            case ARM, LEG -> limbsProgress;
            case TORSO -> torsoProgress;
            case HEAD -> headProgress;
            case NONE -> 0.0f;
        };
        if (stageP <= 0.001f) {
            return false;
        }
        if (stageP >= 0.999f) {
            return true;
        }
        float jitter = pixelJitter(x, y);
        float threshold = Math.max(0.0f, Math.min(0.995f, m.spreadCoord() + jitter));
        return stageP >= threshold;
    }

    public static boolean isFrontierPixel(int x, int y, float limbsProgress, float torsoProgress, float headProgress) {
        return isFrontierPixel(x, y, limbsProgress, torsoProgress, headProgress, TorsoSpreadOrigin.LIMB_SOCKETS);
    }

    public static boolean isFrontierPixel(
            int x,
            int y,
            float limbsProgress,
            float torsoProgress,
            float headProgress,
            TorsoSpreadOrigin torsoOrigin
    ) {
        return isFrontierPixel(x, y, limbsProgress, torsoProgress, headProgress, torsoOrigin, HeadSpreadOrigin.NECK_UP);
    }

    public static boolean isFrontierPixel(
            int x,
            int y,
            float limbsProgress,
            float torsoProgress,
            float headProgress,
            TorsoSpreadOrigin torsoOrigin,
            HeadSpreadOrigin headOrigin
    ) {
        PixelMapping m = lookup(x, y, torsoOrigin, headOrigin);
        if (m.region() == BodyRegion.NONE) {
            return false;
        }
        float stageP = switch (m.region()) {
            case ARM, LEG -> limbsProgress;
            case TORSO -> torsoProgress;
            case HEAD -> headProgress;
            case NONE -> 0.0f;
        };
        if (stageP <= 0.01f || stageP >= 0.99f) {
            return false;
        }
        float threshold = Math.max(0.0f, Math.min(0.995f, m.spreadCoord() + pixelJitter(x, y)));
        float delta = stageP - threshold;
        return delta >= 0.0f && delta <= 0.09f;
    }

    private static float pixelJitter(int x, int y) {
        int h = (x * 374761393 + y * 668265263) ^ (x * 1274126177);
        h = (h ^ (h >>> 13)) * 1274126177;
        float norm = ((h ^ (h >>> 16)) & 0xFF) / 255.0f;
        return (norm - 0.5f) * 0.10f;
    }

    private static PixelMapping computeMapping(int x, int y, TorsoSpreadOrigin torsoOrigin) {
        if (y < 16) {
            int ox = x < 32 ? 0 : 32;
            return mapHeadBox(x - ox, y);
        }
        if (y < 48) {
            int ly = y < 32 ? (y - 16) : (y - 32);
            if (x < 16) {
                return mapLimbBox(BodyRegion.LEG, x, ly);
            }
            if (x < 40) {
                return mapTorsoBox(x - 16, ly, torsoOrigin);
            }
            if (x < 56) {
                return mapLimbBox(BodyRegion.ARM, x - 40, ly);
            }
            return new PixelMapping(BodyRegion.NONE, 1.0f);
        }
        int ly = y - 48;
        if (x < 16) {
            return mapLimbBox(BodyRegion.LEG, x, ly);
        }
        if (x < 32) {
            return mapLimbBox(BodyRegion.LEG, x - 16, ly);
        }
        if (x < 48) {
            return mapLimbBox(BodyRegion.ARM, x - 32, ly);
        }
        return mapLimbBox(BodyRegion.ARM, x - 48, ly);
    }

    private static PixelMapping mapLimbBox(BodyRegion region, int lx, int ly) {
        if (ly < 4) {
            if (lx >= 8 && lx < 12) {
                return new PixelMapping(region, 0.0f);
            }
            if (lx >= 4 && lx < 8) {
                return new PixelMapping(region, 0.96f);
            }
            return new PixelMapping(region, 0.5f);
        }
        float bottomUp = (15 - ly) / 11.0f;
        return new PixelMapping(region, clamp01(0.04f + bottomUp * 0.90f));
    }

    private static PixelMapping mapTorsoBox(int lx, int ly, TorsoSpreadOrigin torsoOrigin) {
        if (torsoOrigin == TorsoSpreadOrigin.CENTER_SPINE) {
            if (ly < 4) {
                return new PixelMapping(BodyRegion.TORSO, 0.90f);
            }
            float vNorm = (ly - 4) / 11.0f;
            float distFromCenterY = Math.abs(vNorm - 0.5f) * 2.0f;
            if (lx < 4 || (lx >= 12 && lx < 16)) {
                return new PixelMapping(BodyRegion.TORSO, clamp01(0.55f + distFromCenterY * 0.38f));
            }
            int faceX = lx < 12 ? (lx - 4) : (lx - 16);
            float hNorm = Math.max(0.0f, Math.min(1.0f, faceX / 7.0f));
            float distFromCenterX = Math.abs(hNorm - 0.5f) * 2.0f;
            float radial = Math.min(1.0f, (float) Math.hypot(distFromCenterX * 0.78f, distFromCenterY * 0.85f));
            return new PixelMapping(BodyRegion.TORSO, clamp01(0.02f + radial * 0.88f));
        }
        if (ly < 4) {
            if (lx >= 4 && lx < 12) {
                return new PixelMapping(BodyRegion.TORSO, 0.05f);
            }
            if (lx >= 12 && lx < 20) {
                return new PixelMapping(BodyRegion.TORSO, 0.05f);
            }
            return new PixelMapping(BodyRegion.TORSO, 0.35f);
        }
        float vNorm = (ly - 4) / 11.0f;
        float distFromTopOrBottom = Math.min(vNorm, 1.0f - vNorm) * 2.0f;

        if (lx < 4 || (lx >= 12 && lx < 16)) {
            return new PixelMapping(BodyRegion.TORSO, clamp01(0.10f + distFromTopOrBottom * 0.45f));
        }
        int faceX = lx < 12 ? (lx - 4) : (lx - 16);
        float hNorm = Math.max(0.0f, Math.min(1.0f, faceX / 7.0f));
        float distFromArmEdge = Math.min(hNorm, 1.0f - hNorm) * 2.0f;
        float coord = 0.08f + 0.46f * distFromTopOrBottom + 0.44f * distFromArmEdge;
        return new PixelMapping(BodyRegion.TORSO, clamp01(coord));
    }

    private static PixelMapping mapHeadBox(int lx, int ly) {
        if (ly < 8) {
            if (lx >= 16 && lx < 24) {
                return new PixelMapping(BodyRegion.HEAD, 0.0f);
            }
            if (lx >= 8 && lx < 16) {
                float crown = 0.86f + 0.14f * ((7 - ly) / 7.0f);
                return new PixelMapping(BodyRegion.HEAD, clamp01(crown));
            }
            return new PixelMapping(BodyRegion.HEAD, 0.5f);
        }
        float neckUp = (15 - ly) / 7.0f;
        return new PixelMapping(BodyRegion.HEAD, clamp01(0.05f + neckUp * 0.80f));
    }

    private static PixelMapping mapHeadBoxCrownDown(int lx, int ly) {
        if (ly < 8) {
            if (lx >= 8 && lx < 16) {
                return new PixelMapping(BodyRegion.HEAD, 0.0f);
            }
            if (lx >= 16 && lx < 24) {
                return new PixelMapping(BodyRegion.HEAD, 0.95f);
            }
            return new PixelMapping(BodyRegion.HEAD, 0.5f);
        }
        float crownDown = (ly - 8) / 7.0f;
        return new PixelMapping(BodyRegion.HEAD, clamp01(0.05f + crownDown * 0.85f));
    }

    private static PixelMapping mapHeadBoxFaceToBack(int lx, int ly) {
        if (ly < 8) {
            if ((lx >= 8 && lx < 16) || (lx >= 16 && lx < 24)) {
                float frontToBack = (7 - ly) / 7.0f;
                return new PixelMapping(BodyRegion.HEAD, clamp01(0.05f + frontToBack * 0.85f));
            }
            return new PixelMapping(BodyRegion.HEAD, 0.5f);
        }
        if (lx >= 8 && lx < 16) {
            return new PixelMapping(BodyRegion.HEAD, 0.0f);
        }
        if (lx >= 24 && lx < 32) {
            return new PixelMapping(BodyRegion.HEAD, 0.95f);
        }
        if (lx < 8) {
            float frontToBack = (7 - lx) / 7.0f;
            return new PixelMapping(BodyRegion.HEAD, clamp01(0.05f + frontToBack * 0.85f));
        }
        float frontToBack = (lx - 16) / 7.0f;
        return new PixelMapping(BodyRegion.HEAD, clamp01(0.05f + frontToBack * 0.85f));
    }

    private static PixelMapping mapHeadBoxBackToFace(int lx, int ly) {
        if (ly < 8) {
            if ((lx >= 8 && lx < 16) || (lx >= 16 && lx < 24)) {
                float backToFront = ly / 7.0f;
                return new PixelMapping(BodyRegion.HEAD, clamp01(0.05f + backToFront * 0.85f));
            }
            return new PixelMapping(BodyRegion.HEAD, 0.5f);
        }
        if (lx >= 24 && lx < 32) {
            return new PixelMapping(BodyRegion.HEAD, 0.0f);
        }
        if (lx >= 8 && lx < 16) {
            return new PixelMapping(BodyRegion.HEAD, 0.95f);
        }
        if (lx < 8) {
            float backToFront = lx / 7.0f;
            return new PixelMapping(BodyRegion.HEAD, clamp01(0.05f + backToFront * 0.85f));
        }
        float backToFront = (23 - lx) / 7.0f;
        return new PixelMapping(BodyRegion.HEAD, clamp01(0.05f + backToFront * 0.85f));
    }

    private static float clamp01(float v) {
        return Math.max(0.0f, Math.min(1.0f, v));
    }
}

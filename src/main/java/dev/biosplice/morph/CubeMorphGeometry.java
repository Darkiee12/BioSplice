package dev.biosplice.morph;

public final class CubeMorphGeometry {
    public static final float FLOOR_Y = 1.50f;
    public static final float UPRIGHT_PIVOT_Y = 1.501f;
    public static final float FINAL_CUBE_HALF = 0.50f;

    public sealed interface CubeBodyPose permits CubeBodyPose.Hidden, CubeBodyPose.Forming {
        Hidden HIDDEN = new Hidden();

        record Hidden() implements CubeBodyPose {}

        record Forming(
                float torsoBlend,
                float gelAlpha,
                float coreAlpha,
                float faceAlpha,
                float centerY,
                float halfX,
                float halfY,
                float halfZ,
                float vertSquish,
                float horizSquish
        ) implements CubeBodyPose {
            public Forming {
                requireUnit("torsoBlend", torsoBlend);
                requireUnit("gelAlpha", gelAlpha);
                requireUnit("coreAlpha", coreAlpha);
                requireUnit("faceAlpha", faceAlpha);
                requireFinite("centerY", centerY);
                requirePositive("halfX", halfX);
                requirePositive("halfY", halfY);
                requirePositive("halfZ", halfZ);
                requireFinite("vertSquish", vertSquish);
                requireFinite("horizSquish", horizSquish);
            }

            public float bottomY() {
                return Math.min(FLOOR_Y, centerY + halfY);
            }

            public float topY() {
                return bottomY() - halfY * 2.0f + vertSquish;
            }

            public float uprightCenterY(float babyScale) {
                float midY = (topY() + bottomY()) * 0.5f;
                return UPRIGHT_PIVOT_Y - (UPRIGHT_PIVOT_Y - midY) * clampBaby(babyScale);
            }

            public float uprightTopY(float babyScale) {
                return UPRIGHT_PIVOT_Y - (UPRIGHT_PIVOT_Y - topY()) * clampBaby(babyScale);
            }

            public float uprightBottomY(float babyScale) {
                return UPRIGHT_PIVOT_Y - (UPRIGHT_PIVOT_Y - bottomY()) * clampBaby(babyScale);
            }

            public float uprightHalfX(float babyScale) {
                return halfX * clampBaby(babyScale);
            }

            public float uprightHalfY(float babyScale) {
                return halfY * clampBaby(babyScale);
            }

            public float uprightHalfZ(float babyScale) {
                return halfZ * clampBaby(babyScale);
            }
        }
    }

    public record PlayerCubeBodyPose(
            boolean active,
            float bodyXScale,
            float bodyYScale,
            float bodyZScale,
            float bodyDropPx,
            boolean hideBody,
            float headDropPx
    ) {
        public static final PlayerCubeBodyPose INACTIVE = new PlayerCubeBodyPose(false, 1.0f, 1.0f, 1.0f, 0.0f, false, 0.0f);

        public PlayerCubeBodyPose {
            requirePositive("bodyXScale", bodyXScale);
            requirePositive("bodyYScale", bodyYScale);
            requirePositive("bodyZScale", bodyZScale);
            requireFinite("bodyDropPx", bodyDropPx);
            requireFinite("headDropPx", headDropPx);
        }
    }

    public record HelmetBox(
            float hx,
            float hz,
            float halfW,
            float topY,
            float botY
    ) {
        public HelmetBox {
            requireFinite("hx", hx);
            requireFinite("hz", hz);
            requirePositive("halfW", halfW);
            requireFinite("topY", topY);
            requireFinite("botY", botY);
        }
    }

    private CubeMorphGeometry() {}

    public static CubeBodyPose evaluate(float torsoProgress, float headProgress, int ticks) {
        float torsoP = clamp01(torsoProgress);
        float headP = clamp01(headProgress);
        if (torsoP <= 0.02f) {
            return CubeBodyPose.HIDDEN;
        }
        float t = smoothRange(torsoP, 0.02f, 1.0f);
        float gelAlpha = smoothRange(torsoP, 0.02f, 0.35f);
        float coreAlpha = smoothRange(torsoP, 0.20f, 0.72f);
        float faceAlpha = smoothRange(headP, 0.25f, 0.80f);
        float centerY = lerp(0.375f, FLOOR_Y - FINAL_CUBE_HALF, t);
        float halfX = lerp(0.25f, FINAL_CUBE_HALF, t);
        float halfY = lerp(0.375f, FINAL_CUBE_HALF, t);
        float halfZ = lerp(0.125f, FINAL_CUBE_HALF, t);
        float wobble = (float) Math.sin(ticks * 0.40f) * 0.038f * t;
        return new CubeBodyPose.Forming(
                t, gelAlpha, coreAlpha, faceAlpha,
                centerY, halfX, halfY, halfZ,
                wobble, wobble * 0.6f
        );
    }

    public static PlayerCubeBodyPose evaluatePlayerBody(float torsoProgress, float headProgress, int ticks) {
        return switch (evaluate(torsoProgress, headProgress, ticks)) {
            case CubeBodyPose.Hidden _ -> PlayerCubeBodyPose.INACTIVE;
            case CubeBodyPose.Forming cube -> {
                float t = cube.torsoBlend();
                float pulse = (float) Math.sin(ticks * 0.40f) * 0.05f * t;
                float bx = 1.0f + 0.38f * t + pulse;
                float by = Math.max(0.72f, 1.0f - 0.22f * t - pulse * 0.5f);
                float bz = 1.0f + 0.65f * t + pulse;
                float bodyYModel = cube.centerY() - 0.375f * by;
                float bodyDropPx = Math.max(0.0f, bodyYModel * 16.0f);
                boolean hideBody = clamp01(torsoProgress) >= 0.72f;
                float headDropPx = Math.max(0.0f, cube.topY() * 16.0f);
                yield new PlayerCubeBodyPose(true, bx, by, bz, bodyDropPx, hideBody, headDropPx);
            }
        };
    }

    public static HelmetBox resolveHelmetBox(
            float baseHx,
            float baseHy,
            float baseHz,
            float baseHalfW,
            float baseHalfH,
            float dropOffset,
            CubeBodyPose cubePose,
            float headProgress,
            float babyScale
    ) {
        float headP = clamp01(headProgress);
        if (headP <= 0.02f || !(cubePose instanceof CubeBodyPose.Forming cube)) {
            return new HelmetBox(
                    baseHx,
                    baseHz,
                    baseHalfW,
                    baseHy - baseHalfH - dropOffset,
                    baseHy + baseHalfH - dropOffset
            );
        }
        float safeBaby = clampBaby(babyScale);
        float t = smoothRange(headP, 0.02f, 0.95f);
        float startHalfW = Math.max(0.09f, 0.30f * safeBaby);
        float startHalfH = Math.max(0.09f, 0.28f * safeBaby);
        float startHy = cube.uprightTopY(safeBaby) - 0.25f * safeBaby;
        float targetHalfW = (cube.halfX() + 0.06f) * safeBaby;
        float targetTop = cube.uprightTopY(safeBaby) - 0.05f * safeBaby;
        float targetBot = cube.uprightBottomY(safeBaby);
        return new HelmetBox(
                lerp(baseHx, 0.0f, t),
                lerp(baseHz, 0.0f, t),
                lerp(startHalfW, targetHalfW, t),
                lerp(startHy - startHalfH, targetTop, t) - dropOffset,
                lerp(startHy + startHalfH, targetBot, t) - dropOffset
        );
    }

    public static int scaleColorAlpha(int argb, float factor) {
        int baseAlpha = (argb >>> 24) & 0xFF;
        int scaledAlpha = Math.max(0, Math.min(255, Math.round(baseAlpha * clamp01(factor))));
        return (scaledAlpha << 24) | (argb & 0x00FFFFFF);
    }

    private static float clamp01(float v) {
        if (!Float.isFinite(v)) {
            return 0.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, v));
    }

    private static float clampBaby(float babyScale) {
        if (!Float.isFinite(babyScale)) {
            return 1.0f;
        }
        return Math.max(0.25f, Math.min(1.0f, babyScale));
    }

    private static float smoothRange(float value, float start, float end) {
        float u = clamp01((value - start) / Math.max(1e-4f, end - start));
        return u * u * (3.0f - 2.0f * u);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    private static void requireFinite(String name, float value) {
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException(name + " must be finite: " + value);
        }
    }

    private static void requirePositive(String name, float value) {
        if (!Float.isFinite(value) || value <= 0.0f) {
            throw new IllegalArgumentException(name + " must be finite and positive: " + value);
        }
    }

    private static void requireUnit(String name, float value) {
        if (!Float.isFinite(value) || value < 0.0f || value > 1.0f) {
            throw new IllegalArgumentException(name + " must be in [0, 1]: " + value);
        }
    }
}

package dev.biosplice.morph;

import dev.biosplice.block.FusionStage;
public final class RestraintRigKinematics {
    public enum ClampArchetype {
        HUMANOID_ARM,
        QUADRUPED_FORELEG,
        TORSO_CLAMP
    }

    public enum CuffAxis {
        VERTICAL_Y,
        HORIZONTAL_X,
        HORIZONTAL_Z
    }

    public record CuffOrientation(CuffAxis axis, float pitchRad, float yawRad, float rollRad) {
        public static final CuffOrientation VERTICAL_Y = new CuffOrientation(CuffAxis.VERTICAL_Y, 0.0f, 0.0f, 0.0f);
        public static final CuffOrientation HORIZONTAL_X = new CuffOrientation(CuffAxis.HORIZONTAL_X, 0.0f, 0.0f, (float) (Math.PI * 0.5));
        public static final CuffOrientation HORIZONTAL_Z = new CuffOrientation(CuffAxis.HORIZONTAL_Z, -(float) (Math.PI * 0.5), 0.0f, 0.0f);

        public CuffOrientation {
            if (!Float.isFinite(pitchRad) || !Float.isFinite(yawRad) || !Float.isFinite(rollRad)) {
                throw new IllegalArgumentException("CuffOrientation angles must be finite");
            }
        }

        public static CuffOrientation ofAxis(CuffAxis axis) {
            return switch (axis) {
                case VERTICAL_Y -> VERTICAL_Y;
                case HORIZONTAL_X -> HORIZONTAL_X;
                case HORIZONTAL_Z -> HORIZONTAL_Z;
            };
        }

        public static CuffOrientation fromModelPart(float xRot, float yRot, float zRot) {
            float safeX = Float.isFinite(xRot) ? xRot : 0.0f;
            float safeY = Float.isFinite(yRot) ? yRot : 0.0f;
            float safeZ = Float.isFinite(zRot) ? zRot : 0.0f;
            float cosX = (float) Math.cos(safeX);
            float sinX = (float) Math.sin(safeX);
            float cosY = (float) Math.cos(safeY);
            float sinY = (float) Math.sin(safeY);
            float cosZ = (float) Math.cos(safeZ);
            float sinZ = (float) Math.sin(safeZ);
            float x2 = sinX * sinY;
            float y2 = cosX;
            float z2 = sinX * cosY;
            float dx = x2 * cosZ - y2 * sinZ;
            float dy = x2 * sinZ + y2 * cosZ;
            float dz = z2;
            float ax = Math.abs(dx);
            float ay = Math.abs(dy);
            float az = Math.abs(dz);
            CuffAxis inferred;
            if (az >= ax && az >= ay) {
                inferred = CuffAxis.HORIZONTAL_Z;
            } else if (ax >= ay) {
                inferred = CuffAxis.HORIZONTAL_X;
            } else {
                inferred = CuffAxis.VERTICAL_Y;
            }
            return new CuffOrientation(inferred, safeX, safeY, safeZ);
        }

        public CuffOrientation lerpTo(CuffOrientation target, float t) {
            if (t <= 0.0f) {
                return this;
            }
            if (t >= 1.0f) {
                return target;
            }
            float p = pitchRad + (target.pitchRad - pitchRad) * t;
            float y = yawRad + (target.yawRad - yawRad) * t;
            float r = rollRad + (target.rollRad - rollRad) * t;
            return fromModelPart(p, y, r);
        }
    }

    public enum LimbSlot {
        FRONT_LEFT,
        FRONT_RIGHT,
        HIND_LEFT,
        HIND_RIGHT,
        CENTER_FRONT_PAIR,
        CENTER_HIND_PAIR
    }

    public sealed interface LimbSlotMatch permits LimbSlotMatch.None, LimbSlotMatch.Of {
        None NONE = new None();
        record None() implements LimbSlotMatch {}
        record Of(LimbSlot slot) implements LimbSlotMatch {}
    }

    public enum InjectionTargetMode {
        CENTER_CORE,
        LIMB_SHAFT
    }

    public enum InjectorMotion {
        IDLE,
        EXTENDING,
        STRIKING,
        INJECTING,
        YANKING_OUT,
        RETRACTING
    }

    public record InjectorStrikePose(
            InjectorMotion motion,
            float rearBack,
            float lunge,
            float pinExpose,
            float recoil
    ) {
        public static final InjectorStrikePose IDLE = new InjectorStrikePose(InjectorMotion.IDLE, 0.0f, 0.0f, 0.0f, 0.0f);
    }

    public sealed interface RigPhase permits
            RigPhase.Stowed,
            RigPhase.ApertureOpening,
            RigPhase.HookLaunching,
            RigPhase.Clamped,
            RigPhase.Injecting,
            RigPhase.YankingPin,
            RigPhase.Retracting {
        Stowed STOWED = new Stowed();
        record Stowed() implements RigPhase {}
        record ApertureOpening(float apertureOpen) implements RigPhase {}
        record HookLaunching(float extend, float hookSpread) implements RigPhase {}
        record Clamped(float boxLatch) implements RigPhase {}
        record Injecting(float tubeSlide, float pinDepth) implements RigPhase {}
        record YankingPin(float pinDepth) implements RigPhase {}
        record Retracting(float boxExtend, float apertureOpen) implements RigPhase {}
    }

    public record ArmRigState(
            RigPhase phase,
            float preScanProgress,
            float scanYNormalized,
            boolean stripClothes,
            float boxExtend,
            float boxLatch,
            float tubeSlide,
            float pinDepth,
            boolean retracting,
            float apertureOpen,
            float hookSpread
    ) {
        public static final ArmRigState IDLE = new ArmRigState(
                RigPhase.STOWED, 0.0f, 0.0f, false, 0.0f, 0.0f, 0.0f, 0.0f, false, 0.0f, 0.0f
        );

        public ArmRigState(
                float preScanProgress,
                float scanYNormalized,
                boolean stripClothes,
                float boxExtend,
                float boxLatch,
                float tubeSlide,
                float pinDepth
        ) {
            this(
                    derivePhase(boxExtend, boxLatch, tubeSlide, pinDepth, false, boxExtend > 0.01f ? 1.0f : 0.0f, 0.0f),
                    preScanProgress, scanYNormalized, stripClothes, boxExtend, boxLatch, tubeSlide, pinDepth,
                    false, boxExtend > 0.01f ? 1.0f : 0.0f, 0.0f
            );
        }

        public ArmRigState(
                float preScanProgress,
                float scanYNormalized,
                boolean stripClothes,
                float boxExtend,
                float boxLatch,
                float tubeSlide,
                float pinDepth,
                boolean retracting
        ) {
            this(
                    derivePhase(boxExtend, boxLatch, tubeSlide, pinDepth, retracting, boxExtend > 0.01f ? 1.0f : 0.0f, 0.0f),
                    preScanProgress, scanYNormalized, stripClothes, boxExtend, boxLatch, tubeSlide, pinDepth,
                    retracting, boxExtend > 0.01f ? 1.0f : 0.0f, 0.0f
            );
        }

        public ArmRigState(
                float preScanProgress,
                float scanYNormalized,
                boolean stripClothes,
                float boxExtend,
                float boxLatch,
                float tubeSlide,
                float pinDepth,
                boolean retracting,
                float apertureOpen,
                float hookSpread
        ) {
            this(
                    derivePhase(boxExtend, boxLatch, tubeSlide, pinDepth, retracting, apertureOpen, hookSpread),
                    preScanProgress, scanYNormalized, stripClothes, boxExtend, boxLatch, tubeSlide, pinDepth,
                    retracting, apertureOpen, hookSpread
            );
        }

        private static RigPhase derivePhase(
                float boxExtend,
                float boxLatch,
                float tubeSlide,
                float pinDepth,
                boolean retracting,
                float apertureOpen,
                float hookSpread
        ) {
            if (retracting) {
                if (pinDepth > 0.02f) {
                    return new RigPhase.YankingPin(pinDepth);
                }
                if (apertureOpen > 0.01f || boxExtend > 0.01f) {
                    return new RigPhase.Retracting(boxExtend, apertureOpen);
                }
                return RigPhase.STOWED;
            }
            if (tubeSlide > 0.02f || pinDepth > 0.02f) {
                return new RigPhase.Injecting(tubeSlide, pinDepth);
            }
            if (boxLatch > 0.05f) {
                return new RigPhase.Clamped(boxLatch);
            }
            if (boxExtend > 0.01f) {
                return new RigPhase.HookLaunching(boxExtend, hookSpread);
            }
            if (apertureOpen > 0.01f) {
                return new RigPhase.ApertureOpening(apertureOpen);
            }
            return RigPhase.STOWED;
        }
    }

    public record BoxDimensions(float halfX, float halfY, float halfZ) {}

    private RestraintRigKinematics() {}

    public static float resolveLimbArmExtend(float baseExtend, BodySwapPlan.LimbState limbState) {
        return switch (limbState) {
            case BodySwapPlan.LimbState.Absorbed _ -> 0.0f;
            case BodySwapPlan.LimbState.Absorbing a -> Math.max(0.0f, baseExtend) * a.cuffRetract().value();
            case BodySwapPlan.LimbState.PlayerIntact _, BodySwapPlan.LimbState.Swapping _, BodySwapPlan.LimbState.Replaced _ -> Math.max(0.0f, baseExtend);
        };
    }

    public static ArmRigState evaluatePodRig(MorphPhase phase, TransformStage stage, int elapsedTicks, float stabilizeProgress) {
        if (phase == MorphPhase.IDLE || phase == MorphPhase.MORPHED || phase == MorphPhase.FAILED) {
            return ArmRigState.IDLE;
        }
        if (phase == MorphPhase.LOCKING && stage == TransformStage.LOCKING) {
            float lockFrac = clamp01(elapsedTicks / TransformProgressEngine.LOCK_BASE_TICKS);
            return evaluateLockFraction(lockFrac);
        }
        if (phase == MorphPhase.STABILIZING) {
            float s = clamp01(stabilizeProgress);
            float pin = 1.0f - inertialDecelerate(range01(s, 0.00f, 0.26f));
            float tube = 1.0f - inertialAccelerate(range01(s, 0.26f, 0.52f));
            float latch = 1.0f - inertialDecelerate(range01(s, 0.50f, 0.62f));
            float reelU = range01(s, 0.56f, 0.84f);
            float box = 1.0f - inertialAccelerate(reelU);
            float aperture = 1.0f - clamp01(dampedHarmonic(range01(s, 0.80f, 0.96f), 0.62f, 7.5f));
            float hookSpread = (float) Math.sin(range01(s, 0.50f, 0.80f) * Math.PI) * 0.85f;
            boolean strip = s < 0.90f;
            return new ArmRigState(0.0f, 0.0f, strip, box, latch, tube, pin, true, aperture, hookSpread);
        }
        return new ArmRigState(0.0f, 0.0f, true, 1.0f, 1.0f, 1.0f, 1.0f, false, 1.0f, 0.0f);
    }

    public static ArmRigState evaluateFusionRig(FusionStage stage, float stageTicks, int lockEnd, int totalTicks) {
        if (!stage.isActive()) {
            return ArmRigState.IDLE;
        }
        if (stage == FusionStage.DUAL_LOCK) {
            float lockFrac = clamp01(stageTicks / Math.max(1.0f, lockEnd));
            return evaluateLockFraction(lockFrac);
        }
        if (stage == FusionStage.LIVE_GRAFTING) {
            float retractWindow = 36.0f;
            float retractStart = Math.max(0.0f, totalTicks - retractWindow);
            if (stageTicks >= retractStart) {
                float s = clamp01((stageTicks - retractStart) / retractWindow);
                float pin = 1.0f - inertialDecelerate(range01(s, 0.00f, 0.28f));
                float tube = 1.0f - inertialAccelerate(range01(s, 0.28f, 0.54f));
                float latch = 1.0f - inertialDecelerate(range01(s, 0.52f, 0.64f));
                float reelU = range01(s, 0.58f, 0.86f);
                float box = 1.0f - inertialAccelerate(reelU);
                float aperture = 1.0f - clamp01(dampedHarmonic(range01(s, 0.82f, 0.98f), 0.62f, 7.5f));
                float hookSpread = (float) Math.sin(range01(s, 0.52f, 0.82f) * Math.PI) * 0.85f;
                return new ArmRigState(0.0f, 0.0f, s < 0.92f, box, latch, tube, pin, true, aperture, hookSpread);
            }
        }
        return new ArmRigState(0.0f, 0.0f, true, 1.0f, 1.0f, 1.0f, 1.0f, false, 1.0f, 0.0f);
    }

    public static ClampArchetype classifyArchetype(boolean isHumanoid, boolean isQuadruped, boolean isLimbless) {
        if (isLimbless) {
            return ClampArchetype.TORSO_CLAMP;
        }
        if (isQuadruped) {
            return ClampArchetype.QUADRUPED_FORELEG;
        }
        if (isHumanoid) {
            return ClampArchetype.HUMANOID_ARM;
        }
        return ClampArchetype.TORSO_CLAMP;
    }

    public static BoxDimensions computeBoxDimensions(ClampArchetype archetype, float bbWidth, float bbHeight, boolean slimArm) {
        float safeW = Math.max(0.15f, Math.min(3.5f, Float.isFinite(bbWidth) ? bbWidth : 0.6f));
        float safeH = Math.max(0.15f, Math.min(4.5f, Float.isFinite(bbHeight) ? bbHeight : 1.8f));
        return switch (archetype) {
            case HUMANOID_ARM -> {
                float scale = Math.max(0.22f, Math.min(1.85f, safeW / 0.6f));
                float hScale = Math.max(0.22f, Math.min(1.65f, safeH / 1.8f));
                float hx = (slimArm ? 0.145f : 0.175f) * scale;
                float hy = 0.175f * hScale;
                float hz = 0.175f * scale;
                yield new BoxDimensions(hx, hy, hz);
            }
            case QUADRUPED_FORELEG -> {
                float scale = Math.max(0.22f, Math.min(1.70f, safeW / 0.85f));
                yield new BoxDimensions(0.115f * scale, 0.105f * scale, 0.125f * scale);
            }
            case TORSO_CLAMP -> {
                float halfFlank = Math.max(0.14f, Math.min(0.42f, safeW * 0.36f));
                float halfTall = Math.max(0.10f, Math.min(0.28f, safeH * 0.16f));
                yield new BoxDimensions(halfFlank, halfTall, halfFlank * 0.78f);
            }
        };
    }

    public static BoxDimensions computeHumanoidLegCuffDimensions(float bbWidth, float bbHeight) {
        float safeW = Math.max(0.15f, Math.min(3.5f, Float.isFinite(bbWidth) ? bbWidth : 0.6f));
        float safeH = Math.max(0.15f, Math.min(4.5f, Float.isFinite(bbHeight) ? bbHeight : 1.8f));
        float scale = Math.max(0.22f, Math.min(1.85f, safeW / 0.6f));
        float hScale = Math.max(0.22f, Math.min(1.65f, safeH / 1.8f));
        return new BoxDimensions(0.128f * scale, 0.068f * hScale, 0.128f * scale);
    }

    public static BoxDimensions computeLimbCuffDimensions(float limbLength, float limbThickness, boolean horizontalLimb) {
        float safeLen = Math.max(0.12f, Float.isFinite(limbLength) ? limbLength : 0.75f);
        float safeThick = Math.max(0.04f, Float.isFinite(limbThickness) ? limbThickness : 0.25f);
        float axialHalf = Math.max(0.018f, safeLen * 0.05f);
        float radialHalf = Math.max(0.022f, safeThick * 0.56f + 0.010f);
        return horizontalLimb
                ? new BoxDimensions(axialHalf, radialHalf, radialHalf)
                : new BoxDimensions(radialHalf, axialHalf, radialHalf);
    }

    public static float computeInjectionPinOffset(float boxHalfAlongLimb) {
        return Math.max(0.028f, boxHalfAlongLimb * 2.0f);
    }

    public static float computeInjectorPinScale(float boxHalfX, float boxHalfY, InjectionTargetMode mode) {
        float safeX = Math.max(0.02f, Float.isFinite(boxHalfX) ? boxHalfX : 0.12f);
        float safeY = Math.max(0.02f, Float.isFinite(boxHalfY) ? boxHalfY : 0.12f);
        if (mode == InjectionTargetMode.CENTER_CORE) {
            float minHalf = Math.min(safeX, safeY);
            float avgHalf = (safeX + safeY) * 0.5f;
            float effectiveHalf = Math.min(minHalf * 1.15f, avgHalf);
            return clampRange(effectiveHalf / 0.12f, 0.24f, 1.0f);
        }
        return clampRange(Math.max(safeX, safeY) / 0.12f, 0.35f, 1.0f);
    }

    public static float computeSafePinTipHalf(float boxHalfX, float boxHalfY, float pinScale, InjectionTargetMode mode) {
        float baseTip = 0.015f * pinScale;
        if (mode != InjectionTargetMode.CENTER_CORE) {
            return baseTip;
        }
        float minHalf = Math.max(0.02f, Math.min(boxHalfX, boxHalfY));
        return Math.min(baseTip, minHalf * 0.28f);
    }

    public static float computePinTargetX(
            float tx,
            float boxHalfX,
            float inwardX,
            boolean horizontalLimb,
            InjectionTargetMode mode
    ) {
        if (mode == InjectionTargetMode.CENTER_CORE) {
            return tx;
        }
        if (horizontalLimb) {
            return tx + inwardX * computeInjectionPinOffset(boxHalfX);
        }
        return tx + inwardX * (boxHalfX * 0.35f);
    }

    public static float computePinTargetY(
            float ty,
            float boxHalfY,
            float upSign,
            boolean horizontalLimb,
            InjectionTargetMode mode
    ) {
        if (mode == InjectionTargetMode.CENTER_CORE || horizontalLimb) {
            return ty;
        }
        return ty + upSign * computeInjectionPinOffset(boxHalfY);
    }

    public static BoxDimensions computeLimblessCoreDimensions(float targetBbWidth, float targetBbHeight) {
        float safeW = Math.max(0.20f, Math.min(3.5f, Float.isFinite(targetBbWidth) ? targetBbWidth : 0.6f));
        float safeH = Math.max(0.20f, Math.min(3.5f, Float.isFinite(targetBbHeight) ? targetBbHeight : 0.6f));
        float scale = Math.max(0.38f, Math.min(1.50f, safeW / 0.6f));
        float hScale = Math.max(0.38f, Math.min(1.35f, safeH / 0.6f));
        return new BoxDimensions(0.135f * scale, 0.095f * hScale, 0.115f * scale);
    }

    public static LimbSlotMatch classifyRigLimbSlot(String partPath, MorphProportionMath.PartRegion region) {
        if (partPath.isBlank()
                || (region != MorphProportionMath.PartRegion.ARMS_WINGS && region != MorphProportionMath.PartRegion.LEGS)) {
            return LimbSlotMatch.NONE;
        }
        String low = partPath.toLowerCase(java.util.Locale.ROOT);
        if (low.contains("wing") || low.contains("fin") || low.contains("flipper")) {
            return LimbSlotMatch.NONE;
        }
        boolean left = low.contains("left");
        boolean right = low.contains("right");
        boolean isFrontRegion = region == MorphProportionMath.PartRegion.ARMS_WINGS
                || low.contains("front")
                || low.contains("fore")
                || low.contains("arm");
        boolean isHindRegion = region == MorphProportionMath.PartRegion.LEGS
                || low.contains("hind")
                || low.contains("back")
                || low.contains("rear")
                || low.contains("middle")
                || low.contains("leg")
                || low.contains("foot");
        if (left && !right) {
            return new LimbSlotMatch.Of(isFrontRegion ? LimbSlot.FRONT_LEFT : LimbSlot.HIND_LEFT);
        }
        if (right && !left) {
            return new LimbSlotMatch.Of(isFrontRegion ? LimbSlot.FRONT_RIGHT : LimbSlot.HIND_RIGHT);
        }
        if (low.contains("leg2")) {
            return new LimbSlotMatch.Of(LimbSlot.FRONT_LEFT);
        }
        if (low.contains("leg1")) {
            return new LimbSlotMatch.Of(LimbSlot.FRONT_RIGHT);
        }
        if (low.contains("leg3")) {
            return new LimbSlotMatch.Of(LimbSlot.HIND_LEFT);
        }
        if (low.contains("leg0")) {
            return new LimbSlotMatch.Of(LimbSlot.HIND_RIGHT);
        }
        if (isFrontRegion) {
            return new LimbSlotMatch.Of(LimbSlot.CENTER_FRONT_PAIR);
        }
        if (isHindRegion) {
            return new LimbSlotMatch.Of(LimbSlot.CENTER_HIND_PAIR);
        }
        return LimbSlotMatch.NONE;
    }

    public static float resolveHelmetExtend(float baseHelmetProgress, BodySwapPlan swapPlan, boolean cubeTarget) {
        float safeBase = clamp01(baseHelmetProgress);
        if (!swapPlan.isFusedBody() || cubeTarget) {
            return safeBase;
        }
        return switch (swapPlan.head()) {
            case BodySwapPlan.RegionState.PlayerIntact _ -> safeBase;
            case BodySwapPlan.RegionState.MergingIntoCore(dev.biosplice.type.UnitInterval visible) ->
                    safeBase * MorphProportionMath.fusedHeadHelmetRetract(visible.value());
            case BodySwapPlan.RegionState.Merged _ -> 0.0f;
            case BodySwapPlan.RegionState.DissolvingToOrbit _, BodySwapPlan.RegionState.Swapping _, BodySwapPlan.RegionState.Replaced _ -> safeBase;
        };
    }

    public static BoxDimensions computeLimblessTorsoCuffDimensions(
            float bodyXScale,
            float bodyYScale,
            float bodyZScale,
            float babyScale
    ) {
        return computeLimblessTorsoCuffDimensions(bodyXScale, bodyYScale, bodyZScale, babyScale, CuffAxis.VERTICAL_Y);
    }

    public static BoxDimensions computeLimblessTorsoCuffDimensions(
            float bodyXScale,
            float bodyYScale,
            float bodyZScale,
            float babyScale,
            CuffAxis axis
    ) {
        float safeBaby = clampRange(Float.isFinite(babyScale) ? babyScale : 1.0f, 0.25f, 1.0f);
        float sx = clampRange(Math.abs(Float.isFinite(bodyXScale) ? bodyXScale : 1.0f), 0.25f, 3.40f);
        float sy = clampRange(Math.abs(Float.isFinite(bodyYScale) ? bodyYScale : 1.0f), 0.25f, 2.60f);
        float sz = clampRange(Math.abs(Float.isFinite(bodyZScale) ? bodyZScale : 1.0f), 0.25f, 6.00f);
        float hx = clampRange((0.25f * sx + 0.025f) * safeBaby, 0.050f * safeBaby, 0.88f * safeBaby);
        float bandHalf = clampRange((0.155f * sy + 0.015f) * safeBaby, 0.042f * safeBaby, 0.34f * safeBaby);
        float depthHalf = clampRange((0.125f * sz + 0.025f) * safeBaby, 0.042f * safeBaby, 0.88f * safeBaby);
        return switch (axis) {
            case VERTICAL_Y -> new BoxDimensions(hx, bandHalf, depthHalf);
            case HORIZONTAL_X -> new BoxDimensions(bandHalf, depthHalf, hx);
            case HORIZONTAL_Z -> new BoxDimensions(hx, depthHalf, bandHalf);
        };
    }

    public static BoxDimensions computeCubeCoreCuffDimensions(
            CubeMorphGeometry.CubeBodyPose.Forming cube,
            float babyScale
    ) {
        float safeBaby = clampRange(Float.isFinite(babyScale) ? babyScale : 1.0f, 0.25f, 1.0f);
        float hx = clampRange((cube.halfX() + 0.026f) * safeBaby, 0.055f * safeBaby, 0.56f * safeBaby);
        float hy = clampRange((cube.halfY() * 0.42f + 0.015f) * safeBaby, 0.042f * safeBaby, 0.24f * safeBaby);
        float hz = clampRange((cube.halfZ() + 0.026f) * safeBaby, 0.055f * safeBaby, 0.56f * safeBaby);
        return new BoxDimensions(hx, hy, hz);
    }

    public static ArmRigState evaluateLimblessCoreRig(
            boolean limblessTarget,
            float limbsProgress,
            MorphPhase phase,
            float stabilizeProgress
    ) {
        return evaluateLimblessCoreRig(limblessTarget, limbsProgress, phase, stabilizeProgress, BodySwapPlan.RegionState.PLAYER_INTACT, false);
    }

    public static ArmRigState evaluateLimblessCoreRig(
            boolean limblessTarget,
            float limbsProgress,
            MorphPhase phase,
            float stabilizeProgress,
            BodySwapPlan.RegionState torsoState,
            boolean orbitingOnlyTorso
    ) {
        if (!limblessTarget || phase == MorphPhase.IDLE || phase == MorphPhase.MORPHED || phase == MorphPhase.FAILED) {
            return ArmRigState.IDLE;
        }
        if (orbitingOnlyTorso) {
            if (torsoState instanceof BodySwapPlan.RegionState.Replaced) {
                return ArmRigState.IDLE;
            }
            if (torsoState instanceof BodySwapPlan.RegionState.DissolvingToOrbit(_, _, dev.biosplice.type.UnitInterval cuffRetract)) {
                float r = cuffRetract.value();
                if (r >= 0.999f) {
                    return ArmRigState.IDLE;
                }
                if (r > 0.001f) {
                    return evaluateLimblessCoreRetract(r);
                }
            }
        }
        if (phase == MorphPhase.STABILIZING) {
            return evaluateLimblessCoreRetract(clamp01(stabilizeProgress));
        }
        float deployFrac = range01(limbsProgress, 0.56f, 0.96f);
        if (deployFrac <= 0.001f) {
            return ArmRigState.IDLE;
        }
        float apertureOpen = clampRange(dampedHarmonic(range01(deployFrac, 0.00f, 0.28f), 0.55f, 8.0f), 0.0f, 1.12f);
        float extendU = range01(deployFrac, 0.18f, 0.58f);
        float boxExtend = launchWithSpringCatch(extendU);
        float latchU = range01(deployFrac, 0.52f, 0.74f);
        float boxLatch = clampRange(dampedHarmonic(latchU, 0.42f, 9.0f), 0.0f, 1.18f);
        float flightFlare = (float) Math.sin(extendU * Math.PI);
        float hookSpread = clamp01(flightFlare * (1.0f - clamp01(boxLatch)));
        float tubeSlide = inertialAccelerate(range01(deployFrac, 0.68f, 0.86f));
        float pinDepth = inertialAccelerate(range01(deployFrac, 0.82f, 1.00f));
        return new ArmRigState(0.0f, 0.0f, true, boxExtend, boxLatch, tubeSlide, pinDepth, false, apertureOpen, hookSpread);
    }

    private static ArmRigState evaluateLimblessCoreRetract(float s) {
        float pin = 1.0f - inertialDecelerate(range01(s, 0.00f, 0.28f));
        float tube = 1.0f - inertialAccelerate(range01(s, 0.28f, 0.54f));
        float latch = 1.0f - inertialDecelerate(range01(s, 0.52f, 0.64f));
        float box = 1.0f - inertialAccelerate(range01(s, 0.58f, 0.86f));
        float aperture = 1.0f - clamp01(dampedHarmonic(range01(s, 0.82f, 0.98f), 0.62f, 7.5f));
        float hookSpread = (float) Math.sin(range01(s, 0.52f, 0.82f) * Math.PI) * 0.85f;
        return new ArmRigState(0.0f, 0.0f, s < 0.90f, box, latch, tube, pin, true, aperture, hookSpread);
    }

    private static ArmRigState evaluateLockFraction(float lockFrac) {
        float preScan = range01(lockFrac, 0.00f, 0.36f);
        boolean strip = lockFrac >= 0.14f;
        float apertureOpen = clampRange(dampedHarmonic(range01(lockFrac, 0.22f, 0.42f), 0.55f, 8.0f), 0.0f, 1.12f);
        float extendU = range01(lockFrac, 0.36f, 0.68f);
        float boxExtend = launchWithSpringCatch(extendU);
        float latchU = range01(lockFrac, 0.62f, 0.76f);
        float boxLatch = clampRange(dampedHarmonic(latchU, 0.42f, 9.0f), 0.0f, 1.18f);
        float flightFlare = (float) Math.sin(extendU * Math.PI);
        float hookSpread = clamp01(flightFlare * (1.0f - clamp01(boxLatch)));
        float tubeSlide = inertialAccelerate(range01(lockFrac, 0.72f, 0.86f));
        float pinDepth = inertialAccelerate(range01(lockFrac, 0.84f, 1.00f));
        return new ArmRigState(preScan, preScan, strip, boxExtend, boxLatch, tubeSlide, pinDepth, false, apertureOpen, hookSpread);
    }

    public static float dampedHarmonic(float t, float zeta, float omegaN) {
        float u = clamp01(t);
        if (u <= 0.0f) {
            return 0.0f;
        }
        if (u >= 1.0f) {
            return 1.0f;
        }
        float safeZeta = Math.max(0.15f, Math.min(0.95f, zeta));
        float safeOmega = Math.max(2.0f, omegaN);
        float raw = evaluateUnderdamped(u, safeZeta, safeOmega);
        float end = evaluateUnderdamped(1.0f, safeZeta, safeOmega);
        if (Math.abs(end) < 1e-4f) {
            return u;
        }
        return raw / end;
    }

    private static float evaluateUnderdamped(float t, float zeta, float omegaN) {
        float sqrtTerm = (float) Math.sqrt(Math.max(1e-4f, 1.0f - zeta * zeta));
        float omegaD = omegaN * sqrtTerm;
        float decay = (float) Math.exp(-zeta * omegaN * t);
        return 1.0f - decay * ((float) Math.cos(omegaD * t) + (zeta / sqrtTerm) * (float) Math.sin(omegaD * t));
    }

    public static float inertialAccelerate(float t) {
        float u = clamp01(t);
        return 0.35f * u * u + 0.65f * u * u * u;
    }

    public static float inertialDecelerate(float t) {
        float inv = 1.0f - clamp01(t);
        return 1.0f - inv * inv * inv;
    }

    public static float launchWithSpringCatch(float t) {
        float u = clamp01(t);
        if (u <= 0.0f) {
            return 0.0f;
        }
        if (u >= 1.0f) {
            return 1.0f;
        }
        if (u < 0.45f) {
            float accel = inertialAccelerate(u / 0.45f);
            return accel * 0.52f;
        }
        float catchU = (u - 0.45f) / 0.55f;
        float spring = dampedHarmonic(catchU, 0.44f, 8.8f);
        return clampRange(0.52f + 0.48f * spring, 0.0f, 1.09f);
    }

    private static float clampRange(float v, float min, float max) {
        if (!Float.isFinite(v)) {
            return min;
        }
        return Math.max(min, Math.min(max, v));
    }

    public static InjectorStrikePose computeStrikePose(float tubeSlide, float pinDepth, boolean retracting) {
        float slide = clamp01(tubeSlide);
        float pin = clamp01(pinDepth);
        if (retracting) {
            if (pin > 0.001f) {
                float pull = 1.0f - pin;
                if (pull < 0.30f) {
                    float tension = range01(pull, 0.0f, 0.30f);
                    return new InjectorStrikePose(InjectorMotion.YANKING_OUT, 0.0f, 1.0f, 1.0f, tension * 0.35f);
                }
                float yank = easeOutCubic(range01(pull, 0.30f, 1.0f));
                float kick = (float) Math.sin(yank * Math.PI);
                return new InjectorStrikePose(
                        InjectorMotion.YANKING_OUT,
                        kick * 0.35f,
                        1.0f - yank,
                        Math.max(0.0f, 1.0f - yank * 1.15f),
                        kick * 0.95f
                );
            }
            if (slide > 0.01f) {
                float tailRecoil = range01(slide, 0.80f, 1.0f) * 0.20f;
                return new InjectorStrikePose(InjectorMotion.RETRACTING, 0.0f, 0.0f, 0.0f, tailRecoil);
            }
            return InjectorStrikePose.IDLE;
        }
        if (slide < 0.01f && pin < 0.01f) {
            return InjectorStrikePose.IDLE;
        }
        if (pin <= 0.001f) {
            float coilPrep = range01(slide, 0.85f, 1.0f) * 0.18f;
            return new InjectorStrikePose(InjectorMotion.EXTENDING, coilPrep, 0.0f, 0.0f, 0.0f);
        }
        if (pin < 0.98f) {
            if (pin < 0.42f) {
                float rear = easeInOut(range01(pin, 0.0f, 0.42f));
                return new InjectorStrikePose(InjectorMotion.STRIKING, 0.18f + 0.82f * rear, 0.0f, rear * 0.55f, 0.0f);
            }
            if (pin < 0.78f) {
                float u = range01(pin, 0.42f, 0.78f);
                float snap = easeOutCubic(u);
                return new InjectorStrikePose(InjectorMotion.STRIKING, 1.0f - u, snap, 0.55f + 0.45f * u, 0.0f);
            }
            float settle = range01(pin, 0.78f, 0.98f);
            float bounce = (float) Math.sin(settle * Math.PI) * 0.25f;
            return new InjectorStrikePose(InjectorMotion.STRIKING, 0.0f, 1.0f, 1.0f, bounce);
        }
        return new InjectorStrikePose(InjectorMotion.INJECTING, 0.0f, 1.0f, 1.0f, 0.0f);
    }


    public static net.minecraft.core.Direction resolveInteriorArmFacing(
            net.minecraft.core.Direction configuredFacing,
            double toSubjectX,
            double toSubjectY,
            double toSubjectZ,
            java.util.function.Predicate<net.minecraft.core.Direction> isOpenNeighbor
    ) {
        double dist = Math.sqrt(toSubjectX * toSubjectX + toSubjectY * toSubjectY + toSubjectZ * toSubjectZ);
        if (dist <= 1.0e-4) {
            return configuredFacing;
        }
        double inv = 1.0 / dist;
        double ux = toSubjectX * inv;
        double uy = toSubjectY * inv;
        double uz = toSubjectZ * inv;
        double configuredDot = configuredFacing.getStepX() * ux
                + configuredFacing.getStepY() * uy
                + configuredFacing.getStepZ() * uz;
        if (configuredDot >= 0.25 && isOpenNeighbor.test(configuredFacing)) {
            return configuredFacing;
        }
        net.minecraft.core.Direction bestOpen = configuredFacing;
        double bestOpenDot = -Double.MAX_VALUE;
        boolean foundOpen = false;
        net.minecraft.core.Direction bestAny = configuredFacing;
        double bestAnyDot = -Double.MAX_VALUE;
        for (net.minecraft.core.Direction candidate : net.minecraft.core.Direction.values()) {
            double dot = candidate.getStepX() * ux + candidate.getStepY() * uy + candidate.getStepZ() * uz;
            if (dot > bestAnyDot) {
                bestAnyDot = dot;
                bestAny = candidate;
            }
            if (dot > 0.05 && isOpenNeighbor.test(candidate) && dot > bestOpenDot) {
                bestOpenDot = dot;
                bestOpen = candidate;
                foundOpen = true;
            }
        }
        if (foundOpen) {
            return bestOpen;
        }
        return bestAnyDot > 0.05 ? bestAny : configuredFacing;
    }

    private static float clamp01(float v) {
        if (!Float.isFinite(v)) {
            return 0.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, v));
    }

    private static float range01(float v, float start, float end) {
        if (end <= start) {
            return v >= end ? 1.0f : 0.0f;
        }
        return clamp01((v - start) / (end - start));
    }

    private static float easeOutCubic(float t) {
        float inv = 1.0f - t;
        return 1.0f - inv * inv * inv;
    }

    private static float easeInOut(float t) {
        return t * t * (3.0f - 2.0f * t);
    }
}

package dev.biosplice.compat;

import dev.biosplice.compat.cobblemon.CobblemonMotionPose;

public final class WalkAnimationSync {
    private static final float ACTIVE_SPEED_THRESHOLD = 0.001f;
    private static final float BABY_POSITION_SCALE = 3.0f;

    private WalkAnimationSync() {}

    public record RawState(float speedOld, float speed, float position, float positionScale) {
        public RawState {
            speedOld = Float.isFinite(speedOld) && speedOld >= 0.0f ? speedOld : 0.0f;
            speed = Float.isFinite(speed) && speed >= 0.0f ? speed : 0.0f;
            position = Float.isFinite(position) ? position : 0.0f;
            positionScale = Float.isFinite(positionScale) && positionScale > 0.0f ? positionScale : 1.0f;
        }
    }

    public sealed interface SyncAction permits SyncAction.CopyRaw, SyncAction.AdvanceFallback, SyncAction.KeepCurrent {
        record CopyRaw(RawState state) implements SyncAction {}

        record AdvanceFallback(float speed, float positionScale) implements SyncAction {}

        record KeepCurrent() implements SyncAction {}
    }

    public static SyncAction plan(RawState source, double displacementHorizontalSq, boolean newTick, boolean shapeIsBaby) {
        double safeDispSq = Double.isFinite(displacementHorizontalSq) && displacementHorizontalSq > 0.0
                ? displacementHorizontalSq
                : 0.0;
        float targetScale = shapeIsBaby ? BABY_POSITION_SCALE : source.positionScale();
        if (source.speed() > ACTIVE_SPEED_THRESHOLD || source.speedOld() > ACTIVE_SPEED_THRESHOLD) {
            return new SyncAction.CopyRaw(new RawState(source.speedOld(), source.speed(), source.position(), targetScale));
        }
        float fallback = CobblemonMotionPose.resolveEffectiveWalkSpeed(0.0f, safeDispSq);
        if (fallback > 0.0f) {
            return newTick ? new SyncAction.AdvanceFallback(fallback, targetScale) : new SyncAction.KeepCurrent();
        }
        return new SyncAction.CopyRaw(new RawState(0.0f, 0.0f, source.position(), targetScale));
    }
}

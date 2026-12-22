package dev.biosplice.morph;

import org.jspecify.annotations.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.squid.Squid;
import net.minecraft.world.phys.Vec3;

public final class SquidSwimPhysics {
    private static final float TWO_PI = (float) (Math.PI * 2.0);
    private static final float PI = (float) Math.PI;
    private static final double BASE_SWIM_ACCEL = 0.065;
    private static final double SPRINT_SWIM_ACCEL = 0.115;
    private static final double VERTICAL_ACCEL = 0.055;
    private static final double WATER_DRAG = 0.88;
    private static final double MAX_SWIM_SPEED = 0.52;
    private static final double MAX_SPRINT_SWIM_SPEED = 0.78;

    private SquidSwimPhysics() {}

    public record AnimationState(
            float tentacleMovement,
            float tentacleAngle,
            float xBodyRot,
            float zBodyRot,
            float tentacleSpeed
    ) {}

    public static boolean isSquidShape(@Nullable LivingEntity shape) {
        return shape instanceof Squid;
    }

    public static boolean isSquidSpecies(String mobPath) {
        return "squid".equals(mobPath) || "glow_squid".equals(mobPath);
    }

    public static AnimationState stepAnimation(
            AnimationState current,
            boolean inWater,
            float playerXRot,
            double horizontalSpeedSq,
            double verticalSpeed,
            boolean sprinting
    ) {
        double speed3dSq = horizontalSpeedSq + verticalSpeed * verticalSpeed;
        boolean moving = speed3dSq > 0.0004;

        float targetSpeed;
        if (!inWater) {
            targetSpeed = 0.22f;
        } else if (sprinting && moving) {
            targetSpeed = 0.34f;
        } else if (moving) {
            targetSpeed = 0.24f;
        } else {
            targetSpeed = 0.12f;
        }
        float nextSpeed = Mth.lerp(0.25f, current.tentacleSpeed() > 0.01f ? current.tentacleSpeed() : targetSpeed, targetSpeed);

        float nextMovement = current.tentacleMovement() + nextSpeed;
        while (nextMovement >= TWO_PI) {
            nextMovement -= TWO_PI;
        }
        if (nextMovement < 0.0f) {
            nextMovement = 0.0f;
        }

        float nextAngle;
        float nextXRot;
        float nextZRot = current.zBodyRot();

        if (inWater) {
            if (nextMovement < PI) {
                float f = nextMovement / PI;
                float stroke = Mth.sin(f * f * PI) * PI * 0.25f;
                nextAngle = moving ? stroke : stroke * 0.55f;
                if (moving && f > 0.65f) {
                    nextZRot = Mth.wrapDegrees(nextZRot + (sprinting ? 4.5f : 2.5f));
                }
            } else {
                nextAngle = moving ? 0.04f : 0.08f * Mth.abs(Mth.sin(nextMovement));
            }
            float targetXRot = moving ? (-playerXRot - 90.0f) : Mth.lerp(0.35f, 0.0f, -playerXRot - 90.0f);
            nextXRot = Mth.approachDegrees(current.xBodyRot(), targetXRot, moving ? 14.0f : 6.0f);
        } else {
            nextAngle = Mth.abs(Mth.sin(nextMovement)) * PI * 0.25f;
            nextXRot = Mth.approachDegrees(current.xBodyRot(), -90.0f, 6.0f);
        }

        return new AnimationState(nextMovement, nextAngle, nextXRot, nextZRot, nextSpeed);
    }

    public static Vec3 computeWaterVelocity(
            Vec3 currentVel,
            Vec3 lookDir,
            float forwardInput,
            float strafeInput,
            boolean jumpHeld,
            boolean sneakHeld,
            boolean sprinting
    ) {
        Vec3 forward = lookDir.lengthSqr() > 1e-6 ? lookDir.normalize() : new Vec3(0.0, 0.0, 1.0);
        Vec3 horizontalForward = new Vec3(forward.x, 0.0, forward.z);
        Vec3 left;
        if (horizontalForward.lengthSqr() > 1e-6) {
            horizontalForward = horizontalForward.normalize();
            left = new Vec3(horizontalForward.z, 0.0, -horizontalForward.x);
        } else {
            left = new Vec3(1.0, 0.0, 0.0);
        }

        double accel = sprinting ? SPRINT_SWIM_ACCEL : BASE_SWIM_ACCEL;
        double ax = forward.x * forwardInput * accel + left.x * strafeInput * (accel * 0.75);
        double ay = forward.y * forwardInput * accel;
        double az = forward.z * forwardInput * accel + left.z * strafeInput * (accel * 0.75);

        if (jumpHeld) {
            ay += VERTICAL_ACCEL;
        }
        if (sneakHeld) {
            ay -= VERTICAL_ACCEL;
        }

        double vx = (currentVel.x + ax) * WATER_DRAG;
        double vy = (currentVel.y + ay) * WATER_DRAG;
        double vz = (currentVel.z + az) * WATER_DRAG;

        if (Math.abs(forwardInput) < 0.01f && Math.abs(strafeInput) < 0.01f && !jumpHeld && !sneakHeld) {
            vy *= 0.85;
            if (Math.abs(vy) < 0.004) {
                vy = 0.0;
            }
        }

        double maxSpeed = sprinting ? MAX_SPRINT_SWIM_SPEED : MAX_SWIM_SPEED;
        double lenSq = vx * vx + vy * vy + vz * vz;
        if (lenSq > maxSpeed * maxSpeed) {
            double scale = maxSpeed / Math.sqrt(lenSq);
            vx *= scale;
            vy *= scale;
            vz *= scale;
        }

        return new Vec3(vx, vy, vz);
    }
}

package dev.biosplice;

import dev.biosplice.morph.SquidSwimPhysics;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SquidSwimPhysicsTest {
    @Test
    void tentacleMovementWrapsAndPulsesInWaterWithoutStalling() {
        SquidSwimPhysics.AnimationState state = new SquidSwimPhysics.AnimationState(0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
        float maxAngle = 0.0f;
        float minAngle = Float.MAX_VALUE;
        int wrapCount = 0;

        for (int tick = 0; tick < 120; tick++) {
            float prevMovement = state.tentacleMovement();
            state = SquidSwimPhysics.stepAnimation(state, true, 0.0f, 0.04, 0.0, false);
            if (state.tentacleMovement() < prevMovement) {
                wrapCount++;
            }
            assertTrue(state.tentacleMovement() >= 0.0f && state.tentacleMovement() < (float) (Math.PI * 2.0));
            maxAngle = Math.max(maxAngle, state.tentacleAngle());
            minAngle = Math.min(minAngle, state.tentacleAngle());
        }

        assertTrue(wrapCount >= 3);
        assertTrue(maxAngle > 0.5f);
        assertTrue(minAngle < 0.1f);
        assertTrue(Math.abs(state.zBodyRot()) > 0.01f);
    }

    @Test
    void bodyPitchAlignsWithLookAngleInWaterAndFlopsOnLand() {
        SquidSwimPhysics.AnimationState waterUp = new SquidSwimPhysics.AnimationState(0.0f, 0.0f, -90.0f, 0.0f, 0.2f);
        for (int tick = 0; tick < 20; tick++) {
            waterUp = SquidSwimPhysics.stepAnimation(waterUp, true, -90.0f, 0.0, 0.2, false);
        }
        assertEquals(0.0f, waterUp.xBodyRot(), 1.0f);

        SquidSwimPhysics.AnimationState waterHorizontal = new SquidSwimPhysics.AnimationState(0.0f, 0.0f, 0.0f, 0.0f, 0.2f);
        for (int tick = 0; tick < 20; tick++) {
            waterHorizontal = SquidSwimPhysics.stepAnimation(waterHorizontal, true, 0.0f, 0.05, 0.0, false);
        }
        assertEquals(-90.0f, waterHorizontal.xBodyRot(), 1.0f);

        SquidSwimPhysics.AnimationState onLand = new SquidSwimPhysics.AnimationState(0.0f, 0.0f, 0.0f, 0.0f, 0.2f);
        for (int tick = 0; tick < 25; tick++) {
            onLand = SquidSwimPhysics.stepAnimation(onLand, false, -60.0f, 0.0, 0.0, false);
        }
        assertEquals(-90.0f, onLand.xBodyRot(), 1.0f);
    }

    @Test
    void computeWaterVelocityMaintainsNeutralBuoyancyWhenIdle() {
        Vec3 vel = Vec3.ZERO;
        for (int tick = 0; tick < 30; tick++) {
            vel = SquidSwimPhysics.computeWaterVelocity(vel, new Vec3(0.0, 0.0, 1.0), 0.0f, 0.0f, false, false, false);
        }
        assertEquals(0.0, vel.x, 1e-6);
        assertEquals(0.0, vel.y, 1e-6);
        assertEquals(0.0, vel.z, 1e-6);
    }

    @Test
    void computeWaterVelocityPropelsIn3dAndRespectsSprintAndVerticalInputs() {
        Vec3 upwardLook = new Vec3(0.0, 1.0, 1.0).normalize();
        Vec3 normalVel = Vec3.ZERO;
        Vec3 sprintVel = Vec3.ZERO;

        for (int tick = 0; tick < 40; tick++) {
            normalVel = SquidSwimPhysics.computeWaterVelocity(normalVel, upwardLook, 1.0f, 0.0f, false, false, false);
            sprintVel = SquidSwimPhysics.computeWaterVelocity(sprintVel, upwardLook, 1.0f, 0.0f, false, false, true);
        }

        assertTrue(normalVel.y > 0.2);
        assertTrue(normalVel.z > 0.2);
        assertTrue(sprintVel.length() > normalVel.length());
        assertTrue(normalVel.length() <= 0.520001);
        assertTrue(sprintVel.length() <= 0.780001);

        Vec3 ascend = SquidSwimPhysics.computeWaterVelocity(Vec3.ZERO, new Vec3(0.0, 0.0, 1.0), 0.0f, 0.0f, true, false, false);
        Vec3 descend = SquidSwimPhysics.computeWaterVelocity(Vec3.ZERO, new Vec3(0.0, 0.0, 1.0), 0.0f, 0.0f, false, true, false);
        assertTrue(ascend.y > 0.04);
        assertTrue(descend.y < -0.04);
    }

    @Test
    void speciesCheckMatchesSquidAndGlowSquidOnly() {
        assertTrue(SquidSwimPhysics.isSquidSpecies("squid"));
        assertTrue(SquidSwimPhysics.isSquidSpecies("glow_squid"));
        assertFalse(SquidSwimPhysics.isSquidSpecies("salmon"));
        assertFalse(SquidSwimPhysics.isSquidSpecies("dolphin"));
    }
}

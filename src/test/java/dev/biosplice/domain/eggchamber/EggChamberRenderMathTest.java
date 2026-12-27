package dev.biosplice.domain.eggchamber;

import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EggChamberRenderMathTest {
    @Test
    void smoothstepIsMonotonicAndClamped() {
        assertEquals(0.0f, EggChamberRenderMath.smoothstep(-1.0f), 1e-6f);
        assertEquals(0.0f, EggChamberRenderMath.smoothstep(0.0f), 1e-6f);
        assertEquals(0.5f, EggChamberRenderMath.smoothstep(0.5f), 1e-6f);
        assertEquals(1.0f, EggChamberRenderMath.smoothstep(1.0f), 1e-6f);
        assertEquals(1.0f, EggChamberRenderMath.smoothstep(2.0f), 1e-6f);
        assertEquals(0.0f, EggChamberRenderMath.smoothstep(Float.NaN), 1e-6f);
    }

    @Test
    void streamTipClampsToMaxOfPlayerCollisionAndLiquidSurface() {
        assertEquals(1.45, EggChamberRenderMath.clampStreamTipY(0.2, 1.45, 0.8), 1e-6);
        assertEquals(1.65, EggChamberRenderMath.clampStreamTipY(0.2, 1.45, 1.65), 1e-6);
        assertEquals(1.90, EggChamberRenderMath.clampStreamTipY(1.90, 1.45, 0.8), 1e-6);
    }

    @Test
    void roboticArmDockAndIKAlignWithinOneHundredthBlock() {
        EggChamberRenderMath.Vec3d shoulder = new EggChamberRenderMath.Vec3d(0.5, 2.2, 0.5);
        EggChamberRenderMath.Vec3d retracted = new EggChamberRenderMath.Vec3d(0.5, 1.9, 0.5);
        EggChamberRenderMath.Vec3d eggSocket = new EggChamberRenderMath.Vec3d(1.6, 0.9, 0.5);

        EggChamberRenderMath.Vec3d dockedTarget = EggChamberRenderMath.computeArmTipForDock(
                retracted, eggSocket, ArmDockProgress.DOCKED
        );
        assertTrue(EggChamberRenderMath.isSocketAligned(dockedTarget, eggSocket));

        double upperLen = 1.25;
        double foreLen = 1.25;
        EggChamberRenderMath.ArmIKSolution sol = EggChamberRenderMath.solveTwoLinkArmIK(
                shoulder, dockedTarget, upperLen, foreLen, true
        );
        assertTrue(EggChamberRenderMath.isSocketAligned(sol.tip(), eggSocket));
        assertEquals(upperLen, shoulder.distanceTo(sol.elbow()), 0.005);
        assertEquals(foreLen, sol.elbow().distanceTo(sol.tip()), 0.005);
    }

    @Test
    void cameraRaycastClampsSafelyBeforeWall() {
        EggChamberRenderMath.Vec3d target = new EggChamberRenderMath.Vec3d(0.0, 1.5, 0.0);
        EggChamberRenderMath.Vec3d desired = new EggChamberRenderMath.Vec3d(0.0, 1.5, 5.0);
        EggChamberRenderMath.Vec3d wallHit = new EggChamberRenderMath.Vec3d(0.0, 1.5, 2.8);

        EggChamberRenderMath.Vec3d clamped = EggChamberRenderMath.clampCameraPoint(
                target, desired, Optional.of(wallHit), 0.22, 0.35
        );
        assertEquals(2.58, target.distanceTo(clamped), 1e-6);
        assertTrue(target.distanceTo(clamped) < target.distanceTo(wallHit));

        EggChamberRenderMath.Vec3d unobstructed = EggChamberRenderMath.clampCameraPoint(
                target, desired, Optional.empty(), 0.22, 0.35
        );
        assertEquals(desired, unobstructed);

        double veryCloseWall = EggChamberRenderMath.clampCameraDistance(5.0, 0.30, 0.22, 0.35);
        assertEquals(0.35, veryCloseWall, 1e-6);
    }
}

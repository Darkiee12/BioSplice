package dev.biosplice;

import dev.biosplice.domain.trait.SubjectAnchorMath;
import dev.biosplice.morph.RestraintRigKinematics;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubjectAnchorMathTest {
    @Test
    void uprightHeadAnchorMatchesDefaultModelSpace() {
        SubjectAnchorMath.HeadAnchor head = SubjectAnchorMath.resolveHeadAnchor(0.0f, 1.0f);
        assertEquals(0.0f, head.x(), 1e-4f);
        assertEquals(-0.2504667f, head.y(), 1e-3f);
        assertEquals(0.0f, head.z(), 1e-4f);
    }

    @Test
    void horizontalHeadAnchorShiftsForwardAndDown() {
        SubjectAnchorMath.HeadAnchor upright = SubjectAnchorMath.resolveHeadAnchor(0.0f, 1.0f);
        SubjectAnchorMath.HeadAnchor horizontal = SubjectAnchorMath.resolveHeadAnchor(1.0f, 1.0f);
        assertTrue(horizontal.y() > upright.y());
        assertTrue(horizontal.z() < -0.35f && horizontal.z() > -0.45f);
        SubjectAnchorMath.HeadAnchor fp = SubjectAnchorMath.resolveFirstPersonHeadAnchor(1.0f);
        assertEquals(0.0f, fp.z(), 1e-4f);
    }

    @Test
    void babyScaleClampsHorizontalEyeHeightAboveFloor() {
        assertEquals(0.451f, SubjectAnchorMath.clampHorizontalEyeHeight(0.82f, 0.55f), 1e-3f);
        assertEquals(0.25f, SubjectAnchorMath.clampHorizontalEyeHeight(0.40f, 0.25f), 1e-4f);
        assertEquals(0.82f, SubjectAnchorMath.clampHorizontalEyeHeight(0.82f, Float.NaN), 1e-4f);
    }

    @Test
    void limbAnchorsInterpolateSmoothlyAndTrackCuffOrientations() {
        SubjectAnchorMath.LimbAnchors upright = SubjectAnchorMath.resolveLimbAnchors(0.0f, 1.0f);
        SubjectAnchorMath.LimbAnchors mid = SubjectAnchorMath.resolveLimbAnchors(0.5f, 1.0f);
        SubjectAnchorMath.LimbAnchors horizontal = SubjectAnchorMath.resolveLimbAnchors(1.0f, 1.0f);
        assertEquals(0.80f, upright.upperX(), 1e-4f);
        assertEquals(0.12f, upright.upperY(), 1e-4f);
        assertEquals(0.36f, horizontal.upperX(), 1e-4f);
        assertEquals(0.24f, horizontal.lowerX(), 1e-4f);
        assertEquals(RestraintRigKinematics.CuffAxis.HORIZONTAL_X, upright.rightUpperOrientation().axis());
        assertEquals(RestraintRigKinematics.CuffAxis.HORIZONTAL_X, upright.leftUpperOrientation().axis());
        assertEquals(RestraintRigKinematics.CuffAxis.VERTICAL_Y, upright.rightLowerOrientation().axis());
        assertEquals(RestraintRigKinematics.CuffAxis.VERTICAL_Y, upright.leftLowerOrientation().axis());
        assertEquals(1.48f, upright.rightUpperOrientation().rollRad(), 1e-4f);
        assertEquals(-1.48f, upright.leftUpperOrientation().rollRad(), 1e-4f);
        assertEquals(RestraintRigKinematics.CuffAxis.HORIZONTAL_Z, horizontal.rightUpperOrientation().axis());
        assertEquals(RestraintRigKinematics.CuffAxis.HORIZONTAL_Z, horizontal.leftUpperOrientation().axis());
        assertEquals(RestraintRigKinematics.CuffAxis.HORIZONTAL_Z, horizontal.rightLowerOrientation().axis());
        assertEquals(RestraintRigKinematics.CuffAxis.HORIZONTAL_Z, horizontal.leftLowerOrientation().axis());
        assertEquals(-1.45f, horizontal.rightUpperOrientation().pitchRad(), 1e-4f);
        assertEquals(-1.45f, horizontal.rightLowerOrientation().pitchRad(), 1e-4f);
        assertEquals(0.0f, horizontal.rightUpperOrientation().rollRad(), 1e-4f);
        assertTrue(mid.rightUpperOrientation().pitchRad() < upright.rightUpperOrientation().pitchRad()
                && mid.rightUpperOrientation().pitchRad() > horizontal.rightUpperOrientation().pitchRad());
        assertTrue(mid.rightLowerOrientation().pitchRad() < upright.rightLowerOrientation().pitchRad()
                && mid.rightLowerOrientation().pitchRad() > horizontal.rightLowerOrientation().pitchRad());
    }

    @Test
    void ceilingModelYClampsExtremeHeights() {
        float low = SubjectAnchorMath.resolveCeilingModelY(10.0, 10.0);
        float high = SubjectAnchorMath.resolveCeilingModelY(40.0, 10.0);
        assertTrue(low <= -0.95f);
        assertTrue(high < low);
    }
}

package dev.biosplice;

import dev.biosplice.domain.rig.OrientedHeadVolume;
import dev.biosplice.domain.rig.RegionVoxelCarveGrid;
import dev.biosplice.morph.MorphProportionMath;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrientedHeadVolumeTest {

    @Test
    void extractsHoglinFiftyDegreeHeadPitchFromRotationColumns() {
        float hoglinPitch = 0.87266463f;
        float cos = (float) Math.cos(hoglinPitch);
        float sin = (float) Math.sin(hoglinPitch);

        OrientedHeadVolume.HeadOrientation orientation = OrientedHeadVolume.HeadOrientation.fromRotationColumns(
                1.0f, 0.0f, 0.0f,
                0.0f, cos, sin,
                0.0f, -sin, cos
        );

        OrientedHeadVolume.HeadOrientation.Pitched pitched =
                assertInstanceOf(OrientedHeadVolume.HeadOrientation.Pitched.class, orientation);
        assertEquals(hoglinPitch, pitched.pitchRad(), 1e-4f);
        assertEquals(0.0f, pitched.blendedPitchRad(0.0f), 1e-5f);
        assertEquals(hoglinPitch, pitched.blendedPitchRad(1.0f), 1e-4f);
        assertTrue(pitched.blendedPitchRad(0.37f) > 0.0f && pitched.blendedPitchRad(0.37f) < hoglinPitch);
    }

    @Test
    void neutralOrientationBelowPitchThreshold() {
        float tinyPitch = 0.03f;
        float cos = (float) Math.cos(tinyPitch);
        float sin = (float) Math.sin(tinyPitch);

        OrientedHeadVolume.HeadOrientation orientation = OrientedHeadVolume.HeadOrientation.fromRotationColumns(
                1.0f, 0.0f, 0.0f,
                0.0f, cos, sin,
                0.0f, -sin, cos
        );

        assertInstanceOf(OrientedHeadVolume.HeadOrientation.Neutral.class, orientation);
        assertEquals(0.0f, orientation.pitchRad(), 1e-5f);
        assertEquals(0.0f, orientation.blendedPitchRad(1.0f), 1e-5f);
    }

    @Test
    void orientedHeadBoxTransformsCornersAndComputesTightAabb() {
        float pitch = 0.87266463f;
        float cos = (float) Math.cos(pitch);
        float sin = (float) Math.sin(pitch);
        OrientedHeadVolume.HeadOrientation orientation = OrientedHeadVolume.HeadOrientation.fromRotationColumns(
                1.0f, 0.0f, 0.0f,
                0.0f, cos, sin,
                0.0f, -sin, cos
        );

        OrientedHeadVolume.OrientedHeadBox box = new OrientedHeadVolume.OrientedHeadBox(
                0.0f, 0.5f, -0.75f,
                0.4375f, 0.1875f, 0.59375f,
                0.0f, 0.125f, -0.53125f,
                orientation
        );

        MorphProportionMath.PartBounds aabb = box.toAxisAlignedBounds();
        float expectedHalfY = Math.abs(cos) * 0.1875f + Math.abs(sin) * 0.59375f;
        float expectedHalfZ = Math.abs(sin) * 0.1875f + Math.abs(cos) * 0.59375f;

        assertEquals(0.875f, aabb.maxX() - aabb.minX(), 1e-4f);
        assertEquals(expectedHalfY * 2.0f, aabb.maxY() - aabb.minY(), 1e-4f);
        assertEquals(expectedHalfZ * 2.0f, aabb.maxZ() - aabb.minZ(), 1e-4f);
        assertTrue((aabb.maxY() - aabb.minY()) > box.localHeight());

        OrientedHeadVolume.HeadProfile profile = new OrientedHeadVolume.HeadProfile.Oriented(
                box,
                RegionVoxelCarveGrid.RegionCarveVolume.Unavailable.INSTANCE
        );
        assertEquals(pitch, profile.pitchRad(), 1e-4f);
        assertEquals(pitch, profile.blendedPitchRad(1.0f), 1e-4f);
        assertEquals(0.0f, OrientedHeadVolume.HeadProfile.Neutral.INSTANCE.blendedPitchRad(1.0f), 1e-5f);
    }

    @Test
    void sutherlandHodgmanClipsQuadAgainstOrientedPlane() {
        float[] qx = {0.0f, 1.0f, 1.0f, 0.0f};
        float[] qy = {0.0f, 0.0f, 1.0f, 1.0f};
        float[] qz = {0.0f, 0.0f, 0.0f, 0.0f};
        float[] qu = {0.0f, 1.0f, 1.0f, 0.0f};
        float[] qv = {0.0f, 0.0f, 1.0f, 1.0f};

        OrientedHeadVolume.OrientedClipResult culled = OrientedHeadVolume.clipQuadAgainstOrientedPlane(
                qx, qy, qz, qu, qv,
                0.0f, 0.0f, 0.0f,
                0.0f, 1.0f, 0.0f,
                -0.1f
        );
        assertInstanceOf(OrientedHeadVolume.OrientedClipResult.Culled.class, culled);

        OrientedHeadVolume.OrientedClipResult full = OrientedHeadVolume.clipQuadAgainstOrientedPlane(
                qx, qy, qz, qu, qv,
                0.0f, 0.0f, 0.0f,
                0.0f, 1.0f, 0.0f,
                1.5f
        );
        OrientedHeadVolume.OrientedClipResult.Polygon fullPoly =
                assertInstanceOf(OrientedHeadVolume.OrientedClipResult.Polygon.class, full);
        assertEquals(4, fullPoly.vertexCount());

        OrientedHeadVolume.OrientedClipResult half = OrientedHeadVolume.clipQuadAgainstOrientedPlane(
                qx, qy, qz, qu, qv,
                0.0f, 0.0f, 0.0f,
                0.0f, 1.0f, 0.0f,
                0.5f
        );
        OrientedHeadVolume.OrientedClipResult.Polygon halfPoly =
                assertInstanceOf(OrientedHeadVolume.OrientedClipResult.Polygon.class, half);
        assertEquals(4, halfPoly.vertexCount());
        float maxY = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < halfPoly.vertexCount(); i++) {
            maxY = Math.max(maxY, halfPoly.ys()[i]);
            assertEquals(halfPoly.ys()[i], halfPoly.vs()[i], 1e-4f);
        }
        assertEquals(0.5f, maxY, 1e-4f);

        OrientedHeadVolume.OrientedClipResult diagonal = OrientedHeadVolume.clipQuadAgainstOrientedPlane(
                qx, qy, qz, qu, qv,
                0.0f, 0.0f, 0.0f,
                1.0f, 1.0f, 0.0f,
                (float) (1.5 / Math.sqrt(2.0))
        );
        OrientedHeadVolume.OrientedClipResult.Polygon pentagon =
                assertInstanceOf(OrientedHeadVolume.OrientedClipResult.Polygon.class, diagonal);
        assertEquals(5, pentagon.vertexCount());
    }

    @Test
    void hoglinManeGrowsOutwardUpwardInsteadOfInward() {
        assertTrue(MorphProportionMath.isDorsalTorsoFeaturePath("body/mane"));
        assertTrue(MorphProportionMath.isDorsalTorsoFeaturePath("torso/dorsal_crest"));
        assertFalse(MorphProportionMath.isDorsalTorsoFeaturePath("body/tail"));

        MorphProportionMath.OutwardDirection maneDir = MorphProportionMath.pickTorsoFeatureOutwardDirection(
                "body/mane",
                0.0f, -8.5f, 1.2f,
                0.0f, 10.0f, 19.0f
        );
        MorphProportionMath.OutwardDirection.Resolved maneResolved =
                assertInstanceOf(MorphProportionMath.OutwardDirection.Resolved.class, maneDir);
        assertEquals(MorphProportionMath.ClipDirection.NEG_Y, maneResolved.direction());

        MorphProportionMath.OutwardDirection tailDir = MorphProportionMath.pickTorsoFeatureOutwardDirection(
                "body/tail",
                0.0f, -1.0f, 9.0f,
                2.0f, 2.0f, 12.0f
        );
        MorphProportionMath.OutwardDirection.Resolved tailResolved =
                assertInstanceOf(MorphProportionMath.OutwardDirection.Resolved.class, tailDir);
        assertEquals(MorphProportionMath.ClipDirection.POS_Z, tailResolved.direction());
    }
}

package dev.biosplice;

import dev.biosplice.morph.DirectionalSkinMath;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DirectionalSkinMathTest {
    @Test
    void armSpreadMovesFromPalmUpToShoulder() {
        DirectionalSkinMath.PixelMapping palm = DirectionalSkinMath.lookup(49, 17);
        DirectionalSkinMath.PixelMapping wrist = DirectionalSkinMath.lookup(44, 31);
        DirectionalSkinMath.PixelMapping shoulder = DirectionalSkinMath.lookup(44, 20);

        assertEquals(DirectionalSkinMath.BodyRegion.ARM, palm.region());
        assertEquals(DirectionalSkinMath.BodyRegion.ARM, wrist.region());
        assertEquals(DirectionalSkinMath.BodyRegion.ARM, shoulder.region());
        assertTrue(palm.spreadCoord() < wrist.spreadCoord());
        assertTrue(wrist.spreadCoord() < shoulder.spreadCoord());
    }

    @Test
    void legSpreadMovesFromFootUpToHip() {
        DirectionalSkinMath.PixelMapping sole = DirectionalSkinMath.lookup(9, 17);
        DirectionalSkinMath.PixelMapping ankle = DirectionalSkinMath.lookup(4, 31);
        DirectionalSkinMath.PixelMapping hip = DirectionalSkinMath.lookup(4, 20);

        assertEquals(DirectionalSkinMath.BodyRegion.LEG, sole.region());
        assertEquals(DirectionalSkinMath.BodyRegion.LEG, ankle.region());
        assertEquals(DirectionalSkinMath.BodyRegion.LEG, hip.region());
        assertTrue(sole.spreadCoord() < ankle.spreadCoord());
        assertTrue(ankle.spreadCoord() < hip.spreadCoord());
    }

    @Test
    void torsoSpreadsInwardFromShouldersAndWaistTowardCenterChest() {
        DirectionalSkinMath.PixelMapping shoulderEdge = DirectionalSkinMath.lookup(20, 20);
        DirectionalSkinMath.PixelMapping chestCenter = DirectionalSkinMath.lookup(23, 25);

        assertEquals(DirectionalSkinMath.BodyRegion.TORSO, shoulderEdge.region());
        assertEquals(DirectionalSkinMath.BodyRegion.TORSO, chestCenter.region());
        assertTrue(shoulderEdge.spreadCoord() < chestCenter.spreadCoord());
    }

    @Test
    void headSpreadsStrictlyFromNeckUpwardToCrown() {
        DirectionalSkinMath.PixelMapping neck = DirectionalSkinMath.lookup(18, 2);
        DirectionalSkinMath.PixelMapping mouth = DirectionalSkinMath.lookup(11, 15);
        DirectionalSkinMath.PixelMapping eyes = DirectionalSkinMath.lookup(11, 11);
        DirectionalSkinMath.PixelMapping crown = DirectionalSkinMath.lookup(11, 2);

        assertEquals(DirectionalSkinMath.BodyRegion.HEAD, neck.region());
        assertEquals(DirectionalSkinMath.BodyRegion.HEAD, mouth.region());
        assertEquals(DirectionalSkinMath.BodyRegion.HEAD, eyes.region());
        assertEquals(DirectionalSkinMath.BodyRegion.HEAD, crown.region());
        assertTrue(neck.spreadCoord() < mouth.spreadCoord());
        assertTrue(mouth.spreadCoord() < eyes.spreadCoord());
        assertTrue(eyes.spreadCoord() < crown.spreadCoord());
    }

    @Test
    void stagesRemainIsolatedUntilPreviousStageAdvances() {
        assertTrue(DirectionalSkinMath.isPixelConverted(49, 17, 0.5f, 0.0f, 0.0f));
        assertFalse(DirectionalSkinMath.isPixelConverted(23, 25, 1.0f, 0.0f, 0.0f));
        assertFalse(DirectionalSkinMath.isPixelConverted(11, 11, 1.0f, 1.0f, 0.0f));
        assertTrue(DirectionalSkinMath.isPixelConverted(11, 11, 1.0f, 1.0f, 1.0f));
    }
}

package dev.biosplice.morph;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BfsPixelDiscoveryTest {
    @Test
    void zigzagWingRevealsStrictlyThroughConnectedNeighbors() {
        int w = 8;
        int h = 6;
        boolean[] mask = new boolean[w * h];
        int[][] zigzag = {
                {0, 1}, {1, 1}, {2, 1},
                {2, 2}, {2, 3}, {2, 4},
                {1, 4}, {1, 5}, {2, 5}, {3, 5}, {4, 5}
        };
        for (int[] p : zigzag) {
            mask[p[1] * w + p[0]] = true;
        }

        BfsPixelDiscovery.PixelRegion region = new BfsPixelDiscovery.PixelRegion(
                0, 0, w, h, BfsPixelDiscovery.SeedEdge.MIN_X, 0.0f, 1.0f
        );
        BfsPixelDiscovery.DiscoveryMap map = BfsPixelDiscovery.compute(w, h, mask, List.of(region));

        assertTrue(map.thresholdAt(0, 1) < map.thresholdAt(2, 1));
        assertTrue(map.thresholdAt(2, 1) < map.thresholdAt(2, 4));
        assertTrue(map.thresholdAt(2, 4) < map.thresholdAt(1, 4));
        assertTrue(map.thresholdAt(1, 4) < map.thresholdAt(4, 5));

        for (int step = 1; step <= 20; step++) {
            float prev = (step - 1) / 20.0f;
            float curr = step / 20.0f;
            for (int[] p : zigzag) {
                int x = p[0];
                int y = p[1];
                boolean wasVisible = map.isVisible(x, y, prev);
                boolean nowVisible = map.isVisible(x, y, curr);
                if (nowVisible && !wasVisible && !(x == 0 && y == 1)) {
                    boolean hasVisibleNeighbor = false;
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dx = -1; dx <= 1; dx++) {
                            if (dx == 0 && dy == 0) continue;
                            if (map.isVisible(x + dx, y + dy, curr)) {
                                float neighborT = map.thresholdAt(x + dx, y + dy);
                                if (neighborT < map.thresholdAt(x, y)) {
                                    hasVisibleNeighbor = true;
                                }
                            }
                        }
                    }
                    assertTrue(hasVisibleNeighbor, "Pixel (" + x + "," + y + ") rendered without an earlier adjacent neighbor");
                }
            }
        }
    }

    @Test
    void detachedIslandBridgesAfterConnectedComponentAndReachesFullVisibility() {
        int w = 6;
        int h = 3;
        boolean[] mask = new boolean[w * h];
        mask[1 * w + 0] = true;
        mask[1 * w + 1] = true;
        mask[1 * w + 4] = true;
        mask[1 * w + 5] = true;

        BfsPixelDiscovery.DiscoveryMap map = BfsPixelDiscovery.compute(
                w, h, mask, List.of(new BfsPixelDiscovery.PixelRegion(0, 0, w, h, BfsPixelDiscovery.SeedEdge.MIN_X, 0.0f, 1.0f))
        );

        assertTrue(map.thresholdAt(1, 1) < map.thresholdAt(4, 1));
        assertTrue(map.thresholdAt(4, 1) < map.thresholdAt(5, 1));
        assertTrue(map.isVisible(5, 1, 1.0f));
        assertFalse(map.isVisible(2, 1, 1.0f));
    }

    @Test
    void horizontalTorsoFinishesSpineTiltAndInflationBeforePreSwapBlendStarts() {
        float spineAtComplete = MorphProportionMath.spineTiltProgress(1.0f, MorphProportionMath.SPINE_TILT_COMPLETE);
        assertEquals(1.0f, spineAtComplete, 1e-4f);

        assertEquals(0.0f, MorphProportionMath.preSwapTorsoBlend(MorphProportionMath.SPINE_TILT_COMPLETE, true), 1e-4f);
        assertEquals(0.0f, MorphProportionMath.preSwapTorsoBlend(0.55f, true), 1e-4f);

        float geomAtBlendStart = MorphProportionMath.torsoGeometryProgress(MorphProportionMath.HORIZONTAL_TORSO_BLEND_START, true);
        assertEquals(1.0f, geomAtBlendStart, 1e-4f);

        assertTrue(MorphProportionMath.preSwapTorsoBlend(0.90f, true) > 0.5f);
        assertEquals(1.0f, MorphProportionMath.preSwapTorsoBlend(1.0f, true), 1e-4f);
        assertTrue(MorphProportionMath.preSwapTorsoScale(MorphProportionMath.HORIZONTAL_TORSO_BLEND_START, true) >= 0.94f);
    }
}

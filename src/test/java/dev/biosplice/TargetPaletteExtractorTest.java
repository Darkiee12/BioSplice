package dev.biosplice;

import dev.biosplice.morph.TargetPaletteExtractor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TargetPaletteExtractorTest {
    @Test
    void picksSingleDominantColorAbove25Percent() {
        int[] pixels = new int[100];
        for (int i = 0; i < 80; i++) {
            pixels[i] = 0xFFF0A8B8;
        }
        for (int i = 80; i < 100; i++) {
            pixels[i] = 0xFF202020;
        }
        int[] pal = TargetPaletteExtractor.extractPalette(pixels);
        assertEquals(1, pal.length);
        assertEquals(0xFFF0A8B8, pal[0]);
    }

    @Test
    void picksMultipleDominantColorsAndRoundRobinsEvenly() {
        int[] pixels = new int[100];
        for (int i = 0; i < 34; i++) pixels[i] = 0xFFFF2020;
        for (int i = 34; i < 68; i++) pixels[i] = 0xFF20FF20;
        for (int i = 68; i < 100; i++) pixels[i] = 0xFF2020FF;

        int[] pal = TargetPaletteExtractor.extractPalette(pixels);
        assertEquals(3, pal.length);
        int c0 = TargetPaletteExtractor.colorAt(pal, 0);
        int c1 = TargetPaletteExtractor.colorAt(pal, 1);
        int c2 = TargetPaletteExtractor.colorAt(pal, 2);
        assertNotEquals(c0, c1);
        assertNotEquals(c1, c2);
        assertNotEquals(c0, c2);
        assertEquals(c0, TargetPaletteExtractor.colorAt(pal, 3));
    }

    @Test
    void fallsBackToTopThreeWhenNoSingleColorExceeds25Percent() {
        int[] pixels = new int[100];
        int[] colors = {0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFFFFFF00, 0xFF00FFFF};
        for (int i = 0; i < 100; i++) {
            pixels[i] = colors[i % colors.length];
        }
        int[] pal = TargetPaletteExtractor.extractPalette(pixels);
        assertEquals(3, pal.length);
    }

    @Test
    void ignoresTransparentPixelsAndFallsBackSafely() {
        int[] empty = new int[16];
        int[] pal = TargetPaletteExtractor.extractPalette(empty);
        assertEquals(1, pal.length);
        assertEquals(TargetPaletteExtractor.FALLBACK_COLOR, pal[0]);
        assertTrue((pal[0] >>> 24) == 0xFF);
    }

    @Test
    void uvMaskExcludesOpaqueWhiteBackgroundOutsideMappedQuads() {
        int w = 32;
        int h = 32;
        int[] pixels = new int[w * h];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = 0xFFFFFFFF;
        }
        boolean[] mask = new boolean[w * h];
        TargetPaletteExtractor.markUvQuad(mask, w, h, 0.0f, 0.0f, 0.25f, 0.25f);
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                pixels[y * w + x] = 0xFF0C20DC;
            }
        }
        int[] unmasked = TargetPaletteExtractor.extractPalette(pixels);
        assertEquals(0xFFFFFFFF, unmasked[0]);

        int[] maskedPixels = TargetPaletteExtractor.maskPixelsByUv(pixels, mask);
        int[] maskedPalette = TargetPaletteExtractor.extractPalette(maskedPixels);
        assertEquals(1, maskedPalette.length);
        assertEquals(0xFF0C20DC, maskedPalette[0]);
    }

    @Test
    void uvMaskPreservesGenuinelyWhiteMobInsideMappedQuads() {
        int w = 16;
        int h = 16;
        int[] pixels = new int[w * h];
        for (int i = 0; i < pixels.length; i++) {
            pixels[i] = 0xFFF2F2F2;
        }
        boolean[] mask = new boolean[w * h];
        TargetPaletteExtractor.markUvQuad(mask, w, h, 0.0f, 0.0f, 0.5f, 0.5f);
        int[] maskedPalette = TargetPaletteExtractor.extractPalette(
                TargetPaletteExtractor.maskPixelsByUv(pixels, mask)
        );
        assertEquals(1, maskedPalette.length);
        assertEquals(0xFFF2F2F2, maskedPalette[0]);
    }
}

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
}

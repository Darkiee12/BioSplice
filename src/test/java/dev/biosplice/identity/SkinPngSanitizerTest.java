package dev.biosplice.identity;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkinPngSanitizerTest {

    @Test
    void acceptsValid64x64AndStripsTextMetadata() throws IOException {
        byte[] pngWithText = buildTestPng(64, 64, "EvilScriptPayload=alert(1)", new byte[0]);
        SkinPngSanitizer.SanitizedSkin result = SkinPngSanitizer.sanitize(pngWithText);

        assertEquals(64, result.width());
        assertEquals(64, result.height());
        assertTrue(result.localKey().startsWith("local:"));
        assertEquals(22, result.localKey().length());
        assertTrue(result.cleanPng().length <= SkinPngSanitizer.MAX_OUTPUT_BYTES);
        String asAscii = new String(result.cleanPng(), StandardCharsets.ISO_8859_1);
        assertFalse(asAscii.contains("EvilScriptPayload"));
        assertFalse(asAscii.contains("tEXt"));
    }

    @Test
    void acceptsValid64x32LegacySkin() throws IOException {
        byte[] png = buildTestPng(64, 32, "", new byte[0]);
        SkinPngSanitizer.SanitizedSkin result = SkinPngSanitizer.sanitize(png);
        assertEquals(64, result.width());
        assertEquals(32, result.height());
    }

    @Test
    void rejectsTrailingPolyglotPayloadAfterIend() throws IOException {
        byte[] polyglot = buildTestPng(64, 64, "", "PK\u0003\u0004malicious_jar_payload".getBytes(StandardCharsets.UTF_8));
        SkinPngSanitizer.InvalidSkinException ex = assertThrows(
                SkinPngSanitizer.InvalidSkinException.class,
                () -> SkinPngSanitizer.sanitize(polyglot)
        );
        String msg = ex.getMessage();
        assertTrue(msg != null && msg.startsWith(SkinPngSanitizer.INVALID_DNA_MESSAGE));
    }

    @Test
    void rejectsWrongDimensions() throws IOException {
        byte[] badDims = buildTestPng(128, 128, "", new byte[0]);
        assertThrows(SkinPngSanitizer.InvalidSkinException.class, () -> SkinPngSanitizer.sanitize(badDims));
    }

    @Test
    void rejectsCorruptCrc() throws IOException {
        byte[] png = buildTestPng(64, 64, "", new byte[0]);
        png[png.length - 1] ^= 0xFF;
        assertThrows(SkinPngSanitizer.InvalidSkinException.class, () -> SkinPngSanitizer.sanitize(png));
    }

    @Test
    void rejectsInvalidSignature() {
        byte[] fake = "NOT_A_PNG_FILE_AT_ALL_00000000000000000000".getBytes(StandardCharsets.UTF_8);
        SkinPngSanitizer.InvalidSkinException ex = assertThrows(
                SkinPngSanitizer.InvalidSkinException.class,
                () -> SkinPngSanitizer.sanitize(fake)
        );
        String msg = ex.getMessage();
        assertTrue(msg != null && msg.startsWith(SkinPngSanitizer.INVALID_DNA_MESSAGE));
    }

    @Test
    void rejectsPlteAfterIdat() throws IOException {
        byte[] base = buildTestPng(64, 64, "", new byte[0]);
        ByteArrayOutputStream tampered = new ByteArrayOutputStream();
        tampered.write(base, 0, base.length - 12);
        writeChunk(tampered, "PLTE", new byte[]{0, 0, 0, (byte) 255, (byte) 255, (byte) 255});
        writeChunk(tampered, "IEND", new byte[0]);
        assertThrows(SkinPngSanitizer.InvalidSkinException.class, () -> SkinPngSanitizer.sanitize(tampered.toByteArray()));
    }

    private static byte[] buildTestPng(int width, int height, String textChunk, byte[] trailingBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A});

        ByteArrayOutputStream ihdr = new ByteArrayOutputStream();
        writeInt(ihdr, width);
        writeInt(ihdr, height);
        ihdr.write(8);
        ihdr.write(6);
        ihdr.write(0);
        ihdr.write(0);
        ihdr.write(0);
        writeChunk(out, "IHDR", ihdr.toByteArray());

        if (!textChunk.isEmpty()) {
            writeChunk(out, "tEXt", textChunk.getBytes(StandardCharsets.ISO_8859_1));
        }

        int stride = 1 + width * 4;
        byte[] scanlines = new byte[height * stride];
        for (int y = 0; y < height; y++) {
            scanlines[y * stride] = 0;
            for (int x = 0; x < width; x++) {
                int idx = y * stride + 1 + x * 4;
                scanlines[idx] = (byte) (x * 4);
                scanlines[idx + 1] = (byte) (y * 4);
                scanlines[idx + 2] = (byte) 200;
                scanlines[idx + 3] = (byte) 255;
            }
        }
        Deflater deflater = new Deflater();
        deflater.setInput(scanlines);
        deflater.finish();
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        while (!deflater.finished()) {
            int n = deflater.deflate(buf);
            if (n <= 0) break;
            compressed.write(buf, 0, n);
        }
        deflater.end();
        writeChunk(out, "IDAT", compressed.toByteArray());
        writeChunk(out, "IEND", new byte[0]);
        if (trailingBytes.length > 0) {
            out.write(trailingBytes);
        }
        return out.toByteArray();
    }

    private static void writeChunk(ByteArrayOutputStream out, String type, byte[] data) throws IOException {
        writeInt(out, data.length);
        byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        out.write(typeBytes);
        out.write(data);
        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        writeInt(out, (int) crc.getValue());
    }

    private static void writeInt(ByteArrayOutputStream out, int v) {
        out.write((v >>> 24) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write(v & 0xFF);
    }
}

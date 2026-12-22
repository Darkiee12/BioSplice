package dev.biosplice.identity;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
public final class SkinPngSanitizer {
    private sealed interface ChunkSlot permits ChunkSlot.Empty, ChunkSlot.Present {
        enum Empty implements ChunkSlot { INSTANCE }
        record Present(byte[] bytes) implements ChunkSlot {}
    }
    public static final int MAX_INPUT_BYTES = 256 * 1024;
    public static final int MAX_OUTPUT_BYTES = 32 * 1024;
    public static final int MAX_DECOMPRESSED_BYTES = 20_000;
    public static final String INVALID_DNA_MESSAGE = "Could not read the DNA: Skin file is invalid.";

    private static final byte[] PNG_SIGNATURE = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };

    private SkinPngSanitizer() {}

    public record SanitizedSkin(byte[] cleanPng, int width, int height, String sha256Hex, String localKey) {}

    public static final class InvalidSkinException extends IllegalArgumentException {
        public InvalidSkinException(String detail) {
            super(INVALID_DNA_MESSAGE + (detail.isBlank() ? "" : " (" + detail + ")"));
        }
    }

    public static SanitizedSkin sanitize(byte[] raw) {
        if (raw.length < 33 || raw.length > MAX_INPUT_BYTES) {
            throw new InvalidSkinException("Empty or exceeds 256 KB limit");
        }
        for (int i = 0; i < PNG_SIGNATURE.length; i++) {
            if (raw[i] != PNG_SIGNATURE[i]) {
                throw new InvalidSkinException("Invalid PNG signature");
            }
        }

        int pos = 8;
        boolean seenIhdr = false;
        boolean seenIend = false;
        boolean seenIdat = false;
        boolean idatEnded = false;
        ChunkSlot ihdrData = ChunkSlot.Empty.INSTANCE;
        ChunkSlot plteData = ChunkSlot.Empty.INSTANCE;
        ChunkSlot trnsData = ChunkSlot.Empty.INSTANCE;
        ByteArrayOutputStream idatStream = new ByteArrayOutputStream();

        int width = 0;
        int height = 0;
        int bitDepth = 0;
        int colorType = 0;

        while (pos < raw.length) {
            if (pos + 12 > raw.length) {
                throw new InvalidSkinException("Truncated PNG chunk header");
            }
            long lenUnsigned = readUnsignedInt(raw, pos);
            if (lenUnsigned > MAX_INPUT_BYTES || pos + 12L + lenUnsigned > raw.length) {
                throw new InvalidSkinException("Invalid chunk length");
            }
            int len = (int) lenUnsigned;
            String type = new String(raw, pos + 4, 4, StandardCharsets.US_ASCII);
            if (!isAsciiLetters(raw, pos + 4, 4)) {
                throw new InvalidSkinException("Corrupt chunk type");
            }

            int dataStart = pos + 8;
            int crcStart = dataStart + len;
            long expectedCrc = readUnsignedInt(raw, crcStart);
            CRC32 crc = new CRC32();
            crc.update(raw, pos + 4, 4 + len);
            if (crc.getValue() != expectedCrc) {
                throw new InvalidSkinException("CRC mismatch in " + type);
            }

            if (!seenIhdr) {
                if (!"IHDR".equals(type) || len != 13) {
                    throw new InvalidSkinException("Missing or malformed IHDR");
                }
                seenIhdr = true;
                byte[] ihdrBytes = Arrays.copyOfRange(raw, dataStart, dataStart + len);
                ihdrData = new ChunkSlot.Present(ihdrBytes);
                width = readSignedInt(ihdrBytes, 0);
                height = readSignedInt(ihdrBytes, 4);
                bitDepth = ihdrBytes[8] & 0xFF;
                colorType = ihdrBytes[9] & 0xFF;
                int compression = ihdrBytes[10] & 0xFF;
                int filter = ihdrBytes[11] & 0xFF;
                int interlace = ihdrBytes[12] & 0xFF;

                if (width != 64 || (height != 64 && height != 32)) {
                    throw new InvalidSkinException("Dimensions must be 64x64 or 64x32");
                }
                if (!isValidColorAndDepth(colorType, bitDepth)) {
                    throw new InvalidSkinException("Unsupported color type or bit depth");
                }
                if (compression != 0 || filter != 0 || interlace != 0) {
                    throw new InvalidSkinException("Unsupported PNG compression, filter, or interlace mode");
                }
            } else {
                switch (type) {
                    case "IHDR" -> throw new InvalidSkinException("Duplicate IHDR chunk");
                    case "PLTE" -> {
                        if (seenIdat || plteData instanceof ChunkSlot.Present || len == 0 || len % 3 != 0 || len > 768) {
                            throw new InvalidSkinException("Invalid PLTE chunk");
                        }
                        if (colorType == 3) {
                            plteData = new ChunkSlot.Present(Arrays.copyOfRange(raw, dataStart, dataStart + len));
                        }
                    }
                    case "tRNS" -> {
                        if (seenIdat || trnsData instanceof ChunkSlot.Present || !isValidTrnsLength(colorType, len) || (colorType == 3 && plteData instanceof ChunkSlot.Empty)) {
                            throw new InvalidSkinException("Invalid tRNS chunk");
                        }
                        trnsData = new ChunkSlot.Present(Arrays.copyOfRange(raw, dataStart, dataStart + len));
                    }
                    case "IDAT" -> {
                        if (idatEnded) {
                            throw new InvalidSkinException("Non-contiguous IDAT chunks");
                        }
                        seenIdat = true;
                        if (idatStream.size() + len > MAX_INPUT_BYTES) {
                            throw new InvalidSkinException("IDAT payload too large");
                        }
                        idatStream.write(raw, dataStart, len);
                    }
                    case "IEND" -> {
                        if (len != 0) {
                            throw new InvalidSkinException("Non-empty IEND chunk");
                        }
                        seenIend = true;
                    }
                    default -> {
                        if (seenIdat) {
                            idatEnded = true;
                        }
                        boolean isCritical = (raw[pos + 4] & 0x20) == 0;
                        if (isCritical) {
                            throw new InvalidSkinException("Unsupported critical chunk: " + type);
                        }
                    }
                }
            }

            pos = crcStart + 4;
            if (seenIend) {
                if (pos != raw.length) {
                    throw new InvalidSkinException("Trailing data detected after IEND");
                }
                break;
            }
        }

        if (!seenIhdr || !seenIend || !(ihdrData instanceof ChunkSlot.Present(byte[] ihdrBytes))) {
            throw new InvalidSkinException("Incomplete PNG structure");
        }
        if (colorType == 3 && plteData instanceof ChunkSlot.Empty) {
            throw new InvalidSkinException("Indexed PNG missing PLTE palette");
        }
        byte[] compressedIdat = idatStream.toByteArray();
        if (compressedIdat.length == 0) {
            throw new InvalidSkinException("Missing IDAT image data");
        }

        int bitsPerPixel = bitsPerPixel(colorType, bitDepth);
        int stride = 1 + ((width * bitsPerPixel + 7) / 8);
        int expectedRawBytes = height * stride;
        byte[] rawScanlines = inflateChecked(compressedIdat, expectedRawBytes);
        for (int row = 0; row < height; row++) {
            int filterByte = rawScanlines[row * stride] & 0xFF;
            if (filterByte > 4) {
                throw new InvalidSkinException("Invalid PNG scanline filter");
            }
        }

        byte[] recompressedIdat = deflate(rawScanlines);
        byte[] cleanPng = buildCleanPng(ihdrBytes, plteData, trnsData, recompressedIdat);
        if (cleanPng.length > MAX_OUTPUT_BYTES) {
            throw new InvalidSkinException("Sanitized skin exceeds 32 KB limit");
        }
        String sha256 = sha256Hex(cleanPng);
        return new SanitizedSkin(cleanPng, width, height, sha256, "local:" + sha256.substring(0, 16));
    }

    private static boolean isAsciiLetters(byte[] data, int off, int len) {
        for (int i = 0; i < len; i++) {
            int b = data[off + i] & 0xFF;
            boolean upper = b >= 'A' && b <= 'Z';
            boolean lower = b >= 'a' && b <= 'z';
            if (!upper && !lower) {
                return false;
            }
        }
        return true;
    }

    private static boolean isValidColorAndDepth(int colorType, int bitDepth) {
        return switch (colorType) {
            case 0 -> bitDepth == 1 || bitDepth == 2 || bitDepth == 4 || bitDepth == 8;
            case 2, 4, 6 -> bitDepth == 8;
            case 3 -> bitDepth == 1 || bitDepth == 2 || bitDepth == 4 || bitDepth == 8;
            default -> false;
        };
    }

    private static boolean isValidTrnsLength(int colorType, int len) {
        return switch (colorType) {
            case 0 -> len == 2;
            case 2 -> len == 6;
            case 3 -> len >= 1 && len <= 256;
            default -> false;
        };
    }

    private static int bitsPerPixel(int colorType, int bitDepth) {
        return switch (colorType) {
            case 0, 3 -> bitDepth;
            case 2 -> bitDepth * 3;
            case 4 -> bitDepth * 2;
            case 6 -> bitDepth * 4;
            default -> throw new InvalidSkinException("Unsupported color type");
        };
    }

    private static byte[] inflateChecked(byte[] compressed, int expectedBytes) {
        if (expectedBytes <= 0 || expectedBytes > MAX_DECOMPRESSED_BYTES) {
            throw new InvalidSkinException("Image size exceeds safety ceiling");
        }
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(compressed);
            ByteArrayOutputStream out = new ByteArrayOutputStream(expectedBytes);
            byte[] buf = new byte[4096];
            while (!inflater.finished()) {
                int count = inflater.inflate(buf);
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) {
                        throw new InvalidSkinException("Truncated or dictionary-requiring zlib stream");
                    }
                    break;
                }
                if (out.size() + count > expectedBytes) {
                    throw new InvalidSkinException("Decompressed payload exceeds expected skin size");
                }
                out.write(buf, 0, count);
            }
            if (!inflater.finished() || out.size() != expectedBytes) {
                throw new InvalidSkinException("Decompressed image size mismatch");
            }
            return out.toByteArray();
        } catch (DataFormatException ex) {
            throw new InvalidSkinException("Corrupt zlib data");
        } finally {
            inflater.end();
        }
    }

    private static byte[] deflate(byte[] rawScanlines) {
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try {
            deflater.setInput(rawScanlines);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            while (!deflater.finished()) {
                int count = deflater.deflate(buf);
                if (count <= 0) {
                    break;
                }
                out.write(buf, 0, count);
            }
            return out.toByteArray();
        } finally {
            deflater.end();
        }
    }

    private static byte[] buildCleanPng(byte[] ihdr, ChunkSlot plte, ChunkSlot trns, byte[] idat) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(ihdr.length + idat.length + 128);
        try {
            out.write(PNG_SIGNATURE);
            writeChunk(out, "IHDR", ihdr);
            if (plte instanceof ChunkSlot.Present(byte[] plteBytes)) {
                writeChunk(out, "PLTE", plteBytes);
            }
            if (trns instanceof ChunkSlot.Present(byte[] trnsBytes)) {
                writeChunk(out, "tRNS", trnsBytes);
            }
            writeChunk(out, "IDAT", idat);
            writeChunk(out, "IEND", new byte[0]);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new InvalidSkinException("Failed to serialize sanitized PNG");
        }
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

    private static long readUnsignedInt(byte[] data, int off) {
        return ((long) (data[off] & 0xFF) << 24)
                | ((long) (data[off + 1] & 0xFF) << 16)
                | ((long) (data[off + 2] & 0xFF) << 8)
                | (data[off + 3] & 0xFFL);
    }

    private static int readSignedInt(byte[] data, int off) {
        return ((data[off] & 0xFF) << 24)
                | ((data[off + 1] & 0xFF) << 16)
                | ((data[off + 2] & 0xFF) << 8)
                | (data[off + 3] & 0xFF);
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(bytes);
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format(Locale.ROOT, "%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}

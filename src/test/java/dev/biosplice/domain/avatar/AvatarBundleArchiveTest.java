package dev.biosplice.domain.avatar;

import dev.biosplice.network.AvatarBundleChunkC2SPayload;
import dev.biosplice.network.AvatarBundleChunkS2CPayload;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

final class AvatarBundleArchiveTest {
    private static final String WRONG_HASH = "a".repeat(64);

    @Test
    void packsSplitsReassemblesVerifiesAndUnpacksDirectoryDeterministically(@TempDir Path tempDir) throws Exception {
        Path avatarDir = tempDir.resolve("hornet");
        Files.createDirectories(avatarDir.resolve("textures"));
        Files.writeString(avatarDir.resolve("avatar.json"), "{\"name\":\"Hornet\"}", StandardCharsets.UTF_8);
        Files.write(avatarDir.resolve("textures/cloak.png"), new byte[40_000]);
        String realHash = AvatarContentHasher.hashPath(avatarDir).toHex();

        AvatarBundleArchive.PackResult.Packed packed = assertInstanceOf(
                AvatarBundleArchive.PackResult.Packed.class,
                AvatarBundleArchive.pack(avatarDir)
        );
        assertTrue(AvatarBundleArchive.verifyZipDigest(packed.zipBytes(), realHash));
        assertFalse(AvatarBundleArchive.verifyZipDigest(packed.zipBytes(), WRONG_HASH));

        List<byte[]> chunks = AvatarBundleArchive.splitChunks(packed.zipBytes());
        assertFalse(chunks.isEmpty());

        AvatarBundleArchive.ChunkAccumulator acc = new AvatarBundleArchive.ChunkAccumulator(realHash, chunks.size());
        byte[] reassembled = new byte[0];
        for (int i = chunks.size() - 1; i >= 0; i--) {
            AvatarBundleArchive.ChunkAcceptResult res = acc.accept(i, chunks.get(i));
            if (i == 0) {
                AvatarBundleArchive.ChunkAcceptResult.Complete done = assertInstanceOf(
                        AvatarBundleArchive.ChunkAcceptResult.Complete.class,
                        res
                );
                reassembled = done.fullBytes();
            } else {
                assertInstanceOf(AvatarBundleArchive.ChunkAcceptResult.Incomplete.class, res);
            }
        }
        assertArrayEquals(packed.zipBytes(), reassembled);

        Path cacheRoot = tempDir.resolve("cache");
        assertTrue(AvatarBundleArchive.findCachedDirectory(cacheRoot, realHash).isEmpty());

        AvatarBundleArchive.UnpackResult.Failed mismatch = assertInstanceOf(
                AvatarBundleArchive.UnpackResult.Failed.class,
                AvatarBundleArchive.unpackToCache(cacheRoot, WRONG_HASH, reassembled)
        );
        assertEquals("digest-mismatch", mismatch.reason());
        assertTrue(AvatarBundleArchive.findCachedDirectory(cacheRoot, WRONG_HASH).isEmpty());

        AvatarBundleArchive.UnpackResult.Ready ready = assertInstanceOf(
                AvatarBundleArchive.UnpackResult.Ready.class,
                AvatarBundleArchive.unpackToCache(cacheRoot, realHash, reassembled)
        );
        assertEquals("{\"name\":\"Hornet\"}", Files.readString(ready.directory().resolve("avatar.json")));
        assertEquals(40_000L, Files.size(ready.directory().resolve("textures/cloak.png")));
        assertEquals(ready.directory(), AvatarBundleArchive.resolveAvatarRoot(ready.directory()));
        assertEquals(ready.directory(), AvatarBundleArchive.findCachedDirectory(cacheRoot, realHash).orElseThrow());

        AvatarBundleArchive.UnpackResult.Ready cachedHit = assertInstanceOf(
                AvatarBundleArchive.UnpackResult.Ready.class,
                AvatarBundleArchive.unpackToCache(cacheRoot, realHash, reassembled)
        );
        assertEquals(ready.directory(), cachedHit.directory());
    }

    @Test
    void resolvesNestedRootWrappedZipAndPrunesOldCacheDirectories(@TempDir Path tempDir) throws Exception {
        Path wrappedZip = tempDir.resolve("hornet_wrapped.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(wrappedZip))) {
            zos.putNextEntry(new ZipEntry("Hornet/avatar.json"));
            zos.write("{\"name\":\"Hornet\"}".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("Hornet/model.bbmodel"));
            zos.write("{}".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        String wrappedHash = AvatarContentHasher.hashPath(wrappedZip).toHex();
        AvatarBundleArchive.PackResult.Packed packed = assertInstanceOf(
                AvatarBundleArchive.PackResult.Packed.class,
                AvatarBundleArchive.pack(wrappedZip)
        );
        assertTrue(AvatarBundleArchive.verifyZipDigest(packed.zipBytes(), wrappedHash));

        Path cacheRoot = tempDir.resolve("cache");
        AvatarBundleArchive.UnpackResult.Ready ready = assertInstanceOf(
                AvatarBundleArchive.UnpackResult.Ready.class,
                AvatarBundleArchive.unpackToCache(cacheRoot, wrappedHash, packed.zipBytes())
        );
        Path resolvedRoot = AvatarBundleArchive.resolveAvatarRoot(ready.directory());
        assertEquals(ready.directory().resolve("Hornet"), resolvedRoot);

        Path older = cacheRoot.resolve("0".repeat(64));
        Path middle = cacheRoot.resolve("1".repeat(64));
        Files.createDirectories(older);
        Files.createDirectories(middle);
        Files.writeString(older.resolve(".biosplice_complete"), "0".repeat(64));
        Files.writeString(middle.resolve(".biosplice_complete"), "1".repeat(64));
        Files.setLastModifiedTime(older, FileTime.from(Instant.ofEpochSecond(1000)));
        Files.setLastModifiedTime(middle, FileTime.from(Instant.ofEpochSecond(2000)));
        Files.setLastModifiedTime(ready.directory(), FileTime.from(Instant.ofEpochSecond(3000)));

        AvatarBundleArchive.pruneCache(cacheRoot, 2);
        assertFalse(Files.exists(older));
        assertTrue(Files.exists(middle));
        assertTrue(Files.exists(ready.directory()));
    }

    @Test
    void rejectsZipSlipEntriesAndOutOfBoundsChunks(@TempDir Path tempDir) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("avatar.json"));
            zos.write("{\"name\":\"Trap\"}".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("../escape.txt"));
            zos.write("nope".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        byte[] maliciousZip = baos.toByteArray();
        assertFalse(AvatarBundleArchive.verifyZipDigest(maliciousZip, WRONG_HASH));
        AvatarBundleArchive.UnpackResult.Failed zipSlip = assertInstanceOf(
                AvatarBundleArchive.UnpackResult.Failed.class,
                AvatarBundleArchive.unpackToCache(tempDir.resolve("cache"), WRONG_HASH, maliciousZip)
        );
        assertEquals("zip-slip-rejected", zipSlip.reason());

        AvatarBundleArchive.ChunkAccumulator acc = new AvatarBundleArchive.ChunkAccumulator(WRONG_HASH, 2);
        assertInstanceOf(AvatarBundleArchive.ChunkAcceptResult.Invalid.class, acc.accept(-1, new byte[]{1}));
        assertInstanceOf(AvatarBundleArchive.ChunkAcceptResult.Invalid.class, acc.accept(2, new byte[]{1}));
        assertInstanceOf(AvatarBundleArchive.ChunkAcceptResult.Invalid.class, acc.accept(0, new byte[0]));
    }

    @Test
    void bundleChunkPayloadsRoundTripCleanly() {
        byte[] sample = new byte[]{1, 2, 3, 4, 5};
        UUID owner = UUID.fromString("12345678-1234-5678-1234-567812345678");

        AvatarBundleChunkC2SPayload c2s = new AvatarBundleChunkC2SPayload(WRONG_HASH, 0, 2, sample);
        RegistryFriendlyByteBuf c2sBuf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        AvatarBundleChunkC2SPayload.STREAM_CODEC.encode(c2sBuf, c2s);
        AvatarBundleChunkC2SPayload c2sDecoded = AvatarBundleChunkC2SPayload.STREAM_CODEC.decode(c2sBuf);
        assertEquals(WRONG_HASH, c2sDecoded.contentHash());
        assertEquals(0, c2sDecoded.chunkIndex());
        assertEquals(2, c2sDecoded.totalChunks());
        assertArrayEquals(sample, c2sDecoded.data());

        AvatarBundleChunkS2CPayload s2c = new AvatarBundleChunkS2CPayload(owner, WRONG_HASH, 1, 2, sample);
        RegistryFriendlyByteBuf s2cBuf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        AvatarBundleChunkS2CPayload.STREAM_CODEC.encode(s2cBuf, s2c);
        AvatarBundleChunkS2CPayload s2cDecoded = AvatarBundleChunkS2CPayload.STREAM_CODEC.decode(s2cBuf);
        assertEquals(owner, s2cDecoded.ownerUuid());
        assertEquals(WRONG_HASH, s2cDecoded.contentHash());
        assertEquals(1, s2cDecoded.chunkIndex());
        assertEquals(2, s2cDecoded.totalChunks());
        assertArrayEquals(sample, s2cDecoded.data());
    }
}

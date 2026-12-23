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
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

final class AvatarBundleArchiveTest {
    private static final String VALID_HASH = "a".repeat(64);

    @Test
    void packsSplitsReassemblesAndUnpacksDirectoryDeterministically(@TempDir Path tempDir) throws Exception {
        Path avatarDir = tempDir.resolve("hornet");
        Files.createDirectories(avatarDir.resolve("textures"));
        Files.writeString(avatarDir.resolve("avatar.json"), "{\"name\":\"Hornet\"}", StandardCharsets.UTF_8);
        Files.write(avatarDir.resolve("textures/cloak.png"), new byte[40_000]);

        AvatarBundleArchive.PackResult.Packed packed = assertInstanceOf(
                AvatarBundleArchive.PackResult.Packed.class,
                AvatarBundleArchive.pack(avatarDir)
        );
        List<byte[]> chunks = AvatarBundleArchive.splitChunks(packed.zipBytes());
        assertFalse(chunks.isEmpty());

        AvatarBundleArchive.ChunkAccumulator acc = new AvatarBundleArchive.ChunkAccumulator(VALID_HASH, chunks.size());
        byte[] reassembled = null;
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
        assertNotNull(reassembled);
        assertArrayEquals(packed.zipBytes(), reassembled);

        Path cacheRoot = tempDir.resolve("cache");
        AvatarBundleArchive.UnpackResult.Ready ready = assertInstanceOf(
                AvatarBundleArchive.UnpackResult.Ready.class,
                AvatarBundleArchive.unpackToCache(cacheRoot, VALID_HASH, reassembled)
        );
        assertEquals("{\"name\":\"Hornet\"}", Files.readString(ready.directory().resolve("avatar.json")));
        assertEquals(40_000L, Files.size(ready.directory().resolve("textures/cloak.png")));

        AvatarBundleArchive.UnpackResult.Ready cachedHit = assertInstanceOf(
                AvatarBundleArchive.UnpackResult.Ready.class,
                AvatarBundleArchive.unpackToCache(cacheRoot, VALID_HASH, reassembled)
        );
        assertEquals(ready.directory(), cachedHit.directory());
    }

    @Test
    void rejectsZipSlipEntriesAndOutOfBoundsChunks(@TempDir Path tempDir) throws Exception {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("../escape.txt"));
            zos.write("nope".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        assertInstanceOf(
                AvatarBundleArchive.UnpackResult.Failed.class,
                AvatarBundleArchive.unpackToCache(tempDir.resolve("cache"), VALID_HASH, baos.toByteArray())
        );

        AvatarBundleArchive.ChunkAccumulator acc = new AvatarBundleArchive.ChunkAccumulator(VALID_HASH, 2);
        assertInstanceOf(AvatarBundleArchive.ChunkAcceptResult.Invalid.class, acc.accept(-1, new byte[]{1}));
        assertInstanceOf(AvatarBundleArchive.ChunkAcceptResult.Invalid.class, acc.accept(2, new byte[]{1}));
        assertInstanceOf(AvatarBundleArchive.ChunkAcceptResult.Invalid.class, acc.accept(0, new byte[0]));
    }

    @Test
    void bundleChunkPayloadsRoundTripCleanly() {
        byte[] sample = new byte[]{1, 2, 3, 4, 5};
        UUID owner = UUID.fromString("12345678-1234-5678-1234-567812345678");

        AvatarBundleChunkC2SPayload c2s = new AvatarBundleChunkC2SPayload(VALID_HASH, 0, 2, sample);
        RegistryFriendlyByteBuf c2sBuf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        AvatarBundleChunkC2SPayload.STREAM_CODEC.encode(c2sBuf, c2s);
        AvatarBundleChunkC2SPayload c2sDecoded = AvatarBundleChunkC2SPayload.STREAM_CODEC.decode(c2sBuf);
        assertEquals(VALID_HASH, c2sDecoded.contentHash());
        assertEquals(0, c2sDecoded.chunkIndex());
        assertEquals(2, c2sDecoded.totalChunks());
        assertArrayEquals(sample, c2sDecoded.data());

        AvatarBundleChunkS2CPayload s2c = new AvatarBundleChunkS2CPayload(owner, VALID_HASH, 1, 2, sample);
        RegistryFriendlyByteBuf s2cBuf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        AvatarBundleChunkS2CPayload.STREAM_CODEC.encode(s2cBuf, s2c);
        AvatarBundleChunkS2CPayload s2cDecoded = AvatarBundleChunkS2CPayload.STREAM_CODEC.decode(s2cBuf);
        assertEquals(owner, s2cDecoded.ownerUuid());
        assertEquals(VALID_HASH, s2cDecoded.contentHash());
        assertEquals(1, s2cDecoded.chunkIndex());
        assertEquals(2, s2cDecoded.totalChunks());
        assertArrayEquals(sample, s2cDecoded.data());
    }
}

package dev.biosplice;

import dev.biosplice.domain.avatar.AvatarContentHash;
import dev.biosplice.domain.avatar.AvatarContentHasher;
import dev.biosplice.domain.avatar.AvatarSourceKind;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AvatarContentHasherTest {
    @Test
    void folderAndZipWithIdenticalContentsProduceIdenticalHash(@TempDir Path tempDir) throws IOException {
        Path folder = tempDir.resolve("my_avatar");
        Files.createDirectories(folder.resolve("models"));
        Files.writeString(folder.resolve("avatar.json"), "{\"name\":\"Test\"}", StandardCharsets.UTF_8);
        Files.writeString(folder.resolve("models").resolve("body.bbmodel"), "cube-data", StandardCharsets.UTF_8);
        Files.writeString(folder.resolve(".DS_Store"), "ignored-junk", StandardCharsets.UTF_8);

        Path zipFile = tempDir.resolve("my_avatar.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipFile))) {
            zos.putNextEntry(new ZipEntry("models/body.bbmodel"));
            zos.write("cube-data".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();

            zos.putNextEntry(new ZipEntry("Thumbs.db"));
            zos.write("ignored-junk".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();

            zos.putNextEntry(new ZipEntry("avatar.json"));
            zos.write("{\"name\":\"Test\"}".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }

        AvatarContentHash folderHash = AvatarContentHasher.hashPath(folder);
        AvatarContentHash zipHash = AvatarContentHasher.hashPath(zipFile);
        assertEquals(folderHash, zipHash);

        Files.writeString(folder.resolve("models").resolve("body.bbmodel"), "cube-data-edited", StandardCharsets.UTF_8);
        AvatarContentHash modifiedHash = AvatarContentHasher.hashPath(folder);
        assertNotEquals(folderHash, modifiedHash);
    }

    @Test
    void normalizeCanonicalKeyNormalizesAndBoundsInput() {
        assertEquals(
                "local:pack/fox_mech",
                AvatarContentHasher.normalizeCanonicalKey(AvatarSourceKind.HOST_LOCAL_FOLDER, "pack\\fox_mech")
        );
        assertEquals(
                "zip:fox",
                AvatarContentHasher.normalizeCanonicalKey(AvatarSourceKind.PORTABLE_ARCHIVE, "fox.zip")
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> AvatarContentHasher.normalizeCanonicalKey(AvatarSourceKind.HOST_LOCAL_FOLDER, "../secret")
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> AvatarContentHasher.normalizeCanonicalKey(AvatarSourceKind.HOST_LOCAL_FOLDER, "pack/../secret")
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> AvatarContentHasher.normalizeCanonicalKey(AvatarSourceKind.HOST_LOCAL_FOLDER, "   ")
        );
    }
}

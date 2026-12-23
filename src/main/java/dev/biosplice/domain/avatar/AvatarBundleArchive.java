package dev.biosplice.domain.avatar;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public final class AvatarBundleArchive {
    public static final int CHUNK_SIZE_BYTES = 32 * 1024;
    public static final int MAX_CHUNKS = 64;
    public static final int MAX_ARCHIVE_BYTES = CHUNK_SIZE_BYTES * MAX_CHUNKS;
    public static final int MAX_UNPACKED_BYTES = 8 * 1024 * 1024;
    public static final int MAX_ARCHIVE_ENTRIES = 512;
    private static final String COMPLETE_MARKER = ".biosplice_complete";

    public sealed interface PackResult permits PackResult.Packed, PackResult.Rejected {
        record Packed(byte[] zipBytes) implements PackResult {
            public Packed {
                Objects.requireNonNull(zipBytes, "zipBytes");
            }
        }

        record Rejected(String reason) implements PackResult {
            public Rejected {
                Objects.requireNonNull(reason, "reason");
            }
        }
    }

    public sealed interface UnpackResult permits UnpackResult.Ready, UnpackResult.Failed {
        record Ready(Path directory) implements UnpackResult {
            public Ready {
                Objects.requireNonNull(directory, "directory");
            }
        }

        record Failed(String reason) implements UnpackResult {
            public Failed {
                Objects.requireNonNull(reason, "reason");
            }
        }
    }

    public sealed interface ChunkAcceptResult permits
            ChunkAcceptResult.Incomplete,
            ChunkAcceptResult.Complete,
            ChunkAcceptResult.Invalid {
        enum Incomplete implements ChunkAcceptResult { INSTANCE }

        record Complete(String contentHash, byte[] fullBytes) implements ChunkAcceptResult {
            public Complete {
                Objects.requireNonNull(contentHash, "contentHash");
                Objects.requireNonNull(fullBytes, "fullBytes");
            }
        }

        record Invalid(String reason) implements ChunkAcceptResult {
            public Invalid {
                Objects.requireNonNull(reason, "reason");
            }
        }
    }

    public static final class ChunkAccumulator {
        private final String contentHash;
        private final int totalChunks;
        private final byte[][] chunks;
        private final boolean[] received;
        private int receivedCount = 0;
        private int totalBytes = 0;

        public ChunkAccumulator(String contentHash, int totalChunks) {
            if (!isValidHashHex(contentHash)) {
                throw new IllegalArgumentException("Invalid contentHash");
            }
            if (totalChunks < 1 || totalChunks > MAX_CHUNKS) {
                throw new IllegalArgumentException("Invalid totalChunks: " + totalChunks);
            }
            this.contentHash = contentHash;
            this.totalChunks = totalChunks;
            this.chunks = new byte[totalChunks][];
            this.received = new boolean[totalChunks];
        }

        public String contentHash() {
            return contentHash;
        }

        public int totalChunks() {
            return totalChunks;
        }

        public ChunkAcceptResult accept(int chunkIndex, byte[] data) {
            if (chunkIndex < 0 || chunkIndex >= totalChunks) {
                return new ChunkAcceptResult.Invalid("chunk-index-out-of-range");
            }
            if (data.length == 0 || data.length > CHUNK_SIZE_BYTES) {
                return new ChunkAcceptResult.Invalid("chunk-size-out-of-range");
            }
            if (!received[chunkIndex]) {
                if (totalBytes + data.length > MAX_ARCHIVE_BYTES) {
                    return new ChunkAcceptResult.Invalid("archive-exceeds-max-bytes");
                }
                chunks[chunkIndex] = data.clone();
                received[chunkIndex] = true;
                receivedCount++;
                totalBytes += data.length;
            }
            if (receivedCount < totalChunks) {
                return ChunkAcceptResult.Incomplete.INSTANCE;
            }
            byte[] merged = new byte[totalBytes];
            int offset = 0;
            for (int i = 0; i < totalChunks; i++) {
                byte[] part = chunks[i];
                System.arraycopy(part, 0, merged, offset, part.length);
                offset += part.length;
            }
            return new ChunkAcceptResult.Complete(contentHash, merged);
        }
    }

    private AvatarBundleArchive() {}

    public static boolean isValidHashHex(String hash) {
        if (hash.length() != 64) {
            return false;
        }
        for (int i = 0; i < hash.length(); i++) {
            char c = hash.charAt(i);
            boolean hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
            if (!hex) {
                return false;
            }
        }
        return true;
    }

    public static List<byte[]> splitChunks(byte[] archiveBytes) {
        if (archiveBytes.length == 0 || archiveBytes.length > MAX_ARCHIVE_BYTES) {
            throw new IllegalArgumentException("Archive size out of bounds: " + archiveBytes.length);
        }
        int totalChunks = (archiveBytes.length + CHUNK_SIZE_BYTES - 1) / CHUNK_SIZE_BYTES;
        List<byte[]> parts = new ArrayList<>(totalChunks);
        for (int i = 0; i < totalChunks; i++) {
            int start = i * CHUNK_SIZE_BYTES;
            int len = Math.min(CHUNK_SIZE_BYTES, archiveBytes.length - start);
            byte[] part = new byte[len];
            System.arraycopy(archiveBytes, start, part, 0, len);
            parts.add(part);
        }
        return List.copyOf(parts);
    }

    public static PackResult pack(Path sourcePath) {
        if (!Files.exists(sourcePath)) {
            return new PackResult.Rejected("source-missing");
        }
        try {
            if (Files.isRegularFile(sourcePath) && sourcePath.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")) {
                long size = Files.size(sourcePath);
                if (size <= 0 || size > MAX_ARCHIVE_BYTES) {
                    return new PackResult.Rejected("zip-size-out-of-bounds");
                }
                return new PackResult.Packed(Files.readAllBytes(sourcePath));
            }
            if (!Files.isDirectory(sourcePath)) {
                return new PackResult.Rejected("unsupported-source-type");
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream(16 * 1024);
            int entryCount = 0;
            long unpackedBytes = 0;
            List<Path> files;
            try (Stream<Path> walk = Files.walk(sourcePath)) {
                files = walk.filter(Files::isRegularFile)
                        .sorted(Comparator.comparing(p -> sourcePath.relativize(p).toString().replace('\\', '/')))
                        .toList();
            }
            try (ZipOutputStream zos = new ZipOutputStream(baos)) {
                byte[] buffer = new byte[8192];
                for (Path file : files) {
                    String rel = sourcePath.relativize(file).toString().replace('\\', '/');
                    if (shouldSkipEntry(rel)) {
                        continue;
                    }
                    entryCount++;
                    if (entryCount > MAX_ARCHIVE_ENTRIES) {
                        return new PackResult.Rejected("too-many-entries");
                    }
                    long fileSize = Files.size(file);
                    unpackedBytes += fileSize;
                    if (unpackedBytes > MAX_UNPACKED_BYTES) {
                        return new PackResult.Rejected("unpacked-size-exceeded");
                    }
                    ZipEntry entry = new ZipEntry(rel);
                    entry.setTime(0L);
                    zos.putNextEntry(entry);
                    try (InputStream in = Files.newInputStream(file)) {
                        int read;
                        while ((read = in.read(buffer)) >= 0) {
                            zos.write(buffer, 0, read);
                        }
                    }
                    zos.closeEntry();
                    if (baos.size() > MAX_ARCHIVE_BYTES) {
                        return new PackResult.Rejected("compressed-size-exceeded");
                    }
                }
            }
            byte[] zipBytes = baos.toByteArray();
            if (zipBytes.length == 0 || zipBytes.length > MAX_ARCHIVE_BYTES) {
                return new PackResult.Rejected("empty-or-oversized-archive");
            }
            return new PackResult.Packed(zipBytes);
        } catch (IOException ex) {
            return new PackResult.Rejected("io-error");
        }
    }

    public static Optional<Path> findCachedDirectory(Path cacheRoot, String contentHash) {
        if (!isValidHashHex(contentHash)) {
            return Optional.empty();
        }
        Path targetDir = cacheRoot.resolve(contentHash).normalize();
        if (!targetDir.startsWith(cacheRoot.normalize())) {
            return Optional.empty();
        }
        if (Files.isDirectory(targetDir) && Files.isRegularFile(targetDir.resolve(COMPLETE_MARKER))) {
            return Optional.of(targetDir);
        }
        return Optional.empty();
    }

    public static boolean verifyZipDigest(byte[] zipBytes, String expectedHash) {
        if (!isValidHashHex(expectedHash)) {
            return false;
        }
        if (zipBytes.length == 0 || zipBytes.length > MAX_ARCHIVE_BYTES) {
            return false;
        }
        List<AvatarContentHasher.InMemoryEntry> entries = new ArrayList<>();
        int entryCount = 0;
        long totalUnpacked = 0;
        byte[] buffer = new byte[8192];
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                String rawName = entry.getName().replace('\\', '/');
                if (rawName.isBlank() || entry.isDirectory()) {
                    zis.closeEntry();
                    continue;
                }
                if (hasUnsafePath(rawName)) {
                    return false;
                }
                if (shouldSkipEntry(rawName)) {
                    zis.closeEntry();
                    continue;
                }
                entryCount++;
                if (entryCount > MAX_ARCHIVE_ENTRIES) {
                    return false;
                }
                ByteArrayOutputStream entryOut = new ByteArrayOutputStream();
                int read;
                while ((read = zis.read(buffer)) >= 0) {
                    totalUnpacked += read;
                    if (totalUnpacked > MAX_UNPACKED_BYTES) {
                        return false;
                    }
                    entryOut.write(buffer, 0, read);
                }
                entries.add(new AvatarContentHasher.InMemoryEntry(rawName, entryOut.toByteArray()));
                zis.closeEntry();
            }
        } catch (IOException ex) {
            return false;
        }
        if (entries.isEmpty()) {
            return false;
        }
        return AvatarContentHasher.hashInMemoryEntries(entries).toHex().equals(expectedHash);
    }

    public static Path resolveAvatarRoot(Path unpackedDir) {
        if (hasAvatarMetadata(unpackedDir)) {
            return unpackedDir;
        }
        try (Stream<Path> children = Files.list(unpackedDir)) {
            List<Path> dirs = children.filter(Files::isDirectory).toList();
            if (dirs.size() == 1 && hasAvatarMetadata(dirs.getFirst())) {
                return dirs.getFirst();
            }
        } catch (IOException ignored) {
        }
        return unpackedDir;
    }

    public static void pruneCache(Path cacheRoot, int maxDirectories) {
        if (maxDirectories < 1 || !Files.isDirectory(cacheRoot)) {
            return;
        }
        record CachedDir(Path path, long modifiedMillis) {}
        List<CachedDir> cached = new ArrayList<>();
        try (Stream<Path> children = Files.list(cacheRoot)) {
            for (Path child : children.toList()) {
                if (Files.isDirectory(child) && Files.isRegularFile(child.resolve(COMPLETE_MARKER))) {
                    long mtime = 0L;
                    try {
                        mtime = Files.getLastModifiedTime(child).toMillis();
                    } catch (IOException ignored) {
                    }
                    cached.add(new CachedDir(child, mtime));
                }
            }
        } catch (IOException ignored) {
            return;
        }
        if (cached.size() <= maxDirectories) {
            return;
        }
        cached.sort(Comparator.comparingLong(CachedDir::modifiedMillis).reversed());
        for (int i = maxDirectories; i < cached.size(); i++) {
            deleteQuietly(cached.get(i).path());
        }
    }

    public static UnpackResult unpackToCache(Path cacheRoot, String contentHash, byte[] zipBytes) {
        if (!isValidHashHex(contentHash)) {
            return new UnpackResult.Failed("invalid-hash");
        }
        if (zipBytes.length == 0 || zipBytes.length > MAX_ARCHIVE_BYTES) {
            return new UnpackResult.Failed("invalid-archive-size");
        }
        Path targetDir = cacheRoot.resolve(contentHash).normalize();
        if (!targetDir.startsWith(cacheRoot.normalize())) {
            return new UnpackResult.Failed("invalid-cache-path");
        }
        Path marker = targetDir.resolve(COMPLETE_MARKER);
        if (Files.isDirectory(targetDir) && Files.isRegularFile(marker)) {
            return new UnpackResult.Ready(targetDir);
        }
        Path stagingDir = cacheRoot.resolve(contentHash + ".staging-" + System.nanoTime()).normalize();
        try {
            Files.createDirectories(stagingDir);
            int entryCount = 0;
            long totalUnpacked = 0;
            byte[] buffer = new byte[8192];
            try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
                ZipEntry entry;
                while ((entry = zis.getNextEntry()) != null) {
                    String rawName = entry.getName().replace('\\', '/');
                    if (rawName.isBlank() || entry.isDirectory()) {
                        zis.closeEntry();
                        continue;
                    }
                    if (hasUnsafePath(rawName)) {
                        deleteQuietly(stagingDir);
                        return new UnpackResult.Failed("zip-slip-rejected");
                    }
                    if (shouldSkipEntry(rawName)) {
                        zis.closeEntry();
                        continue;
                    }
                    entryCount++;
                    if (entryCount > MAX_ARCHIVE_ENTRIES) {
                        deleteQuietly(stagingDir);
                        return new UnpackResult.Failed("too-many-entries");
                    }
                    Path resolved = stagingDir.resolve(rawName).normalize();
                    if (!resolved.startsWith(stagingDir)) {
                        deleteQuietly(stagingDir);
                        return new UnpackResult.Failed("zip-slip-rejected");
                    }
                    if (resolved.getParent() instanceof Path parent) {
                        Files.createDirectories(parent);
                    }
                    try (var out = Files.newOutputStream(resolved)) {
                        int read;
                        while ((read = zis.read(buffer)) >= 0) {
                            totalUnpacked += read;
                            if (totalUnpacked > MAX_UNPACKED_BYTES) {
                                deleteQuietly(stagingDir);
                                return new UnpackResult.Failed("unpacked-size-exceeded");
                            }
                            out.write(buffer, 0, read);
                        }
                    }
                    zis.closeEntry();
                }
            }
            if (entryCount == 0) {
                deleteQuietly(stagingDir);
                return new UnpackResult.Failed("empty-archive");
            }
            if (!AvatarContentHasher.hashRootDirectory(stagingDir).toHex().equals(contentHash)) {
                deleteQuietly(stagingDir);
                return new UnpackResult.Failed("digest-mismatch");
            }
            Files.writeString(stagingDir.resolve(COMPLETE_MARKER), contentHash);
            Files.createDirectories(cacheRoot);
            if (Files.exists(targetDir)) {
                deleteQuietly(targetDir);
            }
            Files.move(stagingDir, targetDir, StandardCopyOption.REPLACE_EXISTING);
            return new UnpackResult.Ready(targetDir);
        } catch (IOException ex) {
            deleteQuietly(stagingDir);
            return new UnpackResult.Failed("unpack-io-error");
        }
    }

    private static boolean hasAvatarMetadata(Path dir) {
        return Files.isRegularFile(dir.resolve("avatar.json")) || Files.isRegularFile(dir.resolve("avatar.jsonc"));
    }

    private static boolean hasUnsafePath(String relPath) {
        String normalized = relPath.replace('\\', '/');
        if (normalized.startsWith("/")) {
            return true;
        }
        for (String segment : normalized.split("/")) {
            if ("..".equals(segment)) {
                return true;
            }
        }
        return false;
    }

    private static boolean shouldSkipEntry(String relPath) {
        String normalized = relPath.replace('\\', '/');
        if (hasUnsafePath(normalized)) {
            return true;
        }
        for (String segment : normalized.split("/")) {
            if (segment.equals(".git") || segment.equals("__MACOSX") || AvatarContentHasher.isIgnoredFileName(segment)) {
                return true;
            }
        }
        return false;
    }

    private static void deleteQuietly(Path root) {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }
}

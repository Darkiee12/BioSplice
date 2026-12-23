package dev.biosplice.domain.avatar;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

public final class AvatarContentHasher {
    private static final Set<String> IGNORED_FILES = Set.of(".ds_store", "thumbs.db", "desktop.ini");
    private static final int BUFFER_SIZE = 8192;

    private AvatarContentHasher() {}

    public static AvatarContentHash hashPath(Path source) throws IOException {
        Objects.requireNonNull(source, "source");
        if (Files.isDirectory(source)) {
            return hashRootDirectory(source);
        }
        String lower = source.getFileName().toString().toLowerCase(Locale.ROOT);
        if (Files.isRegularFile(source) && lower.endsWith(".zip")) {
            try (FileSystem zipFs = FileSystems.newFileSystem(source, Map.of())) {
                Path root = zipFs.getPath("/");
                return hashRootDirectory(root);
            }
        }
        throw new IOException("Unsupported avatar source path: " + source);
    }

    public static boolean isIgnoredFileName(String fileName) {
        return IGNORED_FILES.contains(fileName.toLowerCase(Locale.ROOT));
    }

    public static AvatarContentHash hashInMemoryEntries(List<InMemoryEntry> rawEntries) {
        Objects.requireNonNull(rawEntries, "rawEntries");
        List<InMemoryEntry> entries = new ArrayList<>(rawEntries.size());
        for (InMemoryEntry entry : rawEntries) {
            String normalized = entry.normalizedPath().replace('\\', '/');
            while (normalized.startsWith("/")) {
                normalized = normalized.substring(1);
            }
            int slash = normalized.lastIndexOf('/');
            String fileName = slash >= 0 ? normalized.substring(slash + 1) : normalized;
            if (!normalized.isEmpty() && !isIgnoredFileName(fileName)) {
                entries.add(new InMemoryEntry(normalized, entry.bytes()));
            }
        }
        entries.sort(Comparator.comparing(InMemoryEntry::normalizedPath));
        MessageDigest digest = sha256();
        for (InMemoryEntry entry : entries) {
            byte[] pathBytes = entry.normalizedPath().getBytes(StandardCharsets.UTF_8);
            digest.update(ByteBuffer.allocate(4).putInt(pathBytes.length).array());
            digest.update(pathBytes);
            digest.update(ByteBuffer.allocate(8).putLong(entry.bytes().length).array());
            digest.update(entry.bytes());
        }
        return new AvatarContentHash(digest.digest());
    }

    public static AvatarContentHash hashRootDirectory(Path root) throws IOException {
        Objects.requireNonNull(root, "root");
        List<EntryRef> entries = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root)) {
            walk.filter(Files::isRegularFile).forEach(file -> {
                Path rel = root.relativize(file);
                String normalized = normalizeRelativePath(rel);
                String fileName = file.getFileName() instanceof Path namePath
                        ? namePath.toString().toLowerCase(Locale.ROOT)
                        : "";
                if (!normalized.isEmpty() && !IGNORED_FILES.contains(fileName)) {
                    entries.add(new EntryRef(normalized, file));
                }
            });
        }
        entries.sort(Comparator.comparing(EntryRef::normalizedPath));
        MessageDigest digest = sha256();
        byte[] buffer = new byte[BUFFER_SIZE];
        for (EntryRef entry : entries) {
            byte[] pathBytes = entry.normalizedPath().getBytes(StandardCharsets.UTF_8);
            digest.update(ByteBuffer.allocate(4).putInt(pathBytes.length).array());
            digest.update(pathBytes);
            long size = Files.size(entry.path());
            digest.update(ByteBuffer.allocate(8).putLong(size).array());
            try (InputStream in = Files.newInputStream(entry.path())) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    digest.update(buffer, 0, read);
                }
            }
        }
        return new AvatarContentHash(digest.digest());
    }

    public static String normalizeCanonicalKey(AvatarSourceKind kind, String relativePath) {
        Objects.requireNonNull(kind, "kind");
        if (!(relativePath instanceof String) || relativePath.isBlank()) {
            throw new IllegalArgumentException("Avatar path cannot be blank");
        }
        String raw = relativePath.replace('\\', '/').trim().toLowerCase(Locale.ROOT);
        for (String segment : raw.split("/")) {
            if ("..".equals(segment)) {
                throw new IllegalArgumentException("Path traversal not allowed in avatar key: " + relativePath);
            }
        }
        String prefix = switch (kind) {
            case HOST_LOCAL_FOLDER -> "local:";
            case PORTABLE_ARCHIVE -> "zip:";
            case REMOTE_BACKEND -> "remote:";
        };
        if (raw.endsWith(".zip")) {
            raw = raw.substring(0, raw.length() - 4);
        }
        StringBuilder sb = new StringBuilder(prefix);
        for (int i = 0; i < raw.length() && sb.length() < 128; i++) {
            char c = raw.charAt(i);
            boolean allowed = (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '.' || c == '_' || c == ':' || c == '/' || c == '-';
            sb.append(allowed ? c : '_');
        }
        String result = sb.toString();
        if (result.equals(prefix)) {
            throw new IllegalArgumentException("Avatar key cannot be empty after normalization");
        }
        return result;
    }

    private static String normalizeRelativePath(Path rel) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < rel.getNameCount(); i++) {
            if (i > 0) {
                sb.append('/');
            }
            sb.append(rel.getName(i).toString());
        }
        return sb.toString().replace('\\', '/');
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public record InMemoryEntry(String normalizedPath, byte[] bytes) {
        public InMemoryEntry {
            Objects.requireNonNull(normalizedPath, "normalizedPath");
            Objects.requireNonNull(bytes, "bytes");
        }
    }

    private record EntryRef(String normalizedPath, Path path) {}
}

package dev.biosplice.client.compat.figura;

import dev.biosplice.domain.avatar.AvatarContentHash;
import dev.biosplice.domain.avatar.AvatarContentHasher;
import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.domain.avatar.AvatarSourceKind;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Enumeration;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class LocalAvatarDiscovery {
    public record DiscoveredAvatar(
            AvatarRef ref,
            Path sourcePath
    ) {}

    private static final Map<String, DiscoveredAvatar> CACHE = new LinkedHashMap<>();

    private LocalAvatarDiscovery() {}

    public static Path resolveAvatarsDirectory(Path bridgeOverride) {
        if (bridgeOverride != null) {
            return bridgeOverride;
        }
        return FabricLoader.getInstance().getGameDir().resolve("figura").resolve("avatars");
    }

    public static List<DiscoveredAvatar> refresh(Path avatarsDir) {
        CACHE.clear();
        if (avatarsDir == null || !Files.isDirectory(avatarsDir)) {
            return List.of();
        }
        List<DiscoveredAvatar> found = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(avatarsDir, 4)) {
            List<Path> candidates = walk.sorted(Comparator.comparing(Path::toString)).toList();
            for (Path candidate : candidates) {
                if (candidate.equals(avatarsDir)) {
                    continue;
                }
                if (Files.isDirectory(candidate) && isValidAvatarDirectory(candidate)) {
                    tryBuildEntry(avatarsDir, candidate, AvatarSourceKind.HOST_LOCAL_FOLDER).ifPresent(found::add);
                } else if (Files.isRegularFile(candidate)
                        && candidate.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")
                        && isValidAvatarArchive(candidate)) {
                    tryBuildEntry(avatarsDir, candidate, AvatarSourceKind.PORTABLE_ARCHIVE).ifPresent(found::add);
                }
            }
        } catch (IOException ignored) {
        }
        found.sort(Comparator.comparing(e -> e.ref().displayLabel().toLowerCase(Locale.ROOT)));
        for (DiscoveredAvatar entry : found) {
            CACHE.put(entry.ref().canonicalKey(), entry);
        }
        return List.copyOf(found);
    }

    public static Optional<DiscoveredAvatar> findByKey(String canonicalKey, Path avatarsDir) {
        if (canonicalKey == null || canonicalKey.isBlank()) {
            return Optional.empty();
        }
        DiscoveredAvatar cached = CACHE.get(canonicalKey);
        if (cached != null && Files.exists(cached.sourcePath())) {
            return Optional.of(cached);
        }
        refresh(avatarsDir);
        return Optional.ofNullable(CACHE.get(canonicalKey));
    }

    public static Optional<AvatarContentHash> computeFreshDigest(AvatarRef ref, Path avatarsDir) {
        Optional<DiscoveredAvatar> entry = findByKey(ref.canonicalKey(), avatarsDir);
        if (entry.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(AvatarContentHasher.hashPath(entry.get().sourcePath()));
        } catch (IOException ignored) {
            return Optional.empty();
        }
    }

    private static boolean isValidAvatarDirectory(Path dir) {
        if (!hasAvatarManifest(dir)) {
            return false;
        }
        try (Stream<Path> walk = Files.walk(dir, 4)) {
            return walk.filter(Files::isRegularFile)
                    .anyMatch(p -> isModelFilename(p.getFileName().toString()));
        } catch (IOException ignored) {
            return false;
        }
    }

    private static boolean isValidAvatarArchive(Path zipPath) {
        try (ZipFile zip = new ZipFile(zipPath.toFile())) {
            boolean hasManifest = false;
            boolean hasModel = false;
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) {
                    continue;
                }
                String lower = entry.getName().toLowerCase(Locale.ROOT);
                String base = lower.contains("/") ? lower.substring(lower.lastIndexOf('/') + 1) : lower;
                if (base.equals("avatar.json") || base.equals("avatar.jsonc")) {
                    hasManifest = true;
                } else if (isModelFilename(base)) {
                    hasModel = true;
                }
                if (hasManifest && hasModel) {
                    return true;
                }
            }
            return false;
        } catch (IOException ignored) {
            return false;
        }
    }

    private static boolean isModelFilename(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".bbmodel") || lower.endsWith(".moon");
    }

    private static boolean hasAvatarManifest(Path dir) {
        return Files.isRegularFile(dir.resolve("avatar.json"))
                || Files.isRegularFile(dir.resolve("avatar.jsonc"));
    }

    private static Optional<DiscoveredAvatar> tryBuildEntry(Path root, Path source, AvatarSourceKind kind) {
        try {
            Path rel = root.relativize(source);
            String key = AvatarContentHasher.normalizeCanonicalKey(kind, rel.toString());
            AvatarContentHash hash = AvatarContentHasher.hashPath(source);
            String rawName = source.getFileName().toString();
            if (rawName.toLowerCase(Locale.ROOT).endsWith(".zip") && rawName.length() > 4) {
                rawName = rawName.substring(0, rawName.length() - 4);
            }
            String label = rawName.trim();
            if (label.isEmpty()) {
                label = "Avatar";
            } else if (label.length() > 64) {
                label = label.substring(0, 64);
            }
            return Optional.of(new DiscoveredAvatar(new AvatarRef(key, kind, hash, label), source));
        } catch (IOException | IllegalArgumentException ignored) {
            return Optional.empty();
        }
    }
}

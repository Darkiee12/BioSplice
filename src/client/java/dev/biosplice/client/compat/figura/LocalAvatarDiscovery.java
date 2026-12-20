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
import java.util.stream.Stream;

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
                if (Files.isDirectory(candidate) && hasAvatarManifest(candidate)) {
                    tryBuildEntry(avatarsDir, candidate, AvatarSourceKind.HOST_LOCAL_FOLDER).ifPresent(found::add);
                } else if (Files.isRegularFile(candidate)
                        && candidate.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip")) {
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

package dev.biosplice.domain.avatar;

import java.util.Objects;
import java.util.regex.Pattern;

public record AvatarRef(
        String canonicalKey,
        AvatarSourceKind sourceKind,
        AvatarContentHash contentHash,
        String displayLabel
) {
    private static final Pattern SAFE_KEY = Pattern.compile("[a-z0-9][a-z0-9._:/-]{0,127}");

    public AvatarRef {
        Objects.requireNonNull(canonicalKey, "canonicalKey");
        Objects.requireNonNull(sourceKind, "sourceKind");
        Objects.requireNonNull(contentHash, "contentHash");
        Objects.requireNonNull(displayLabel, "displayLabel");
        if (!SAFE_KEY.matcher(canonicalKey).matches() || canonicalKey.contains("..")) {
            throw new IllegalArgumentException("Invalid AvatarRef key: " + canonicalKey);
        }
        if (displayLabel.isBlank() || displayLabel.length() > 64) {
            throw new IllegalArgumentException("Invalid displayLabel length");
        }
    }

    public boolean matchesDigest(AvatarContentHash observed) {
        return contentHash.equals(observed);
    }
}

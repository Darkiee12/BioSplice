package dev.biosplice.domain.eggchamber;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

public record TargetMobId(String value) {
    public TargetMobId {
        Objects.requireNonNull(value, "value");
        if (!isValidIdentifier(value)) {
            throw new IllegalArgumentException("Invalid TargetMobId: " + value);
        }
    }

    public static Optional<TargetMobId> parse(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        if (!isValidIdentifier(trimmed)) {
            return Optional.empty();
        }
        return Optional.of(new TargetMobId(trimmed));
    }

    private static boolean isValidIdentifier(String candidate) {
        if (candidate.isBlank()) {
            return false;
        }
        int sep = candidate.indexOf(':');
        return sep > 0 && sep < candidate.length() - 1 && candidate.indexOf(':', sep + 1) < 0;
    }
}

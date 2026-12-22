package dev.biosplice.identity;

import java.util.UUID;
import org.jspecify.annotations.NullMarked;

@NullMarked
public record PlayerDisguiseState(
        UUID playerUuid,
        String displayName,
        String skinUrl,
        boolean slim,
        boolean overrideName
) {
    public boolean hasOverrideName() {
        return overrideName && !displayName.isBlank();
    }
}

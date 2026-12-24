package dev.biosplice.domain.containment;

import java.util.Objects;

public record BlockPosKey(String dimensionId, int x, int y, int z) {
    public BlockPosKey {
        Objects.requireNonNull(dimensionId, "dimensionId");
        if (dimensionId.isBlank()) {
            throw new IllegalArgumentException("dimensionId must not be blank");
        }
    }
}

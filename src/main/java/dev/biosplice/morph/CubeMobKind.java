package dev.biosplice.morph;

import java.util.Locale;
import java.util.Optional;
import org.jspecify.annotations.NullMarked;

@NullMarked
public enum CubeMobKind {
    SLIME("slime", 0x885EE85B, 0xFF3E9C35, 0xFF14532D),
    MAGMA_CUBE("magma_cube", 0xCC29140E, 0xFFF97316, 0xFFFACC15),
    SULFUR_CUBE("sulfur_cube", 0xAAD4B832, 0xFFEAB308, 0xFF422006);

    private final String mobPath;
    private final int outerColor;
    private final int coreColor;
    private final int eyeColor;

    CubeMobKind(String mobPath, int outerColor, int coreColor, int eyeColor) {
        this.mobPath = mobPath;
        this.outerColor = outerColor;
        this.coreColor = coreColor;
        this.eyeColor = eyeColor;
    }

    public String mobPath() {
        return mobPath;
    }

    public int outerColor() {
        return outerColor;
    }

    public int coreColor() {
        return coreColor;
    }

    public int eyeColor() {
        return eyeColor;
    }

    public static Optional<CubeMobKind> fromMobPath(String mobPath) {
        if (mobPath.isBlank()) {
            return Optional.empty();
        }
        String normalized = mobPath.toLowerCase(Locale.ROOT);
        for (CubeMobKind kind : values()) {
            if (kind.mobPath.equals(normalized)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }

    public static boolean isCubeMob(String mobPath) {
        return fromMobPath(mobPath).isPresent();
    }
}

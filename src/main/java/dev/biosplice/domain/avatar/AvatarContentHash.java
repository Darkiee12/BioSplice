package dev.biosplice.domain.avatar;

import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;

public final class AvatarContentHash {
    public static final int SHA256_BYTES = 32;
    private static final HexFormat HEX = HexFormat.of();
    private final byte[] digest;

    public AvatarContentHash(byte[] digest) {
        Objects.requireNonNull(digest, "digest");
        if (digest.length != SHA256_BYTES) {
            throw new IllegalArgumentException("Expected 32-byte SHA-256 digest");
        }
        this.digest = digest.clone();
    }

    public static AvatarContentHash parseHex(String hex) {
        Objects.requireNonNull(hex, "hex");
        if (hex.length() != SHA256_BYTES * 2) {
            throw new IllegalArgumentException("Expected 64 hex characters");
        }
        return new AvatarContentHash(HEX.parseHex(hex));
    }

    public byte[] bytes() {
        return digest.clone();
    }

    public String toHex() {
        return HEX.formatHex(digest);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof AvatarContentHash that
                && Arrays.equals(this.digest, that.digest);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(digest);
    }

    @Override
    public String toString() {
        return toHex();
    }
}

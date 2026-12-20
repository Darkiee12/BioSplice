package dev.biosplice.type;

import com.mojang.serialization.Codec;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringUtil;
import net.minecraft.world.inventory.AnvilMenu;

public sealed interface SubjectName permits SubjectName.Default, SubjectName.Custom {
    int MAX_LENGTH = AnvilMenu.MAX_NAME_LENGTH;
    Default DEFAULT = new Default();

    Codec<SubjectName> CODEC = Codec.STRING.xmap(SubjectName::sanitize, SubjectName::wireValue);

    StreamCodec<FriendlyByteBuf, SubjectName> STREAM_CODEC = StreamCodec.of(
            (buf, val) -> buf.writeUtf(val != null ? val.wireValue() : "", MAX_LENGTH),
            buf -> sanitize(buf.readUtf(MAX_LENGTH))
    );

    record Default() implements SubjectName {}

    record Custom(String value) implements SubjectName {
        public Custom {
            if (value == null) {
                throw new IllegalArgumentException("SubjectName.Custom value cannot be null");
            }
            String filtered = StringUtil.filterText(value);
            if (!filtered.equals(value)) {
                throw new IllegalArgumentException("SubjectName.Custom contains disallowed characters");
            }
            if (filtered.length() > MAX_LENGTH) {
                throw new IllegalArgumentException("SubjectName.Custom exceeds max length " + MAX_LENGTH);
            }
            String trimmed = filtered.trim();
            if (trimmed.isEmpty()) {
                throw new IllegalArgumentException("SubjectName.Custom value cannot be blank");
            }
            value = trimmed;
        }
    }

    sealed interface ParseResult permits ParseResult.Valid, ParseResult.TooLong, ParseResult.InvalidCharacters {
        record Valid(SubjectName name) implements ParseResult {}
        record TooLong(int actualLength, int maxLength) implements ParseResult {}
        record InvalidCharacters(SubjectName sanitized) implements ParseResult {}

        default boolean isValid() {
            return this instanceof Valid;
        }
    }

    static ParseResult parse(String raw) {
        if (raw == null) {
            return new ParseResult.Valid(DEFAULT);
        }
        String filtered = StringUtil.filterText(raw);
        boolean hadDisallowed = !filtered.equals(raw);
        if (filtered.length() > MAX_LENGTH) {
            return new ParseResult.TooLong(filtered.length(), MAX_LENGTH);
        }
        String trimmed = filtered.trim();
        SubjectName resolved = trimmed.isEmpty() ? DEFAULT : new Custom(trimmed);
        if (hadDisallowed) {
            return new ParseResult.InvalidCharacters(resolved);
        }
        return new ParseResult.Valid(resolved);
    }

    static SubjectName sanitize(String raw) {
        if (raw == null) {
            return DEFAULT;
        }
        String filtered = StringUtil.filterText(raw).trim();
        if (filtered.isEmpty()) {
            return DEFAULT;
        }
        if (filtered.length() > MAX_LENGTH) {
            filtered = filtered.substring(0, MAX_LENGTH).trim();
            if (filtered.isEmpty()) {
                return DEFAULT;
            }
        }
        return new Custom(filtered);
    }

    static boolean isAllowedInput(String candidate) {
        if (candidate == null) {
            return true;
        }
        return candidate.length() <= MAX_LENGTH && StringUtil.filterText(candidate).equals(candidate);
    }

    static String filterPreservingSpaces(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String filtered = StringUtil.filterText(raw);
        return filtered.length() > MAX_LENGTH ? filtered.substring(0, MAX_LENGTH) : filtered;
    }

    default String wireValue() {
        return switch (this) {
            case Default d -> "";
            case Custom c -> c.value();
        };
    }

    default boolean isCustom() {
        return this instanceof Custom;
    }

    default String resolveDisplayName(String fallbackMobName) {
        return switch (this) {
            case Default d -> fallbackMobName == null ? "" : fallbackMobName;
            case Custom c -> c.value();
        };
    }
}

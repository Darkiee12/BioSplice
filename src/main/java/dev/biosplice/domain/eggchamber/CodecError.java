package dev.biosplice.domain.eggchamber;

import java.util.Objects;

public sealed interface CodecError permits
        CodecError.UnknownStateId,
        CodecError.UnknownSubPhaseId,
        CodecError.InvalidFieldRange,
        CodecError.MissingRequiredField,
        CodecError.InvalidIdentifier,
        CodecError.InvalidUuid,
        CodecError.TruncatedBuffer {

    record UnknownStateId(int id) implements CodecError {}

    record UnknownSubPhaseId(int id) implements CodecError {}

    record InvalidFieldRange(String field, String detail) implements CodecError {
        public InvalidFieldRange {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(detail, "detail");
        }
    }

    record MissingRequiredField(String field) implements CodecError {
        public MissingRequiredField {
            Objects.requireNonNull(field, "field");
        }
    }

    record InvalidIdentifier(String field, String raw) implements CodecError {
        public InvalidIdentifier {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(raw, "raw");
        }
    }

    record InvalidUuid(String raw) implements CodecError {
        public InvalidUuid {
            Objects.requireNonNull(raw, "raw");
        }
    }

    record TruncatedBuffer(int remainingBytes) implements CodecError {}
}

package dev.biosplice.domain.target;

import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.domain.avatar.ScaleRatio;

import java.util.Objects;

public sealed interface MorphTarget permits MorphTarget.MobSpecies, MorphTarget.CustomAvatar {
    ScaleRatio requestedScale();

    record MobTypeId(String namespace, String path) {
        public MobTypeId {
            Objects.requireNonNull(namespace, "namespace");
            Objects.requireNonNull(path, "path");
            if (namespace.isBlank() || path.isBlank()) {
                throw new IllegalArgumentException("MobTypeId components cannot be blank");
            }
        }

        public String asResourceKey() {
            return namespace + ":" + path;
        }
    }

    enum AvatarPresentationPolicy {
        STRICT_HASH_MATCH,
        ALLOW_KEY_FALLBACK_WITH_WARNING
    }

    record MobSpecies(
            MobTypeId mobTypeId,
            ScaleRatio requestedScale
    ) implements MorphTarget {
        public MobSpecies {
            Objects.requireNonNull(mobTypeId, "mobTypeId");
            Objects.requireNonNull(requestedScale, "requestedScale");
        }
    }

    record CustomAvatar(
            AvatarRef avatarRef,
            ScaleRatio requestedScale,
            AvatarPresentationPolicy presentationPolicy
    ) implements MorphTarget {
        public CustomAvatar {
            Objects.requireNonNull(avatarRef, "avatarRef");
            Objects.requireNonNull(requestedScale, "requestedScale");
            Objects.requireNonNull(presentationPolicy, "presentationPolicy");
        }
    }
}

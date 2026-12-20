package dev.biosplice.dna;

import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.domain.avatar.ScaleRatio;
import dev.biosplice.domain.target.MorphTarget;

import java.util.Objects;

public record AvatarTarget(
        AvatarRef ref,
        ScaleRatio requestedScale,
        MorphTarget.AvatarPresentationPolicy presentationPolicy
) {
    public AvatarTarget {
        Objects.requireNonNull(ref, "ref");
        requestedScale = requestedScale == null ? ScaleRatio.IDENTITY : requestedScale;
        presentationPolicy = presentationPolicy == null
                ? MorphTarget.AvatarPresentationPolicy.STRICT_HASH_MATCH
                : presentationPolicy;
    }

    public static AvatarTarget of(AvatarRef ref) {
        return new AvatarTarget(ref, ScaleRatio.IDENTITY, MorphTarget.AvatarPresentationPolicy.STRICT_HASH_MATCH);
    }

    public MorphTarget.CustomAvatar toMorphTarget() {
        return new MorphTarget.CustomAvatar(ref, requestedScale, presentationPolicy);
    }
}

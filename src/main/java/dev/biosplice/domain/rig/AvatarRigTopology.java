package dev.biosplice.domain.rig;

import dev.biosplice.domain.avatar.AvatarContentHash;
import dev.biosplice.domain.avatar.PartRegionMask;

import java.util.Objects;

public sealed interface AvatarRigTopology permits
        AvatarRigTopology.VanillaMimicRig,
        AvatarRigTopology.PartialMimicRig,
        AvatarRigTopology.CustomLuaRootRig,
        AvatarRigTopology.UnavailableAvatar {

    enum AvatarFailureReason {
        MOD_NOT_INSTALLED,
        AVATAR_NOT_FOUND,
        DIGEST_MISMATCH,
        SCRIPT_LOAD_ERROR,
        PARSE_ERROR,
        DISPOSED_MID_MORPH
    }

    record VanillaMimicRig(
            AvatarContentHash digest,
            PartRegionMask mimicRegions,
            int extraSpecialPartCount
    ) implements AvatarRigTopology {
        public VanillaMimicRig {
            Objects.requireNonNull(digest, "digest");
            Objects.requireNonNull(mimicRegions, "mimicRegions");
            if (!mimicRegions.isFullCore()) {
                throw new IllegalArgumentException("VanillaMimicRig requires all 6 core regions");
            }
            if (extraSpecialPartCount < 0) {
                throw new IllegalArgumentException("Negative extraSpecialPartCount");
            }
        }
    }

    record PartialMimicRig(
            AvatarContentHash digest,
            PartRegionMask mappedRegions,
            PartRegionMask unmappedCoreRegions,
            boolean hasLuaScripts
    ) implements AvatarRigTopology {
        public PartialMimicRig {
            Objects.requireNonNull(digest, "digest");
            Objects.requireNonNull(mappedRegions, "mappedRegions");
            Objects.requireNonNull(unmappedCoreRegions, "unmappedCoreRegions");
            if (mappedRegions.isEmpty()) {
                throw new IllegalArgumentException("PartialMimicRig requires at least one mapped core region");
            }
            if (mappedRegions.isFullCore()) {
                throw new IllegalArgumentException("Use VanillaMimicRig when all core regions map");
            }
            if (!mappedRegions.union(unmappedCoreRegions).isFullCore()
                    || !mappedRegions.subtract(unmappedCoreRegions).equals(mappedRegions)) {
                throw new IllegalArgumentException("mappedRegions and unmappedCoreRegions must partition ALL_CORE");
            }
        }
    }

    record CustomLuaRootRig(
            AvatarContentHash digest,
            int nonStandardRootCount,
            boolean hasLuaScripts,
            boolean declaresHudOrWorldParts
    ) implements AvatarRigTopology {
        public CustomLuaRootRig {
            Objects.requireNonNull(digest, "digest");
            if (nonStandardRootCount <= 0) {
                throw new IllegalArgumentException("CustomLuaRootRig requires at least one non-standard root");
            }
        }
    }

    record UnavailableAvatar(
            AvatarFailureReason reason,
            String diagnosticCode
    ) implements AvatarRigTopology {
        public UnavailableAvatar {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(diagnosticCode, "diagnosticCode");
            if (diagnosticCode.isBlank()) {
                throw new IllegalArgumentException("diagnosticCode cannot be blank");
            }
        }
    }
}

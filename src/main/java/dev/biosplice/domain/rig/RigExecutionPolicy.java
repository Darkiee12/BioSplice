package dev.biosplice.domain.rig;

import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.domain.avatar.PartRegionMask;

import java.util.List;
import java.util.Objects;

public record RigExecutionPolicy(
        List<AvatarStageKind> stagePlan,
        RenderHandoffMode handoffMode,
        PartRegionMask vanillaMaskAllowedToHideDuringMorph
) {
    public enum RenderHandoffMode {
        PER_REGION_MIMIC_SWAP,
        HYBRID_MAPPED_THEN_ATOMIC_CORE,
        ATOMIC_WHOLE_BODY_DISSOLVE,
        VANILLA_ONLY_FALLBACK
    }

    public enum AvatarStageKind {
        MAPPED_LIMB_SWAP,
        UNMAPPED_CORE_MERGE,
        CORE_CONVERGENCE,
        SHELL_DISSOLVE,
        SCALE_ADJUST,
        COMPLETE,
        ROLLBACK_IMMEDIATE
    }

    public RigExecutionPolicy {
        stagePlan = List.copyOf(Objects.requireNonNull(stagePlan, "stagePlan"));
        Objects.requireNonNull(handoffMode, "handoffMode");
        Objects.requireNonNull(vanillaMaskAllowedToHideDuringMorph, "vanillaMaskAllowedToHideDuringMorph");
    }

    public static RigExecutionPolicy forTopology(AvatarRigTopology topology) {
        Objects.requireNonNull(topology, "topology");
        return switch (topology) {
            case AvatarRigTopology.VanillaMimicRig r -> new RigExecutionPolicy(
                    List.of(
                            AvatarStageKind.MAPPED_LIMB_SWAP,
                            AvatarStageKind.SCALE_ADJUST,
                            AvatarStageKind.COMPLETE
                    ),
                    RenderHandoffMode.PER_REGION_MIMIC_SWAP,
                    r.mimicRegions()
            );
            case AvatarRigTopology.PartialMimicRig r -> new RigExecutionPolicy(
                    List.of(
                            AvatarStageKind.MAPPED_LIMB_SWAP,
                            AvatarStageKind.UNMAPPED_CORE_MERGE,
                            AvatarStageKind.SCALE_ADJUST,
                            AvatarStageKind.COMPLETE
                    ),
                    RenderHandoffMode.HYBRID_MAPPED_THEN_ATOMIC_CORE,
                    r.mappedRegions()
            );
            case AvatarRigTopology.CustomLuaRootRig ignored -> new RigExecutionPolicy(
                    List.of(
                            AvatarStageKind.CORE_CONVERGENCE,
                            AvatarStageKind.SHELL_DISSOLVE,
                            AvatarStageKind.SCALE_ADJUST,
                            AvatarStageKind.COMPLETE
                    ),
                    RenderHandoffMode.ATOMIC_WHOLE_BODY_DISSOLVE,
                    PartRegionMask.EMPTY
            );
            case AvatarRigTopology.UnavailableAvatar ignored -> new RigExecutionPolicy(
                    List.of(AvatarStageKind.ROLLBACK_IMMEDIATE),
                    RenderHandoffMode.VANILLA_ONLY_FALLBACK,
                    PartRegionMask.EMPTY
            );
        };
    }

    public boolean canHideVanillaRegionDuringPartialMorph(BodyRegion region) {
        return vanillaMaskAllowedToHideDuringMorph.contains(region);
    }
}

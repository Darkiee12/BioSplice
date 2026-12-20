package dev.biosplice.morph;

import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.domain.avatar.AvatarContentHash;
import dev.biosplice.domain.avatar.BodyRegion;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.domain.rig.AvatarRigTopology;
import dev.biosplice.domain.rig.RigExecutionPolicy;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MorphNetworkSyncMaskTest {
    private static AvatarContentHash sampleHash() {
        byte[] bytes = new byte[AvatarContentHash.SHA256_BYTES];
        bytes[0] = 0x55;
        return new AvatarContentHash(bytes);
    }

    private static TransformProgressEngine progressAtStage(TransformStage targetStage) {
        TransformProgressEngine engine = new TransformProgressEngine(SpeciesFeatureProfile.forSpecies("human"));
        BioSpliceConfig cfg = BioSpliceConfig.get();
        for (int i = 0; i < 4000 && engine.stage() != targetStage; i++) {
            engine.tick(cfg);
        }
        return engine;
    }

    @Test
    void atomicWholeBodyDissolveHidesNothingUntilShellDissolve() {
        RigExecutionPolicy policy = RigExecutionPolicy.forTopology(
                new AvatarRigTopology.CustomLuaRootRig(sampleHash(), 2, true, false)
        );
        TransformProgressEngine mid = progressAtStage(TransformStage.TORSO);
        RigExecutionPolicy.AvatarStageKind midKind = MorphNetworkSync.resolveAvatarStageKind(MorphPhase.PARTIAL_MORPH, mid, policy);
        assertEquals(RigExecutionPolicy.AvatarStageKind.CORE_CONVERGENCE, midKind);
        assertEquals(PartRegionMask.EMPTY, MorphNetworkSync.computeHiddenVanillaMask(mid, policy, midKind));

        TransformProgressEngine fin = progressAtStage(TransformStage.FINALIZE);
        RigExecutionPolicy.AvatarStageKind finKind = MorphNetworkSync.resolveAvatarStageKind(MorphPhase.STABILIZING, fin, policy);
        assertEquals(RigExecutionPolicy.AvatarStageKind.SHELL_DISSOLVE, finKind);
        assertEquals(PartRegionMask.ALL_CORE, MorphNetworkSync.computeHiddenVanillaMask(fin, policy, finKind));
    }

    @Test
    void hybridPolicyOnlyHidesMappedRegionsBeforeUnmappedCoreMerge() {
        PartRegionMask mapped = PartRegionMask.of(BodyRegion.HEAD, BodyRegion.TORSO);
        PartRegionMask unmapped = PartRegionMask.ALL_CORE.subtract(mapped);
        RigExecutionPolicy policy = RigExecutionPolicy.forTopology(
                new AvatarRigTopology.PartialMimicRig(sampleHash(), mapped, unmapped, true)
        );
        TransformProgressEngine headStage = progressAtStage(TransformStage.HEAD);
        RigExecutionPolicy.AvatarStageKind kind = MorphNetworkSync.resolveAvatarStageKind(MorphPhase.NEURAL_LOCK, headStage, policy);
        assertEquals(RigExecutionPolicy.AvatarStageKind.MAPPED_LIMB_SWAP, kind);

        PartRegionMask mask = MorphNetworkSync.computeHiddenVanillaMask(headStage, policy, kind);
        assertTrue(mask.contains(BodyRegion.TORSO));
        assertFalse(mask.contains(BodyRegion.LEFT_ARM));
        assertFalse(mask.contains(BodyRegion.LEFT_LEG));

        TransformProgressEngine fin = progressAtStage(TransformStage.FINALIZE);
        RigExecutionPolicy.AvatarStageKind finKind = MorphNetworkSync.resolveAvatarStageKind(MorphPhase.STABILIZING, fin, policy);
        assertEquals(RigExecutionPolicy.AvatarStageKind.UNMAPPED_CORE_MERGE, finKind);
        assertEquals(PartRegionMask.ALL_CORE, MorphNetworkSync.computeHiddenVanillaMask(fin, policy, finKind));
    }

    @Test
    void perRegionMimicRevealsProgressivelyAndCompletesAllCore() {
        RigExecutionPolicy policy = RigExecutionPolicy.forTopology(
                new AvatarRigTopology.VanillaMimicRig(sampleHash(), PartRegionMask.ALL_CORE, 0)
        );
        TransformProgressEngine scaleStage = progressAtStage(TransformStage.SCALE);
        assertEquals(
                RigExecutionPolicy.AvatarStageKind.SCALE_ADJUST,
                MorphNetworkSync.resolveAvatarStageKind(MorphPhase.LOCKING, scaleStage, policy)
        );
        assertEquals(
                PartRegionMask.EMPTY,
                MorphNetworkSync.computeHiddenVanillaMask(scaleStage, policy, RigExecutionPolicy.AvatarStageKind.SCALE_ADJUST)
        );

        TransformProgressEngine done = new TransformProgressEngine(SpeciesFeatureProfile.forSpecies("human"));
        done.completeImmediately();
        assertEquals(
                RigExecutionPolicy.AvatarStageKind.COMPLETE,
                MorphNetworkSync.resolveAvatarStageKind(MorphPhase.MORPHED, done, policy)
        );
        assertEquals(
                PartRegionMask.ALL_CORE,
                MorphNetworkSync.computeHiddenVanillaMask(done, policy, RigExecutionPolicy.AvatarStageKind.COMPLETE)
        );
    }
}

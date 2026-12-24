package dev.biosplice;

import dev.biosplice.domain.trait.BuiltInTraits;
import dev.biosplice.domain.trait.PendingSpliceOperation;
import dev.biosplice.domain.trait.PlayerTraitProfile;
import dev.biosplice.domain.trait.SpinePosture;
import dev.biosplice.domain.trait.SplicePhase;
import dev.biosplice.domain.trait.TraitBayValidator;
import dev.biosplice.domain.trait.TraitRegistry;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TraitSpliceDomainTest {

    @Test
    void splicePhaseTransitionsAndSingleAtomicCommitAtTick170() {
        assertEquals(SplicePhase.SEALING, SplicePhase.phaseForElapsedTick(0));
        assertEquals(SplicePhase.SEALING, SplicePhase.phaseForElapsedTick(29));
        assertEquals(SplicePhase.CALIBRATING, SplicePhase.phaseForElapsedTick(30));
        assertEquals(SplicePhase.INFUSING, SplicePhase.phaseForElapsedTick(70));
        assertEquals(SplicePhase.SCULPTING, SplicePhase.phaseForElapsedTick(130));
        assertEquals(SplicePhase.STABILIZING, SplicePhase.phaseForElapsedTick(170));
        assertEquals(SplicePhase.COMPLETE, SplicePhase.phaseForElapsedTick(190));
        assertEquals(SplicePhase.IDLE, SplicePhase.phaseForElapsedTick(200));

        int commitCount = 0;
        for (int t = 0; t <= SplicePhase.TOTAL_TICKS; t++) {
            if (SplicePhase.shouldCommitAtTick(t)) {
                commitCount++;
                assertEquals(170, t);
            }
        }
        assertEquals(1, commitCount);
    }

    @Test
    void batNightVisionSpineSwapAndRemovalRespectNonRemovableSpine() {
        TraitRegistry registry = TraitRegistry.instance();

        PlayerTraitProfile.ValidationResult batResult =
                new PendingSpliceOperation.TrainTrait(BuiltInTraits.PERM_NIGHT_VISION).applyTo(PlayerTraitProfile.EMPTY, registry);
        PlayerTraitProfile.ValidationResult.Valid batValid =
                assertInstanceOf(PlayerTraitProfile.ValidationResult.Valid.class, batResult);
        assertTrue(batValid.profile().hasTrait(BuiltInTraits.PERM_NIGHT_VISION));

        PlayerTraitProfile.ValidationResult horizResult =
                new PendingSpliceOperation.TrainTrait(BuiltInTraits.HORIZONTAL_SPINE).applyTo(batValid.profile(), registry);
        PlayerTraitProfile.ValidationResult.Valid horizontal =
                assertInstanceOf(PlayerTraitProfile.ValidationResult.Valid.class, horizResult);
        assertEquals(SpinePosture.HORIZONTAL, horizontal.profile().sculpt().posture());
        assertTrue(horizontal.profile().hasTrait(BuiltInTraits.HORIZONTAL_SPINE));
        assertFalse(horizontal.profile().hasTrait(BuiltInTraits.UPRIGHT_SPINE));

        PlayerTraitProfile.ValidationResult removeSpineDenied =
                new PendingSpliceOperation.RemoveTrait(BuiltInTraits.HORIZONTAL_SPINE).applyTo(horizontal.profile(), registry);
        assertInstanceOf(PlayerTraitProfile.ValidationResult.Invalid.class, removeSpineDenied);

        PlayerTraitProfile.ValidationResult removeVision =
                new PendingSpliceOperation.RemoveTrait(BuiltInTraits.PERM_NIGHT_VISION).applyTo(horizontal.profile(), registry);
        PlayerTraitProfile.ValidationResult.Valid removedValid =
                assertInstanceOf(PlayerTraitProfile.ValidationResult.Valid.class, removeVision);
        assertFalse(removedValid.profile().hasTrait(BuiltInTraits.PERM_NIGHT_VISION));
        assertTrue(removedValid.profile().hasTrait(BuiltInTraits.HORIZONTAL_SPINE));

        PlayerTraitProfile.ValidationResult purged =
                PendingSpliceOperation.PurgeAllTraits.INSTANCE.applyTo(removedValid.profile(), registry);
        PlayerTraitProfile.ValidationResult.Valid empty =
                assertInstanceOf(PlayerTraitProfile.ValidationResult.Valid.class, purged);
        assertTrue(empty.profile().hasTrait(BuiltInTraits.UPRIGHT_SPINE));
    }

    @Test
    void traitBayValidatorChecksModularRequirements() {
        TraitBayValidator.Verdict valid = TraitBayValidator.validate(
                new TraitBayValidator.ChamberSummary(27, 2, 4, 1, true, true)
        );
        assertInstanceOf(TraitBayValidator.Verdict.Valid.class, valid);

        TraitBayValidator.Verdict noPump = TraitBayValidator.validate(
                new TraitBayValidator.ChamberSummary(27, 2, 4, 1, false, true)
        );
        assertInstanceOf(TraitBayValidator.Verdict.Invalid.class, noPump);

        TraitBayValidator.Verdict fewArms = TraitBayValidator.validate(
                new TraitBayValidator.ChamberSummary(27, 2, 3, 1, true, true)
        );
        assertInstanceOf(TraitBayValidator.Verdict.Invalid.class, fewArms);
    }
}

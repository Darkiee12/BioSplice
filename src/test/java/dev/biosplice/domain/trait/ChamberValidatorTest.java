package dev.biosplice.domain.trait;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class ChamberValidatorTest {
    @Test
    void rejectsOutOfRangeWrongPhaseAndSubjectMismatch() {
        UUID subjA = UUID.randomUUID();
        UUID subjB = UUID.randomUUID();
        TraitRegistry reg = TraitRegistry.instance();

        assertInstanceOf(ChamberValidator.ValidationOutcome.Denied.class,
                ChamberValidator.validateStartAnalyze(100.0, true, TraitChamberState.Idle.INSTANCE, Optional.of(subjA)));

        TraitChamberState.AnalyzedReady ready = new TraitChamberState.AnalyzedReady(subjA, "Alex", 0, 0);
        assertInstanceOf(ChamberValidator.ValidationOutcome.Denied.class,
                ChamberValidator.validateStartTrain(
                        4.0, true, ready, subjA, Optional.of(subjB),
                        BuiltInTraits.PERM_SPEED, List.of(BuiltInTraits.PERM_SPEED),
                        Set.of(BuiltInTraits.UPRIGHT_SPINE), List.of(), reg
                ));
    }

    @Test
    void requiresExactConfirmedConflictSetAndVialMembership() {
        UUID subj = UUID.randomUUID();
        TraitRegistry reg = TraitRegistry.instance();
        TraitChamberState.AnalyzedReady ready = new TraitChamberState.AnalyzedReady(subj, "Alex", 0, 0);

        assertInstanceOf(ChamberValidator.ValidationOutcome.Denied.class,
                ChamberValidator.validateStartTrain(
                        4.0, true, ready, subj, Optional.of(subj),
                        BuiltInTraits.SPIDER_VISION, List.of(BuiltInTraits.PERM_SPEED),
                        Set.of(BuiltInTraits.UPRIGHT_SPINE), List.of(), reg
                ));

        assertInstanceOf(ChamberValidator.ValidationOutcome.Denied.class,
                ChamberValidator.validateStartTrain(
                        4.0, true, ready, subj, Optional.of(subj),
                        BuiltInTraits.SPIDER_VISION, List.of(BuiltInTraits.SPIDER_VISION),
                        Set.of(BuiltInTraits.UPRIGHT_SPINE, BuiltInTraits.CREEPER_VISION),
                        List.of(), reg
                ));

        assertInstanceOf(ChamberValidator.ValidationOutcome.Allowed.class,
                ChamberValidator.validateStartTrain(
                        4.0, true, ready, subj, Optional.of(subj),
                        BuiltInTraits.SPIDER_VISION, List.of(BuiltInTraits.SPIDER_VISION),
                        Set.of(BuiltInTraits.UPRIGHT_SPINE, BuiltInTraits.CREEPER_VISION),
                        List.of(BuiltInTraits.CREEPER_VISION), reg
                ));
    }

    @Test
    void rejectsNonRemovableTraitRemovalAndSelfAbort() {
        UUID subj = UUID.randomUUID();
        UUID op = UUID.randomUUID();
        TraitRegistry reg = TraitRegistry.instance();
        TraitChamberState.AnalyzedReady ready = new TraitChamberState.AnalyzedReady(subj, "Alex", 0, 0);

        assertInstanceOf(ChamberValidator.ValidationOutcome.Denied.class,
                ChamberValidator.validateRemoveTrait(
                        4.0, ready, subj, Optional.of(subj),
                        BuiltInTraits.UPRIGHT_SPINE, Set.of(BuiltInTraits.UPRIGHT_SPINE), true, reg
                ));
        assertInstanceOf(ChamberValidator.ValidationOutcome.Denied.class,
                ChamberValidator.validateRemoveTrait(
                        4.0, ready, subj, Optional.of(subj),
                        BuiltInTraits.PERM_SPEED, Set.of(BuiltInTraits.PERM_SPEED), false, reg
                ));
        assertInstanceOf(ChamberValidator.ValidationOutcome.Allowed.class,
                ChamberValidator.validateRemoveTrait(
                        4.0, ready, subj, Optional.of(subj),
                        BuiltInTraits.PERM_SPEED, Set.of(BuiltInTraits.PERM_SPEED), true, reg
                ));

        TraitChamberState.Analyzing analyzing = new TraitChamberState.Analyzing(subj, "Alex", 20, 120);
        assertInstanceOf(ChamberValidator.ValidationOutcome.Denied.class,
                ChamberValidator.validateAbort(4.0, analyzing, subj, false));
        assertInstanceOf(ChamberValidator.ValidationOutcome.Allowed.class,
                ChamberValidator.validateAbort(4.0, analyzing, op, false));
    }
}

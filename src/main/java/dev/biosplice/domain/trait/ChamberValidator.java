package dev.biosplice.domain.trait;

import net.minecraft.resources.Identifier;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class ChamberValidator {
    public static final double MAX_INTERACTION_DIST_SQR = 64.0;

    public sealed interface ValidationOutcome permits ValidationOutcome.Allowed, ValidationOutcome.Denied {
        enum Allowed implements ValidationOutcome { INSTANCE }
        record Denied(String reason) implements ValidationOutcome {}
    }

    private ChamberValidator() {}

    public static ValidationOutcome validateStartAnalyze(
            double actorDistSqr,
            boolean chamberValid,
            TraitChamberState state,
            Optional<UUID> detectedSubjectUuid
    ) {
        if (actorDistSqr > MAX_INTERACTION_DIST_SQR) {
            return new ValidationOutcome.Denied("Operator out of range.");
        }
        if (!chamberValid) {
            return new ValidationOutcome.Denied("Chamber structure is incomplete.");
        }
        if (state.phase() != TraitChamberState.Phase.IDLE && state.phase() != TraitChamberState.Phase.ANALYZED_READY) {
            return new ValidationOutcome.Denied("Chamber is currently busy.");
        }
        if (detectedSubjectUuid.isEmpty()) {
            return new ValidationOutcome.Denied("Exactly one subject must stand inside the chamber.");
        }
        return ValidationOutcome.Allowed.INSTANCE;
    }

    public static ValidationOutcome validateStartTrain(
            double actorDistSqr,
            boolean chamberValid,
            TraitChamberState state,
            UUID requestedSubjectUuid,
            Optional<UUID> presentSubjectUuid,
            Identifier requestedTraitId,
            List<Identifier> vialTraits,
            Set<Identifier> subjectCurrentTraits,
            List<Identifier> confirmedReplaceIds,
            TraitRegistryView registry
    ) {
        Map<Identifier, TraitLevel> levels = new LinkedHashMap<>(subjectCurrentTraits.size());
        for (Identifier tid : subjectCurrentTraits) {
            levels.put(tid, TraitLevel.ONE);
        }
        return validateStartTrain(
                actorDistSqr, chamberValid, state, requestedSubjectUuid, presentSubjectUuid,
                requestedTraitId, vialTraits, levels, confirmedReplaceIds, registry
        );
    }

    public static ValidationOutcome validateStartTrain(
            double actorDistSqr,
            boolean chamberValid,
            TraitChamberState state,
            UUID requestedSubjectUuid,
            Optional<UUID> presentSubjectUuid,
            Identifier requestedTraitId,
            List<Identifier> vialTraits,
            Map<Identifier, TraitLevel> subjectTraitLevels,
            List<Identifier> confirmedReplaceIds,
            TraitRegistryView registry
    ) {
        if (actorDistSqr > MAX_INTERACTION_DIST_SQR) {
            return new ValidationOutcome.Denied("Operator out of range.");
        }
        if (!chamberValid) {
            return new ValidationOutcome.Denied("Chamber structure is incomplete.");
        }
        if (!(state instanceof TraitChamberState.AnalyzedReady ready)) {
            return new ValidationOutcome.Denied("Subject must be analyzed before training.");
        }
        if (!ready.subjectUuid().equals(requestedSubjectUuid)
                || presentSubjectUuid.isEmpty()
                || !presentSubjectUuid.get().equals(requestedSubjectUuid)) {
            return new ValidationOutcome.Denied("Analyzed subject is no longer in the chamber.");
        }
        if (vialTraits.isEmpty()) {
            return new ValidationOutcome.Denied("Insert a valid mob DNA vial first.");
        }
        if (!vialTraits.contains(requestedTraitId)) {
            return new ValidationOutcome.Denied("Selected trait is not provided by the inserted vial.");
        }
        Optional<TraitDefinition> defOpt = registry.getTrait(requestedTraitId);
        if (defOpt.isEmpty()) {
            return new ValidationOutcome.Denied("Unknown trait definition.");
        }
        TraitLevel existingLevel = subjectTraitLevels.get(requestedTraitId);
        if (existingLevel != null && !defOpt.get().levelCap().canUpgradeFrom(existingLevel)) {
            return new ValidationOutcome.Denied("Subject already owns this trait at maximum level.");
        }
        List<Identifier> actualConflicts = existingLevel != null
                ? List.of()
                : TraitConflictEngine.conflictsFor(requestedTraitId, subjectTraitLevels.keySet(), registry);
        Set<Identifier> expectedSet = new HashSet<>(actualConflicts);
        Set<Identifier> confirmedSet = new HashSet<>(confirmedReplaceIds);
        if (!expectedSet.equals(confirmedSet)) {
            return new ValidationOutcome.Denied("Conflict replacement confirmation mismatch.");
        }
        return ValidationOutcome.Allowed.INSTANCE;
    }

    public static ValidationOutcome validateRemoveTrait(
            double actorDistSqr,
            TraitChamberState state,
            UUID requestedSubjectUuid,
            Optional<UUID> presentSubjectUuid,
            Identifier traitId,
            Set<Identifier> subjectCurrentTraits,
            boolean hasMilkBucket,
            TraitRegistryView registry
    ) {
        if (actorDistSqr > MAX_INTERACTION_DIST_SQR) {
            return new ValidationOutcome.Denied("Operator out of range.");
        }
        if (!(state instanceof TraitChamberState.AnalyzedReady ready)) {
            return new ValidationOutcome.Denied("Analyze the subject before removing traits.");
        }
        if (!ready.subjectUuid().equals(requestedSubjectUuid)
                || presentSubjectUuid.isEmpty()
                || !presentSubjectUuid.get().equals(requestedSubjectUuid)) {
            return new ValidationOutcome.Denied("Analyzed subject is no longer in the chamber.");
        }
        if (!subjectCurrentTraits.contains(traitId)) {
            return new ValidationOutcome.Denied("Subject does not possess that trait.");
        }
        if (!TraitConflictEngine.canRemove(traitId, registry)) {
            return new ValidationOutcome.Denied("Essential structural traits cannot be removed; swap via vial instead.");
        }
        if (!hasMilkBucket) {
            return new ValidationOutcome.Denied("Insert a Milk Bucket to purge a trait.");
        }
        return ValidationOutcome.Allowed.INSTANCE;
    }

    public static ValidationOutcome validateAbort(
            double actorDistSqr,
            TraitChamberState state,
            UUID actorUuid,
            boolean actorIsOperatorPermission
    ) {
        if (actorDistSqr > MAX_INTERACTION_DIST_SQR) {
            return new ValidationOutcome.Denied("Operator out of range.");
        }
        if (state.phase() == TraitChamberState.Phase.IDLE) {
            return new ValidationOutcome.Denied("Chamber is already idle.");
        }
        if (state instanceof TraitChamberState.Analyzing a && a.subjectUuid().equals(actorUuid) && !actorIsOperatorPermission) {
            return new ValidationOutcome.Denied("Subject cannot self-abort while restrained.");
        }
        if (state instanceof TraitChamberState.Training t && t.subjectUuid().equals(actorUuid) && !actorIsOperatorPermission) {
            return new ValidationOutcome.Denied("Subject cannot self-abort while restrained.");
        }
        return ValidationOutcome.Allowed.INSTANCE;
    }
}

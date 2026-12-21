package dev.biosplice.morph;

import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.type.Purity;
import dev.biosplice.type.SubjectName;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.Objects;
import java.util.UUID;

final class MobMorphSession {
    final ResourceKey<Level> dimension;
    UUID entityId;
    final BlockPos podPos;
    final TransformationPodBlockEntity.ChamberLayout chamber;
    final DnaVialComponent sourceDna;
    final DnaVialComponent targetDna;
    final Purity purity;
    final SubjectName subjectName;
    final int totalTicks;
    final boolean wasNoAi;
    final boolean wasNoGravity;
    final TransformProgressEngine progress;
    final SequenceMilestones milestones = new SequenceMilestones();
    MorphPhase phase = MorphPhase.LOCKING;
    int elapsedTicks = 0;

    MobMorphSession(
            ResourceKey<Level> dimension,
            UUID entityId,
            BlockPos podPos,
            TransformationPodBlockEntity.ChamberLayout chamber,
            DnaVialComponent sourceDna,
            DnaVialComponent targetDna,
            Purity purity,
            boolean wasNoAi,
            boolean wasNoGravity,
            SubjectName subjectName
    ) {
        this.dimension = Objects.requireNonNull(dimension, "dimension");
        this.entityId = Objects.requireNonNull(entityId, "entityId");
        this.podPos = Objects.requireNonNull(podPos, "podPos");
        this.chamber = Objects.requireNonNull(chamber, "chamber");
        this.sourceDna = Objects.requireNonNull(sourceDna, "sourceDna");
        this.targetDna = Objects.requireNonNull(targetDna, "targetDna");
        this.purity = Objects.requireNonNull(purity, "purity");
        this.subjectName = Objects.requireNonNull(subjectName, "subjectName");
        this.totalTicks = MorphPhase.totalTicksFor(targetDna.mobId());
        this.wasNoAi = wasNoAi;
        this.wasNoGravity = wasNoGravity;
        this.progress = new TransformProgressEngine(SpeciesFeatureProfile.forSpecies(targetDna.mobId().getPath()));
    }
}

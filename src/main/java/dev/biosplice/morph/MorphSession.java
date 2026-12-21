package dev.biosplice.morph;

import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.MobDnaProfile;
import dev.biosplice.type.Purity;
import dev.biosplice.type.SubjectName;
import dev.biosplice.type.UnitInterval;
import net.minecraft.core.BlockPos;

import java.util.Objects;

final class MorphSession {
    final BlockPos podPos;
    final TransformationPodBlockEntity.ChamberLayout chamber;
    final DnaVialComponent sourceDna;
    final DnaVialComponent targetDna;
    final Purity purity;
    final SubjectName subjectName;
    final int totalTicks;
    final boolean imperfect;
    boolean isCurrentlyBaby;
    CopperOxidation copperOxidation;
    boolean pendingShapeRestore = false;
    final TransformProgressEngine progress;
    final SequenceMilestones milestones = new SequenceMilestones();
    MorphPhase phase = MorphPhase.LOCKING;
    int elapsedTicks = 0;
    int morphedTicks = 0;
    int abortTicksRemaining = 0;
    float prevHeadProgress = 0.0f;
    UnitInterval stability = UnitInterval.ONE;

    MorphSession(
            BlockPos podPos,
            TransformationPodBlockEntity.ChamberLayout chamber,
            DnaVialComponent sourceDna,
            DnaVialComponent targetDna,
            Purity purity
    ) {
        this(podPos, chamber, sourceDna, targetDna, purity, SubjectName.DEFAULT);
    }

    MorphSession(
            BlockPos podPos,
            TransformationPodBlockEntity.ChamberLayout chamber,
            DnaVialComponent sourceDna,
            DnaVialComponent targetDna,
            Purity purity,
            SubjectName subjectName
    ) {
        this.podPos = podPos;
        this.chamber = chamber;
        this.sourceDna = sourceDna;
        this.targetDna = targetDna;
        this.purity = Objects.requireNonNull(purity, "purity");
        this.subjectName = subjectName != null ? subjectName : SubjectName.DEFAULT;
        this.totalTicks = MorphPhase.totalTicksFor(targetDna.mobId());
        this.imperfect = purity.value() < 90;
        this.isCurrentlyBaby = targetDna.isBaby();
        this.progress = new TransformProgressEngine(SpeciesFeatureProfile.forSpecies(targetDna.mobId().getPath()));
        this.copperOxidation = CopperOxidation.initial(
                MobDnaProfile.parseCopperWeatherState(targetDna.variant()),
                MobDnaProfile.isCopperWaxed(targetDna.variant())
        );
    }

    static MorphSession morphed(DnaVialComponent targetDna, Purity purity) {
        MorphSession s = new MorphSession(null, null, targetDna, targetDna, purity, SubjectName.DEFAULT);
        s.phase = MorphPhase.MORPHED;
        s.morphedTicks = 0;
        s.stability = UnitInterval.ONE;
        s.progress.completeImmediately();
        return s;
    }

    static MorphSession restored(MorphPersistenceData.SavedMorph saved) {
        MorphSession s = new MorphSession(
                null,
                null,
                saved.targetDna(),
                saved.targetDna(),
                Purity.clamped(saved.purity()),
                saved.subjectName()
        );
        s.phase = MorphPhase.MORPHED;
        s.isCurrentlyBaby = saved.isCurrentlyBaby();
        s.morphedTicks = saved.morphedTicks();
        s.copperOxidation = CopperOxidation.fromLegacy(
                MobDnaProfile.parseCopperWeatherState(saved.copperWeatherState()),
                saved.copperWaxed(),
                saved.nextWeatheringTick()
        );
        s.stability = UnitInterval.ONE;
        s.progress.completeImmediately();
        return s;
    }
}

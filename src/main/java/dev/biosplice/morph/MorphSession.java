package dev.biosplice.morph;

import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.MobDnaProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.WeatheringCopper;

final class MorphSession {
    final BlockPos podPos;
    final TransformationPodBlockEntity.ChamberLayout chamber;
    final DnaVialComponent sourceDna;
    final DnaVialComponent targetDna;
    final int purity;
    final int totalTicks;
    final boolean imperfect;
    boolean isCurrentlyBaby;
    WeatheringCopper.WeatherState copperWeatherState;
    boolean copperWaxed;
    long nextWeatheringTick;
    boolean copperStatueLocked = false;
    boolean pendingShapeRestore = false;
    final TransformProgressEngine progress = new TransformProgressEngine();
    boolean scaleApplied = false;
    boolean shapeSwapped = false;
    boolean stabilizeEntered = false;
    boolean voicePlayed = false;
    MorphPhase phase = MorphPhase.LOCKING;
    int elapsedTicks = 0;
    int morphedTicks = 0;
    float stability = 1.0f;

    MorphSession(
            BlockPos podPos,
            TransformationPodBlockEntity.ChamberLayout chamber,
            DnaVialComponent sourceDna,
            DnaVialComponent targetDna,
            int purity
    ) {
        this.podPos = podPos;
        this.chamber = chamber;
        this.sourceDna = sourceDna;
        this.targetDna = targetDna;
        this.purity = purity;
        this.totalTicks = MorphPhase.totalTicksFor(targetDna.mobId());
        this.imperfect = purity < 90;
        this.isCurrentlyBaby = targetDna.isBaby();
        this.copperWeatherState = MobDnaProfile.parseCopperWeatherState(targetDna.variant());
        this.copperWaxed = MobDnaProfile.isCopperWaxed(targetDna.variant());
        this.nextWeatheringTick = this.copperWaxed
                ? MorphManager.COPPER_IGNORE_WEATHERING_TICK
                : MorphManager.COPPER_UNSET_WEATHERING_TICK;
    }

    static MorphSession restored(MorphPersistenceData.SavedMorph saved) {
        MorphSession s = new MorphSession(null, null, saved.targetDna(), saved.targetDna(), saved.purity());
        s.phase = MorphPhase.MORPHED;
        s.isCurrentlyBaby = saved.isCurrentlyBaby();
        s.morphedTicks = saved.morphedTicks();
        s.copperWeatherState = MobDnaProfile.parseCopperWeatherState(saved.copperWeatherState());
        s.copperWaxed = saved.copperWaxed();
        s.nextWeatheringTick = saved.nextWeatheringTick();
        s.stability = 1.0f;
        return s;
    }
}

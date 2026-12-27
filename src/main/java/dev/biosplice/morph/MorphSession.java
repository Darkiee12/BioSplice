package dev.biosplice.morph;

import dev.biosplice.block.TransformationPodBlockEntity;
import dev.biosplice.dna.DnaVialComponent;
import dev.biosplice.dna.MobDnaProfile;
import dev.biosplice.domain.containment.CopperStatuePose;
import dev.biosplice.domain.rig.AvatarRigTopology;
import dev.biosplice.domain.rig.RigExecutionPolicy;
import dev.biosplice.domain.target.MorphTarget;
import dev.biosplice.type.Purity;
import dev.biosplice.type.SubjectName;
import dev.biosplice.type.UnitInterval;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import java.util.UUID;

final class MorphSession {
    sealed interface PriorSession permits PriorSession.None, PriorSession.Recorded {
        enum None implements PriorSession { INSTANCE }
        record Recorded(MorphSession session) implements PriorSession {}
    }

    sealed interface PodBinding permits PodBinding.Detached, PodBinding.Bound {
        Detached DETACHED = new Detached();

        record Detached() implements PodBinding {}

        record Bound(BlockPos podPos, TransformationPodBlockEntity.ChamberLayout chamber) implements PodBinding {}

        default Vec3 centerOr(Vec3 fallback) {
            return switch (this) {
                case Detached _ -> fallback;
                case Bound(_, var chamber) -> chamber.center();
            };
        }

        default double helmetRigYOr(double fallbackY) {
            return switch (this) {
                case Detached _ -> fallbackY;
                case Bound(_, var chamber) -> chamber.helmetRigPos().getY() + 0.2;
            };
        }

        default List<BlockPos> restraintArms() {
            return switch (this) {
                case Detached _ -> List.of();
                case Bound(_, var chamber) -> chamber.restraintArms();
            };
        }

        default boolean isBoundToPod(BlockPos pos) {
            return switch (this) {
                case Detached _ -> false;
                case Bound(var podPos, _) -> podPos.equals(pos);
            };
        }

        default boolean locksDoor(BlockPos doorPos) {
            return switch (this) {
                case Detached _ -> false;
                case Bound(_, var chamber) -> chamber.doorBlocks().contains(doorPos);
            };
        }

        default boolean containsStructureOrPod(BlockPos pos) {
            return switch (this) {
                case Detached _ -> false;
                case Bound(var podPos, var chamber) -> chamber.structureBlocks().contains(pos) || podPos.equals(pos);
            };
        }
    }

    sealed interface AvatarSessionState permits
            AvatarSessionState.None,
            AvatarSessionState.AwaitingProbe,
            AvatarSessionState.Active {
        record None() implements AvatarSessionState {
            static final None INSTANCE = new None();
        }

        record AwaitingProbe(UUID transactionId, int remainingTicks) implements AvatarSessionState {
            public AwaitingProbe {
                Objects.requireNonNull(transactionId, "transactionId");
            }

            AwaitingProbe decremented() {
                return new AwaitingProbe(transactionId, remainingTicks - 1);
            }
        }

        record Active(UUID transactionId, RigExecutionPolicy policy) implements AvatarSessionState {
            public Active {
                Objects.requireNonNull(transactionId, "transactionId");
                Objects.requireNonNull(policy, "policy");
            }
        }
    }

    final UUID sessionId = UUID.randomUUID();
    final PodBinding podBinding;
    final DnaVialComponent sourceDna;
    final DnaVialComponent targetDna;
    final MorphTarget target;
    final Purity purity;
    SubjectName subjectName;
    final int totalTicks;
    final boolean imperfect;
    boolean isCurrentlyBaby;
    CopperOxidation copperOxidation;
    CopperStatuePose copperStatuePose = CopperStatuePose.STANDING;
    boolean pendingShapeRestore = false;
    boolean eggStageHandoff = false;
    final TransformProgressEngine progress;
    final SequenceMilestones milestones = new SequenceMilestones();
    MorphPhase phase = MorphPhase.LOCKING;
    int elapsedTicks = 0;
    int morphedTicks = 0;
    int abortTicksRemaining = 0;
    float prevHeadProgress = 0.0f;
    UnitInterval stability = UnitInterval.ONE;
    AvatarSessionState avatarState = AvatarSessionState.None.INSTANCE;
    PriorSession previousSession = PriorSession.None.INSTANCE;

    MorphSession(
            BlockPos podPos,
            TransformationPodBlockEntity.ChamberLayout chamber,
            DnaVialComponent sourceDna,
            DnaVialComponent targetDna,
            Purity purity
    ) {
        this(new PodBinding.Bound(podPos, chamber), sourceDna, targetDna, purity, SubjectName.DEFAULT);
    }

    MorphSession(
            BlockPos podPos,
            TransformationPodBlockEntity.ChamberLayout chamber,
            DnaVialComponent sourceDna,
            DnaVialComponent targetDna,
            Purity purity,
            SubjectName subjectName
    ) {
        this(new PodBinding.Bound(podPos, chamber), sourceDna, targetDna, purity, subjectName);
    }

    private MorphSession(
            PodBinding podBinding,
            DnaVialComponent sourceDna,
            DnaVialComponent targetDna,
            Purity purity,
            SubjectName subjectName
    ) {
        this.podBinding = podBinding;
        this.sourceDna = sourceDna;
        this.targetDna = targetDna;
        this.target = targetDna.toMorphTarget();
        this.purity = Objects.requireNonNull(purity, "purity");
        this.subjectName = subjectName;
        this.totalTicks = MorphPhase.totalTicksFor(targetDna.mobId());
        this.imperfect = purity.value() < 90;
        this.isCurrentlyBaby = targetDna.isBaby();
        this.progress = new TransformProgressEngine(SpeciesFeatureProfile.forSpecies(targetDna.mobId().getPath()));
        this.copperOxidation = CopperOxidation.initial(
                MobDnaProfile.parseCopperWeatherState(targetDna.variant()),
                MobDnaProfile.isCopperWaxed(targetDna.variant())
        );
    }

    boolean isCustomAvatar() {
        return target instanceof MorphTarget.CustomAvatar;
    }

    static MorphSession morphed(DnaVialComponent targetDna, Purity purity) {
        MorphSession s = new MorphSession(PodBinding.DETACHED, targetDna, targetDna, purity, SubjectName.DEFAULT);
        s.phase = MorphPhase.MORPHED;
        s.morphedTicks = 0;
        s.stability = UnitInterval.ONE;
        s.progress.completeImmediately();
        if (s.target instanceof MorphTarget.CustomAvatar custom) {
            RigExecutionPolicy restoredPolicy = RigExecutionPolicy.forTopology(
                    new AvatarRigTopology.CustomLuaRootRig(custom.avatarRef().contentHash(), 1, true, false)
            );
            s.avatarState = new AvatarSessionState.Active(UUID.randomUUID(), restoredPolicy);
        }
        return s;
    }

    static MorphSession restored(MorphPersistenceData.SavedMorph saved) {
        MorphSession s = new MorphSession(
                PodBinding.DETACHED,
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
        if (s.target instanceof MorphTarget.CustomAvatar custom) {
            RigExecutionPolicy restoredPolicy = RigExecutionPolicy.forTopology(
                    new AvatarRigTopology.CustomLuaRootRig(custom.avatarRef().contentHash(), 1, true, false)
            );
            s.avatarState = new AvatarSessionState.Active(UUID.randomUUID(), restoredPolicy);
        }
        return s;
    }
}

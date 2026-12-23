package dev.biosplice.domain.tx;

import dev.biosplice.domain.avatar.AvatarContentHash;
import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.domain.avatar.PartRegionMask;
import dev.biosplice.domain.rig.AvatarRigTopology;
import dev.biosplice.domain.rig.RigExecutionPolicy;
import org.jspecify.annotations.NullMarked;

import java.util.Optional;
import java.util.UUID;

@NullMarked
public final class AvatarProbeStateMachine {
    public static final int DEFAULT_MAX_WAIT_TICKS = 80;

    public sealed interface ProbeLifecycle permits
            ProbeLifecycle.Idle,
            ProbeLifecycle.AwaitingLoad {
        enum Idle implements ProbeLifecycle { INSTANCE }

        record AwaitingLoad(
                UUID transactionId,
                AvatarRef avatarRef,
                AvatarContentHash verifiedDigest,
                int ticksWaited,
                int maxWaitTicks
        ) implements ProbeLifecycle {
            public AwaitingLoad {
                if (ticksWaited < 0) {
                    throw new IllegalArgumentException("ticksWaited cannot be negative");
                }
                if (maxWaitTicks <= 0) {
                    throw new IllegalArgumentException("maxWaitTicks must be positive");
                }
            }

            public AwaitingLoad advanced() {
                return new AwaitingLoad(transactionId, avatarRef, verifiedDigest, ticksWaited + 1, maxWaitTicks);
            }

            public boolean isTimedOut() {
                return ticksWaited >= maxWaitTicks;
            }
        }
    }

    public sealed interface LoadObservation permits
            LoadObservation.StillLoading,
            LoadObservation.Ready,
            LoadObservation.Failed {
        enum StillLoading implements LoadObservation { INSTANCE }

        record Ready(AvatarRigTopology topology) implements LoadObservation {}

        record Failed(AvatarRigTopology.UnavailableAvatar failure) implements LoadObservation {}
    }

    public sealed interface StepOutcome permits
            StepOutcome.NoOp,
            StepOutcome.ContinueWaiting,
            StepOutcome.ReportReady,
            StepOutcome.ReportFailure {
        enum NoOp implements StepOutcome { INSTANCE }

        enum ContinueWaiting implements StepOutcome { INSTANCE }

        record ReportReady(
                UUID transactionId,
                AvatarContentHash digest,
                AvatarRigTopology topology
        ) implements StepOutcome {}

        record ReportFailure(
                UUID transactionId,
                Optional<AvatarContentHash> digest,
                AvatarRigTopology.UnavailableAvatar failure
        ) implements StepOutcome {}
    }

    public sealed interface VanillaVisibilityPlan permits
            VanillaVisibilityPlan.Passthrough,
            VanillaVisibilityPlan.EnforceMask {
        enum Passthrough implements VanillaVisibilityPlan { INSTANCE }

        record EnforceMask(
                PartRegionMask hiddenCoreMask,
                PartRegionMask hiddenOuterMask
        ) implements VanillaVisibilityPlan {
            public boolean hidesCore(dev.biosplice.domain.avatar.BodyRegion region) {
                return hiddenCoreMask.contains(region);
            }

            public boolean hidesOuter(dev.biosplice.domain.avatar.BodyRegion region) {
                return hiddenCoreMask.contains(region) || hiddenOuterMask.contains(region);
            }

            public boolean stripOuterLayers() {
                return hiddenOuterMask.isFullCore();
            }
        }

        static VanillaVisibilityPlan evaluate(
                boolean awaitingProbe,
                boolean hasActiveAvatar,
                boolean avatarHealthyForRender,
                RigExecutionPolicy.RenderHandoffMode handoffMode,
                PartRegionMask hiddenVanillaMask,
                PartRegionMask hiddenOuterMask,
                boolean atomicRevealed,
                boolean stripOuterLayers
        ) {
            PartRegionMask baseOuter = stripOuterLayers ? PartRegionMask.ALL_CORE : PartRegionMask.EMPTY;
            if (awaitingProbe) {
                return new EnforceMask(PartRegionMask.EMPTY, baseOuter);
            }
            if (!hasActiveAvatar) {
                return Passthrough.INSTANCE;
            }
            if (handoffMode == RigExecutionPolicy.RenderHandoffMode.VANILLA_ONLY_FALLBACK) {
                return new EnforceMask(PartRegionMask.EMPTY, baseOuter);
            }
            if (!avatarHealthyForRender) {
                return new EnforceMask(PartRegionMask.EMPTY, baseOuter);
            }
            PartRegionMask effectiveHidden = switch (handoffMode) {
                case ATOMIC_WHOLE_BODY_DISSOLVE -> atomicRevealed ? PartRegionMask.ALL_CORE : PartRegionMask.EMPTY;
                case PER_REGION_MIMIC_SWAP, HYBRID_MAPPED_THEN_ATOMIC_CORE ->
                        atomicRevealed ? PartRegionMask.ALL_CORE : hiddenVanillaMask;
                case VANILLA_ONLY_FALLBACK -> PartRegionMask.EMPTY;
            };
            PartRegionMask effectiveHiddenOuter = (stripOuterLayers || atomicRevealed)
                    ? PartRegionMask.ALL_CORE
                    : effectiveHidden.union(hiddenOuterMask);
            return new EnforceMask(effectiveHidden, effectiveHiddenOuter);
        }
    }

    private ProbeLifecycle lifecycle = ProbeLifecycle.Idle.INSTANCE;

    public ProbeLifecycle lifecycle() {
        return lifecycle;
    }

    public boolean isAwaitingLoad() {
        return lifecycle instanceof ProbeLifecycle.AwaitingLoad;
    }

    public void begin(UUID transactionId, AvatarRef avatarRef, AvatarContentHash verifiedDigest) {
        begin(transactionId, avatarRef, verifiedDigest, DEFAULT_MAX_WAIT_TICKS);
    }

    public void begin(UUID transactionId, AvatarRef avatarRef, AvatarContentHash verifiedDigest, int maxWaitTicks) {
        this.lifecycle = new ProbeLifecycle.AwaitingLoad(transactionId, avatarRef, verifiedDigest, 0, maxWaitTicks);
    }

    public StepOutcome poll(LoadObservation observation) {
        if (!(lifecycle instanceof ProbeLifecycle.AwaitingLoad awaiting)) {
            return StepOutcome.NoOp.INSTANCE;
        }
        return switch (observation) {
            case LoadObservation.Ready(AvatarRigTopology topology) -> {
                this.lifecycle = ProbeLifecycle.Idle.INSTANCE;
                yield new StepOutcome.ReportReady(awaiting.transactionId(), awaiting.verifiedDigest(), topology);
            }
            case LoadObservation.Failed(AvatarRigTopology.UnavailableAvatar failure) -> {
                this.lifecycle = ProbeLifecycle.Idle.INSTANCE;
                yield new StepOutcome.ReportFailure(
                        awaiting.transactionId(),
                        Optional.of(awaiting.verifiedDigest()),
                        failure
                );
            }
            case LoadObservation.StillLoading _ -> {
                ProbeLifecycle.AwaitingLoad next = awaiting.advanced();
                if (next.isTimedOut()) {
                    this.lifecycle = ProbeLifecycle.Idle.INSTANCE;
                    yield new StepOutcome.ReportFailure(
                            next.transactionId(),
                            Optional.of(next.verifiedDigest()),
                            new AvatarRigTopology.UnavailableAvatar(
                                    AvatarRigTopology.AvatarFailureReason.AVATAR_NOT_FOUND,
                                    "avatar-load-timeout"
                            )
                    );
                }
                this.lifecycle = next;
                yield StepOutcome.ContinueWaiting.INSTANCE;
            }
        };
    }

    public void cancel() {
        this.lifecycle = ProbeLifecycle.Idle.INSTANCE;
    }
}

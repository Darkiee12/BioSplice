package dev.biosplice.domain.tx;

import dev.biosplice.domain.avatar.AvatarContentHash;
import dev.biosplice.domain.avatar.AvatarRef;
import dev.biosplice.domain.avatar.ScaleRatio;
import dev.biosplice.domain.rig.AvatarRigTopology;
import dev.biosplice.domain.rig.RigExecutionPolicy;
import dev.biosplice.domain.target.MorphTarget;
import dev.biosplice.morph.MorphPhase;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public final class MorphTransactionCoordinator {
    public enum RollbackTrigger {
        POD_ABORT,
        CLIENT_DISCONNECT,
        MISSING_MOD_REPORTED,
        AVATAR_DELETED_OR_MISSING,
        DIGEST_MISMATCH,
        LUA_OR_RENDER_FAULT,
        TIMEOUT
    }

    public record MorphTransactionSnapshot(
            UUID transactionId,
            MorphPhase previousPhase,
            Optional<MorphTarget> previousTarget,
            ScaleRatio previousPehkuiScale,
            boolean previousWalkersActive
    ) {
        public MorphTransactionSnapshot {
            Objects.requireNonNull(transactionId, "transactionId");
            Objects.requireNonNull(previousPhase, "previousPhase");
            Objects.requireNonNull(previousTarget, "previousTarget");
            Objects.requireNonNull(previousPehkuiScale, "previousPehkuiScale");
        }
    }

    public record RollbackResult(
            UUID transactionId,
            MorphPhase restoredPhase,
            Optional<MorphTarget> restoredTarget,
            ScaleRatio restoredScale,
            boolean walkersRestored,
            boolean avatarHandleCleared,
            RollbackTrigger trigger
    ) {
        public RollbackResult {
            Objects.requireNonNull(transactionId, "transactionId");
            Objects.requireNonNull(restoredPhase, "restoredPhase");
            Objects.requireNonNull(restoredTarget, "restoredTarget");
            Objects.requireNonNull(restoredScale, "restoredScale");
            Objects.requireNonNull(trigger, "trigger");
        }
    }

    public record ClientRigReport(
            UUID transactionId,
            Optional<AvatarContentHash> observedDigest,
            AvatarRigTopology topology
    ) {
        public ClientRigReport {
            Objects.requireNonNull(transactionId, "transactionId");
            Objects.requireNonNull(observedDigest, "observedDigest");
            Objects.requireNonNull(topology, "topology");
        }
    }

    public interface AvatarRuntimePort {
        AvatarRigTopology inspect(AvatarRef avatarRef);
        void releaseActiveHandle();
    }

    public static final class NoOpAvatarRuntimePort implements AvatarRuntimePort {
        @Override
        public AvatarRigTopology inspect(AvatarRef avatarRef) {
            return new AvatarRigTopology.UnavailableAvatar(
                    AvatarRigTopology.AvatarFailureReason.MOD_NOT_INSTALLED,
                    "no-avatar-runtime"
            );
        }

        @Override
        public void releaseActiveHandle() {
        }
    }

    public sealed interface CoordinatorState permits
            CoordinatorState.Idle,
            CoordinatorState.AwaitingProbe,
            CoordinatorState.Executing,
            CoordinatorState.RolledBack {
        record Idle() implements CoordinatorState {
            public static final Idle INSTANCE = new Idle();
        }

        record AwaitingProbe(MorphTransactionSnapshot snapshot, MorphTarget pendingTarget) implements CoordinatorState {}

        record Executing(
                MorphTransactionSnapshot snapshot,
                MorphTarget pendingTarget,
                RigExecutionPolicy policy
        ) implements CoordinatorState {}

        record RolledBack(RollbackResult result) implements CoordinatorState {}
    }

    private final AvatarRuntimePort runtimePort;
    private CoordinatorState state = CoordinatorState.Idle.INSTANCE;
    private int rollbackExecutions;

    public MorphTransactionCoordinator(AvatarRuntimePort runtimePort) {
        this.runtimePort = Objects.requireNonNull(runtimePort, "runtimePort");
    }

    public void begin(MorphTransactionSnapshot snapshot, MorphTarget target) {
        this.state = new CoordinatorState.AwaitingProbe(
                Objects.requireNonNull(snapshot, "snapshot"),
                Objects.requireNonNull(target, "target")
        );
    }

    public boolean acceptClientRigReport(ClientRigReport report) {
        Objects.requireNonNull(report, "report");
        MorphTransactionSnapshot snapshot;
        MorphTarget target;
        switch (state) {
            case CoordinatorState.AwaitingProbe awaiting -> {
                snapshot = awaiting.snapshot();
                target = awaiting.pendingTarget();
            }
            case CoordinatorState.Executing executing -> {
                snapshot = executing.snapshot();
                target = executing.pendingTarget();
            }
            case CoordinatorState.Idle ignored -> {
                return false;
            }
            case CoordinatorState.RolledBack ignored -> {
                return false;
            }
        }
        if (!snapshot.transactionId().equals(report.transactionId())) {
            return false;
        }
        if (target instanceof MorphTarget.CustomAvatar custom
                && custom.presentationPolicy() == MorphTarget.AvatarPresentationPolicy.STRICT_HASH_MATCH) {
            boolean digestValid = report.observedDigest()
                    .map(custom.avatarRef()::matchesDigest)
                    .orElse(false);
            if (!digestValid && !(report.topology() instanceof AvatarRigTopology.UnavailableAvatar)) {
                rollback(report.transactionId(), RollbackTrigger.DIGEST_MISMATCH);
                return false;
            }
        }
        if (report.topology() instanceof AvatarRigTopology.UnavailableAvatar unavailable) {
            RollbackTrigger trigger = switch (unavailable.reason()) {
                case MOD_NOT_INSTALLED -> RollbackTrigger.MISSING_MOD_REPORTED;
                case AVATAR_NOT_FOUND, DISPOSED_MID_MORPH -> RollbackTrigger.AVATAR_DELETED_OR_MISSING;
                case DIGEST_MISMATCH -> RollbackTrigger.DIGEST_MISMATCH;
                case SCRIPT_LOAD_ERROR, PARSE_ERROR -> RollbackTrigger.LUA_OR_RENDER_FAULT;
            };
            rollback(report.transactionId(), trigger);
            return false;
        }
        RigExecutionPolicy policy = RigExecutionPolicy.forTopology(report.topology());
        this.state = new CoordinatorState.Executing(snapshot, target, policy);
        return true;
    }

    public Optional<RollbackResult> rollback(UUID transactionId, RollbackTrigger trigger) {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(trigger, "trigger");
        return switch (state) {
            case CoordinatorState.RolledBack rb -> rb.result().transactionId().equals(transactionId)
                    ? Optional.of(rb.result())
                    : Optional.empty();
            case CoordinatorState.Idle ignored -> Optional.empty();
            case CoordinatorState.AwaitingProbe awaiting -> executeRollback(awaiting.snapshot(), transactionId, trigger);
            case CoordinatorState.Executing executing -> executeRollback(executing.snapshot(), transactionId, trigger);
        };
    }

    private Optional<RollbackResult> executeRollback(
            MorphTransactionSnapshot snapshot,
            UUID transactionId,
            RollbackTrigger trigger
    ) {
        if (!snapshot.transactionId().equals(transactionId)) {
            return Optional.empty();
        }
        runtimePort.releaseActiveHandle();
        rollbackExecutions++;
        RollbackResult result = new RollbackResult(
                snapshot.transactionId(),
                snapshot.previousPhase(),
                snapshot.previousTarget(),
                snapshot.previousPehkuiScale(),
                snapshot.previousWalkersActive(),
                true,
                trigger
        );
        this.state = new CoordinatorState.RolledBack(result);
        return Optional.of(result);
    }

    public CoordinatorState state() {
        return state;
    }

    public Optional<UUID> activeTransactionId() {
        return switch (state) {
            case CoordinatorState.AwaitingProbe awaiting -> Optional.of(awaiting.snapshot().transactionId());
            case CoordinatorState.Executing executing -> Optional.of(executing.snapshot().transactionId());
            case CoordinatorState.Idle ignored -> Optional.empty();
            case CoordinatorState.RolledBack ignored -> Optional.empty();
        };
    }

    public Optional<RollbackResult> lastRollback() {
        return state instanceof CoordinatorState.RolledBack rb
                ? Optional.of(rb.result())
                : Optional.empty();
    }

    public void commit(UUID transactionId) {
        Objects.requireNonNull(transactionId, "transactionId");
        if (activeTransactionId().map(transactionId::equals).orElse(false)) {
            this.state = CoordinatorState.Idle.INSTANCE;
        }
    }

    public Optional<RigExecutionPolicy> activePolicy() {
        return state instanceof CoordinatorState.Executing executing
                ? Optional.of(executing.policy())
                : Optional.empty();
    }

    public int rollbackExecutions() {
        return rollbackExecutions;
    }
}

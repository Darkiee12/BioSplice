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

    private final AvatarRuntimePort runtimePort;
    private MorphTransactionSnapshot activeSnapshot;
    private MorphTarget pendingTarget;
    private RigExecutionPolicy activePolicy;
    private RollbackResult lastRollback;
    private int rollbackExecutions;

    public MorphTransactionCoordinator(AvatarRuntimePort runtimePort) {
        this.runtimePort = Objects.requireNonNull(runtimePort, "runtimePort");
    }

    public void begin(MorphTransactionSnapshot snapshot, MorphTarget target) {
        this.activeSnapshot = Objects.requireNonNull(snapshot, "snapshot");
        this.pendingTarget = Objects.requireNonNull(target, "target");
        this.activePolicy = null;
        this.lastRollback = null;
    }

    public boolean acceptClientRigReport(ClientRigReport report) {
        Objects.requireNonNull(report, "report");
        if (activeSnapshot == null || !activeSnapshot.transactionId().equals(report.transactionId())) {
            return false;
        }
        if (pendingTarget instanceof MorphTarget.CustomAvatar custom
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
        this.activePolicy = RigExecutionPolicy.forTopology(report.topology());
        return true;
    }

    public Optional<RollbackResult> rollback(UUID transactionId, RollbackTrigger trigger) {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(trigger, "trigger");
        if (lastRollback != null && lastRollback.transactionId().equals(transactionId)) {
            return Optional.of(lastRollback);
        }
        if (activeSnapshot == null || !activeSnapshot.transactionId().equals(transactionId)) {
            return Optional.empty();
        }
        runtimePort.releaseActiveHandle();
        rollbackExecutions++;
        RollbackResult result = new RollbackResult(
                activeSnapshot.transactionId(),
                activeSnapshot.previousPhase(),
                activeSnapshot.previousTarget(),
                activeSnapshot.previousPehkuiScale(),
                activeSnapshot.previousWalkersActive(),
                true,
                trigger
        );
        this.lastRollback = result;
        this.activeSnapshot = null;
        this.pendingTarget = null;
        this.activePolicy = null;
        return Optional.of(result);
    }

    public Optional<UUID> activeTransactionId() {
        return activeSnapshot != null ? Optional.of(activeSnapshot.transactionId()) : Optional.empty();
    }

    public Optional<RollbackResult> lastRollback() {
        return Optional.ofNullable(lastRollback);
    }

    public void commit(UUID transactionId) {
        Objects.requireNonNull(transactionId, "transactionId");
        if (activeSnapshot != null && activeSnapshot.transactionId().equals(transactionId)) {
            this.activeSnapshot = null;
            this.pendingTarget = null;
        }
    }

    public Optional<RigExecutionPolicy> activePolicy() {
        return Optional.ofNullable(activePolicy);
    }

    public int rollbackExecutions() {
        return rollbackExecutions;
    }
}

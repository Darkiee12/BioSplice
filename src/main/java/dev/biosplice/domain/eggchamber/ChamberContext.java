package dev.biosplice.domain.eggchamber;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public record ChamberContext(
        Optional<StartRequest> startRequest,
        boolean multiblockIntact,
        boolean playerAlive,
        boolean playerConnected,
        boolean sameDimension,
        DurationTicks pipeTransferDuration,
        DurationTicks dissolveDuration
) {
    public ChamberContext {
        Objects.requireNonNull(startRequest, "startRequest");
        Objects.requireNonNull(pipeTransferDuration, "pipeTransferDuration");
        Objects.requireNonNull(dissolveDuration, "dissolveDuration");
    }

    public ChamberContext(
            Optional<StartRequest> startRequest,
            boolean multiblockIntact,
            boolean playerAlive,
            boolean playerConnected,
            boolean sameDimension,
            DurationTicks pipeTransferDuration
    ) {
        this(startRequest, multiblockIntact, playerAlive, playerConnected, sameDimension, pipeTransferDuration, TransformationState.DISSOLVE_DURATION);
    }

    public ChamberContext(
            Optional<StartRequest> startRequest,
            boolean multiblockIntact,
            boolean playerAlive,
            boolean playerConnected,
            boolean sameDimension
    ) {
        this(startRequest, multiblockIntact, playerAlive, playerConnected, sameDimension, TransformationState.PIPE_TRANSFER_DURATION, TransformationState.DISSOLVE_DURATION);
    }

    public record StartRequest(UUID playerId, TargetMobId targetMob, ChamberAnchor anchor) {
        public StartRequest {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(targetMob, "targetMob");
            Objects.requireNonNull(anchor, "anchor");
        }
    }

    public static ChamberContext activeHealthy() {
        return new ChamberContext(Optional.empty(), true, true, true, true, TransformationState.PIPE_TRANSFER_DURATION, TransformationState.DISSOLVE_DURATION);
    }

    public static ChamberContext activeHealthy(DurationTicks pipeTransferDuration) {
        return new ChamberContext(Optional.empty(), true, true, true, true, pipeTransferDuration, TransformationState.DISSOLVE_DURATION);
    }

    public static ChamberContext activeHealthy(DurationTicks pipeTransferDuration, DurationTicks dissolveDuration) {
        return new ChamberContext(Optional.empty(), true, true, true, true, pipeTransferDuration, dissolveDuration);
    }

    public static ChamberContext start(UUID playerId, TargetMobId targetMob, ChamberAnchor anchor) {
        return new ChamberContext(
                Optional.of(new StartRequest(playerId, targetMob, anchor)),
                true,
                true,
                true,
                true,
                TransformationState.PIPE_TRANSFER_DURATION,
                TransformationState.DISSOLVE_DURATION
        );
    }
}

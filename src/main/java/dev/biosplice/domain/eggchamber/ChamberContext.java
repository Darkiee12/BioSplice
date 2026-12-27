package dev.biosplice.domain.eggchamber;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public record ChamberContext(
        Optional<StartRequest> startRequest,
        boolean multiblockIntact,
        boolean playerAlive,
        boolean playerConnected,
        boolean sameDimension
) {
    public ChamberContext {
        Objects.requireNonNull(startRequest, "startRequest");
    }

    public record StartRequest(UUID playerId, TargetMobId targetMob, ChamberAnchor anchor) {
        public StartRequest {
            Objects.requireNonNull(playerId, "playerId");
            Objects.requireNonNull(targetMob, "targetMob");
            Objects.requireNonNull(anchor, "anchor");
        }
    }

    public static ChamberContext activeHealthy() {
        return new ChamberContext(Optional.empty(), true, true, true, true);
    }

    public static ChamberContext start(UUID playerId, TargetMobId targetMob, ChamberAnchor anchor) {
        return new ChamberContext(
                Optional.of(new StartRequest(playerId, targetMob, anchor)),
                true,
                true,
                true,
                true
        );
    }
}

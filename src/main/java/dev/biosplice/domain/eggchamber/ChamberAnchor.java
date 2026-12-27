package dev.biosplice.domain.eggchamber;

import java.util.Objects;

public record ChamberAnchor(
        String dimensionId,
        BlockCoord centerPos,
        BlockCoord eggPedestalPos,
        BlockCoord controllerPos,
        PodRigMount helmetMount,
        PodRigMount armMount
) {
    public ChamberAnchor {
        Objects.requireNonNull(dimensionId, "dimensionId");
        if (dimensionId.isBlank()) {
            throw new IllegalArgumentException("dimensionId must not be blank");
        }
        Objects.requireNonNull(centerPos, "centerPos");
        Objects.requireNonNull(eggPedestalPos, "eggPedestalPos");
        Objects.requireNonNull(controllerPos, "controllerPos");
        Objects.requireNonNull(helmetMount, "helmetMount");
        Objects.requireNonNull(armMount, "armMount");
    }

    public static ChamberAnchor of(String dimensionId, BlockCoord centerPos, BlockCoord eggPedestalPos) {
        return new ChamberAnchor(
                dimensionId,
                centerPos,
                eggPedestalPos,
                centerPos,
                PodRigMount.Absent.INSTANCE,
                PodRigMount.Absent.INSTANCE
        );
    }
}

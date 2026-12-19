package dev.biosplice.client;

import dev.biosplice.chimera.ChimeraData;

public interface ChimeraRenderStateAccess {
    ChimeraData biosplice$getChimeraData();

    void biosplice$setChimeraData(ChimeraData data);

    int biosplice$getShapeOwnerId();

    void biosplice$setShapeOwnerId(int ownerId);
}

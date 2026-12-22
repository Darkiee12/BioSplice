package dev.biosplice.client;

import org.jspecify.annotations.Nullable;
import dev.biosplice.chimera.ChimeraData;

public interface ChimeraRenderStateAccess {
    @Nullable ChimeraData biosplice$getChimeraData();

    void biosplice$setChimeraData(@Nullable ChimeraData data);

    int biosplice$getShapeOwnerId();

    void biosplice$setShapeOwnerId(int ownerId);
}

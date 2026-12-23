package dev.biosplice.client;

import dev.biosplice.chimera.ChimeraData;
import org.jspecify.annotations.Nullable;

public interface ChimeraRenderStateAccess {
    sealed interface ChimeraAttachment permits ChimeraAttachment.None, ChimeraAttachment.Attached {
        enum None implements ChimeraAttachment { INSTANCE }

        record Attached(ChimeraData data) implements ChimeraAttachment {}

        static ChimeraAttachment ofNullable(@Nullable ChimeraData data) {
            return data instanceof ChimeraData present ? new Attached(present) : None.INSTANCE;
        }
    }

    ChimeraAttachment biosplice$getChimeraAttachment();

    void biosplice$setChimeraAttachment(ChimeraAttachment attachment);

    int biosplice$getShapeOwnerId();

    void biosplice$setShapeOwnerId(int ownerId);
}

package dev.biosplice.client;

import dev.biosplice.chimera.ChimeraAttachments;
import dev.biosplice.chimera.ChimeraData;

public interface ChimeraRenderStateAccess {
    sealed interface ChimeraAttachment permits ChimeraAttachment.None, ChimeraAttachment.Attached {
        enum None implements ChimeraAttachment { INSTANCE }

        record Attached(ChimeraData data) implements ChimeraAttachment {}

        static ChimeraAttachment fromLookup(ChimeraAttachments.ChimeraLookup lookup) {
            return switch (lookup) {
                case ChimeraAttachments.ChimeraLookup.None _ -> None.INSTANCE;
                case ChimeraAttachments.ChimeraLookup.Attached(ChimeraData data) -> new Attached(data);
            };
        }
    }

    ChimeraAttachment biosplice$getChimeraAttachment();

    void biosplice$setChimeraAttachment(ChimeraAttachment attachment);

    int biosplice$getShapeOwnerId();

    void biosplice$setShapeOwnerId(int ownerId);
}

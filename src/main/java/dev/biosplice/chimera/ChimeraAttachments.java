package dev.biosplice.chimera;

import dev.biosplice.registry.BioSpliceRegistries;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

public final class ChimeraAttachments {
    public static final AttachmentType<ChimeraData> CHIMERA_DATA = AttachmentRegistry.create(
            BioSpliceRegistries.id("chimera_data"),
            builder -> builder
                    .persistent(ChimeraData.CODEC)
                    .copyOnDeath()
                    .syncWith(ChimeraData.STREAM_CODEC, AttachmentSyncPredicate.all())
    );

    private ChimeraAttachments() {}

    public static void init() {
    }

    public static @Nullable ChimeraData get(LivingEntity entity) {
        return entity.getAttached(CHIMERA_DATA);
    }

    public static boolean hasChimera(LivingEntity entity) {
        return entity.hasAttached(CHIMERA_DATA);
    }

    public static void set(LivingEntity entity, ChimeraData data) {
        entity.setAttached(CHIMERA_DATA, data);
    }

    public static void clear(LivingEntity entity) {
        entity.removeAttached(CHIMERA_DATA);
    }
}

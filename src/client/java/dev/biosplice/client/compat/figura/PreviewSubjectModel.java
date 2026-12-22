package dev.biosplice.client.compat.figura;

import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.LivingEntity;

public sealed interface PreviewSubjectModel permits
        PreviewSubjectModel.NativeModel,
        PreviewSubjectModel.FiguraModel,
        PreviewSubjectModel.Unavailable {
    record NativeModel(LivingEntity entity, int scale) implements PreviewSubjectModel {}

    record FiguraModel(
            FiguraAvatarRuntimePort port,
            RemotePlayer previewEntity,
            FiguraAvatarRuntimePort.PreviewStatus status,
            float scale
    ) implements PreviewSubjectModel {}

    enum Unavailable implements PreviewSubjectModel { INSTANCE }
}

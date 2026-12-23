package dev.biosplice.client.mixin;

import dev.biosplice.client.ChimeraRenderStateAccess;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LivingEntityRenderState.class)
public abstract class LivingEntityRenderStateMixin implements ChimeraRenderStateAccess {
    @Unique
    private ChimeraAttachment biosplice$chimeraAttachment = ChimeraAttachment.None.INSTANCE;

    @Unique
    private int biosplice$shapeOwnerId = -1;

    @Override
    public ChimeraAttachment biosplice$getChimeraAttachment() {
        return this.biosplice$chimeraAttachment;
    }

    @Override
    public void biosplice$setChimeraAttachment(ChimeraAttachment attachment) {
        this.biosplice$chimeraAttachment = attachment;
    }

    @Override
    public int biosplice$getShapeOwnerId() {
        return this.biosplice$shapeOwnerId;
    }

    @Override
    public void biosplice$setShapeOwnerId(int ownerId) {
        this.biosplice$shapeOwnerId = ownerId;
    }
}

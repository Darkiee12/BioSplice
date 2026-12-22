package dev.biosplice.client.mixin;

import org.jspecify.annotations.Nullable;
import dev.biosplice.chimera.ChimeraData;
import dev.biosplice.client.ChimeraRenderStateAccess;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LivingEntityRenderState.class)
public abstract class LivingEntityRenderStateMixin implements ChimeraRenderStateAccess {
    @Unique
    private @Nullable ChimeraData biosplice$chimeraData;

    @Unique
    private int biosplice$shapeOwnerId = -1;

    @Override
    public @Nullable ChimeraData biosplice$getChimeraData() {
        return this.biosplice$chimeraData;
    }

    @Override
    public void biosplice$setChimeraData(@Nullable ChimeraData data) {
        this.biosplice$chimeraData = data;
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

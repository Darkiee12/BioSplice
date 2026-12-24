package dev.biosplice.client.mixin;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.AgeableMobRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AgeableMobRenderer.class)
public interface AgeableMobRendererAccessor {
    @Accessor("adultModel")
    EntityModel<?> biosplice$adultModel();

    @Accessor("babyModel")
    EntityModel<?> biosplice$babyModel();
}

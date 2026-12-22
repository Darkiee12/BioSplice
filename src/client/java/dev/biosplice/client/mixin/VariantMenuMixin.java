package dev.biosplice.client.mixin;

import net.minecraft.client.player.LocalPlayer;
import dev.tocraft.walkers.api.PlayerShape;
import dev.tocraft.walkers.api.variant.ShapeType;
import dev.tocraft.walkers.api.variant.TypeProviderRegistry;
import dev.tocraft.walkers.screen.hud.VariantMenu;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(VariantMenu.class)
public abstract class VariantMenuMixin {
    @Redirect(
            method = "extractRenderState",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/Map;computeIfAbsent(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;"
            )
    )
    private Object biosplice$useLiveShapeForPreview(Map<Object, Object> map, Object key, Function<Object, Object> mappingFunction) {
        if (key instanceof ShapeType<?> shapeType && TypeProviderRegistry.getProvider(shapeType.getEntityType()) == null) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player instanceof LocalPlayer) {
                LivingEntity liveShape = PlayerShape.getCurrentShape(mc.player);
                if (liveShape instanceof LivingEntity && liveShape.getType() == shapeType.getEntityType()) {
                    return liveShape;
                }
            }
        }
        return map.computeIfAbsent(key, mappingFunction);
    }
}

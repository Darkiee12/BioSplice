package dev.biosplice.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.rendertype.RenderTypes;

public sealed interface SkinModelPair permits SkinModelPair.Unloaded, SkinModelPair.Loaded {
    enum Unloaded implements SkinModelPair { INSTANCE }
    record Loaded(Model.Simple wide, Model.Simple slim) implements SkinModelPair {
        public Model.Simple pick(boolean slimModel) {
            return slimModel ? slim : wide;
        }
    }

    default SkinModelPair ensureLoaded() {
        if (this instanceof Loaded) {
            return this;
        }
        var models = Minecraft.getInstance().getEntityModels();
        return new Loaded(
                new Model.Simple(models.bakeLayer(ModelLayers.PLAYER), RenderTypes::entityTranslucent),
                new Model.Simple(models.bakeLayer(ModelLayers.PLAYER_SLIM), RenderTypes::entityTranslucent)
        );
    }
}

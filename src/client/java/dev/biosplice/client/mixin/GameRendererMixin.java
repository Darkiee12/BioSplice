package dev.biosplice.client.mixin;

import dev.biosplice.client.ClientMobTextureCache;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.config.BioSpliceConfig;
import dev.biosplice.domain.trait.TraitBehavior;
import dev.biosplice.domain.trait.TraitRegistry;
import dev.biosplice.trait.TraitAttachments;
import dev.tocraft.walkers.api.PlayerShape;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;
import java.util.Optional;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @ModifyVariable(method = "preparePostEffects", at = @At("HEAD"), argsOnly = true)
    private List<Identifier> biosplice$filterVisionPostEffects(List<Identifier> effects) {
        if (effects.isEmpty() || BioSpliceConfig.get().visionShaderMode == BioSpliceConfig.VisionShaderMode.FULL_SHADER) {
            return effects;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return effects;
        }
        Optional<Identifier> traitEffect = TraitAttachments.get(mc.player)
                .activeVisionBehavior(TraitRegistry.instance())
                .map(TraitBehavior.VisionPostEffectBehavior::postEffectId);
        if (traitEffect.isEmpty() || !effects.contains(traitEffect.get())) {
            return effects;
        }
        Identifier blocked = traitEffect.get();
        return effects.stream().filter(id -> !id.equals(blocked)).toList();
    }
    @ModifyVariable(method = "checkEntityPostEffect", at = @At("HEAD"), argsOnly = true)
    private Entity biosplice$applyMorphedEyesight(Entity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (entity instanceof Player player
                && player == mc.player
                && ClientMorphState.shouldApplyTargetMobVision(mc)) {
            LivingEntity shape = PlayerShape.getCurrentShape(player);
            if (shape instanceof LivingEntity) {
                return shape;
            }
            String mobId = ClientMorphState.mobId();
            if (mobId instanceof String && !mobId.isBlank()) {
                Identifier parsed = Identifier.tryParse(mobId);
                if (parsed instanceof Identifier) {
                    if (ClientMobTextureCache.getPreviewEntity(
                            parsed,
                            ClientMorphState.targetBaby(),
                            ClientMorphState.targetVariant()
                    ) instanceof ClientMobTextureCache.PreviewEntityResult.Ready(LivingEntity preview)) {
                        return preview;
                    }
                }
            }
        }
        return entity;
    }
}

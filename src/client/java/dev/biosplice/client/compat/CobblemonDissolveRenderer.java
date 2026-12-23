package dev.biosplice.client.compat;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.biosplice.BioSpliceMod;
import dev.biosplice.client.ClientMorphState;
import dev.biosplice.compat.MobArchetype;
import dev.biosplice.compat.MobCompatRegistry;
import dev.biosplice.morph.MorphPhase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import virtuoel.pehkui.api.ScaleTypes;

import java.lang.reflect.Method;

public final class CobblemonDissolveRenderer {
    private sealed interface ReflectionHandles permits ReflectionHandles.Unloaded, ReflectionHandles.Unavailable, ReflectionHandles.Ready {
        enum Unloaded implements ReflectionHandles { INSTANCE }
        enum Unavailable implements ReflectionHandles { INSTANCE }
        record Ready(
                Class<?> posableRendererClass,
                Class<?> pokemonEntityClass,
                Method rendererGetModel,
                Method modelSetupAnim,
                Method modelRenderToBuffer,
                Method entityGetPokemon,
                Method entityGetDelegate,
                Method pokemonGetForm,
                Method formGetBaseScale,
                Method pokemonGetEffectiveScale,
                Method delegateGetActiveSendoutScale
        ) implements ReflectionHandles {}
    }

    private sealed interface DissolveTarget permits DissolveTarget.None, DissolveTarget.Active {
        enum None implements DissolveTarget { INSTANCE }
        record Active(
                LivingEntity entity,
                Identifier dissolveTexture,
                float dissolveProgress,
                float growth,
                boolean sourceQuad,
                boolean targetQuad,
                boolean isPlayerShape
        ) implements DissolveTarget {}
    }

    private static ReflectionHandles reflectionHandles = ReflectionHandles.Unloaded.INSTANCE;

    private CobblemonDissolveRenderer() {}

    private static ReflectionHandles resolveHandles() {
        if (!(reflectionHandles instanceof ReflectionHandles.Unloaded)) {
            return reflectionHandles;
        }
        try {
            Class<?> posableRendererClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.PosableLivingEntityRenderer");
            Class<?> pokemonEntityClass = Class.forName("com.cobblemon.mod.common.entity.pokemon.PokemonEntity");
            Class<?> posableModelClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.PosableEntityModel");
            Class<?> pokemonClass = Class.forName("com.cobblemon.mod.common.pokemon.Pokemon");
            Class<?> formClass = Class.forName("com.cobblemon.mod.common.pokemon.FormData");
            Class<?> delegateClass = Class.forName("com.cobblemon.mod.common.client.entity.PokemonClientDelegate");

            reflectionHandles = new ReflectionHandles.Ready(
                    posableRendererClass,
                    pokemonEntityClass,
                    posableRendererClass.getMethod("getModel"),
                    posableModelClass.getMethod("setupAnim", Entity.class, float.class, float.class, float.class, float.class, float.class),
                    posableModelClass.getMethod("renderToBuffer", PoseStack.class, VertexConsumer.class, int.class, int.class, int.class),
                    pokemonEntityClass.getMethod("getPokemon"),
                    pokemonEntityClass.getMethod("getDelegate"),
                    pokemonClass.getMethod("getForm"),
                    formClass.getMethod("getBaseScale"),
                    pokemonClass.getMethod("getEffectiveScale"),
                    delegateClass.getMethod("getActiveSendoutScale")
            );
        } catch (Throwable t) {
            reflectionHandles = ReflectionHandles.Unavailable.INSTANCE;
        }
        return reflectionHandles;
    }

    private static DissolveTarget resolveTarget(ReflectionHandles.Ready handles, LivingEntityRenderState state, Minecraft mc) {
        if (ClientMorphState.matchAnyPlayerShapeForRenderState(state, mc) instanceof ClientMorphState.PlayerShapeLookup.Found(_, LivingEntity shape)
                && handles.pokemonEntityClass().isInstance(shape)) {
            MorphPhase phase = ClientMorphState.phase();
            float dissolveP = ClientMorphState.dissolveProgress();
            if ((phase == MorphPhase.INJECTING || phase == MorphPhase.PARTIAL_MORPH)
                    && dissolveP > 0.02f
                    && ClientMorphState.dissolveTexture() instanceof dev.biosplice.client.ClientMobTextureCache.TextureLookup.Resolved(Identifier dissolveTex)) {
                MobArchetype srcArch = MobCompatRegistry.inferArchetype(shape);
                boolean sourceQuad = srcArch == MobArchetype.QUADRUPED
                        || srcArch == MobArchetype.AQUATIC
                        || ClientMorphState.isQuadrupedSource();
                return new DissolveTarget.Active(
                        shape,
                        dissolveTex,
                        dissolveP,
                        ClientMorphState.anatomyGrowthProgress(),
                        sourceQuad,
                        ClientMorphState.isQuadrupedTarget(),
                        true
                );
            }
            return DissolveTarget.None.INSTANCE;
        }
        if (ClientMorphState.findMobMorphForRenderState(state, mc) instanceof ClientMorphState.MobMorphLookup.Found(LivingEntity mobEntity, ClientMorphState.MobMorphVisual vis)
                && handles.pokemonEntityClass().isInstance(mobEntity)) {
            MorphPhase phase = vis.phase();
            float dissolveP = vis.dissolveProgress();
            if ((phase == MorphPhase.INJECTING || phase == MorphPhase.PARTIAL_MORPH)
                    && dissolveP > 0.02f
                    && vis.dissolveTexture() instanceof dev.biosplice.client.ClientMobTextureCache.TextureLookup.Resolved(Identifier dissolveTex)) {
                MobArchetype srcArch = MobCompatRegistry.inferArchetype(mobEntity);
                String srcId = BuiltInRegistries.ENTITY_TYPE.getKey(mobEntity.getType()).toString();
                boolean sourceQuad = srcArch == MobArchetype.QUADRUPED
                        || srcArch == MobArchetype.AQUATIC
                        || ClientMorphState.isQuadrupedMobId(srcId, false, "");
                boolean targetQuad = ClientMorphState.isQuadrupedMobId(vis.targetMobId(), vis.targetBaby(), vis.targetVariant());
                return new DissolveTarget.Active(
                        mobEntity,
                        dissolveTex,
                        dissolveP,
                        vis.anatomyGrowthProgress(),
                        sourceQuad,
                        targetQuad,
                        false
                );
            }
        }
        return DissolveTarget.None.INSTANCE;
    }

    public static void trySubmitOverlay(
            EntityRenderer<?, ?> renderer,
            LivingEntityRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector
    ) {
        if (!(resolveHandles() instanceof ReflectionHandles.Ready handles)
                || !handles.posableRendererClass().isInstance(renderer)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.level instanceof Object)) {
            return;
        }
        if (!(resolveTarget(handles, state, mc) instanceof DissolveTarget.Active target)) {
            return;
        }

        try {
            if (!(handles.rendererGetModel().invoke(renderer) instanceof Object model)) {
                return;
            }
            float cobbleScale = 1.0f;
            if (handles.entityGetPokemon().invoke(target.entity()) instanceof Object pokemon
                    && handles.pokemonGetForm().invoke(pokemon) instanceof Object form
                    && handles.formGetBaseScale().invoke(form) instanceof Float baseScale
                    && handles.pokemonGetEffectiveScale().invoke(pokemon) instanceof Float effScale) {
                float sendScale = handles.entityGetDelegate().invoke(target.entity()) instanceof Object delegate
                        && handles.delegateGetActiveSendoutScale().invoke(delegate) instanceof Float activeSendout
                        ? activeSendout
                        : 1.0f;
                cobbleScale = Math.max(0.05f, baseScale * effScale * sendScale);
            }

            float dissolveP = target.dissolveProgress();
            float growth = target.growth();
            boolean opaque = dissolveP >= 0.94f;
            int alpha = opaque ? 255 : Math.max(36, Math.min(245, Math.round(dissolveP * 245.0f)));
            int tint = (alpha << 24) | 0xFFFFFF;
            RenderType rt = opaque
                    ? RenderTypes.entitySolidZOffsetForward(target.dissolveTexture())
                    : RenderTypes.entityTranslucent(target.dissolveTexture());

            poseStack.pushPose();
            poseStack.scale(state.scale, state.scale, state.scale);
            dev.biosplice.client.ClientRenderMath.rotateYDeg(poseStack, 180.0f - state.bodyRot);

            if (target.isPlayerShape() && mc.player instanceof LivingEntity localPlayer) {
                float delta = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
                float playerW = Math.max(0.15f, ScaleTypes.WIDTH.getScaleData(localPlayer).getScale(delta));
                float playerH = Math.max(0.15f, ScaleTypes.HEIGHT.getScaleData(localPlayer).getScale(delta));
                float shapeW = Math.max(0.15f, ScaleTypes.WIDTH.getScaleData(target.entity()).getScale(delta));
                float shapeH = Math.max(0.15f, ScaleTypes.HEIGHT.getScaleData(target.entity()).getScale(delta));
                float relW = playerW / shapeW;
                float relH = playerH / shapeH;
                if (Math.abs(relW - 1.0f) > 0.005f || Math.abs(relH - 1.0f) > 0.005f) {
                    poseStack.scale(relW, relH, relW);
                }
            }

            if (growth > 0.02f) {
                if (target.sourceQuad() && !target.targetQuad()) {
                    float pivotY = Math.max(0.28f, state.boundingBoxHeight * 0.55f);
                    poseStack.translate(0.0, pivotY + 0.16 * growth, 0.0);
                    dev.biosplice.client.ClientRenderMath.rotateXDeg(poseStack, 74.0f * growth);
                    poseStack.translate(0.0, -pivotY, 0.0);
                } else if (!target.sourceQuad() && target.targetQuad()) {
                    float pivotY = Math.max(0.45f, state.boundingBoxHeight * 0.45f);
                    poseStack.translate(0.0, pivotY, 0.0);
                    dev.biosplice.client.ClientRenderMath.rotateXDeg(poseStack, -74.0f * growth);
                    poseStack.translate(0.0, -pivotY * (1.0f - 0.20f * growth), 0.0);
                }
            }

            poseStack.scale(-1.0f, -1.0f, 1.0f);
            float shellScale = cobbleScale * 1.035f;
            poseStack.scale(shellScale, shellScale, shellScale);
            poseStack.translate(0.0f, -1.501f, 0.0f);

            final LivingEntity entityRef = target.entity();
            final int packedLight = state.lightCoords;
            collector.submitCustomGeometry(poseStack, rt, (pose, vc) -> {
                try {
                    handles.modelSetupAnim().invoke(
                            model,
                            entityRef,
                            state.walkAnimationPos,
                            state.walkAnimationSpeed,
                            state.ageInTicks,
                            state.yRot,
                            state.xRot
                    );
                    PoseStack inner = new PoseStack();
                    inner.last().pose().set(pose.pose());
                    inner.last().normal().set(pose.normal());
                    handles.modelRenderToBuffer().invoke(model, inner, vc, packedLight, OverlayTexture.NO_OVERLAY, tint);
                } catch (Throwable ex) {
                    BioSpliceMod.LOGGER.debug("Cobblemon dissolve overlay render failed", ex);
                }
            });
            poseStack.popPose();
        } catch (Throwable t) {
            BioSpliceMod.LOGGER.debug("Cobblemon dissolve overlay setup failed", t);
        }
    }
}

package dev.biosplice.client.compat;

import org.jspecify.annotations.Nullable;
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

@SuppressWarnings("NullAway")
public final class CobblemonDissolveRenderer {
    private static boolean initialized = false;
    private static boolean available = false;
    private static @Nullable Class<?> posableRendererClass;
    private static @Nullable Class<?> pokemonEntityClass;
    private static @Nullable Method rendererGetModel;
    private static @Nullable Method modelSetupAnim;
    private static @Nullable Method modelRenderToBuffer;
    private static @Nullable Method entityGetPokemon;
    private static @Nullable Method entityGetDelegate;
    private static @Nullable Method pokemonGetForm;
    private static @Nullable Method formGetBaseScale;
    private static @Nullable Method pokemonGetEffectiveScale;
    private static @Nullable Method delegateGetActiveSendoutScale;

    private CobblemonDissolveRenderer() {}

    private static void initIfNeeded() {
        if (initialized) {
            return;
        }
        initialized = true;
        try {
            posableRendererClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.PosableLivingEntityRenderer");
            pokemonEntityClass = Class.forName("com.cobblemon.mod.common.entity.pokemon.PokemonEntity");
            Class<?> posableModelClass = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.PosableEntityModel");
            Class<?> pokemonClass = Class.forName("com.cobblemon.mod.common.pokemon.Pokemon");
            Class<?> formClass = Class.forName("com.cobblemon.mod.common.pokemon.FormData");
            Class<?> delegateClass = Class.forName("com.cobblemon.mod.common.client.entity.PokemonClientDelegate");

            rendererGetModel = posableRendererClass.getMethod("getModel");
            modelSetupAnim = posableModelClass.getMethod("setupAnim", Entity.class, float.class, float.class, float.class, float.class, float.class);
            modelRenderToBuffer = posableModelClass.getMethod("renderToBuffer", PoseStack.class, VertexConsumer.class, int.class, int.class, int.class);
            entityGetPokemon = pokemonEntityClass.getMethod("getPokemon");
            entityGetDelegate = pokemonEntityClass.getMethod("getDelegate");
            pokemonGetForm = pokemonClass.getMethod("getForm");
            formGetBaseScale = formClass.getMethod("getBaseScale");
            pokemonGetEffectiveScale = pokemonClass.getMethod("getEffectiveScale");
            delegateGetActiveSendoutScale = delegateClass.getMethod("getActiveSendoutScale");
            available = true;
        } catch (Throwable t) {
            available = false;
        }
    }

    public static void trySubmitOverlay(
            EntityRenderer<?, ?> renderer,
            LivingEntityRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector
    ) {
        initIfNeeded();
        if (!available || !posableRendererClass.isInstance(renderer)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }

        LivingEntity targetEntity = null;
        MorphPhase phase = MorphPhase.IDLE;
        Identifier dissolveTex = null;
        float dissolveP = 0.0f;
        float growth = 0.0f;
        boolean sourceQuad = false;
        boolean targetQuad = false;
        boolean isPlayerShape = false;

        LivingEntity shape = ClientMorphState.matchPlayerShapeForRenderState(state, mc);
        if (shape != null && pokemonEntityClass.isInstance(shape)) {
            targetEntity = shape;
            isPlayerShape = true;
            phase = ClientMorphState.phase();
            dissolveTex = ClientMorphState.dissolveTexture();
            dissolveP = ClientMorphState.dissolveProgress();
            growth = ClientMorphState.anatomyGrowthProgress();
            MobArchetype srcArch = MobCompatRegistry.inferArchetype(shape);
            sourceQuad = srcArch == MobArchetype.QUADRUPED
                    || srcArch == MobArchetype.AQUATIC
                    || ClientMorphState.isQuadrupedSource();
            targetQuad = ClientMorphState.isQuadrupedTarget();
        } else {
            ClientMorphState.MobMorphMatch match = ClientMorphState.findMobMorphForRenderState(state, mc);
            if (match != null && pokemonEntityClass.isInstance(match.entity())) {
                targetEntity = match.entity();
                ClientMorphState.MobMorphVisual vis = match.visual();
                phase = vis.phase();
                dissolveTex = vis.dissolveTexture();
                dissolveP = vis.dissolveProgress();
                growth = vis.anatomyGrowthProgress();
                MobArchetype srcArch = MobCompatRegistry.inferArchetype(match.entity());
                String srcId = BuiltInRegistries.ENTITY_TYPE.getKey(match.entity().getType()).toString();
                sourceQuad = srcArch == MobArchetype.QUADRUPED
                        || srcArch == MobArchetype.AQUATIC
                        || ClientMorphState.isQuadrupedMobId(srcId, false, "");
                targetQuad = ClientMorphState.isQuadrupedMobId(vis.targetMobId(), vis.targetBaby(), vis.targetVariant());
            }
        }

        if (targetEntity == null
                || (phase != MorphPhase.INJECTING && phase != MorphPhase.PARTIAL_MORPH)
                || dissolveTex == null
                || dissolveP <= 0.02f) {
            return;
        }

        try {
            Object model = rendererGetModel.invoke(renderer);
            if (model == null) {
                return;
            }
            float cobbleScale = 1.0f;
            Object pokemon = entityGetPokemon.invoke(targetEntity);
            Object delegate = entityGetDelegate.invoke(targetEntity);
            if (pokemon != null) {
                Object form = pokemonGetForm.invoke(pokemon);
                if (form != null) {
                    float baseScale = (Float) formGetBaseScale.invoke(form);
                    float effScale = (Float) pokemonGetEffectiveScale.invoke(pokemon);
                    float sendScale = delegate != null ? (Float) delegateGetActiveSendoutScale.invoke(delegate) : 1.0f;
                    cobbleScale = Math.max(0.05f, baseScale * effScale * sendScale);
                }
            }

            boolean opaque = dissolveP >= 0.94f;
            int alpha = opaque ? 255 : Math.max(36, Math.min(245, Math.round(dissolveP * 245.0f)));
            int tint = (alpha << 24) | 0xFFFFFF;
            RenderType rt = opaque ? RenderTypes.entitySolidZOffsetForward(dissolveTex) : RenderTypes.entityTranslucent(dissolveTex);

            poseStack.pushPose();
            poseStack.scale(state.scale, state.scale, state.scale);
            dev.biosplice.client.ClientRenderMath.rotateYDeg(poseStack, 180.0f - state.bodyRot);

            if (isPlayerShape && mc.player != null) {
                float delta = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
                float playerW = Math.max(0.15f, ScaleTypes.WIDTH.getScaleData(mc.player).getScale(delta));
                float playerH = Math.max(0.15f, ScaleTypes.HEIGHT.getScaleData(mc.player).getScale(delta));
                float shapeW = Math.max(0.15f, ScaleTypes.WIDTH.getScaleData(targetEntity).getScale(delta));
                float shapeH = Math.max(0.15f, ScaleTypes.HEIGHT.getScaleData(targetEntity).getScale(delta));
                float relW = playerW / shapeW;
                float relH = playerH / shapeH;
                if (Math.abs(relW - 1.0f) > 0.005f || Math.abs(relH - 1.0f) > 0.005f) {
                    poseStack.scale(relW, relH, relW);
                }
            }

            if (growth > 0.02f) {
                if (sourceQuad && !targetQuad) {
                    float pivotY = Math.max(0.28f, state.boundingBoxHeight * 0.55f);
                    poseStack.translate(0.0, pivotY + 0.16 * growth, 0.0);
                    dev.biosplice.client.ClientRenderMath.rotateXDeg(poseStack, 74.0f * growth);
                    poseStack.translate(0.0, -pivotY, 0.0);
                } else if (!sourceQuad && targetQuad) {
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

            final LivingEntity entityRef = targetEntity;
            final int packedLight = state.lightCoords;
            collector.submitCustomGeometry(poseStack, rt, (pose, vc) -> {
                try {
                    modelSetupAnim.invoke(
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
                    modelRenderToBuffer.invoke(model, inner, vc, packedLight, OverlayTexture.NO_OVERLAY, tint);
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
